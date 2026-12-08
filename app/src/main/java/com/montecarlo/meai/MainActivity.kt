package com.montecarlo.meai

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.Executors

class MainActivity : Activity(), TextToSpeech.OnInitListener {

    private lateinit var tts: TextToSpeech
    private var ttsReady = false
    private lateinit var avatar: AvatarView
    private lateinit var dateTv: TextView
    private lateinit var speakBtn: TextView
    private lateinit var content: LinearLayout
    private var report: Report? = null
    private val main = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()

    private val en by lazy { Lang.en(this) }
    private fun t(ar: String, en: String) = if (this.en) en else ar

    private val speakLabel get() = t("🔊 اسمع الملخص", "🔊 Listen")
    private val copyLabel get() = t("انسخ الفكرة لـ Claude", "Copy idea for Claude")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = C.BG
        window.navigationBarColor = C.BG
        setContentView(buildUi())
        tts = TextToSpeech(this, this)
        Notify.channel(this)
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        ScoutWorker.schedule(this)
        JobsWorker.schedule(this)
        Keeper.start(this)
        PushService.subscribe()
        Repo.cached(this)?.let { show(it) }
        load(null)
    }

    override fun onDestroy() {
        tts.stop()
        tts.shutdown()
        io.shutdown()
        super.onDestroy()
    }

    // ---------- UI helpers ----------

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun tv(text: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        this.text = text
        textSize = size
        setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
        setLineSpacing(0f, 1.3f)
    }

    private fun pill(text: String, bg: Int, fg: Int) = tv(text, 15f, fg, true).apply {
        background = GradientDrawable().apply {
            setColor(bg)
            cornerRadius = dp(40).toFloat()
            setStroke(dp(1), if (bg == C.AMBER) C.AMBER else C.LINE)
        }
        setPadding(dp(16), dp(9), dp(16), dp(9))
    }

    private fun lp(w: Int = MATCH_PARENT, h: Int = WRAP_CONTENT, top: Int = 0) =
        LinearLayout.LayoutParams(w, h).apply { topMargin = dp(top) }

    private fun h2(t: String) = tv(t, 14f, C.TEAL, true)

    private fun toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_SHORT).show()

    private fun buildUi(): View {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = if (en) View.LAYOUT_DIRECTION_LTR else View.LAYOUT_DIRECTION_RTL
            setPadding(dp(18), dp(20), dp(18), dp(40))
        }

        // الاسم + زر اللغة
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val titles = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        titles.addView(tv(t("محمد", "Me.ai"), 36f, C.AMBER, true))
        titles.addView(tv(t("كشّاف الأفكار اليومي", "Daily idea scout"), 16f, C.MUTED))
        // رقم النسخة بخط صغير، عشان تعرف إذا التحديث انثبّت بدون ما تفتح الإعدادات
        val ver = runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull() ?: "?"
        titles.addView(tv(t("نسخة $ver", "v$ver"), 11f, C.MUTED))
        top.addView(titles, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        val langBtn = pill(if (en) "عربي" else "EN", C.PANEL, C.TEXT).apply {
            setOnClickListener { Lang.toggle(this@MainActivity); recreate() }
        }
        top.addView(langBtn, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        col.addView(top, lp())

        avatar = AvatarView(this)
        col.addView(avatar, LinearLayout.LayoutParams(dp(190), dp(190)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            topMargin = dp(12)
        })

        dateTv = tv("", 15f, C.MUTED).apply { gravity = Gravity.CENTER }
        col.addView(dateTv, lp(top = 4))

        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        speakBtn = pill(speakLabel, C.AMBER, 0xFF1A1205.toInt()).apply { setOnClickListener { speak() } }
        val arch = pill(t("الأرشيف", "Archive"), C.PANEL, C.TEXT).apply { setOnClickListener { archive() } }
        val ref = pill(t("تحديث", "Refresh"), C.PANEL, C.TEXT).apply { setOnClickListener { savedMode = false; load(null) } }
        listOf(speakBtn, arch, ref).forEachIndexed { i, v ->
            actions.addView(v, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply {
                if (i > 0) marginStart = dp(8)
            })
        }
        col.addView(actions, lp(top = 14))

        // 💼 فرص الشغل
        val jobs = pill(t("💼 شغل اليوم", "💼 Today's work"), C.AMBER, 0xFF1A1205.toInt()).apply {
            gravity = Gravity.CENTER
            setOnClickListener { startActivity(Intent(this@MainActivity, JobsActivity::class.java)) }
        }
        col.addView(jobs, lp(top = 10))

        // 📌 الأفكار المحفوظة لبعدين
        savedBtn = pill("", C.PANEL, C.TEXT).apply {
            gravity = Gravity.CENTER
            setOnClickListener {
                savedMode = !savedMode
                report?.let { show(it) } ?: if (savedMode) showSaved() else Unit
            }
        }
        col.addView(savedBtn, lp(top = 8))
        paintSaved()

        content =LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(content, lp(top = 18))

        return ScrollView(this).apply {
            setBackgroundColor(C.BG)
            isFillViewport = true
            addView(col)
        }
    }

    // ---------- Data ----------

    private fun setState(msg: String) {
        content.removeAllViews()
        content.addView(tv(msg, 16f, C.MUTED).apply {
            gravity = Gravity.CENTER
            setPadding(dp(10), dp(30), dp(10), dp(30))
        }, lp())
    }

    private fun load(date: String?) {
        if (report == null) setState(t("عم بجيب التقرير…", "Loading report…"))
        io.execute {
            val r = runCatching { if (date == null) Repo.latest(this) else Repo.byDate(date, en) }
            main.post {
                r.onSuccess {
                    if (date == null) Repo.prefs(this).edit().putString("lastSeen", it.date).apply()
                    show(it)
                }.onFailure {
                    if (report == null) setState(t(
                        "ما في تقرير لسا.\nمن GitHub افتح Actions وشغّل Me.ai Daily Idea Scout، وارجع بعد دقيقتين.",
                        "No report yet.\nOpen GitHub Actions and run Me.ai Daily Idea Scout, then come back in two minutes."
                    ))
                    else toast(t("ما قدرت أحدّث، تأكد من النت", "Couldn't refresh, check your connection"))
                }
            }
        }
    }

    private fun fmt(d: String) = runCatching {
        LocalDate.parse(d).format(DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", if (en) Locale.ENGLISH else Locale("ar")))
    }.getOrDefault(d)

    private var savedMode = false
    private lateinit var savedBtn: TextView

    private fun paintSaved() {
        val n = Saved.all(this).size
        savedBtn.text = when {
            savedMode -> t("⬅️ رجوع لأفكار اليوم", "⬅️ Back to today's ideas")
            n > 0 -> t("📌 أفكاري المحفوظة ($n)", "📌 Saved ideas ($n)")
            else -> t("📌 أفكاري المحفوظة", "📌 Saved ideas")
        }
    }

    private fun showSaved() {
        content.removeAllViews()
        paintSaved()
        val list = Saved.all(this)
        content.addView(h2(t("📌 أفكاري المحفوظة (${list.size})", "📌 Saved ideas (${list.size})")), lp())
        content.addView(tv(t("أفكار حفظتها لبعدين. بتضل هون لحد ما تشيلها بإيدك.",
            "Ideas you saved for later. They stay until you remove them."), 14f, C.MUTED), lp(top = 4))
        if (list.isEmpty()) {
            content.addView(tv(t("لسا ما حفظت ولا فكرة. افتح أي فكرة واكبس 📌 احفظها لبعدين.",
                "No saved ideas yet. Open an idea and tap 📌 Save for later."), 15f, C.MUTED), lp(top = 20))
            return
        }
        list.forEach {
            content.addView(card(it), lp())
            content.addView(View(this).apply { setBackgroundColor(C.LINE) }, lp(h = dp(1)))
        }
    }

    private fun show(r: Report) {
        report = r
        dateTv.text = fmt(r.date)
        content.removeAllViews()
        paintSaved()
        if (savedMode) { showSaved(); return }

        content.addView(tv(r.summary, 17f, C.TEXT).apply {
            background = GradientDrawable().apply {
                setColor(C.PANEL)
                cornerRadius = dp(22).toFloat()
                setStroke(dp(1), C.LINE)
            }
            setPadding(dp(18), dp(14), dp(18), dp(14))
        }, lp())

        if (r.trends.isNotEmpty()) {
            content.addView(h2(t("شو ماشي بالسوق", "Market trends")), lp(top = 26))
            r.trends.forEach { tr ->
                content.addView(tv(tr, 15f, 0xFFCFDAD8.toInt()).apply {
                    background = GradientDrawable().apply {
                        cornerRadius = dp(14).toFloat()
                        setStroke(dp(1), C.LINE)
                    }
                    setPadding(dp(12), dp(6), dp(12), dp(6))
                }, lp(WRAP_CONTENT, WRAP_CONTENT, 8))
            }
        }

        content.addView(h2(t("الأفكار حسب قوة الفرصة", "Ideas by opportunity")), lp(top = 26))
        // الأفكار اللي قلت عنها "مش لإلي" ما بتطلع (والـ Agent بيتعلم منها وبيجيب غيرها بالجولة الجاية)
        // المحفوظة بتنتقل لـ "أفكاري المحفوظة" وبتختفي من هون
        val saved = r.ideas.count { Saved.has(this, it.name) }
        val shown = r.ideas.filter { Feedback.local(this, it.name) != "down" && !Saved.has(this, it.name) }
        val hidden = r.ideas.size - shown.size - saved
        shown.forEach {
            content.addView(card(it), lp())
            content.addView(View(this).apply { setBackgroundColor(C.LINE) }, lp(h = dp(1)))
        }
        if (saved > 0) content.addView(tv(t("📌 $saved فكرة انتقلت لأفكارك المحفوظة.", "📌 $saved idea(s) moved to Saved ideas."), 14f, C.MUTED), lp(top = 10))
        if (hidden > 0) content.addView(tv(t("خبّيت $hidden فكرة قلت عنها مش لإلك. بكرا بتجيك أفكار جديدة بدالها.",
            "Hid $hidden idea(s) you marked not for you. New ideas come tomorrow."), 14f, C.MUTED), lp(top = 10))

        if (r.rejected.isNotEmpty()) {
            content.addView(h2(t("أفكار رفضها الـ Agent", "Ideas the agent rejected")), lp(top = 26))
            r.rejected.forEach { rj ->
                content.addView(tv(rj.name, 16f, C.MUTED, true), lp(top = 8))
                if (rj.reason.isNotBlank()) content.addView(tv(rj.reason, 14f, C.MUTED), lp())
            }
        }

        if (r.sources.isNotEmpty()) {
            content.addView(h2(t("المصادر", "Sources")), lp(top = 26))
            r.sources.take(8).forEach { s ->
                content.addView(tv(s.title.ifBlank { s.url }, 14f, C.CYAN).apply {
                    setPadding(0, dp(4), 0, dp(4))
                    setOnClickListener {
                        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(s.url))) }
                    }
                }, lp())
            }
        }
    }

    private fun card(x: Idea): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(14), 0, dp(14))
        }
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(ScoreView(this, x.score), LinearLayout.LayoutParams(dp(56), dp(56)))
        val txt = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPaddingRelative(dp(14), 0, 0, 0)
        }
        txt.addView(tv(x.name, 19f, C.TEXT, true))
        if (x.pitch.isNotBlank()) txt.addView(tv(x.pitch, 15f, C.MUTED))
        head.addView(txt, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))

        val details = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPaddingRelative(dp(70), dp(4), 0, 0)
        }
        fun row(k: String, v: String) {
            if (v.isBlank()) return
            details.addView(tv(k, 13f, C.TEAL, true).apply { setPadding(0, dp(8), 0, 0) })
            details.addView(tv(v, 16f, C.TEXT))
        }
        row(t("المشكلة", "Problem"), x.problem)
        row(t("لمين", "Who it's for"), x.audience)
        row(t("ليش هلأ", "Why now"), x.whyNow)
        row(t("المنافسة", "Competition"), x.competition)
        row(t("المنافسين", "Competitors"), x.competitors.joinToString(if (en) ", " else "، "))
        row(t("كيف تتفوق عليهم", "How to beat them"), x.edge)
        row(t("الربح", "Monetization"), x.monetization)
        val days = if (x.days > 0) t("حوالي ${x.days} يوم", "about ${x.days} days") else ""
        row(t("البناء", "Build"), listOf(x.difficulty, days).filter { it.isNotBlank() }.joinToString(if (en) ", " else "، "))
        row(t("أول خطوة", "First step"), x.firstStep)

        // 👍 / 👎
        val votes = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val up = pill(t("👍 عجبتني", "👍 Like"), C.PANEL, C.TEXT)
        val down = pill(t("👎 مش لإلي", "👎 Not for me"), C.PANEL, C.TEXT)
        fun paint(v: String?) {
            listOf(up to "up", down to "down").forEach { (b, k) ->
                val on = v == k
                (b.background as GradientDrawable).setColor(if (on) C.AMBER else C.PANEL)
                b.setTextColor(if (on) 0xFF1A1205.toInt() else C.TEXT)
            }
        }
        paint(Feedback.local(this, x.name))
        fun vote(k: String) {
            val next = if (Feedback.local(this, x.name) == k) null else k
            paint(next)
            io.execute {
                val ok = Feedback.send(this, x, next)
                main.post {
                    if (ok) {
                        toast(if (next == null) t("انشال التقييم", "Vote removed") else t("محمد رح يتعلم من هالتقييم", "The agent will learn from this"))
                        if (next == "down") report?.let { show(it) }
                    }
                    else { paint(Feedback.local(this, x.name)); toast(t("ما انحفظ، تأكد من النت", "Not saved, check your connection")) }
                }
            }
        }
        up.setOnClickListener { vote("up") }
        down.setOnClickListener { vote("down") }
        votes.addView(up, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        votes.addView(down, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginStart = dp(8) })
        details.addView(votes, lp(WRAP_CONTENT, WRAP_CONTENT, 14))

        // 📌 احفظها لبعدين (ما بتأثر على تعلّم الـ Agent)
        val saveLabel = { if (Saved.has(this, x.name)) t("📌 محفوظة ✓ (اكبس لتشيلها)", "📌 Saved ✓ (tap to remove)") else t("📌 احفظها لبعدين", "📌 Save for later") }
        val save = pill(saveLabel(), C.PANEL, C.TEXT)
        save.setOnClickListener {
            val on = Saved.toggle(this, x)
            save.text = saveLabel()
            toast(if (on) t("انحفظت بأفكارك المحفوظة 📌", "Saved 📌") else t("انشالت من المحفوظة", "Removed from saved"))
            if (savedMode) { if (!on) showSaved() } else report?.let { show(it) } ?: paintSaved()
        }
        details.addView(save, lp(WRAP_CONTENT, WRAP_CONTENT, 10))

        // 🔨 ابنيها
        val buildLabel = { if (Builds.requested(this, x.name)) t("📋 شوف خطة البناء", "📋 View build plan") else t("🔨 ابنيها", "🔨 Build it") }
        val build = pill(buildLabel(), C.AMBER, 0xFF1A1205.toInt())
        build.setOnClickListener {
            if (Builds.requested(this, x.name)) { openPlan(x.name); return@setOnClickListener }
            build.text = t("عم يبعت…", "Sending…")
            io.execute {
                val ok = Builds.request(this, x)
                main.post {
                    build.text = buildLabel()
                    if (ok) { PlanWorker.start(this, x.name); openPlan(x.name) }
                    else toast(t("ما انبعت، تأكد من النت", "Not sent, check your connection"))
                }
            }
        }
        details.addView(build, lp(WRAP_CONTENT, WRAP_CONTENT, 10))

        val copy = pill(copyLabel, 0xFF0E1D1C.toInt(), C.TEXT)
        copy.setOnClickListener {
            copyIdea(x)
            copy.text = t("انتسخت ✓", "Copied ✓")
            copy.postDelayed({ copy.text = copyLabel }, 2000)
        }
        details.addView(copy, lp(WRAP_CONTENT, WRAP_CONTENT, 10))

        head.setOnClickListener {
            details.visibility = if (details.visibility == View.GONE) View.VISIBLE else View.GONE
        }
        box.addView(head)
        box.addView(details)
        return box
    }

    private fun openPlan(name: String) =
        startActivity(Intent(this, PlanActivity::class.java).putExtra("name", name))

    private fun copyIdea(x: Idea) {
        val text = if (en) """I want to build an app called ${x.name}.
Idea: ${x.pitch}
Problem: ${x.problem}
Audience: ${x.audience}
Monetization: ${x.monetization}
I want it as a native Kotlin app like Flicker, with ready-to-upload files for GitHub."""
        else """بدي أبني تطبيق اسمه ${x.name}.
الفكرة: ${x.pitch}
المشكلة: ${x.problem}
الجمهور: ${x.audience}
الربح: ${x.monetization}
بدي ياه Kotlin أصلي زي Flicker، وأعطيني الملفات جاهزة للرفع على GitHub."""
        getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("idea", text))
    }

    private fun archive() {
        io.execute {
            val d = runCatching { Repo.dates() }.getOrDefault(emptyList())
            main.post {
                if (d.isEmpty()) {
                    toast(t("الأرشيف فاضي لسا", "Archive is empty"))
                    return@post
                }
                AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                    .setTitle(t("التقارير السابقة", "Past reports"))
                    .setItems(d.toTypedArray()) { _, i -> load(d[i]) }
                    .show()
            }
        }
    }

    // ---------- Voice ----------

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) return
        val res = tts.setLanguage(if (en) Locale.US else Locale("ar"))
        ttsReady = res != TextToSpeech.LANG_MISSING_DATA && res != TextToSpeech.LANG_NOT_SUPPORTED
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {
                main.post { avatar.speaking = true; speakBtn.text = t("⏹ وقّف", "⏹ Stop") }
            }
            override fun onDone(id: String?) { main.post { stopUi() } }
            override fun onError(id: String?) { main.post { stopUi() } }
        })
    }

    private fun stopUi() {
        avatar.speaking = false
        speakBtn.text = speakLabel
    }

    private fun speak() {
        val r = report ?: return
        if (tts.isSpeaking) {
            tts.stop()
            stopUi()
            return
        }
        if (!ttsReady) {
            toast(t("نزّل صوت عربي من إعدادات تحويل النص إلى كلام", "Install an English voice in text-to-speech settings"))
            return
        }
        val top = r.ideas.take(3).joinToString(if (en) ", " else "، ") { it.name }
        tts.speak(if (en) "${r.summary}. Top ideas today: $top" else "${r.summary}. أقوى الأفكار اليوم: $top",
            TextToSpeech.QUEUE_FLUSH, null, "summary")
    }
}

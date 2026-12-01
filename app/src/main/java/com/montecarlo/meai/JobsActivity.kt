package com.montecarlo.meai

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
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

/** شاشة "شغل": الفرص اللي لقاها الـ Agent اليوم، مع عرض جاهز لكل وحدة */
class JobsActivity : Activity() {

    private lateinit var content: LinearLayout
    private lateinit var dateTv: TextView
    private var shown = false
    private var last: JobsReport? = null
    private var hnBtn: TextView? = null
    private var trashBtn: TextView? = null
    private var trashMode = false

    // نفس الشاشة بتشتغل بوضعين: "شغل اليوم" (بدون Hacker News)، وصفحة Hacker News لحالها
    private val hnOnly by lazy { intent.getBooleanExtra(EXTRA_HN, false) }
    private fun isHn(x: Lead) = x.platform == "HackerNews"
    private fun isHnUrl(u: String) = u.contains("news.ycombinator.com")

    companion object { const val EXTRA_HN = "hn" }
    private val main = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()

    private val en by lazy { Lang.en(this) }
    private fun t(ar: String, en: String) = if (this.en) en else ar

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = C.BG
        window.navigationBarColor = C.BG
        setContentView(buildUi())
        Jobs.cached(this)?.let { show(it) }
        load()
    }

    override fun onDestroy() {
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

    private fun openUrl(url: String) {
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
            .onFailure { toast(t("ما قدرت أفتح الرابط", "Couldn't open the link")) }
    }

    private fun buildUi(): View {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = if (en) View.LAYOUT_DIRECTION_LTR else View.LAYOUT_DIRECTION_RTL
            setPadding(dp(18), dp(20), dp(18), dp(40))
        }

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val titles = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        if (hnOnly) {
            titles.addView(tv("Hacker News", 32f, C.AMBER, true))
            titles.addView(tv(t("شركات ناشئة (أغلبها أمريكا وأوروبا) بدها فريلانسر. التواصل بالإيميل اللي بالمنشور.",
                "Startups (mostly US & Europe) seeking freelancers. Contact them by the email in the post."), 15f, C.MUTED))
        } else {
            titles.addView(tv(t("شغل اليوم", "Today's work"), 32f, C.AMBER, true))
            titles.addView(tv(t("فرص فريلانس بتناسبك، مع عرض جاهز", "Freelance leads that fit you, with a ready proposal"), 15f, C.MUTED))
        }
        top.addView(titles, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        top.addView(pill(t("رجوع", "Back"), C.PANEL, C.TEXT).apply { setOnClickListener { finish() } },
            LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        col.addView(top, lp())

        // التاريخ وجنبه زر السلة 🗑️ (قبل كان طالع برا الشاشة)
        val dateRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
        }
        dateTv = tv("", 15f, C.MUTED)
        dateRow.addView(dateTv, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        val tb = pill("🗑️", C.PANEL, C.TEXT).apply {
            setOnClickListener {
                trashMode = !trashMode
                last?.let { show(it) }
            }
        }
        trashBtn = tb
        dateRow.addView(tb, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        col.addView(dateRow, lp(top = 10))

        val btns = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        btns.addView(pill(t("تحديث", "Refresh"), C.PANEL, C.TEXT).apply { setOnClickListener { load() } },
            LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        if (!hnOnly) {
            val b = pill("🟧 Hacker News", C.PANEL, C.TEXT).apply {
                setOnClickListener {
                    startActivity(Intent(this@JobsActivity, JobsActivity::class.java).putExtra(EXTRA_HN, true))
                }
            }
            hnBtn = b
            btns.addView(b, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginStart = dp(8) })
            btns.addView(pill(t("🤝 زبائن", "🤝 Clients"), C.PANEL, C.TEXT).apply {
                setOnClickListener { startActivity(Intent(this@JobsActivity, ClientsActivity::class.java)) }
            }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginStart = dp(8) })
        }
        col.addView(btns, lp(top = 10))

        content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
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

    private fun load() {
        if (!shown) setState(t("عم بجيب الفرص…", "Loading leads…"))
        io.execute {
            runCatching { RedditRelay.sync(this) }
            runCatching { MostaqlRelay.sync(this) }
            runCatching { KhamsatRelay.sync(this) }
            runCatching { Keeper.beat(this, "open") }
            val r = runCatching { Jobs.latest(this) }
            main.post {
                r.onSuccess {
                    Repo.prefs(this).edit().putString("jobsSeenAt", it.generatedAt).apply()
                    show(it)
                }.onFailure {
                    if (!shown) setState(t(
                        "ما في تقرير شغل لسا.\nمن GitHub افتح Actions وشغّل Me.ai Daily Job Scout، وارجع بعد 3 دقايق.",
                        "No job report yet.\nOpen GitHub Actions and run Me.ai Daily Job Scout, then come back in 3 minutes."
                    ))
                    else toast(t("ما قدرت أحدّث، تأكد من النت", "Couldn't refresh, check your connection"))
                }
            }
        }
    }

    private fun fmt(d: String) = runCatching {
        LocalDate.parse(d).format(DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", if (en) Locale.ENGLISH else Locale("ar")))
    }.getOrDefault(d)

    /** "قبل 3 ساعات" من وقت محفوظ (ثواني أو ISO) */
    private fun since(ms: Long): String {
        if (ms <= 0) return ""
        val m = ((System.currentTimeMillis() - ms) / 60000).coerceAtLeast(0)
        return when {
            m < 60 -> t("قبل $m دقيقة", "$m min ago")
            m < 48 * 60 -> t("قبل ${m / 60} ساعة", "${m / 60}h ago")
            else -> t("قبل ${m / 1440} يوم", "${m / 1440}d ago")
        }
    }

    private fun isoMs(s: String) = runCatching { java.time.Instant.parse(s).toEpochMilli() }.getOrDefault(0L)

    private fun show(r: JobsReport) {
        shown = true
        last = r
        dateTv.text = fmt(r.date)
        content.removeAllViews()

        autoTrashOld(r)
        val bin = Jobs.trashed(this)
        val gone = bin.map { it.url }.toSet()
        trashBtn?.text = when {
            trashMode -> t("⬅️ رجوع للفرص", "⬅️ Back to leads")
            bin.isNotEmpty() -> t("🗑️ السلة (${bin.size})", "🗑️ Trash (${bin.size})")
            else -> t("🗑️ السلة", "🗑️ Trash")
        }
        if (trashMode) { showTrash(bin); return }

        // كل صفحة بتعرض فرصها بس: Hacker News لحاله، والباقي بشغل اليوم
        val leads = r.leads.filter { isHn(it) == hnOnly && it.url !in gone }
        val rejected = r.rejected.filter { isHnUrl(it.url) == hnOnly && it.url !in gone }
        hnBtn?.text = r.leads.count { isHn(it) && !Jobs.applied(this, it.url) }.let { if (it > 0) "🟧 Hacker News ($it)" else "🟧 Hacker News" }

        if (!hnOnly && r.summary.isNotBlank()) content.addView(tv(r.summary, 17f, C.TEXT).apply {
            background = GradientDrawable().apply {
                setColor(C.PANEL)
                cornerRadius = dp(22).toFloat()
                setStroke(dp(1), C.LINE)
            }
            setPadding(dp(18), dp(14), dp(18), dp(14))
        }, lp())

        // ⚠️ إذا الفحص بالخلفية ما اشتغل من أكثر من ساعتين: تكنو وقّف التطبيق، فمنبيّن لـ Moe شو يفعّل
        if (!hnOnly) {
            val log = runCatching { org.json.JSONArray(Repo.prefs(this).getString("keeperLog", "[]")) }.getOrDefault(org.json.JSONArray())
            var lastBg = 0L
            for (i in 0 until log.length()) {
                val o = log.optJSONObject(i) ?: continue
                if (o.optString("src") != "open") lastBg = maxOf(lastBg, o.optLong("at") * 1000)
            }
            if (lastBg > 0 && System.currentTimeMillis() - lastBg > 2 * 3600 * 1000L) {
                content.addView(tv(t(
                    "⚠️ الموبايل وقّف Me.ai بالخلفية (آخر فحص ${since(lastBg)})، فالإشعارات ما بتوصل إلا لما تفتح التطبيق. اكبس هون وفعّل: التشغيل التلقائي (Auto-start)، والتشغيل بالخلفية، والبطارية «غير مقيّد».",
                    "⚠️ Your phone stopped Me.ai in the background (last check ${since(lastBg)}). Tap here and enable Auto-start, background activity and Unrestricted battery."),
                    15f, C.TEXT, true).apply {
                    background = GradientDrawable().apply { setColor(0x33E8A33D); cornerRadius = dp(16).toFloat() }
                    setPadding(dp(16), dp(12), dp(16), dp(12))
                    setOnClickListener {
                        runCatching {
                            startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:$packageName")))
                        }
                    }
                }, lp(top = 16))
            }
        }

        // 🔔 اللي وصل عنه إشعار من الموبايل: بيضل محفوظ هون 7 أيام
        if (!hnOnly) {
            val known = r.leads.map { it.url }.toSet()
            val skipped = r.rejected.map { it.url }.toSet()
            val phone = Jobs.phoneLeads(this).filter { it.url !in known && it.url !in gone && !Jobs.applied(this, it.url) }
            if (phone.isNotEmpty()) {
                content.addView(h2(t("🔔 وصلك عنها إشعار (${phone.size})", "🔔 Alerted on your phone (${phone.size})")), lp(top = 26))
                content.addView(tv(t("زيح أي فرصة عالشمال ⬅️ بتروح عالسلة 🗑️", "Swipe a lead left ⬅️ to send it to the trash 🗑️"), 12f, C.MUTED), lp(top = 2))
                phone.take(20).forEach { p ->
                    val tag = if (p.url in skipped) t(" · رفضها الـ Agent", " · skipped by agent") else ""
                    val row = swipe(p.url, p.title, p.platform)
                    row.addView(tv(p.title, 16f, C.TEXT, true).apply { setOnClickListener { openUrl(p.url) } }, lp(top = 10))
                    row.addView(tv("${p.platform} · ${since(p.at)}$tag", 13f, C.MUTED).apply { setOnClickListener { openUrl(p.url) } }, lp())
                    content.addView(row, lp())
                }
            }
        }

        // اللي قدّمت عليها بقسم لحالها تحت، والزحمة (فوق 30 عرض) بتنخفى إلا إذا قدّمت عليها
        val (done, rest) = leads.partition { Jobs.applied(this, it.url) }
        val todo = rest.filter { !it.crowded }
        val hidden = rest.size - todo.size

        if (todo.isNotEmpty()) {
            content.addView(h2(t("الفرص حسب قد إيش بتناسبك", "Leads by how well they fit you")), lp(top = 26))
            // ⭐ أفضل فرصة على مستقل: عرض واحد باليوم و10 بالشهر، فلازم يروح على الأقوى
            val star = todo.filter { it.platform.equals("Mostaql", true) }
                .maxWithOrNull(compareBy<Lead> { it.fit }.thenByDescending { it.proposals.toIntOrNull() ?: 0 }.thenBy { it.foundAt })
            todo.forEach {
                val row = swipe(it.url, it.title, it.platform)
                row.addView(card(it, it === star), lp())
                row.addView(View(this).apply { setBackgroundColor(C.LINE) }, lp(h = dp(1)))
                content.addView(row, lp())
            }
        } else if (leads.isNotEmpty() || hnOnly) {
            content.addView(tv(
                if (hnOnly) t("ما في منشورات Hacker News بتناسبك هلّق. الخيط بينزل أول كل شهر، والـ Agent بيشيّك عليه بكل جولة.",
                    "No fitting Hacker News posts right now. The thread is posted at the start of each month; the agent checks it every run.")
                else t("ما في فرص جديدة مفتوحة هلّق.", "No open new leads right now."),
                15f, C.MUTED), lp(top = 26))
        }
        if (hidden > 0) content.addView(tv(
            t("خبّيت $hidden فرص صار عليها أكثر من ${Jobs.MAX_BIDS} عرض.", "Hid $hidden leads that now have over ${Jobs.MAX_BIDS} proposals."),
            13f, C.MUTED), lp(top = 10))

        if (done.isNotEmpty()) {
            content.addView(h2(t("✅ قدّمت عليها (${done.size})", "✅ Applied (${done.size})")), lp(top = 30))
            done.forEach {
                content.addView(card(it), lp())
                content.addView(View(this).apply { setBackgroundColor(C.LINE) }, lp(h = dp(1)))
            }
        }

        if (rejected.isNotEmpty()) {
            content.addView(h2(t("فرص رفضها الـ Agent", "Leads the agent skipped")), lp(top = 26))
            rejected.forEach { s ->
                val row = swipe(s.url, s.title, "")
                row.addView(tv(s.title, 15f, C.MUTED, true).apply {
                    if (s.url.isNotBlank()) setOnClickListener { openUrl(s.url) }
                }, lp(top = 8))
                if (s.reason.isNotBlank()) row.addView(tv(s.reason, 14f, C.MUTED), lp())
                content.addView(row, lp())
            }
        }
    }

    private fun marketLabel(m: String) = when (m) {
        "arab" -> t("عربي", "Arab")
        "west" -> t("أمريكا وأوروبا", "US & Europe")
        "east" -> t("الشرق الأقصى", "Far East")
        else -> ""
    }

    /** صف بينزاح عالشمال فبيروح عالسلة */
    private fun swipe(url: String, title: String, platform: String) = SwipeRow(this) {
        Jobs.trash(this, url, title, platform)
        toast(t("انحطت بالسلة 🗑️ (بتضل فيها ${Jobs.TRASH_DAYS} أيام)", "Moved to trash 🗑️ (kept ${Jobs.TRASH_DAYS} days)"))
        last?.let { show(it) }
    }

    /** أي فرصة صار عمرها أكثر من 3 أيام (وما قدّمت عليها) بتنزل بالسلة لحالها */
    private fun autoTrashOld(r: JobsReport) {
        val cut = System.currentTimeMillis() - Jobs.OLD_DAYS * 86400000L
        val gone = Jobs.trashedUrls(this)
        fun old(url: String, at: Long) = at in 1 until cut && url.isNotBlank() && url !in gone &&
            !Jobs.applied(this, url) && !Jobs.kept(this, url)
        r.leads.forEach { l ->
            val at = if (l.postedAt > 0) l.postedAt * 1000 else l.foundAt
            if (old(l.url, at)) Jobs.trash(this, l.url, l.title, l.platform, auto = true)
        }
        Jobs.phoneLeads(this).forEach { p -> if (old(p.url, p.at)) Jobs.trash(this, p.url, p.title, p.platform, auto = true) }
    }

    private fun showTrash(bin: List<Jobs.Trashed>) {
        content.addView(h2(t("🗑️ السلة (${bin.size})", "🗑️ Trash (${bin.size})")), lp())
        content.addView(tv(t(
            "الفرص اللي زحتها، واللي صار عمرها أكثر من ${Jobs.OLD_DAYS} أيام. بتنمسح لحالها بعد ${Jobs.TRASH_DAYS} أيام.",
            "Leads you swiped away, plus anything older than ${Jobs.OLD_DAYS} days. Deleted automatically after ${Jobs.TRASH_DAYS} days."),
            14f, C.MUTED), lp(top = 4))
        if (bin.isEmpty()) {
            content.addView(tv(t("السلة فاضية.", "Trash is empty."), 15f, C.MUTED), lp(top = 20))
            return
        }
        content.addView(pill(t("امسح الكل هلّق", "Empty trash now"), C.PANEL, C.TEXT).apply {
            setOnClickListener {
                Jobs.emptyTrash(this@JobsActivity)
                last?.let { show(it) }
            }
        }, lp(WRAP_CONTENT, WRAP_CONTENT, 12))
        bin.forEach { b ->
            val left = (Jobs.TRASH_DAYS - (System.currentTimeMillis() - b.at) / 86400000L).coerceAtLeast(0)
            content.addView(tv(b.title, 16f, C.TEXT, true).apply { setOnClickListener { openUrl(b.url) } }, lp(top = 16))
            val info = listOf(b.platform, if (b.auto) t("قديمة", "old") else "", t("بتنمسح بعد $left يوم", "deleted in ${left}d"))
                .filter { it.isNotBlank() }.joinToString(" · ")
            content.addView(tv(info, 13f, C.MUTED), lp())
            content.addView(pill(t("↩️ رجّعها", "↩️ Restore"), C.PANEL, C.TEXT).apply {
                setOnClickListener {
                    Jobs.restore(this@JobsActivity, b.url)
                    toast(t("رجعت للفرص", "Restored"))
                    last?.let { show(it) }
                }
            }, lp(WRAP_CONTENT, WRAP_CONTENT, 6))
        }
    }

    private fun card(x: Lead, star: Boolean = false): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(14), 0, dp(14))
        }
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(ScoreView(this, x.fit), LinearLayout.LayoutParams(dp(56), dp(56)))
        val txt = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPaddingRelative(dp(14), 0, 0, 0)
        }
        val applied = Jobs.applied(this, x.url)
        txt.addView(tv((if (applied) "✅ " else if (star) "⭐ " else "") + x.title, 18f, C.TEXT, true))
        if (star && !applied) txt.addView(tv(t("⭐ أفضل فرصة على مستقل: حط عرضك اليومي عليها", "⭐ Best Mostaql lead: use today's bid here"), 13f, C.AMBER, true))
        if (x.fresh && !applied) txt.addView(tv(t("🆕 جديدة من آخر جولة", "🆕 New this run"), 13f, C.CYAN, true))
        val meta = listOf(x.platform, marketLabel(x.market), x.country, x.budget).filter { it.isNotBlank() }
            .joinToString(" · ")
        if (meta.isNotBlank()) txt.addView(tv(meta, 14f, C.AMBER))
        // وقت النشر بينحسب هلّق (مش النص اللي انكتب وقت البحث)، وعدد العروض مع وقت آخر عدّ
        val posted = if (x.postedAt > 0) t("نزل ", "posted ") + since(x.postedAt * 1000) else x.posted
        val counted = since(isoMs(x.bidsAt))
        val meta2 = listOf(
            posted,
            if (x.proposals.isNotBlank()) t("${x.proposals} عرض", "${x.proposals} proposals") +
                (if (counted.isNotBlank()) t(" (آخر عدّ $counted)", " (counted $counted)") else "") else ""
        ).filter { it.isNotBlank() }.joinToString(" · ")
        if (meta2.isNotBlank()) txt.addView(tv(meta2, 13f, C.MUTED))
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
        row(t("شو بدهم", "What they need"), x.summary)
        row(t("ليش بتناسبك", "Why it fits you"), x.why)
        row(t("انتبه", "Watch out"), x.watch)

        if (x.proposal.isNotBlank()) {
            details.addView(tv(t("العرض الجاهز", "Ready proposal"), 13f, C.TEAL, true).apply { setPadding(0, dp(8), 0, 0) })
            details.addView(tv(x.proposal, 15f, C.TEXT).apply {
                layoutDirection = if (x.language == "ar") View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
                textDirection = if (x.language == "ar") View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR
                background = GradientDrawable().apply {
                    setColor(C.PANEL)
                    cornerRadius = dp(16).toFloat()
                    setStroke(dp(1), C.LINE)
                }
                setPadding(dp(14), dp(12), dp(14), dp(12))
                setTextIsSelectable(true)
            }, lp(top = 6))
        }

        val copyLabel = t("📋 انسخ العرض", "📋 Copy proposal")
        val copy = pill(copyLabel, C.AMBER, 0xFF1A1205.toInt())
        copy.setOnClickListener {
            getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("proposal", x.proposal))
            copy.text = t("انتسخ ✓", "Copied ✓")
            copy.postDelayed({ copy.text = copyLabel }, 2000)
        }
        if (x.proposal.isNotBlank()) details.addView(copy, lp(WRAP_CONTENT, WRAP_CONTENT, 12))

        details.addView(pill(t("🔗 افتح المشروع", "🔗 Open project"), C.PANEL, C.TEXT).apply {
            setOnClickListener { openUrl(x.url) }
        }, lp(WRAP_CONTENT, WRAP_CONTENT, 10))

        val appliedLabel = { on: Boolean -> if (on) t("✅ قدّمت عليها", "✅ Applied") else t("علّمها إني قدّمت", "Mark as applied") }
        val mark = pill(appliedLabel(applied), C.PANEL, C.TEXT)
        mark.setOnClickListener {
            val now = !Jobs.applied(this, x.url)
            Jobs.setApplied(this, x.url, now)
            toast(if (now) t("انتقلت لقسم \"قدّمت عليها\"", "Moved to Applied") else t("رجعت للفرص", "Moved back to leads"))
            last?.let { show(it) }
        }
        details.addView(mark, lp(WRAP_CONTENT, WRAP_CONTENT, 10))

        head.setOnClickListener {
            details.visibility = if (details.visibility == View.GONE) View.VISIBLE else View.GONE
        }
        box.addView(head)
        box.addView(details)
        return box
    }
}

package com.montecarlo.meai

import android.app.Activity
import android.content.Intent
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONObject
import java.util.concurrent.Executors

/** "زبائن محتملين": شركات عندها موقع بدون تطبيق، والـ Agent بيبعتلها إيميل لحاله من moe.apps.studio */
class ClientsActivity : Activity() {

    private lateinit var content: LinearLayout
    private val main = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()
    private val en by lazy { Lang.en(this) }
    private fun t(ar: String, en: String) = if (this.en) en else ar
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun tv(text: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        this.text = text; textSize = size; setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
        setLineSpacing(0f, 1.3f)
    }

    private fun lp(top: Int = 0) = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(top) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = C.BG
        window.navigationBarColor = C.BG
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = if (en) View.LAYOUT_DIRECTION_LTR else View.LAYOUT_DIRECTION_RTL
            setPadding(dp(18), dp(20), dp(18), dp(40))
        }
        col.addView(tv(t("🤝 زبائن محتملين", "🤝 Prospects"), 30f, C.AMBER, true), lp())
        col.addView(tv(t("شركات عندها موقع بدون تطبيق. الـ Agent بيبعتلها إيميل لحاله من moe.apps.studio، ولما حدا يرد بيوصلك إشعار.",
            "Businesses with a website but no app. The agent emails them from moe.apps.studio; you get a push when someone replies."), 15f, C.MUTED), lp(6))
        content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(content, lp(16))
        setContentView(ScrollView(this).apply { setBackgroundColor(C.BG); addView(col) })
        content.addView(tv(t("عم بجيب…", "Loading…"), 16f, C.MUTED), lp())
        io.execute {
            val r = runCatching { JSONObject(Repo.fetch("clients.json")) }
            main.post { r.onSuccess { show(it) }.onFailure {
                content.removeAllViews()
                content.addView(tv(t("لسا ما في زبائن. أول جولة بتصير الساعة 2 الفجر.", "No prospects yet. The first run is at 2 AM."), 16f, C.MUTED), lp())
            } }
        }
    }

    override fun onDestroy() { io.shutdown(); super.onDestroy() }

    private fun show(root: JSONObject) {
        content.removeAllViews()
        val arr = root.optJSONArray("items") ?: return
        val items = (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }.reversed()
        val count = { s: String -> items.count { it.optString("status") == s } }
        content.addView(tv(t("📩 ردّوا: ${count("replied")}   ✉️ انبعت: ${count("sent")}   ⏳ بالدور: ${count("queued")}",
            "📩 Replied: ${count("replied")}   ✉️ Sent: ${count("sent")}   ⏳ Queued: ${count("queued")}"), 15f, C.TEXT, true), lp())
        val order = listOf("replied", "sent", "queued", "stopped", "bounced", "error")
        items.sortedBy { order.indexOf(it.optString("status")).let { i -> if (i < 0) 9 else i } }.take(80).forEach { o -> card(o) }
    }

    private fun card(o: JSONObject) {
        val st = o.optString("status")
        val badge = when (st) {
            "replied" -> t("📩 رد عليك!", "📩 Replied!"); "sent" -> t("✉️ انبعت", "✉️ Sent")
            "queued" -> t("⏳ بالدور", "⏳ Queued"); "stopped" -> t("🚫 ما بده", "🚫 Opted out")
            "bounced" -> t("⚠️ الإيميل غلط", "⚠️ Bounced"); else -> t("⚠️ خطأ", "⚠️ Error")
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = GradientDrawable().apply {
                setColor(C.PANEL); cornerRadius = dp(18).toFloat()
                setStroke(dp(1), if (st == "replied") C.AMBER else C.LINE)
            }
        }
        box.addView(tv("${o.optString("name")}  ·  $badge", 17f, if (st == "replied") C.AMBER else C.TEXT, true))
        box.addView(tv("${o.optString("city")} · ${o.optString("sector")} · ${o.optString("email")}", 13f, C.MUTED), lp(4))
        if (o.optString("why").isNotBlank()) box.addView(tv(o.optString("why"), 14f, C.TEAL), lp(6))
        if (st == "replied" && o.optString("reply").isNotBlank())
            box.addView(tv(t("رده: ", "Reply: ") + o.optString("reply"), 15f, C.TEXT), lp(8))
        box.addView(tv(o.optString("subject"), 14f, C.TEXT, true), lp(8))
        box.addView(tv(o.optString("body"), 14f, C.MUTED), lp(4))
        val links = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        links.addView(tv(t("🌐 الموقع", "🌐 Website"), 14f, C.CYAN, true).apply {
            setOnClickListener { open(o.optString("website")) }; setPadding(0, dp(10), dp(18), 0)
        })
        if (st == "replied") links.addView(tv(t("📬 افتح Gmail", "📬 Open Gmail"), 14f, C.AMBER, true).apply {
            setOnClickListener { open("https://mail.google.com/mail/u/?authuser=moe.apps.studio@gmail.com") }; setPadding(0, dp(10), 0, 0)
        })
        box.addView(links)
        content.addView(box, lp(12))
    }

    private fun open(u: String) { runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u))) } }
}

package com.montecarlo.meai

import android.content.Context
import org.json.JSONObject

data class Lead(
    val title: String, val url: String, val platform: String, val market: String,
    val country: String, val budget: String, val posted: String, val proposals: String,
    val language: String, val summary: String, val fit: Int,
    val why: String, val watch: String, val proposal: String,
    val fresh: Boolean = false,
    /** Freelancer: وقت نشر المشروع (ثواني)، ووقت آخر عدّ للعروض، وإذا صار زحمة (فوق 30 عرض) */
    val postedAt: Long = 0, val bidsAt: String = "", val crowded: Boolean = false,
    /** وقت ما لقاها الـ Agent أول مرة (ملي ثانية) */
    val foundAt: Long = 0
)

data class Skipped(val title: String, val url: String, val reason: String)

data class JobsReport(
    val date: String, val summary: String, val leads: List<Lead>, val rejected: List<Skipped>,
    val generatedAt: String = "", val fresh: Int = 0
)

/** فرص الشغل اللي بيلاقيها الـ Job Scout كل يوم */
object Jobs {

    /** الفرص اللي بعت عنها الموبايل إشعار فوري: بتنحفظ بالتطبيق (آخر 7 أيام) حتى لو الـ Agent لسا ما حكم عليها */
    data class PhoneLead(val platform: String, val title: String, val url: String, val at: Long)

    /** بترجع true إذا الفرصة جديدة. إذا وصلك عنها إشعار قبل (آخر 7 أيام) بترجع false، فما منرن مرة ثانية */
    @Synchronized
    fun savePhone(ctx: Context, platform: String, title: String, url: String, at: Long = System.currentTimeMillis()): Boolean {
        val p = Repo.prefs(ctx)
        val arr = runCatching { org.json.JSONArray(p.getString("phoneLeads", "[]")) }.getOrDefault(org.json.JSONArray())
        for (i in 0 until arr.length()) if (arr.optJSONObject(i)?.optString("url") == url) return false
        arr.put(JSONObject().put("platform", platform).put("title", title).put("url", url).put("at", at))
        val keep = org.json.JSONArray()
        val cut = System.currentTimeMillis() - 7L * 86400000
        for (i in maxOf(0, arr.length() - 60) until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (o.optLong("at") >= cut) keep.put(o)
        }
        p.edit().putString("phoneLeads", keep.toString()).commit()
        return true
    }

    /** أرقام المشاريع اللي شفناها، بالترتيب (القديم أول). قبل كانت Set بدون ترتيب، فلما تكبر كان ينمسح منها
     *  أرقام عشوائية، منها الجديدة، فيرجع نفس المشروع يرن كل شوي */
    fun loadSeen(prefs: android.content.SharedPreferences, key: String): LinkedHashSet<String> {
        val out = LinkedHashSet<String>()
        val v2 = prefs.getString("$key.v2", null)
        if (v2 != null) {
            val a = runCatching { org.json.JSONArray(v2) }.getOrNull()
            if (a != null) for (i in 0 until a.length()) out.add(a.optString(i))
        } else {
            runCatching { prefs.getStringSet(key, emptySet()) }.getOrNull()?.let { out.addAll(it) }
        }
        return out
    }

    fun seenJson(seen: Collection<String>, max: Int): String {
        val a = org.json.JSONArray()
        seen.toList().takeLast(max).forEach { a.put(it) }
        return a.toString()
    }

    fun phoneLeads(ctx: Context): List<PhoneLead> {
        val arr = runCatching { org.json.JSONArray(Repo.prefs(ctx).getString("phoneLeads", "[]")) }.getOrDefault(org.json.JSONArray())
        val cut = System.currentTimeMillis() - 7L * 86400000
        return (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
            .map { PhoneLead(it.optString("platform"), it.optString("title"), it.optString("url"), it.optLong("at")) }
            .filter { it.at >= cut && it.url.isNotBlank() }
            .sortedByDescending { it.at }
    }

    // ---------- 🗑️ السلة: الفرص اللي زحتها (أو اللي صار عمرها أكثر من 3 أيام) بتضل فيها أسبوع وبعدين بتنمسح ----------
    data class Trashed(val url: String, val title: String, val platform: String, val at: Long, val auto: Boolean)

    const val TRASH_DAYS = 7
    const val OLD_DAYS = 3

    private fun trashArr(ctx: Context) =
        runCatching { org.json.JSONArray(Repo.prefs(ctx).getString("trash", "[]")) }.getOrDefault(org.json.JSONArray())

    fun trashed(ctx: Context): List<Trashed> {
        val cut = System.currentTimeMillis() - TRASH_DAYS * 86400000L
        val arr = trashArr(ctx)
        val list = (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
            .map { Trashed(it.optString("url"), it.optString("title"), it.optString("platform"), it.optLong("at"), it.optBoolean("auto")) }
        val keep = list.filter { it.at >= cut && it.url.isNotBlank() }
        if (keep.size != list.size) save(ctx, keep)   // أكثر من أسبوع بالسلة: بتنمسح نهائياً
        return keep.sortedByDescending { it.at }
    }

    private fun save(ctx: Context, list: List<Trashed>) {
        val arr = org.json.JSONArray()
        list.takeLast(400).forEach {
            arr.put(JSONObject().put("url", it.url).put("title", it.title).put("platform", it.platform).put("at", it.at).put("auto", it.auto))
        }
        Repo.prefs(ctx).edit().putString("trash", arr.toString()).apply()
    }

    fun trashedUrls(ctx: Context) = trashed(ctx).map { it.url }.toSet()

    fun trash(ctx: Context, url: String, title: String, platform: String, auto: Boolean = false) {
        if (url.isBlank()) return
        val list = trashed(ctx).filter { it.url != url } + Trashed(url, title, platform, System.currentTimeMillis(), auto)
        save(ctx, list)
        // اللي ترجّعه بإيدك ما بترجع تنزل بالسلة لحالها
        if (!auto) Repo.prefs(ctx).edit().remove("kept:$url").apply()
    }

    fun restore(ctx: Context, url: String) {
        save(ctx, trashed(ctx).filter { it.url != url })
        Repo.prefs(ctx).edit().putBoolean("kept:$url", true).apply()
    }

    fun emptyTrash(ctx: Context) = save(ctx, emptyList())

    /** رجّعتها من السلة بإيدك: ما منرميها تلقائياً مرة ثانية */
    fun kept(ctx: Context, url: String) = Repo.prefs(ctx).getBoolean("kept:$url", false)

    /** عربي أو إنجليزي وبس: أي حرف مش إنجليزي ومش عربي (é ü ß ç، روسي، صيني...) يعني لغة ثانية */
    fun foreign(text: String): Boolean = text.any { c ->
        c.isLetter() && c !in 'a'..'z' && c !in 'A'..'Z' && c.code !in 0x0600..0x06FF && c.code !in 0x0750..0x077F &&
            c.code !in 0x08A0..0x08FF && c.code !in 0xFB50..0xFDFF && c.code !in 0xFE70..0xFEFF
    }

    /** فوق هيك عدد عروض، فرصة Freelancer بتنخفى (إلا إذا قدّمت عليها) */
    const val MAX_BIDS = 30

    private fun JSONObject.s(k: String): String {
        val v = optString(k, "")
        return if (v == "null") "" else v
    }

    /** الحقول اللي إلها نسختين {ar, en} */
    private fun JSONObject.lang(k: String, en: Boolean): String {
        val o = optJSONObject(k) ?: return s(k)
        val v = o.optString(if (en) "en" else "ar", "")
        return if (v.isBlank() || v == "null") o.optString(if (en) "ar" else "en", "") else v
    }

    fun parse(json: String, en: Boolean): JobsReport {
        val root = JSONObject(json)
        val la = root.optJSONArray("leads")
        val leads = if (la == null) emptyList() else List(la.length()) { i ->
            val x = la.getJSONObject(i)
            Lead(
                x.s("title"), x.s("url"), x.s("platform"), x.s("market"), x.s("country"),
                x.s("budget"), x.s("posted"), x.s("proposals"), x.s("language"), x.s("summary"),
                x.optInt("fit", 0).coerceIn(0, 10), x.lang("why", en), x.lang("watch", en), x.s("proposal"),
                x.optBoolean("fresh", false),
                x.optLong("postedAt", 0), x.s("bidsAt"),
                x.optBoolean("crowded", false) || (x.s("platform") == "Freelancer" && (x.s("proposals").toIntOrNull() ?: 0) > MAX_BIDS),
                runCatching { java.time.Instant.parse(x.s("foundAt")).toEpochMilli() }.getOrDefault(0L)
            )
        }
        val ra = root.optJSONArray("rejected")
        val rejected = if (ra == null) emptyList() else List(ra.length()) { i ->
            val x = ra.getJSONObject(i)
            Skipped(x.s("title"), x.s("url"), x.lang("reason", en))
        }
        // الجديد من آخر جولة فوق، وبعدين حسب قد إيش بتناسب
        return JobsReport(root.s("date"), root.lang("summary", en),
            leads.sortedWith(compareByDescending<Lead> { it.fresh }.thenByDescending { it.fit }), rejected,
            root.s("generatedAt"), root.optInt("fresh", leads.size))
    }

    fun latest(ctx: Context): JobsReport {
        val t = Repo.fetch("jobs-latest.json")
        val r = parse(t, Lang.en(ctx))
        Repo.prefs(ctx).edit().putString("jobsCache", t).apply()
        return r
    }

    fun cached(ctx: Context): JobsReport? =
        Repo.prefs(ctx).getString("jobsCache", null)?.let { runCatching { parse(it, Lang.en(ctx)) }.getOrNull() }

    // "قدّمت عليها" بينحفظ على الموبايل بس
    fun applied(ctx: Context, url: String) = Repo.prefs(ctx).getBoolean("applied:$url", false)

    fun setApplied(ctx: Context, url: String, v: Boolean) =
        Repo.prefs(ctx).edit().putBoolean("applied:$url", v).apply()
}

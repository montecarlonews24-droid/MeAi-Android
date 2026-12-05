package com.montecarlo.meai

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** 📌 أفكار حفظتها لبعدين: بتضل محفوظة على الموبايل لحد ما تشيلها بإيدك، وما بتأثر على تعلّم الـ Agent */
object Saved {
    private fun arr(ctx: Context) =
        runCatching { JSONArray(Repo.prefs(ctx).getString("savedIdeas", "[]")) }.getOrDefault(JSONArray())

    fun all(ctx: Context): List<Idea> {
        val a = arr(ctx)
        return (0 until a.length()).mapNotNull { a.optJSONObject(it) }.map { o ->
            Idea(
                o.optString("name"), o.optString("pitch"), o.optString("problem"), o.optString("audience"),
                o.optString("whyNow"), o.optString("competition"), o.optString("monetization"),
                o.optString("difficulty"), o.optInt("days"), o.optInt("score"), o.optString("firstStep"),
                o.optJSONArray("competitors")?.let { c -> (0 until c.length()).map { c.optString(it) } } ?: emptyList(),
                o.optString("edge")
            )
        }.reversed()   // الأحدث أول
    }

    fun has(ctx: Context, name: String) = all(ctx).any { it.name == name }

    /** بترجع true إذا انحفظت، false إذا انشالت */
    fun toggle(ctx: Context, x: Idea): Boolean {
        val list = all(ctx).reversed().toMutableList()
        val was = list.removeAll { it.name == x.name }
        if (!was) list.add(x)
        val a = JSONArray()
        list.forEach { i ->
            a.put(JSONObject().put("name", i.name).put("pitch", i.pitch).put("problem", i.problem)
                .put("audience", i.audience).put("whyNow", i.whyNow).put("competition", i.competition)
                .put("monetization", i.monetization).put("difficulty", i.difficulty).put("days", i.days)
                .put("score", i.score).put("firstStep", i.firstStep).put("competitors", JSONArray(i.competitors))
                .put("edge", i.edge))
        }
        Repo.prefs(ctx).edit().putString("savedIdeas", a.toString()).apply()
        return !was
    }
}

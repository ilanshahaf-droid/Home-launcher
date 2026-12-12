package com.ilan.homelauncher

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

enum class Mode(val key: String, val title: String) {
    HOME("home", "בית"), WORK("work", "עבודה");
    companion object { fun of(k: String?) = entries.firstOrNull { it.key == k } ?: HOME }
}

/** A work-time rule: day = Calendar.SUNDAY..SATURDAY, from/to = minutes after midnight */
data class Rule(val day: Int, val from: Int, val to: Int, val label: String)

/** A widget placed on a mode screen. h = height in dp */
data class WidgetRef(val id: Int, val h: Int)

/**
 * Everything the launcher remembers. Items on screens are keys:
 *   "app:<package>/<activity>"  – an installed app
 *   "web:<path>"                – one of Ilan's web apps on ilanshahaf-droid.github.io
 */
object Store {
    private lateinit var p: SharedPreferences

    var favs by mutableStateOf(mapOf<Mode, List<String>>())
    var widgets by mutableStateOf(mapOf<Mode, List<WidgetRef>>())
    var showCal by mutableStateOf(mapOf(Mode.HOME to true, Mode.WORK to true))
    var dock by mutableStateOf(listOf<String>())
    var hidden by mutableStateOf(setOf<String>())
    var rules by mutableStateOf(listOf<Rule>())
    var auto by mutableStateOf(true)
    var cols by mutableStateOf(4)
    var manualMode by mutableStateOf<Mode?>(null)
    var manualUntil by mutableStateOf(0L)
    var seeded by mutableStateOf(false)

    val defaultRules = listOf(
        Rule(Calendar.MONDAY, 16 * 60, 19 * 60, "ק.ש.ר · מערך הפרחים"),
        Rule(Calendar.WEDNESDAY, 9 * 60, 18 * 60, "מערך הפרחים"),
        Rule(Calendar.THURSDAY, 9 * 60, 14 * 60, "מערך הכפרי"),
    )

    fun init(c: Context) {
        p = c.applicationContext.getSharedPreferences("home", Context.MODE_PRIVATE)
        load(JSONObject(p.getString("all", "{}") ?: "{}"))
    }

    // ---------- (de)serialisation, also used for the backup file ----------
    fun toJson(): JSONObject = JSONObject().apply {
        put("v", 1)
        put("favs", JSONObject().apply { favs.forEach { (m, l) -> put(m.key, JSONArray(l)) } })
        put("widgets", JSONObject().apply {
            widgets.forEach { (m, l) -> put(m.key, JSONArray(l.map { JSONObject().put("id", it.id).put("h", it.h) })) }
        })
        put("showCal", JSONObject().apply { showCal.forEach { (m, b) -> put(m.key, b) } })
        put("dock", JSONArray(dock))
        put("hidden", JSONArray(hidden.toList()))
        put("rules", JSONArray(rules.map { JSONObject().put("day", it.day).put("from", it.from).put("to", it.to).put("label", it.label) }))
        put("auto", auto)
        put("cols", cols)
        put("manualMode", manualMode?.key ?: "")
        put("manualUntil", manualUntil)
        put("seeded", seeded)
    }

    private fun strs(a: JSONArray?) = if (a == null) emptyList() else (0 until a.length()).map { a.optString(it) }.filter { it.isNotBlank() }

    fun load(j: JSONObject, keepWidgets: Boolean = false) {
        favs = Mode.entries.associateWith { strs(j.optJSONObject("favs")?.optJSONArray(it.key)) }
        if (!keepWidgets) widgets = Mode.entries.associateWith { m ->
            val a = j.optJSONObject("widgets")?.optJSONArray(m.key)
            if (a == null) emptyList() else (0 until a.length()).mapNotNull { i ->
                a.optJSONObject(i)?.let { WidgetRef(it.optInt("id"), it.optInt("h", 160)) }
            }
        }
        showCal = Mode.entries.associateWith { j.optJSONObject("showCal")?.optBoolean(it.key, true) ?: true }
        dock = strs(j.optJSONArray("dock"))
        hidden = strs(j.optJSONArray("hidden")).toSet()
        val r = j.optJSONArray("rules")
        rules = if (r == null) defaultRules else (0 until r.length()).mapNotNull { i ->
            r.optJSONObject(i)?.let { Rule(it.optInt("day"), it.optInt("from"), it.optInt("to"), it.optString("label")) }
        }
        auto = j.optBoolean("auto", true)
        cols = j.optInt("cols", 4).coerceIn(3, 6)
        manualMode = j.optString("manualMode").takeIf { it.isNotBlank() }?.let { Mode.of(it) }
        manualUntil = j.optLong("manualUntil", 0)
        seeded = j.optBoolean("seeded", false)
    }

    fun save() { p.edit().putString("all", toJson().toString()).apply() }

    // ---------- edits ----------
    fun setFavs(m: Mode, l: List<String>) { favs = favs + (m to l.distinct()); save() }
    fun addFav(m: Mode, k: String) = setFavs(m, (favs[m] ?: emptyList()) + k)
    fun removeFav(m: Mode, k: String) = setFavs(m, (favs[m] ?: emptyList()) - k)
    fun moveFav(m: Mode, k: String, by: Int) {
        val l = (favs[m] ?: emptyList()).toMutableList(); val i = l.indexOf(k); val j = i + by
        if (i < 0 || j !in l.indices) return
        l.removeAt(i); l.add(j, k); setFavs(m, l)
    }
    fun updateDock(l: List<String>) { dock = l.distinct().take(5); save() }
    fun hide(pkg: String) { hidden = hidden + pkg; save() }
    fun unhide(pkg: String) { hidden = hidden - pkg; save() }

    fun addWidget(m: Mode, w: WidgetRef) { widgets = widgets + (m to (widgets[m] ?: emptyList()) + w); save() }
    fun removeWidget(m: Mode, id: Int) { widgets = widgets + (m to (widgets[m] ?: emptyList()).filter { it.id != id }); save() }
    fun resizeWidget(m: Mode, id: Int, by: Int) {
        widgets = widgets + (m to (widgets[m] ?: emptyList()).map { if (it.id == id) it.copy(h = (it.h + by).coerceIn(60, 600)) else it }); save()
    }
    fun moveWidget(m: Mode, id: Int, by: Int) {
        val l = (widgets[m] ?: emptyList()).toMutableList(); val i = l.indexOfFirst { it.id == id }; val j = i + by
        if (i < 0 || j !in l.indices) return
        val w = l.removeAt(i); l.add(j, w); widgets = widgets + (m to l); save()
    }
    fun setShowCal(m: Mode, b: Boolean) { showCal = showCal + (m to b); save() }
    fun updateRules(l: List<Rule>) { rules = l; save() }

    // ---------- mode ----------
    private fun minutes(c: Calendar) = c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE)

    fun activeRule(now: Long = System.currentTimeMillis()): Rule? {
        val c = Calendar.getInstance().apply { timeInMillis = now }
        val d = c.get(Calendar.DAY_OF_WEEK); val m = minutes(c)
        return rules.firstOrNull { it.day == d && m >= it.from && m < it.to }
    }

    /** Next rule starting today within 90 minutes, with minutes until it starts */
    fun soonRule(now: Long = System.currentTimeMillis()): Pair<Rule, Int>? {
        val c = Calendar.getInstance().apply { timeInMillis = now }
        val d = c.get(Calendar.DAY_OF_WEEK); val m = minutes(c)
        return rules.filter { it.day == d && it.from > m && it.from - m <= 90 }.minByOrNull { it.from }?.let { it to (it.from - m) }
    }

    fun autoMode(now: Long = System.currentTimeMillis()) = if (activeRule(now) != null) Mode.WORK else Mode.HOME

    fun mode(now: Long = System.currentTimeMillis()): Mode {
        val mm = manualMode
        if (mm != null && manualUntil > now) return mm
        return if (auto) autoMode(now) else (mm ?: Mode.HOME)
    }

    /** Manual choice lasts until the end of the day when auto is on, forever when auto is off */
    fun pickMode(m: Mode) {
        manualMode = m
        manualUntil = if (auto) Calendar.getInstance().apply {
            add(Calendar.DAY_OF_YEAR, 1); set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0)
        }.timeInMillis else Long.MAX_VALUE
        if (auto && m == autoMode()) { manualMode = null; manualUntil = 0 }
        save()
    }

    fun changeAuto(b: Boolean) {
        val cur = mode()
        auto = b
        if (b) { manualMode = null; manualUntil = 0 } else { manualMode = cur; manualUntil = Long.MAX_VALUE }
        save()
    }
}

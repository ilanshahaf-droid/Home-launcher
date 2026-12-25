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

/**
 * A widget placed on a page. h = height in dp.
 * kind "" = a real Android widget (id from AppWidgetHost); otherwise a built-in one ("clock", "agenda", "battery", "note") with a negative id.
 * card = draw a card behind it.
 */
data class WidgetRef(val id: Int, val h: Int, val kind: String = "", val card: Boolean = false, val prov: String = "",
                     val x: Float = 0f, val w: Float = 1f)   // x / w = left edge and width, as parts of the page width

/** An app folder; it sits on a page as the key "folder:<id>" */
data class Folder(val name: String, val apps: List<String>, val color: Int = 0,
                  val bg: Long = 0, val alpha: Float = -1f,          // own background color / see-through (0 / -1 = the design default)
                  val labelSize: Float = 0f, val labelColor: Long = 0) // own name size (sp) / color (0 = default)

/** One swipeable page of a mode screen; name is optional ("" = no name shown above the dots) */
data class Page(val apps: List<String> = emptyList(), val widgets: List<WidgetRef> = emptyList(), val name: String = "")

/**
 * A note widget's title, when it was last edited, and its own look (the text itself lives in Store.notes).
 * bg: 0 = like the cards, 1..8 = a palette color. size: 0 small, 1 regular, 2 large, 3 extra large.
 * font: 0 = like the app, otherwise one of the note fonts. All optional, old backups load unchanged.
 */
data class NoteMeta(val title: String = "", val updated: Long = 0L, val bg: Int = 0, val size: Int = 1, val font: Int = 0)

/**
 * Everything the launcher remembers. Items on screens are keys:
 *   "app:<package>/<activity>"  – an installed app
 *   "web:<path>"                – one of Ilan's web apps on ilanshahaf-droid.github.io
 */
object Store {
    private lateinit var p: SharedPreferences

    var pages by mutableStateOf(mapOf<Mode, List<Page>>())
    var showCal by mutableStateOf(mapOf(Mode.HOME to true, Mode.WORK to true))
    var dock by mutableStateOf(listOf<String>())
    var hidden by mutableStateOf(setOf<String>())
    var rules by mutableStateOf(listOf<Rule>())
    var auto by mutableStateOf(true)
    var cols by mutableStateOf(4)
    var rows by mutableStateOf(0)        // rows of icons a page is laid out for (0 = as many as there are)
    var manualMode by mutableStateOf<Mode?>(null)
    var manualUntil by mutableStateOf(0L)
    var seeded by mutableStateOf(false)
    var folders by mutableStateOf(mapOf<String, Folder>())
    var notes by mutableStateOf(mapOf<Int, String>())
    var noteMeta by mutableStateOf(mapOf<Int, NoteMeta>())
    var mainPage by mutableStateOf(mapOf<Mode, Int>())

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
        put("v", 2)
        put("pages", JSONObject().apply {
            pages.forEach { (m, l) ->
                put(m.key, JSONArray(l.map { pg ->
                    JSONObject().put("name", pg.name).put("apps", JSONArray(pg.apps))
                        .put("widgets", JSONArray(pg.widgets.map { JSONObject().put("id", it.id).put("h", it.h).put("kind", it.kind).put("card", it.card).put("prov", it.prov).put("x", it.x.toDouble()).put("w", it.w.toDouble()) }))
                }))
            }
        })
        put("showCal", JSONObject().apply { showCal.forEach { (m, b) -> put(m.key, b) } })
        put("dock", JSONArray(dock))
        put("hidden", JSONArray(hidden.toList()))
        put("rules", JSONArray(rules.map { JSONObject().put("day", it.day).put("from", it.from).put("to", it.to).put("label", it.label) }))
        put("auto", auto)
        put("cols", cols); put("rows", rows)
        put("manualMode", manualMode?.key ?: "")
        put("manualUntil", manualUntil)
        put("seeded", seeded)
        put("folders", JSONObject().apply { folders.forEach { (id, f) ->
            put(id, JSONObject().put("name", f.name).put("apps", JSONArray(f.apps)).put("color", f.color)
                .put("bg", f.bg).put("alpha", f.alpha.toDouble()).put("labelSize", f.labelSize.toDouble()).put("labelColor", f.labelColor)) } })
        put("notes", JSONObject().apply { notes.forEach { (id, t) -> put(id.toString(), t) } })
        put("noteMeta", JSONObject().apply { noteMeta.forEach { (id, m) ->
            put(id.toString(), JSONObject().put("title", m.title).put("updated", m.updated)
                .put("bg", m.bg).put("size", m.size).put("font", m.font)) } })
        put("mainPage", JSONObject().apply { mainPage.forEach { (m, i) -> put(m.key, i) } })
    }

    private fun strs(a: JSONArray?) = if (a == null) emptyList() else (0 until a.length()).map { a.optString(it) }.filter { it.isNotBlank() }

    fun load(j: JSONObject, keepWidgets: Boolean = false) {
        fun widgetsOf(a: JSONArray?) = if (a == null) emptyList() else (0 until a.length()).mapNotNull { i ->
            a.optJSONObject(i)?.let { WidgetRef(it.optInt("id"), it.optInt("h", 160), it.optString("kind", ""), it.optBoolean("card", false), it.optString("prov", ""),
                it.optDouble("x", 0.0).toFloat().coerceIn(0f, 0.8f), it.optDouble("w", 1.0).toFloat().coerceIn(0.2f, 1f)) }
        }
        val old = pages
        val loaded = Mode.entries.associateWith { m ->
            val pa = j.optJSONObject("pages")?.optJSONArray(m.key)
            if (pa != null) (0 until pa.length()).mapNotNull { pa.optJSONObject(it) }.map { pj ->
                Page(strs(pj.optJSONArray("apps")), widgetsOf(pj.optJSONArray("widgets")), pj.optString("name", ""))
            } else listOf(Page( // version 1: one page per mode
                strs(j.optJSONObject("favs")?.optJSONArray(m.key)),
                widgetsOf(j.optJSONObject("widgets")?.optJSONArray(m.key))))
        }
        pages = if (!keepWidgets) loaded else Mode.entries.associateWith { m ->
            // a backup from another phone: take its apps, keep this phone's widgets (widget ids are per phone)
            val l = loaded[m] ?: emptyList(); val o = old[m] ?: emptyList()
            (0 until maxOf(l.size, o.size)).map { i -> Page(l.getOrNull(i)?.apps ?: emptyList(), o.getOrNull(i)?.widgets ?: emptyList(),
                l.getOrNull(i)?.name ?: o.getOrNull(i)?.name ?: "") }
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
        rows = j.optInt("rows", 0).let { if (it == 0) 0 else it.coerceIn(3, 8) }
        manualMode = j.optString("manualMode").takeIf { it.isNotBlank() }?.let { Mode.of(it) }
        manualUntil = j.optLong("manualUntil", 0)
        seeded = j.optBoolean("seeded", false)
        folders = j.optJSONObject("folders")?.let { fj ->
            fj.keys().asSequence().associateWith { id -> fj.getJSONObject(id).let { Folder(it.optString("name", "תיקייה"), strs(it.optJSONArray("apps")), it.optInt("color", 0),
                it.optLong("bg", 0), it.optDouble("alpha", -1.0).toFloat(), it.optDouble("labelSize", 0.0).toFloat(), it.optLong("labelColor", 0)) } }
        } ?: emptyMap()
        mainPage = Mode.entries.associateWith { j.optJSONObject("mainPage")?.optInt(it.key, 0) ?: 0 }
        notes = j.optJSONObject("notes")?.let { nj -> nj.keys().asSequence().mapNotNull { k -> k.toIntOrNull()?.let { it to nj.optString(k) } }.toMap() } ?: emptyMap()
        noteMeta = j.optJSONObject("noteMeta")?.let { nj -> nj.keys().asSequence().mapNotNull { k ->
            k.toIntOrNull()?.let { id -> nj.optJSONObject(k)?.let { id to NoteMeta(it.optString("title", ""), it.optLong("updated", 0L),
                it.optInt("bg", 0).coerceIn(0, 8), it.optInt("size", 1).coerceIn(0, 3), it.optInt("font", 0).coerceIn(0, 4)) } } }.toMap() } ?: emptyMap()
    }

    fun save() {
        val now = toJson().toString()
        val prev = p.getString("all", null)
        if (prev != null && prev != now) remember(prev)
        p.edit().putString("all", now).apply()
    }

    /** The main page in the order of the Samsung screen it was copied from (apps added since go after them) */
    val samsungMain = listOf("label:ממלא טפסים", "label:מטלות", "label:Claude", "label:Attenix", "label:PalGate", "label:OneDrive", "label:Spotify", "label:Drive", "label:Buy the way", "folder:fLinks", "label:גלריה", "label:מצלמה", "label:Chrome", "label:YouTube", "label:Waze", "label:חצי חצי", "label:התקציב", "label:מצב נהיגה", "label:Pocket Casts", "p1:com.ilan.contacts/ContactsWidget|מועדפים")
    fun restoreMainOrder(): Boolean {
        var any = false
        for (m in Mode.entries) {
            val i = mainOf(m)
            val cur = pagesOf(m).getOrNull(i)?.apps ?: continue
            val wanted = samsungMain.mapNotNull { k ->
                when {
                    k.startsWith("label:") -> Apps.byLabel(k.removePrefix("label:"))?.takeIf { it in cur }
                    k.startsWith("p1:") -> { val l = k.substringAfter("|"); cur.firstOrNull { (it.startsWith("w1:") || it.startsWith("p1:")) && it.endsWith("|$l") } }
                    else -> k.takeIf { it in cur }
                }
            }.distinct()
            if (wanted.isEmpty()) continue
            setApps(m, i, wanted + cur.filter { it !in wanted }); any = true
        }
        return any
    }

    // ---- layout history: the arrangement before each change, so a mess can be undone ----
    private fun remember(prev: String) = runCatching {
        val h = org.json.JSONArray(p.getString("history", "[]"))
        val t = System.currentTimeMillis()
        // several changes within half a minute count as one step (keep the state from before them)
        if (h.length() > 0 && t - h.getJSONObject(h.length() - 1).optLong("t") < 30_000) return@runCatching
        h.put(org.json.JSONObject().put("t", t).put("d", prev))
        while (h.length() > 25) h.remove(0)
        p.edit().putString("history", h.toString()).apply()
    }
    /** (time, layout) newest first */
    fun history(): List<Pair<Long, String>> = runCatching {
        val h = org.json.JSONArray(p.getString("history", "[]"))
        (0 until h.length()).map { h.getJSONObject(it).let { o -> o.optLong("t") to o.optString("d") } }.reversed()
    }.getOrDefault(emptyList())
    fun restore(d: String) {
        val cur = toJson().toString()
        load(org.json.JSONObject(d), keepWidgets = true)
        runCatching {   // the state being replaced goes into the history too, so a restore can be undone
            val h = org.json.JSONArray(p.getString("history", "[]"))
            h.put(org.json.JSONObject().put("t", System.currentTimeMillis()).put("d", cur))
            while (h.length() > 25) h.remove(0)
            p.edit().putString("history", h.toString()).putString("all", toJson().toString()).apply()
        }
    }
    fun saveNow(): Boolean {
        val j = toJson().toString()
        p.edit().putString("all", j).commit()
        return p.getString("all", "") == j
    }

    // ---------- edits ----------
    fun pagesOf(m: Mode): List<Page> = pages[m]?.takeIf { it.isNotEmpty() } ?: listOf(Page())
    private fun editPage(m: Mode, i: Int, f: (Page) -> Page) {
        val l = pagesOf(m).toMutableList()
        while (l.size <= i) l += Page()
        l[i] = f(l[i]); pages = pages + (m to l); save()
    }
    fun allApps(m: Mode) = pagesOf(m).flatMap { it.apps }

    // ---- fixed places: an icon keeps its cell; removing it leaves an empty cell ("gap:…") until something is put there ----
    private var gapN = 0L
    fun isGap(k: String) = k.startsWith("gap:")
    fun newGap() = "gap:" + System.currentTimeMillis().toString(36) + (gapN++)
    /** what a page shows: its icons and empty cells (an app that is gone also leaves an empty cell) */
    fun visible(l: List<String>) = l.mapIndexed { i, k -> if (isGap(k) || Apps.tile(k) != null || Apps.all.isEmpty()) k else "gap:missing$i" }
        .let { v -> if (Apps.all.isEmpty()) v.filter { isGap(it) || Apps.tile(it) != null } else v }
    private fun trimGaps(l: List<String>) = l.dropLastWhile { isGap(it) }

    fun setApps(m: Mode, i: Int, l: List<String>) = editPage(m, i) { it.copy(apps = trimGaps(l.distinct())) }
    /** a new icon goes into the first empty cell of the page, or after the last icon */
    fun addFav(m: Mode, i: Int, k: String) = editPage(m, i) {
        if (k in it.apps) it else {
            val g = it.apps.indexOfFirst { a -> isGap(a) }
            it.copy(apps = if (g >= 0) it.apps.toMutableList().also { l -> l[g] = k } else it.apps + k)
        }
    }
    fun removeFav(m: Mode, i: Int, k: String) = editPage(m, i) { it.copy(apps = trimGaps(it.apps.map { a -> if (a == k) newGap() else a })) }
    fun moveFav(m: Mode, i: Int, k: String, by: Int) = editPage(m, i) { pg ->
        val l = pg.apps.toMutableList(); val a = l.indexOf(k); val b = a + by
        if (a < 0 || b !in l.indices) pg else { l.removeAt(a); l.add(b, k); pg.copy(apps = l) }
    }
    fun moveToPage(m: Mode, from: Int, to: Int, k: String) {
        if (to < 0 || to >= pagesOf(m).size) return
        removeFav(m, from, k); addFav(m, to, k)
    }
    fun addPage(m: Mode) { pages = pages + (m to pagesOf(m) + Page()); save() }
    /** returns the widget ids that were on the page, so they can be released */
    fun removePage(m: Mode, i: Int): List<Int> {
        val l = pagesOf(m).toMutableList(); if (l.size <= 1 || i !in l.indices) return emptyList()
        val gone = l.removeAt(i).widgets.map { it.id }
        val mp = mainPage[m] ?: 0
        if (mp > i || mp >= l.size) mainPage = mainPage + (m to (mp - 1).coerceAtLeast(0))
        pages = pages + (m to l); save(); return gone
    }
    fun movePage(m: Mode, i: Int, by: Int) {
        val l = pagesOf(m).toMutableList(); val j = i + by
        if (i !in l.indices || j !in l.indices) return
        val p = l.removeAt(i); l.add(j, p); pages = pages + (m to l)
        val mp = mainPage[m] ?: 0
        if (mp == i) mainPage = mainPage + (m to j) else if (mp == j) mainPage = mainPage + (m to i)
        save()
    }

    fun updateDock(l: List<String>) { dock = l.distinct().take(5); save() }
    fun hide(pkg: String) { hidden = hidden + pkg; save() }
    fun unhide(pkg: String) { hidden = hidden - pkg; save() }

    fun addWidget(m: Mode, i: Int, w: WidgetRef) = editPage(m, i) { it.copy(widgets = it.widgets + w) }
    fun removeWidget(m: Mode, i: Int, id: Int) = editPage(m, i) { it.copy(widgets = it.widgets.filter { w -> w.id != id }) }
    fun resizeWidget(m: Mode, i: Int, id: Int, by: Int) = editPage(m, i) {
        it.copy(widgets = it.widgets.map { w -> if (w.id == id) w.copy(h = (w.h + by).coerceIn(60, 600)) else w })
    }
    fun moveWidget(m: Mode, i: Int, id: Int, by: Int) = editPage(m, i) { pg ->
        val l = pg.widgets.toMutableList(); val a = l.indexOfFirst { it.id == id }; val b = a + by
        if (a < 0 || b !in l.indices) pg else { val w = l.removeAt(a); l.add(b, w); pg.copy(widgets = l) }
    }
    /** Size and place of a widget (from the resize handles) */
    fun setWidgetGeom(m: Mode, i: Int, id: Int, h: Int, x: Float, w: Float) = editPage(m, i) {
        it.copy(widgets = it.widgets.map { r -> if (r.id == id) r.copy(h = h.coerceIn(48, 700), x = x.coerceIn(0f, 0.8f),
            w = w.coerceIn(0.2f, 1f - x.coerceIn(0f, 0.8f))) else r })
    }
    fun toggleWidgetCard(m: Mode, i: Int, id: Int) = editPage(m, i) {
        it.copy(widgets = it.widgets.map { w -> if (w.id == id) w.copy(card = !w.card) else w })
    }
    fun replaceWidget(m: Mode, i: Int, oldId: Int, w: WidgetRef) = editPage(m, i) {
        it.copy(widgets = it.widgets.map { x -> if (x.id == oldId) w else x })
    }
    /** Where a widget sits: (mode, page) */
    fun findWidget(id: Int): Pair<Mode, Int>? {
        pages.forEach { (m, l) -> l.forEachIndexed { i, p -> if (p.widgets.any { it.id == id }) return m to i } }
        return null
    }
    fun setNote(id: Int, t: String) {
        if (notes[id] == t) return
        notes = notes + (id to t)
        noteMeta = noteMeta + (id to (noteMeta[id] ?: NoteMeta()).copy(updated = System.currentTimeMillis()))
        save()
    }
    fun setNoteTitle(id: Int, title: String) {
        noteMeta = noteMeta + (id to (noteMeta[id] ?: NoteMeta()).copy(title = title.trim())); save()
    }
    /** One note's own look (background / text size / font), applied at once */
    fun setNoteLook(id: Int, bg: Int? = null, size: Int? = null, font: Int? = null) {
        val m = noteMeta[id] ?: NoteMeta()
        noteMeta = noteMeta + (id to m.copy(bg = bg ?: m.bg, size = size ?: m.size, font = font ?: m.font)); save()
    }
    fun setPageName(m: Mode, i: Int, name: String) = editPage(m, i) { it.copy(name = name.trim()) }

    // ---------- folders ----------
    fun folderId(key: String) = key.removePrefix("folder:")
    fun folder(key: String) = folders[folderId(key)]
    fun setFolder(id: String, f: Folder) { folders = folders + (id to f); save() }
    /** New folder with these apps; returns its key */
    fun newFolder(apps: List<String>, name: String = "תיקייה"): String {
        val id = "f" + System.currentTimeMillis().toString(36)
        setFolder(id, Folder(name, apps.distinct())); return "folder:$id"
    }
    fun addToFolder(fkey: String, app: String) { val f = folder(fkey) ?: return; setFolder(folderId(fkey), f.copy(apps = (f.apps + app).distinct())) }
    fun removeFromFolder(fkey: String, app: String) { val f = folder(fkey) ?: return; setFolder(folderId(fkey), f.copy(apps = f.apps - app)) }
    /** Where a key sits on the pages of a mode: (page, index) */
    fun find(m: Mode, key: String): Pair<Int, Int>? {
        pagesOf(m).forEachIndexed { i, p -> val x = p.apps.indexOf(key); if (x >= 0) return i to x }
        return null
    }
    /** Replaces an app on its page by a new folder that holds it (and others) */
    fun makeFolderAt(m: Mode, page: Int, app: String, others: List<String> = emptyList()): String {
        val fk = newFolder(listOf(app) + others)
        editPage(m, page) { pg -> pg.copy(apps = pg.apps.map { if (it == app) fk else it }.filter { it !in others }) }
        return fk
    }
    /** Folder → its apps go back to the page in its place */
    fun ungroup(m: Mode, fkey: String) {
        val f = folder(fkey) ?: return
        val at = find(m, fkey)
        if (at != null) editPage(m, at.first) { pg -> pg.copy(apps = pg.apps.flatMap { if (it == fkey) f.apps else listOf(it) }.distinct()) }
        if (fkey in dock) updateDock(dock.flatMap { if (it == fkey) f.apps else listOf(it) })
        folders = folders - folderId(fkey); save()
    }

    /** Replaces a key everywhere (pages of both modes, dock, folders) */
    fun allKeys(): Set<String> = (pages.values.flatMap { l -> l.flatMap { it.apps } } + dock + folders.values.flatMap { it.apps }).toSet()

    fun replaceKey(old: String, new: String) {
        pages = pages.mapValues { (_, l) -> l.map { pg -> pg.copy(apps = pg.apps.map { if (it == old) new else it }) } }
        dock = dock.map { if (it == old) new else it }
        folders = folders.mapValues { (_, f) -> f.copy(apps = f.apps.map { if (it == old) new else it }) }
        save()
    }

    fun widgetInUse(id: Int) = pages.values.any { l -> l.any { pg -> pg.widgets.any { it.id == id } || pg.apps.any { it.startsWith("w1:$id|") } } }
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

    fun mainOf(m: Mode) = (mainPage[m] ?: 0).coerceIn(0, pagesOf(m).size - 1)
    fun setMain(m: Mode, i: Int) { mainPage = mainPage + (m to i); save() }

    fun mode(now: Long = System.currentTimeMillis()): Mode {
        if (Look.singleMode) return Mode.HOME
        val mm = manualMode
        if (mm != null && manualUntil > now) return mm
        return if (auto) autoMode(now) else (mm ?: Mode.HOME)
    }

    /**
     * Manual choice lasts until the end of the day when auto is on, forever when auto is off.
     * Tapping a mode always means "stay in this mode" (proposal 17) — even if it is the
     * mode auto would pick right now. Returning to auto is its own explicit action.
     */
    fun pickMode(m: Mode) {
        manualMode = m
        manualUntil = if (auto) Calendar.getInstance().apply {
            add(Calendar.DAY_OF_YEAR, 1); set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0)
        }.timeInMillis else Long.MAX_VALUE
        save()
    }

    /** Back to automatic switching by the schedule (the "חזרה לאוטומטי" chip) */
    fun backToAuto() { manualMode = null; manualUntil = 0; save() }

    fun changeAuto(b: Boolean) {
        val cur = mode()
        auto = b
        if (b) { manualMode = null; manualUntil = 0 } else { manualMode = cur; manualUntil = Long.MAX_VALUE }
        save()
    }
}

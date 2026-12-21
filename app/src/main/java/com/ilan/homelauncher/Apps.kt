package com.ilan.homelauncher

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.UserHandle
import android.provider.Settings
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import java.text.Collator
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

data class AppEntry(val key: String, val pkg: String, val cls: String, val label: String)

/** One of Ilan's web apps (opened in its installed web-app through סדר יום, like מסך בית אחד does) */
data class WebApp(val path: String, val name: String, val color: Long, val icon: Int = 0) { val key get() = "web:$path" }

/** What a tile on screen shows */
/** cell = a small widget sitting in the app grid ("w1:<id>|<label>"), pendingProv = one still to be added ("p1:<provider>|<label>") */
data class Tile(val key: String, val label: String, val pkg: String?, val color: Color, val web: Boolean, val iconRes: Int = 0,
                val folder: Folder? = null, val cell: Int = 0, val pendingProv: String = "")

object Apps {
    const val GH = "https://ilanshahaf-droid.github.io/"

    val web = listOf(
        WebApp("My-budget-new/", "תקציב", 0xFF16A34A, R.drawable.wa_budget),
        WebApp("House-manager/", "Buy the way", 0xFFF97316, R.drawable.wa_house),
        WebApp("Home-hub/", "מסך בית אחד", 0xFF4F46E5, R.drawable.wa_hub),
        WebApp("Hetzi-hetzi/", "חצי חצי", 0xFFDB2777, R.drawable.wa_hetzi),
        WebApp("Ayala-save-money/", "הקופה", 0xFFD97706, R.drawable.wa_kupa),
        WebApp("Family-work/", "מטלות", 0xFF0D9488, R.drawable.wa_chores),
        WebApp("Vacation-album/", "הזכרונות", 0xFF9333EA, R.drawable.wa_album),
        WebApp("Where-to-go/", "לאן יוצאים", 0xFF65A30D, R.drawable.wa_where),
        WebApp("My-Forms/", "ממלא טפסים", 0xFF2563EB, R.drawable.wa_forms),
        WebApp("My-Forms/consent/", "הסכמת הורים", 0xFF0891B2, R.drawable.wa_consent),
        WebApp("Haifa-guide/", "מדריך חיפה", 0xFF0891B2),
        WebApp("Be-Healthy/", "בריאות בפשטות", 0xFFE11D48),
        WebApp("streaming-app/", "מה לצפות?", 0xFF475569, R.drawable.wa_streaming),
        WebApp("Family-games/", "משחקים", 0xFF7C3AED, R.drawable.wa_games),
        WebApp("Down-to-the-bone/", "עד העצם", 0xFFB45309),
        WebApp("English-learning/", "מילון בדרך", 0xFF0D9488, R.drawable.wa_english),
        WebApp("My-apps/", "האפליקציות שלי", 0xFF334155, R.drawable.wa_myapps),
    )
    private val webByKey = web.associateBy { it.key }
    /** web key → the same site installed on the phone as an app (Chrome web app), found by its start address */
    var installedFor by mutableStateOf(mapOf<String, String>())
    fun shown(webKey: String) = installedFor[webKey] ?: webKey

    private fun findInstalledWeb(c: Context, entries: List<AppEntry>): Map<String, String> {
        val m = HashMap<String, String>()
        val pm = c.packageManager
        entries.forEach { e ->
            val url = runCatching {
                val md = pm.getApplicationInfo(e.pkg, android.content.pm.PackageManager.GET_META_DATA).metaData ?: return@runCatching null
                md.getString("org.chromium.webapk.shell_apk.startUrl") ?: md.getString("org.chromium.webapk.shell_apk.scope")
            }.getOrNull() ?: return@forEach
            val w = web.filter { url.contains("github.io/" + it.path) }.maxByOrNull { it.path.length } ?: return@forEach
            if (m[w.key] == null) m[w.key] = e.key
        }
        // sites installed some other way: same name
        web.filter { it.key !in m }.forEach { w ->
            entries.firstOrNull { norm(it.label) == norm(w.name) }?.let { m[w.key] = it.key }
        }
        return m
    }

    var all by mutableStateOf(listOf<AppEntry>())
    private val infos = ConcurrentHashMap<String, LauncherActivityInfo>()
    private val icons = ConcurrentHashMap<String, ImageBitmap>()
    private val main = Handler(Looper.getMainLooper())
    private var registered = false

    private fun la(c: Context) = c.getSystemService(LauncherApps::class.java)

    // ---- start-up cache: the app list and icons from last time, so the home screen is full at once ----
    private fun listFile(c: Context) = java.io.File(c.filesDir, "apps.json")
    // the file name carries the app's last-update time, so an updated app never shows an old (or blank) saved icon
    private val updatedAt = ConcurrentHashMap<String, Long>()
    private fun lastUpdate(c: Context, key: String): Long {
        val pkg = key.removePrefix("app:").substringBefore("/")
        return updatedAt.getOrPut(pkg) { runCatching { c.packageManager.getPackageInfo(pkg, 0).lastUpdateTime }.getOrDefault(0L) }
    }
    private fun iconFile(c: Context, key: String) =
        java.io.File(java.io.File(c.cacheDir, "icons").apply { mkdirs() },
            "${Look.shape}_" + Integer.toHexString(key.hashCode()) + "_" + lastUpdate(c, key) + ".png")

    /** An icon that came out empty (all see-through) – e.g. drawn while the app was being updated */
    private fun blank(b: android.graphics.Bitmap): Boolean {
        val w = b.width; val h = b.height
        if (w < 4 || h < 4) return true
        var seen = 0
        for (y in 1 until 8) for (x in 1 until 8) if (android.graphics.Color.alpha(b.getPixel(x * w / 8, y * h / 8)) > 24) seen++
        return seen < 4
    }

    private fun readCachedList(c: Context): List<AppEntry> = runCatching {
        val a = org.json.JSONArray(listFile(c).readText())
        (0 until a.length()).map { a.getJSONObject(it).let { o -> AppEntry(o.getString("k"), o.getString("p"), o.getString("c"), o.getString("l")) } }
    }.getOrDefault(emptyList())

    private fun writeCachedList(c: Context, l: List<AppEntry>) = runCatching {
        val a = org.json.JSONArray()
        l.forEach { a.put(org.json.JSONObject().put("k", it.key).put("p", it.pkg).put("c", it.cls).put("l", it.label)) }
        listFile(c).writeText(a.toString())
    }

    private fun dropIcons(c: Context?, pkg: String) {
        updatedAt.remove(pkg)
        icons.keys.filter { it.startsWith("app:$pkg/") }.forEach { k ->
            icons.remove(k); c?.let { cc -> java.io.File(cc.cacheDir, "icons").listFiles()?.forEach { f ->
                if (f.name.endsWith(Integer.toHexString(k.hashCode()) + ".png")) f.delete() } }
        }
    }

    fun load(c: Context, added: String? = null) {
        val app = c.applicationContext
        appCtx = app; noShortcut.clear()
        if (all.isEmpty()) {   // first start of the process: show last time's list right away
            val cached = readCachedList(app)
            if (cached.isNotEmpty()) all = cached
        }
        Thread {
            val list = la(app).getActivityList(null, Process.myUserHandle())
            val col = Collator.getInstance(Locale("he"))
            val entries = list.map {
                val k = "app:" + it.componentName.packageName + "/" + it.componentName.className
                infos[k] = it
                AppEntry(k, it.componentName.packageName, it.componentName.className, it.label.toString())
            }.filter { it.pkg != app.packageName }.sortedWith { a, b -> col.compare(a.label, b.label) }
            val inst = findInstalledWeb(app, entries)
            writeCachedList(app, entries)
            main.post {
                all = entries; installedFor = inst; seedDefaults(app); fixMovedApps(); useInstalledWebApps()
                if (added != null && Look.autoAdd) autoAdd(added)
            }
        }.start()
        if (!registered) {
            registered = true
            la(app).registerCallback(object : LauncherApps.Callback() {
                override fun onPackageRemoved(p: String, u: UserHandle) = changed(p)
                override fun onPackageAdded(p: String, u: UserHandle) {
                    dropIcons(app, p)
                    load(app, added = p); Updates.forget(p)
                }
                override fun onPackageChanged(p: String, u: UserHandle) = changed(p)
                override fun onPackagesAvailable(p: Array<out String>, u: UserHandle, r: Boolean) = load(app)
                override fun onPackagesUnavailable(p: Array<out String>, u: UserHandle, r: Boolean) = load(app)
                private fun changed(p: String) {
                    dropIcons(app, p)
                    load(app); Updates.forget(p)
                }
            }, main)
        }
    }

    /** A newly installed app goes to the last page of the home screen (if it is not placed anywhere yet) */
    private fun autoAdd(pkg: String) {
        val key = all.firstOrNull { it.pkg == pkg }?.key ?: return
        val placed = Mode.entries.any { key in Store.allApps(it) } || key in Store.dock || Store.folders.values.any { key in it.apps }
        if (!placed) Store.addFav(Mode.HOME, Store.pagesOf(Mode.HOME).size - 1, key)
    }

    private fun norm(s: String) = s.lowercase().replace(Regex("[\\s\\-_.'’״\"׳:·]"), "")

    /**
     * The sites that are installed on the phone as apps (Chrome/Samsung web apps) are used as those apps,
     * so they get their own shortcuts, "remove" and "details" like on the Samsung screen.
     */
    fun useInstalledWebApps() {
        val used = Store.allKeys()
        web.forEach { w ->
            if (w.key !in used) return@forEach
            installedFor[w.key]?.let { Store.replaceKey(w.key, it); return@forEach }
            val n = norm(w.name)
            val cand = all.filter { a -> val l = norm(a.label); l == n || l.startsWith(n) || (n.length >= 4 && n.startsWith(l) && l.length >= 4) }
            val pick = cand.firstOrNull { it.pkg.contains("webapk") } ?: cand.singleOrNull() ?: return@forEach
            Store.replaceKey(w.key, pick.key)
        }
    }

    /** Finds an installed app (or one of the web apps) by the name shown under its icon */
    fun byLabel(name: String): String? {
        if (name.startsWith("pkg:")) return all.firstOrNull { it.pkg == name.removePrefix("pkg:") }?.key
        val n = norm(name); if (n.isEmpty()) return null
        all.firstOrNull { norm(it.label) == n }?.let { return it.key }
        web.firstOrNull { norm(it.name) == n }?.let { return it.key }
        // the site names on the old home screen can be a bit different ("התקציב", "מסך בית")
        web.firstOrNull { val w = norm(it.name); n.endsWith(w) || w.startsWith(n) || n.startsWith(w) }?.let { return it.key }
        val starts = all.filter { norm(it.label).startsWith(n) || n.startsWith(norm(it.label)) }
        if (starts.size == 1) return starts[0].key
        val cont = all.filter { norm(it.label).contains(n) }
        return if (cont.size == 1) cont[0].key else null
    }

    /**
     * Prepares a layout file written from screenshots: "label:<name>" → the real app, unknown ones dropped,
     * widgets get ids. Returns the names that were not found.
     */
    fun resolveImport(j: org.json.JSONObject): List<String> {
        val missing = mutableListOf<String>()
        fun fix(a: org.json.JSONArray?): org.json.JSONArray {
            val out = org.json.JSONArray()
            if (a == null) return out
            for (i in 0 until a.length()) {
                val k = a.optString(i)
                if (k.startsWith("label:") || k.startsWith("pkg:")) {
                    val r = byLabel(k.removePrefix("label:"))
                    if (r != null) out.put(r) else missing += k.removePrefix("label:").removePrefix("pkg:")
                } else out.put(k)
            }
            return out
        }
        var wid = -((System.currentTimeMillis() % 100_000_000L).toInt() + 1000)
        j.optJSONObject("pages")?.let { pj ->
            pj.keys().forEach { m ->
                val arr = pj.optJSONArray(m) ?: return@forEach
                for (i in 0 until arr.length()) {
                    val pg = arr.optJSONObject(i) ?: continue
                    pg.put("apps", fix(pg.optJSONArray("apps")))
                    pg.optJSONArray("widgets")?.let { wa -> for (x in 0 until wa.length()) wa.optJSONObject(x)?.let { if (it.optInt("id") == 0) it.put("id", wid--) } }
                }
            }
        }
        j.optJSONObject("folders")?.let { fj -> fj.keys().forEach { id -> fj.optJSONObject(id)?.let { it.put("apps", fix(it.optJSONArray("apps"))) } } }
        j.put("dock", fix(j.optJSONArray("dock")))
        j.put("seeded", true)
        return missing.distinct()
    }

    fun installed(pkg: String) = all.any { it.pkg == pkg }
    fun firstOf(vararg pkgs: String) = pkgs.firstNotNullOfOrNull { p -> all.firstOrNull { it.pkg == p }?.key }

    /** First run: fill the work/home screens and the dock with sensible defaults (only what is installed) */
    private fun seedDefaults(c: Context) {
        if (Store.seeded || all.isEmpty()) return
        val reminders = firstOf("com.ilan.reminders")
        val contacts = firstOf("com.ilan.contacts", "com.samsung.android.app.contacts", "com.google.android.contacts")
        val messages = firstOf("com.ilan.messages", "com.samsung.android.messaging", "com.google.android.apps.messaging")
        val phone = firstOf("com.samsung.android.dialer", "com.google.android.dialer", "com.android.dialer")
        val whatsapp = firstOf("com.whatsapp")
        val gmail = firstOf("com.google.android.gm")
        val cal = firstOf("com.samsung.android.calendar", "com.google.android.calendar")
        val chrome = firstOf("com.android.chrome", "com.sec.android.app.sbrowser")
        val camera = firstOf("com.sec.android.app.camera", "com.google.android.GoogleCamera")
        val spotify = firstOf("com.spotify.music")
        val waze = firstOf("com.waze", "com.google.android.apps.maps")
        val car = firstOf("com.ilan.carlauncher")
        val vault = firstOf("com.ilan.vault")
        Store.setApps(Mode.WORK, 0, listOfNotNull(reminders, "web:My-Forms/", gmail, cal, whatsapp, contacts, vault, waze))
        Store.setApps(Mode.HOME, 0, listOfNotNull(reminders, "web:House-manager/", "web:My-budget-new/", "web:Family-work/",
            whatsapp, spotify, "web:Vacation-album/", car))
        Store.updateDock(listOfNotNull(phone, messages, chrome, camera))
        Store.seeded = true; Store.save()
    }

    val folderColors = listOf(0xFF64748B, 0xFF6366F1, 0xFF14B8A6, 0xFFF97316, 0xFFEC4899, 0xFF22C55E, 0xFFEAB308, 0xFF3B82F6)

    // ---------- pinned shortcuts (Chrome "add to home screen" etc.): "sc:<package>/<id>" ----------
    private val shortcuts = ConcurrentHashMap<String, android.content.pm.ShortcutInfo>()
    private val noShortcut = java.util.Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>())
    var appCtx: Context? = null
    fun shortcut(key: String): android.content.pm.ShortcutInfo? {
        shortcuts[key]?.let { return it }
        if (key in noShortcut) return null
        val c = appCtx ?: return null
        val pkg = key.removePrefix("sc:").substringBefore("/"); val id = key.substringAfter("/")
        val info = runCatching {
            la(c).getShortcuts(LauncherApps.ShortcutQuery().setPackage(pkg).setShortcutIds(listOf(id))
                .setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED or LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST),
                Process.myUserHandle())?.firstOrNull()
        }.getOrNull()
        if (info != null) shortcuts[key] = info else noShortcut += key
        return info
    }

    /** An app whose start screen got a new name in an update is still the same app (matched by its package) */
    private fun samePackage(key: String): AppEntry? {
        if (!key.startsWith("app:")) return null
        val pkg = key.removePrefix("app:").substringBefore("/")
        return all.filter { it.pkg == pkg }.singleOrNull()
    }
    /** Stored keys of apps whose start screen changed are updated to the new one */
    private fun fixMovedApps() {
        Store.allKeys().filter { it.startsWith("app:") && all.none { a -> a.key == it } }.forEach { k ->
            samePackage(k)?.let { Store.replaceKey(k, it.key) }
        }
    }

    fun tile(key: String): Tile? = when {
        key.startsWith("w1:") -> Tile(key, key.substringAfter("|", "ווידג'ט"), null, Color(0xFF334155), false,
            cell = key.removePrefix("w1:").substringBefore("|").toIntOrNull() ?: 0)
        key.startsWith("p1:") -> Tile(key, key.substringAfter("|", "ווידג'ט"), null, Color(0xFF334155), false,
            pendingProv = key.removePrefix("p1:").substringBefore("|"))
        key.startsWith("sc:") -> shortcut(key)?.let { Tile(key, (it.shortLabel ?: it.longLabel ?: "").toString(), it.`package`, Color(0xFF334155), false) }
        key.startsWith("folder:") -> Store.folder(key)?.let { Tile(key, it.name, null, Color(folderColors[it.color.coerceIn(0, folderColors.size - 1)]), false, folder = it) }
        key.startsWith("web:") -> webByKey[key]?.let { Tile(key, it.name, null, Color(it.color), true, it.icon) }
        else -> (all.firstOrNull { it.key == key } ?: samePackage(key))?.let { Tile(key, it.label, it.pkg, Color(0xFF334155), false) }
    }

    /** Blocking icon load (call from a background coroutine) */
    /**
     * An icon as a full square picture (no system mask), so the shape chosen in עיצוב is applied the same way to every icon.
     * Samsung otherwise pre-cuts adaptive icons into its own squircle, so some looked rounder than others.
     * With "מקורי" (shape 0) the system shape is kept.
     */
    private fun bmp(d: android.graphics.drawable.Drawable, px: Int): android.graphics.Bitmap {
        if (Look.shape == 0 || android.os.Build.VERSION.SDK_INT < 26 || d !is android.graphics.drawable.AdaptiveIconDrawable) return d.toBitmap(px, px)
        val b = android.graphics.Bitmap.createBitmap(px, px, android.graphics.Bitmap.Config.ARGB_8888)
        val cv = android.graphics.Canvas(b)
        val o = px / 4   // adaptive layers are 108dp, of which the middle 72dp is the visible icon
        listOfNotNull(d.background, d.foreground).forEach { l -> l.setBounds(-o, -o, px + o, px + o); l.draw(cv) }
        return b
    }
    private var iconShape = -1

    fun icon(c: Context, key: String): ImageBitmap? {
        if (iconShape != Look.shape) { icons.clear(); iconShape = Look.shape }
        icons[key]?.let { return it }
        if (key.startsWith("sc:")) {
            val sc = shortcut(key) ?: return null
            return runCatching {
                val px = (56 * c.resources.displayMetrics.density).toInt()
                la(c).getShortcutIconDrawable(sc, c.resources.displayMetrics.densityDpi)?.let { bmp(it, px) }?.asImageBitmap()
            }.getOrNull()?.also { icons[key] = it }
        }
        // saved from last time (fast at start-up)
        val f = iconFile(c, key)
        if (key.startsWith("app:") && f.exists()) {
            val b = runCatching { android.graphics.BitmapFactory.decodeFile(f.path) }.getOrNull()
            if (b != null && !blank(b)) return b.asImageBitmap().also { icons[key] = it }
            f.delete()
        }
        // the app's own icon (also when its start screen got a new name in an update)
        val pkg = key.removePrefix("app:").substringBefore("/")
        val info = infos[key] ?: infos.entries.firstOrNull { it.key.startsWith("app:$pkg/") }?.value ?: return null
        return runCatching {
            val px = (56 * c.resources.displayMetrics.density).toInt()
            var b = bmp(info.getIcon(c.resources.displayMetrics.densityDpi), px)
            if (blank(b)) b = bmp(info.applicationInfo.loadIcon(c.packageManager), px)
            if (!blank(b)) runCatching { f.outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) } }
            b.asImageBitmap()
        }.getOrNull()?.also { icons[key] = it }
    }

    fun open(c: Context, key: String) {
        Usage.opened(key)
        if (key.startsWith("folder:")) { Ui.openFolder = key; return }
        if (key.startsWith("sc:")) {
            val sc = shortcut(key) ?: run { toast(c, "הקיצור לא זמין"); return }
            runCatching { la(c).startShortcut(sc.`package`, sc.id, null, null, Process.myUserHandle()) }.onFailure { toast(c, "לא ניתן לפתוח") }
            return
        }
        try {
            if (key.startsWith("web:")) {
                val w = webByKey[key] ?: return
                val url = GH + w.path
                val viaReminders = Intent(Intent.ACTION_VIEW, Uri.parse(
                    "com.ilan.reminders://open/web?u=" + Uri.encode(url) + "&n=" + Uri.encode(w.name)))
                    .setPackage("com.ilan.reminders").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                try { c.startActivity(viaReminders) } catch (e: Exception) {
                    c.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
                return
            }
            val e = all.firstOrNull { it.key == key } ?: run { toast(c, "האפליקציה לא מותקנת"); return }
            val r = Drag.icons.values.firstOrNull { it.key == key }?.rect
            val src = r?.let { android.graphics.Rect(it.left.toInt(), it.top.toInt(), it.right.toInt(), it.bottom.toInt()) }
            val view = (c as? android.app.Activity)?.window?.decorView
            val opts = if (view != null && src != null)
                android.app.ActivityOptions.makeClipRevealAnimation(view, src.left, src.top, src.width(), src.height()).toBundle() else null
            la(c).startMainActivity(ComponentName(e.pkg, e.cls), Process.myUserHandle(), src, opts)
        } catch (e: Exception) { toast(c, "לא ניתן לפתוח") }
    }

    fun openPackage(c: Context, pkg: String) = all.firstOrNull { it.pkg == pkg }?.let { open(c, it.key) } ?: toast(c, "האפליקציה לא מותקנת")

    fun info(c: Context, pkg: String) = runCatching {
        c.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** Only apps the user installed (system apps can't be removed) */
    fun canUninstall(c: Context, pkg: String): Boolean = runCatching {
        val f = c.packageManager.getApplicationInfo(pkg, 0).flags
        (f and android.content.pm.ApplicationInfo.FLAG_SYSTEM) == 0 || (f and android.content.pm.ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
    }.getOrDefault(false)

    fun uninstall(c: Context, pkg: String) = runCatching {
        @Suppress("DEPRECATION")
        c.startActivity(Intent(Intent.ACTION_UNINSTALL_PACKAGE, Uri.parse("package:$pkg")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun toast(c: Context, s: String) = Toast.makeText(c, s, Toast.LENGTH_SHORT).show()
}

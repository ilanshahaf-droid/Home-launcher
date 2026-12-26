package com.ilan.homelauncher

import android.accessibilityservice.AccessibilityService
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.net.Uri
import android.os.Process
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputScope
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Calendar
import kotlin.concurrent.thread
import kotlin.math.abs

// ───────────────────────── gestures ─────────────────────────

/** Screen-off by double tap needs a tiny accessibility service (the only way a launcher may lock the screen) */
class LockService : AccessibilityService() {
    override fun onServiceConnected() { instance = this }
    override fun onUnbind(intent: Intent?): Boolean { instance = null; return super.onUnbind(intent) }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}
    companion object {
        var instance: LockService? = null
        fun lock(c: Context) {
            val s = instance
            if (s != null && android.os.Build.VERSION.SDK_INT >= 28) s.performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
            else {
                Apps.toast(c, "כדי לכבות מסך בהקשה כפולה: הפעל את \"הבית שלי\" בהגדרות הנגישות")
                runCatching { c.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }
        }
    }
}

/**
 * Gestures on the home screen (each can be turned off in the settings):
 * double tap on an empty spot = screen off, two fingers up = search, two fingers pinching in = the home menu.
 */
suspend fun PointerInputScope.homeGestures(act: MainActivity) {
    var lastTapUp = 0L
    var lastTapPos = Offset.Zero
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val onHome = Ui.screen == Screen.HOME && DrawerMotion.pos >= 0.999f && !Ui.edit && Ui.resizing == 0 &&
            !Ui.homeMenu && Ui.openFolder == null && Ui.menuFor == null
        if (!onHome) return@awaitEachGesture
        val onIcon = Drag.hit(down.position) != null
        var maxPointers = 1
        var startDist = 0f
        var startY = 0f
        var moved = false
        var done = false
        while (true) {
            val ev = awaitPointerEvent(PointerEventPass.Initial)
            val pressed = ev.changes.filter { it.pressed }
            if (pressed.isEmpty()) break
            if (pressed.size >= 2) {
                val a = pressed[0].position; val b = pressed[1].position
                val d = (a - b).getDistance(); val y = (a.y + b.y) / 2
                if (maxPointers < 2) { maxPointers = 2; startDist = d; startY = y }
                if (!done) {
                    if (Look.gPinch && d < startDist * 0.7f) {
                        done = true; ev.changes.forEach { it.consume() }; Ui.homeMenu = true
                    } else if (Look.gTwoUp && startY - y > 160f && abs(d - startDist) < startDist * 0.3f) {
                        done = true; ev.changes.forEach { it.consume() }
                        Ui.pick = null; Ui.drawerQuery = ""; Ui.searchFocus++; Ui.screen = Screen.DRAWER
                    } else if (Look.gTwoDown && y - startY > 160f && abs(d - startDist) < startDist * 0.3f) {
                        done = true; ev.changes.forEach { it.consume() }; act.expandNotifications()
                    }
                }
                if (done) ev.changes.forEach { it.consume() }
            } else if ((pressed[0].position - down.position).getDistance() > viewConfiguration.touchSlop) moved = true
        }
        if (maxPointers == 1 && !moved && !onIcon && Look.gDoubleLock) {
            val now = System.currentTimeMillis()
            if (now - lastTapUp < 320 && (down.position - lastTapPos).getDistance() < 120f) { lastTapUp = 0L; LockService.lock(act) }
            else { lastTapUp = now; lastTapPos = down.position }
        }
    }
}

// ───────────────────────── notification preview ─────────────────────────

class Notif(val pkg: String, val title: String, val text: String, val time: Long, val intent: PendingIntent?)

object Notifs {
    val last = mutableStateMapOf<String, Notif>()
    fun of(key: String): Notif? = Apps.tile(key)?.pkg?.let { last[it] }
    fun open(n: Notif, c: Context) {
        runCatching { n.intent?.send() ?: Apps.openPackage(c, n.pkg) }.onFailure { Apps.openPackage(c, n.pkg) }
    }
}

// ───────────────────────── app shortcuts (like Samsung's long-press list) ─────────────────────────

object Shortcuts {
    fun of(c: Context, pkg: String): List<ShortcutInfo> = runCatching {
        val la = c.getSystemService(LauncherApps::class.java)
        if (!la.hasShortcutHostPermission()) return emptyList()
        val q = LauncherApps.ShortcutQuery().setPackage(pkg).setQueryFlags(
            LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST)
        (la.getShortcuts(q, Process.myUserHandle()) ?: emptyList())
            .filter { it.isEnabled }
            .sortedWith(compareBy<ShortcutInfo>({ if (it.isDeclaredInManifest) 0 else 1 }, { it.rank }))
            .take(5)
    }.getOrDefault(emptyList())

    fun start(c: Context, s: ShortcutInfo) = runCatching {
        c.getSystemService(LauncherApps::class.java).startShortcut(s.`package`, s.id, null, null, Process.myUserHandle())
    }.onFailure { Apps.toast(c, "לא ניתן לפתוח") }

    fun icon(c: Context, s: ShortcutInfo) = runCatching {
        c.getSystemService(LauncherApps::class.java).getShortcutIconDrawable(s, c.resources.displayMetrics.densityDpi)
    }.getOrNull()
}

// ───────────────────────── suggested apps (by the hour you usually open them) ─────────────────────────

object Usage {
    private lateinit var p: android.content.SharedPreferences
    private val hours = HashMap<String, IntArray>()
    private val recent = ArrayList<String>()       // last opened first

    fun init(c: Context) {
        p = c.getSharedPreferences("usage", Context.MODE_PRIVATE)
        runCatching {
            val j = JSONObject(p.getString("h", "{}") ?: "{}")
            j.keys().forEach { k -> val a = j.getJSONArray(k); hours[k] = IntArray(24) { a.optInt(it) } }
        }
        runCatching {
            val r = org.json.JSONArray(p.getString("r", "[]") ?: "[]")
            for (i in 0 until r.length()) recent += r.getString(i)
        }
    }

    fun opened(key: String) {
        if (!::p.isInitialized || key.startsWith("folder:") || key.startsWith("w1:") || key.startsWith("p1:")) return
        val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val a = hours.getOrPut(key) { IntArray(24) }
        a[h] = (a[h] + 1).coerceAtMost(500)
        val j = JSONObject(); hours.forEach { (k, v) -> j.put(k, org.json.JSONArray(v.toList())) }
        recent.remove(key); recent.add(0, key)
        while (recent.size > 30) recent.removeAt(recent.lastIndex)
        p.edit().putString("h", j.toString()).putString("r", org.json.JSONArray(recent).toString()).apply()
    }

    /** Total opens recorded for a key (folder sort by use) */
    fun total(key: String): Int = hours[key]?.sum() ?: 0

    /** The apps opened most recently (newest first), still installed and not hidden */
    fun recentApps(n: Int): List<String> =
        recent.filter { Apps.tile(it) != null && Apps.tile(it)?.pkg !in Store.hidden }.take(n)

    fun suggestions(n: Int): List<String> {
        val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        return hours.entries.map { (k, a) ->
            k to (a[h] * 3 + a[(h + 23) % 24] * 2 + a[(h + 1) % 24] * 2 + a.sum() * 0.15)
        }.filter { it.second >= 2 && Apps.tile(it.first) != null && Apps.tile(it.first)?.pkg !in Store.hidden }
            .sortedByDescending { it.second }.take(n).map { it.first }
    }
}

// ───────────────────────── smart search ─────────────────────────

object Smart {
    private const val EN = "qwertyuiopasdfghjkl;zxcvbnm,./'"
    private const val HE = "/'קראטוןםפשדגכעיחלךףזסבהנמצתץ."
    /** Text typed with the wrong keyboard (e.g. "vtch" → "החיפ") */
    fun swapLayout(s: String): String = s.map { ch ->
        val i = EN.indexOf(ch); if (i >= 0) HE[i] else { val j = HE.indexOf(ch); if (j >= 0) EN[j] else ch }
    }.joinToString("")

    private fun initials(label: String) = label.lowercase().split(' ', '-', '_', '.', '·').filter { it.isNotEmpty() }.map { it[0] }.joinToString("")

    /** 0 = no match, higher = better */
    fun score(label: String, pkg: String, q: String): Int {
        if (q.isEmpty()) return 1
        val l = label.lowercase()
        fun one(x: String): Int = when {
            l == x -> 100
            l.startsWith(x) -> 80
            l.split(' ', '-').any { it.startsWith(x) } -> 65
            x in l -> 50
            x.length >= 2 && initials(label).startsWith(x.replace(" ", "")) -> 45
            x.length >= 3 && x in pkg.lowercase() -> 30
            else -> 0
        }
        val a = one(q)
        if (a > 0) return a
        val b = one(swapLayout(q))
        return if (b > 0) b - 10 else 0
    }

    /** "12*3+4" → "40" (null if it isn't a calculation) */
    fun calc(q: String): String? {
        val s = q.replace(" ", "").replace('×', '*').replace('÷', '/').replace(',', '.')
        if (s.length < 3 || !Regex("^[0-9.+\\-*/()%^]+$").matches(s) || !Regex("[0-9][+\\-*/%^]").containsMatchIn(s)) return null
        return runCatching {
            var i = 0
            fun peek() = if (i < s.length) s[i] else '\u0000'
            lateinit var expr: () -> Double
            fun num(): Double {
                if (peek() == '(') { i++; val v = expr(); if (peek() == ')') i++; return v }
                if (peek() == '-') { i++; return -num() }
                val st = i; while (peek().isDigit() || peek() == '.') i++
                var v = s.substring(st, i).toDouble()
                if (peek() == '%') { i++; v /= 100 }
                return v
            }
            fun pow(): Double { val b = num(); return if (peek() == '^') { i++; Math.pow(b, pow()) } else b }
            fun term(): Double { var v = pow(); while (peek() == '*' || peek() == '/') { val o = s[i++]; val r = pow(); v = if (o == '*') v * r else v / r }; return v }
            expr = { var v = term(); while (peek() == '+' || peek() == '-') { val o = s[i++]; val r = term(); v = if (o == '+') v + r else v - r }; v }
            val v = expr()
            if (i != s.length || v.isNaN() || v.isInfinite()) null
            else if (v == Math.floor(v) && abs(v) < 1e15) v.toLong().toString()
            else "%.6f".format(v).trimEnd('0').trimEnd('.')
        }.getOrNull()
    }

    /** Phone settings by keyword */
    val settings = listOf(
        listOf("wifi", "וויפי", "וייפי", "אינטרנט", "רשת") to Settings.ACTION_WIFI_SETTINGS,
        listOf("בלוטות", "bluetooth") to Settings.ACTION_BLUETOOTH_SETTINGS,
        listOf("תצוגה", "בהירות", "display") to Settings.ACTION_DISPLAY_SETTINGS,
        listOf("צליל", "שמע", "עוצמה", "sound") to Settings.ACTION_SOUND_SETTINGS,
        listOf("סוללה", "battery") to Intent.ACTION_POWER_USAGE_SUMMARY,
        listOf("אפליקציות", "apps") to Settings.ACTION_APPLICATION_SETTINGS,
        listOf("מיקום", "gps", "location") to Settings.ACTION_LOCATION_SOURCE_SETTINGS,
        listOf("נגישות") to Settings.ACTION_ACCESSIBILITY_SETTINGS,
        listOf("התראות") to Settings.ACTION_APP_NOTIFICATION_SETTINGS,
        listOf("תאריך", "שעה") to Settings.ACTION_DATE_SETTINGS,
        listOf("הגדרות", "settings") to Settings.ACTION_SETTINGS,
    )
    val settingNames = mapOf(
        Settings.ACTION_WIFI_SETTINGS to "הגדרות Wi-Fi", Settings.ACTION_BLUETOOTH_SETTINGS to "הגדרות בלוטות'",
        Settings.ACTION_DISPLAY_SETTINGS to "הגדרות תצוגה", Settings.ACTION_SOUND_SETTINGS to "הגדרות צליל",
        Intent.ACTION_POWER_USAGE_SUMMARY to "שימוש בסוללה", Settings.ACTION_APPLICATION_SETTINGS to "הגדרות אפליקציות",
        Settings.ACTION_LOCATION_SOURCE_SETTINGS to "הגדרות מיקום", Settings.ACTION_ACCESSIBILITY_SETTINGS to "הגדרות נגישות",
        Settings.ACTION_APP_NOTIFICATION_SETTINGS to "הגדרות התראות", Settings.ACTION_DATE_SETTINGS to "תאריך ושעה",
        Settings.ACTION_SETTINGS to "הגדרות הטלפון")

    fun settingsFor(q: String): List<String> {
        if (q.length < 2) return emptyList()
        val qs = listOf(q, swapLayout(q))
        return settings.filter { (words, _) -> words.any { w -> qs.any { w.startsWith(it) || it.startsWith(w) } } }.map { it.second }.distinct().take(3)
    }

    fun openSetting(c: Context, action: String) = runCatching {
        val i = Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (action == Settings.ACTION_APP_NOTIFICATION_SETTINGS) i.putExtra(Settings.EXTRA_APP_PACKAGE, c.packageName)
        c.startActivity(i)
    }

    fun sms(c: Context, number: String) = runCatching {
        c.startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(number))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

// ───────────────────────── cloud backup (Supabase) ─────────────────────────

object Cloud {
    private const val URL_BASE = "https://btbqngxgxsvbcocxxdhk.supabase.co/rest/v1/rpc/"
    private const val KEY = "sb_publishable_Of5qMA4Ah3-RIlVs0O9waQ_jzs9fY_z"
    private lateinit var p: android.content.SharedPreferences
    var lastSaved by androidx.compose.runtime.mutableLongStateOf(0L)
    /** When the last backup attempt failed (0 = the last attempt succeeded). Shown in the settings list. */
    var lastFailed by androidx.compose.runtime.mutableLongStateOf(0L)
    var busy by androidx.compose.runtime.mutableStateOf(false)

    fun init(c: Context) {
        p = c.getSharedPreferences("cloud", Context.MODE_PRIVATE)
        lastSaved = p.getLong("saved", 0L)
        lastFailed = p.getLong("failed", 0L)
    }

    private fun generateCode(): String {
        val ab = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        val r = java.security.SecureRandom()
        return (1..16).map { ab[r.nextInt(ab.length)] }.joinToString("").chunked(4).joinToString("-")
    }

    /** A private code that names this phone's backup (also used to restore it on another phone) */
    val code: String get() {
        p.getString("code", null)?.let { return it }
        val c = generateCode()
        p.edit().putString("code", c).apply()
        return c
    }
    /** True when a backup code already exists on this phone (without creating one) */
    val hasCode: Boolean get() = ::p.isInitialized && !p.getString("code", null).isNullOrBlank()

    fun setCode(c: String) {
        // Store in the canonical displayed form (XXXX-XXXX-XXXX-XXXX) so the
        // server row name and the encryption key never depend on how the
        // code happened to be typed.
        val canon = CloudCrypto.canonicalCode(c)
        val stored = if (canon.length == 16) CloudCrypto.hyphenatedCode(c) else c.trim().uppercase()
        p.edit().putString("code", stored).putString("hash", "").apply()
    }

    fun snapshot(): String = Store.toJson().put("look", Look.toJson()).toString()

    private fun post(fn: String, body: JSONObject): String {
        val con = URL(URL_BASE + fn).openConnection() as HttpURLConnection
        con.requestMethod = "POST"; con.doOutput = true; con.connectTimeout = 10000; con.readTimeout = 15000
        con.setRequestProperty("apikey", KEY); con.setRequestProperty("Authorization", "Bearer $KEY")
        con.setRequestProperty("Content-Type", "application/json")
        con.outputStream.use { it.write(body.toString().toByteArray()) }
        val ok = con.responseCode in 200..299
        val txt = (if (ok) con.inputStream else con.errorStream)?.use { it.readBytes().toString(Charsets.UTF_8) } ?: ""
        if (!ok) error("HTTP ${con.responseCode}: $txt")
        return txt
    }

    /**
     * Uploads only when the layout or design changed since the last backup.
     * The snapshot is encrypted on the phone first (CloudCrypto, stage 3b);
     * the server only stores the envelope. "encV" marks that the backup on
     * the server is already encrypted — until it is set, one upload happens
     * even if nothing changed, so an old plain-text backup gets replaced.
     */
    fun backup(force: Boolean = false, done: ((Boolean) -> Unit)? = null) {
        if (!::p.isInitialized || busy) return
        val snap = snapshot()
        val h = snap.hashCode().toString()
        if (!force && p.getString("hash", "") == h && p.getInt("encV", 0) >= CloudCrypto.VERSION) { done?.invoke(true); return }
        busy = true
        val myCode = code
        thread {
            val ok = runCatching {
                val envelope = JSONObject(CloudCrypto.encrypt(myCode, snap))
                post("launcher_save", JSONObject().put("p_code", myCode).put("p_data", envelope))
            }.isSuccess
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                busy = false
                if (ok) {
                    lastSaved = System.currentTimeMillis(); lastFailed = 0L
                    p.edit().putString("hash", h).putLong("saved", lastSaved).putLong("failed", 0L)
                        .putInt("encV", CloudCrypto.VERSION).apply()
                } else {
                    // an automatic backup that fails is recorded, not swallowed:
                    // the settings list shows it until a backup succeeds
                    lastFailed = System.currentTimeMillis()
                    p.edit().putLong("failed", lastFailed).apply()
                }
                done?.invoke(ok)
            }
        }
    }

    /**
     * Replaces the backup code safely: a fresh code is generated and the
     * encrypted snapshot is uploaded under it FIRST. Only after that upload
     * succeeds does the new code become this phone's stored code, so a
     * network/server failure leaves the current code and backup untouched
     * and the new code is never shown before it actually works. The old
     * backup row stays on the server under the old code (there is no delete
     * RPC); it just stops being this phone's current code.
     * Returns false without calling [done] if another backup is running.
     */
    fun renewCode(done: (Boolean) -> Unit): Boolean {
        if (!::p.isInitialized || busy) return false
        val current = code
        var fresh = generateCode()
        while (fresh == current) fresh = generateCode()
        val snap = snapshot()
        val h = snap.hashCode().toString()
        busy = true
        thread {
            val ok = runCatching {
                val envelope = JSONObject(CloudCrypto.encrypt(fresh, snap))
                post("launcher_save", JSONObject().put("p_code", fresh).put("p_data", envelope))
            }.isSuccess
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                busy = false
                if (ok) {
                    lastSaved = System.currentTimeMillis(); lastFailed = 0L
                    p.edit().putString("code", fresh).putString("hash", h)
                        .putLong("saved", lastSaved).putLong("failed", 0L).putInt("encV", CloudCrypto.VERSION).apply()
                } else {
                    lastFailed = System.currentTimeMillis()
                    p.edit().putLong("failed", lastFailed).apply()
                }
                done(ok)
            }
        }
        return true
    }

    /**
     * Fetches and decrypts the backup for a code. Calls back with the snapshot
     * and a null error on success, or null and a Hebrew error message.
     * Backups made before stage 3b (plain-text snapshot) still restore; the
     * next backup after that is encrypted. A wrong code or damaged data
     * fails here, before anything on the phone is touched.
     */
    fun load(code: String, done: (JSONObject?, String?) -> Unit) {
        val myCode = code.trim().uppercase()
        thread {
            var err: String? = null
            val j = runCatching {
                fun fetch(pCode: String): JSONObject? {
                    val t = post("launcher_load", JSONObject().put("p_code", pCode))
                    return if (t.isBlank() || t == "null") null else JSONObject(t).optJSONObject("data")
                }
                // A code typed without hyphens/spaces names the same backup;
                // retry with the canonical hyphenated form the row was saved
                // under, so restore does not depend on typing form.
                var data = fetch(myCode)
                val hyphenated = CloudCrypto.hyphenatedCode(myCode)
                if (data == null && hyphenated != myCode) data = fetch(hyphenated)
                when {
                    data == null -> { err = "לא נמצא גיבוי לקוד הזה"; null }
                    CloudCrypto.isEnvelope(data.toString()) -> {
                        val plain = runCatching { CloudCrypto.decrypt(myCode, data.toString()) }.getOrNull()
                        if (plain == null) { err = "הקוד שגוי או שהגיבוי פגום – הסידור לא שונה"; null }
                        else runCatching { JSONObject(plain) }.getOrElse {
                            err = "הגיבוי פגום – הסידור לא שונה"; null
                        }
                    }
                    else -> data   // old plain-text backup, from before encryption
                }
            }.getOrElse { if (err == null) err = "השחזור נכשל – בדוק חיבור ואת הקוד"; null }
            android.os.Handler(android.os.Looper.getMainLooper()).post { done(j, err) }
        }
    }
}

/** Notes whether a gesture started on a widget (then the page stays still and the widget can scroll its list) */
suspend fun PointerInputScope.widgetTouch() {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        Ui.touchWidget = Ui.screen == Screen.HOME && Ui.resizing == 0 && Drag.widgetRects.values.any { it.contains(down.position) }
        if (!Ui.touchWidget) return@awaitEachGesture
        while (true) {
            val ev = awaitPointerEvent(PointerEventPass.Initial)
            if (ev.changes.none { it.pressed }) break
        }
        Ui.touchWidget = false
    }
}

// ───────────────────────── crash log (so a crash can be sent and fixed) ─────────────────────────

object CrashLog {
    private var file: java.io.File? = null
    private var ver = ""
    fun install(c: Context) {
        val f = java.io.File(c.filesDir, "last-crash.txt"); file = f
        ver = runCatching { c.packageManager.getPackageInfo(c.packageName, 0).versionName }.getOrNull() ?: ""
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        if (prev is Handler) return
        Thread.setDefaultUncaughtExceptionHandler(Handler(f, prev))
    }
    private class Handler(val f: java.io.File, val prev: Thread.UncaughtExceptionHandler?) : Thread.UncaughtExceptionHandler {
        override fun uncaughtException(t: Thread, e: Throwable) {
            runCatching {
                val time = android.text.format.DateFormat.format("dd.MM.yyyy HH:mm:ss", System.currentTimeMillis())
                f.writeText("הבית שלי $ver · $time\n" + android.util.Log.getStackTraceString(e))
            }
            prev?.uncaughtException(t, e)
        }
    }
    fun text(): String? = file?.takeIf { it.exists() }?.readText()
    fun clear() { file?.delete() }
}

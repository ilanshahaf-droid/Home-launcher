package com.ilan.homelauncher

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.json.JSONObject

data class FontChoice(val name: String, val family: FontFamily)

/** All the design settings ("עיצוב"), kept apart from the layout so they can be reset on their own */
object Look {
    private lateinit var p: SharedPreferences

    // ---------- choices ----------
    @OptIn(ExperimentalTextApi::class)
    private fun variable(res: Int) = FontFamily(listOf(300, 400, 500, 600, 700).map { w ->
        Font(res, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))
    })
    val fonts = listOf(
        FontChoice("ברירת מחדל", FontFamily.Default),
        FontChoice("היבו", variable(R.font.heebo)),
        FontChoice("רוביק", variable(R.font.rubik)),
        FontChoice("אסיסטנט", variable(R.font.assistant)),
        FontChoice("ורלה עגול", FontFamily(Font(R.font.varela_round))),
        FontChoice("סקולר", FontFamily(Font(R.font.secular_one))),
        FontChoice("סואץ", FontFamily(Font(R.font.suez_one))),
        FontChoice("פרנק רוהל", variable(R.font.frank_ruhl)),
    )
    val accents = listOf(0xFF14B8A6, 0xFF6366F1, 0xFF3B82F6, 0xFFEC4899, 0xFFF97316, 0xFFEAB308, 0xFF22C55E, 0xFFA855F7, 0xFFEF4444, 0xFF94A3B8)
    val solids = listOf(0xFF0B1220, 0xFF111827, 0xFF1E1B4B, 0xFF0F3D3E, 0xFF3B0A2A, 0xFF1C1917, 0xFF052E16, 0xFF000000)
    val gradients = listOf(
        listOf(0xFF1E3A5F, 0xFF3B2F63, 0xFF0F766E),   // לילה
        listOf(0xFF0F172A, 0xFF1D4ED8, 0xFF06B6D4),   // אוקיינוס
        listOf(0xFF3B0764, 0xFFBE185D, 0xFFF97316),   // שקיעה
        listOf(0xFF052E16, 0xFF15803D, 0xFF65A30D),   // יער
        listOf(0xFF111827, 0xFF374151, 0xFF6B7280),   // גרפיט
        listOf(0xFF2E1065, 0xFF7C3AED, 0xFFDB2777),   // סגול
    )
    val gradientNames = listOf("לילה", "אוקיינוס", "שקיעה", "יער", "גרפיט", "סגול")
    val cardStyles = listOf("זכוכית כהה", "אטום", "בגוון ההדגשה", "שקוף")
    val shapes = listOf("מקורי", "עיגול", "ריבוע מעוגל", "ריבוע רך")

    // ---------- state ----------
    var font by mutableStateOf(0)
    var textScale by mutableStateOf(1f)
    var iconSize by mutableStateOf(54)
    var clockContext by mutableStateOf(false)
    var fillMode by mutableStateOf(1)          // free page height: 0 nothing, 1 spread rows, 2 bigger icons, 3 icons down by the dock
    var gDoubleLock by mutableStateOf(true)      // double tap on an empty spot = screen off
    var gTwoUp by mutableStateOf(true)           // two fingers up = search
    var gTwoDown by mutableStateOf(false)        // two fingers down = notifications
    var gPinch by mutableStateOf(true)           // pinch in = home menu
    var notifPreview by mutableStateOf(true)     // swipe up on an icon with a badge = its latest notification
    var suggest by mutableStateOf(true)          // "recently opened" row in the drawer
    var cloudAuto by mutableStateOf(true)        // automatic cloud backup   // home/work + next meeting line under the clock
    var dockIconSize by mutableStateOf(0)       // 0 = like the page icons
    var shape by mutableStateOf(0)
    var labels by mutableStateOf(true)       // legacy mirror of labelLines > 0
    var labelLines by mutableStateOf(1)      // icon names: 0 none, 1 one line, 2 two lines
    var bgMode by mutableStateOf(0)          // 0 wallpaper, 1 solid, 2 gradient
    var bgDim by mutableStateOf(0.2f)
    var bgSolid by mutableStateOf(0)
    var bgGradient by mutableStateOf(0)
    var cardStyle by mutableStateOf(0)
    var cardAlpha by mutableStateOf(0.7f)
    var corner by mutableStateOf(20)
    var accent by mutableStateOf(0)
    var showClock by mutableStateOf(true)
    var showGreeting by mutableStateOf(true)
    var showModeBar by mutableStateOf(true)
    var showNow by mutableStateOf(true)
    var showSearch by mutableStateOf(true)
    var showDock by mutableStateOf(true)
    var showDots by mutableStateOf(true)
    var showBadges by mutableStateOf(true)
    var haptics by mutableStateOf(true)
    var swipeNotif by mutableStateOf(true)     // swipe down on the home screen = notifications
    var lockLayout by mutableStateOf(false)    // no dragging of icons
    var autoAdd by mutableStateOf(false)       // newly installed apps go onto the home screen
    var folderCols by mutableStateOf(4)
    var badges by mutableStateOf(2)            // 0 none, 1 dot, 2 number (from notifications)
    var singleMode by mutableStateOf(false)    // one screen set, no home / work
    var fixedTop by mutableStateOf(true)       // clock, mode switch and schedule fixed at the top (off = add them as widgets)
    var clockStyle by mutableStateOf(0)        // 0 light, 1 bold serif italic (Samsung-like), 2 bold round
    var folderLook by mutableStateOf(2)        // 0 colored, 1 grey like Samsung, 2 clean glass
    var folderGrid by mutableStateOf(4)
    var navBar by mutableStateOf(0)            // bottom navigation bar: 0 white on the wallpaper, 1 white bar, 2 black bar
    var folderBorder by mutableStateOf(1)      // 0 none, 1 thin, 2 bold
    var folderAlpha by mutableStateOf(-1f)     // -1 = as the style says
    var folderTint by mutableStateOf(0L)       // 0 = as the style says
    var folderShape by mutableStateOf(0)       // 0 rounded, 1 circle, 2 square-ish, 3 like the app icons
    var folderPaged by mutableStateOf(false)   // an open folder: scrolling list, or pages side by side
    var timeBg by mutableStateOf(false)        // background gets darker / warmer towards the evening
    var accentAuto by mutableStateOf(false)    // accent color taken from the wallpaper
    var wallColor by mutableStateOf(0)         // (filled from the wallpaper on resume)
    var clockColor by mutableStateOf(0)
    var autoFit by mutableStateOf(true)        // shrink icons only when a page would not fit        // 0 white, 1 soft see-through, 2 accent / wallpaper color        // apps shown on a folder icon: 4 (2×2) or 9 (3×3)

    fun init(c: Context) {
        p = c.applicationContext.getSharedPreferences("look", Context.MODE_PRIVATE)
        load(JSONObject(p.getString("all", "{}") ?: "{}"))
    }

    fun toJson(): JSONObject = JSONObject()
        .put("font", font).put("textScale", textScale.toDouble()).put("iconSize", iconSize).put("dockIconSize", dockIconSize).put("clockContext", clockContext).put("fillMode", fillMode)
        .put("gDoubleLock", gDoubleLock).put("gTwoUp", gTwoUp).put("gTwoDown", gTwoDown).put("gPinch", gPinch)
        .put("notifPreview", notifPreview).put("suggest", suggest).put("cloudAuto", cloudAuto).put("shape", shape).put("labels", labelLines > 0).put("labelLines", labelLines)
        .put("bgMode", bgMode).put("bgDim", bgDim.toDouble()).put("bgSolid", bgSolid).put("bgGradient", bgGradient)
        .put("cardStyle", cardStyle).put("cardAlpha", cardAlpha.toDouble()).put("corner", corner).put("accent", accent)
        .put("showClock", showClock).put("showGreeting", showGreeting).put("showModeBar", showModeBar).put("showNow", showNow)
        .put("showSearch", showSearch).put("showDock", showDock).put("showDots", showDots).put("showBadges", showBadges)
        .put("haptics", haptics).put("swipeNotif", swipeNotif).put("lockLayout", lockLayout).put("autoAdd", autoAdd).put("folderCols", folderCols)
        .put("badges", badges).put("singleMode", singleMode).put("fixedTop", fixedTop).put("clockStyle", clockStyle)
        .put("folderLook", folderLook).put("folderGrid", folderGrid).put("navBar", navBar)
        .put("folderBorder", folderBorder).put("folderAlpha", folderAlpha.toDouble()).put("folderTint", folderTint)
        .put("folderShape", folderShape).put("folderPaged", folderPaged)
        .put("timeBg", timeBg).put("accentAuto", accentAuto).put("clockColor", clockColor).put("autoFit", autoFit)

    fun load(j: JSONObject) {
        font = j.optInt("font", 0).coerceIn(0, fonts.size - 1)
        textScale = j.optDouble("textScale", 1.0).toFloat().coerceIn(0.8f, 1.4f)
        iconSize = j.optInt("iconSize", 54).coerceIn(40, 80)
        clockContext = j.optBoolean("clockContext", false); fillMode = j.optInt("fillMode", if (j.optBoolean("spreadRows", true)) 1 else 0).coerceIn(0, 3)
        gDoubleLock = j.optBoolean("gDoubleLock", true); gTwoUp = j.optBoolean("gTwoUp", true)
        gTwoDown = j.optBoolean("gTwoDown", false); gPinch = j.optBoolean("gPinch", true)
        notifPreview = j.optBoolean("notifPreview", true); suggest = j.optBoolean("suggest", true); cloudAuto = j.optBoolean("cloudAuto", true)
        dockIconSize = j.optInt("dockIconSize", 0).let { if (it == 0) 0 else it.coerceIn(36, 80) }
        shape = j.optInt("shape", 0).coerceIn(0, shapes.size - 1)
        labelLines = if (j.has("labelLines")) j.optInt("labelLines", 1).coerceIn(0, 2) else if (j.optBoolean("labels", true)) 1 else 0
        labels = labelLines > 0
        bgMode = j.optInt("bgMode", 0).coerceIn(0, 2)
        bgDim = j.optDouble("bgDim", 0.2).toFloat().coerceIn(0f, 0.85f)
        bgSolid = j.optInt("bgSolid", 0).coerceIn(0, solids.size - 1)
        bgGradient = j.optInt("bgGradient", 0).coerceIn(0, gradients.size - 1)
        cardStyle = j.optInt("cardStyle", 0).coerceIn(0, cardStyles.size - 1)
        cardAlpha = j.optDouble("cardAlpha", 0.7).toFloat().coerceIn(0.15f, 1f)
        corner = j.optInt("corner", 20).coerceIn(0, 36)
        accent = j.optInt("accent", 0).coerceIn(0, accents.size - 1)
        showClock = j.optBoolean("showClock", true); showGreeting = j.optBoolean("showGreeting", true)
        showModeBar = j.optBoolean("showModeBar", true); showNow = j.optBoolean("showNow", true)
        showSearch = j.optBoolean("showSearch", true); showDock = j.optBoolean("showDock", true)
        showDots = j.optBoolean("showDots", true); showBadges = j.optBoolean("showBadges", true)
        haptics = j.optBoolean("haptics", true)
        swipeNotif = j.optBoolean("swipeNotif", true); lockLayout = j.optBoolean("lockLayout", false)
        autoAdd = j.optBoolean("autoAdd", false); folderCols = j.optInt("folderCols", 4).coerceIn(3, 5)
        badges = j.optInt("badges", 2).coerceIn(0, 2); singleMode = j.optBoolean("singleMode", false)
        fixedTop = j.optBoolean("fixedTop", true); clockStyle = j.optInt("clockStyle", 0).coerceIn(0, 2)
        navBar = j.optInt("navBar", 0).coerceIn(0, 2)
        folderLook = j.optInt("folderLook", 2).coerceIn(0, 2); folderGrid = if (j.optInt("folderGrid", 4) == 9) 9 else 4
        folderBorder = j.optInt("folderBorder", if (folderLook == 2) 1 else 0).coerceIn(0, 2)
        folderAlpha = j.optDouble("folderAlpha", -1.0).toFloat(); folderTint = j.optLong("folderTint", 0L)
        folderShape = j.optInt("folderShape", 0).coerceIn(0, 3); folderPaged = j.optBoolean("folderPaged", false)
        timeBg = j.optBoolean("timeBg", false); accentAuto = j.optBoolean("accentAuto", false); clockColor = j.optInt("clockColor", 0).coerceIn(0, 2)
        autoFit = j.optBoolean("autoFit", true)
    }

    fun save() { p.edit().putString("all", toJson().toString()).apply() }
    /** Saved right now (not in the background); true if it really is in storage */
    fun saveNow(): Boolean {
        val j = toJson().toString()
        p.edit().putString("all", j).commit()
        return p.getString("all", "") == j
    }
    private const val SAMSUNG = """{"fixedTop":false,"clockStyle":1,"folderLook":2,"folderGrid":4,"badges":2,"iconSize":60,"bgMode":0,"bgDim":0.0,"cardStyle":3,"labels":true,"showSearch":false,"showDots":true,"folderCols":4}"""
    fun reset() { mark(force = true); load(JSONObject()); save() }

    // ---- undo for design changes ----
    val undoStack = androidx.compose.runtime.mutableStateListOf<String>()
    private var lastMark = 0L
    /** Remembers the look before a change (a slider drag counts as one change) */
    fun mark(force: Boolean = false) {
        val now = System.currentTimeMillis()
        val cur = toJson().toString()
        if (!force && now - lastMark < 900) { lastMark = now; return }
        lastMark = now
        if (undoStack.lastOrNull() != cur) undoStack.add(cur)
        while (undoStack.size > 30) undoStack.removeAt(0)
    }
    fun undo(): Boolean {
        val prev = undoStack.removeLastOrNull() ?: return false
        load(JSONObject(prev)); save(); lastMark = 0L
        return true
    }

    /** Ready-made looks */
    val presets = listOf(
        "כמו בסמסונג" to { load(JSONObject(SAMSUNG)); save() },
        "קלאסי" to { reset() },
        "לילה" to { reset(); bgMode = 2; bgGradient = 0; accent = 1; font = 1; save() },
        "אוקיינוס" to { reset(); bgMode = 2; bgGradient = 1; accent = 2; font = 3; corner = 28; save() },
        "שקיעה" to { reset(); bgMode = 2; bgGradient = 2; accent = 4; font = 2; cardStyle = 2; save() },
        "מינימלי" to { reset(); cardStyle = 3; labels = false; labelLines = 0; showGreeting = false; showNow = false; shape = 1; font = 1; save() },
        "גדול וברור" to { reset(); textScale = 1.25f; iconSize = 64; cardAlpha = 0.85f; font = 3; save() },
    )

    // ---------- derived values used by the UI ----------
    val family get() = fonts[font].family
    val accentColor get() = if (accentAuto && wallColor != 0) Color(wallColor) else Color(accents[accent])

    /** Reads the wallpaper's main color (for "accent from the wallpaper"); made light enough to show on dark glass */
    fun readWallpaper(c: Context) {
        val col = runCatching {
            android.app.WallpaperManager.getInstance(c).getWallpaperColors(android.app.WallpaperManager.FLAG_SYSTEM)?.primaryColor?.toArgb()
        }.getOrNull() ?: return
        val hsv = FloatArray(3); android.graphics.Color.colorToHSV(col, hsv)
        hsv[1] = hsv[1].coerceAtLeast(0.35f); hsv[2] = hsv[2].coerceAtLeast(0.75f)
        wallColor = android.graphics.Color.HSVToColor(hsv)
    }

    /** Extra shade over the background by the time of day (when "רקע לפי שעה" is on) */
    fun timeShade(now: Long): Color {
        if (!timeBg) return Color.Transparent
        val h = java.util.Calendar.getInstance().apply { timeInMillis = now }.get(java.util.Calendar.HOUR_OF_DAY)
        return when (h) {
            in 6..16 -> Color.Transparent
            in 17..18 -> Color(0x261A0E00)      // golden hour: a little warm
            in 19..21 -> Color(0x4D140A00)      // evening: warmer and darker
            else -> Color(0x80000008)           // night: dark
        }
    }
    val radius: Dp get() = corner.dp
    val cardShape get() = RoundedCornerShape(corner.dp)
    fun cardColor(extra: Float = 0f): Color = when (cardStyle) {
        1 -> Color(0xFF151C2A).copy(alpha = (cardAlpha + 0.25f + extra).coerceAtMost(1f))
        2 -> lerpColor(Color(0xFF0B1220), accentColor, 0.28f).copy(alpha = (cardAlpha + extra).coerceAtMost(1f))
        3 -> Color(0xFF000000).copy(alpha = (0.08f + extra).coerceAtMost(1f))
        else -> Color(0xFF101826).copy(alpha = (cardAlpha + extra).coerceAtMost(1f))
    }
    fun iconShape(size: Dp): Shape = when (shape) {
        1 -> CircleShape
        2 -> RoundedCornerShape(size * 0.24f)
        3 -> RoundedCornerShape(size * 0.38f)
        else -> RectangleShape
    }
    fun background(): Brush = when (bgMode) {
        1 -> Brush.verticalGradient(listOf(Color(solids[bgSolid]), Color(solids[bgSolid])))
        2 -> Brush.linearGradient(gradients[bgGradient].map { Color(it) })
        else -> Brush.verticalGradient(listOf(Color.Black.copy(alpha = bgDim), Color.Black.copy(alpha = bgDim)))
    }

    private fun lerpColor(a: Color, b: Color, t: Float) =
        Color(a.red + (b.red - a.red) * t, a.green + (b.green - a.green) * t, a.blue + (b.blue - a.blue) * t, 1f)
}

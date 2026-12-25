package com.ilan.homelauncher

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** "עיצוב" – everything about how the home screen looks. Every change applies at once. */
@Composable
fun DesignScreen() {
    fun ch(f: () -> Unit) { Look.mark(); f(); Look.save() }
    var askPreset by remember { mutableStateOf(-1) }     // -2 = full reset
    if (askPreset != -1) androidx.compose.material3.AlertDialog(onDismissRequest = { askPreset = -1 }, containerColor = Color(0xFF172033),
        title = { Text(if (askPreset == -2) "לאפס את כל העיצוב?" else "להחליף לערכה \"${Look.presets[askPreset].first}\"?") },
        text = { Text("כל הגדרות העיצוב יוחלפו. אפשר לחזור אחורה בכפתור \"↶ ביטול\".") },
        confirmButton = { androidx.compose.material3.TextButton(onClick = {
            Look.mark(force = true)
            if (askPreset == -2) Look.reset() else Look.presets[askPreset].second()
            askPreset = -1
        }) { Text("כן") } },
        dismissButton = { androidx.compose.material3.TextButton(onClick = { askPreset = -1 }) { Text("ביטול") } })
    Column(Modifier.fillMaxSize().background(GlassStrong).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("🎨 עיצוב", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f).padding(start = 6.dp))
            val ctxS = androidx.compose.ui.platform.LocalContext.current
            if (Look.undoStack.isNotEmpty()) {
                Pill("↶ ביטול", bg = Color(0x33FFFFFF)) { Look.undo() }
                Spacer(Modifier.width(8.dp))
            }
            Pill("סיום ✓", bg = Look.accentColor) {
                val ok = Look.saveNow() && Store.saveNow()
                Apps.toast(ctxS, if (ok) "השינויים נשמרו ✓" else "השמירה נכשלה – נסה שוב"); if (ok) Ui.home()
            }
            Spacer(Modifier.width(8.dp))
            RoundBtn(Icons.Default.Close, "סגירה") { Look.saveNow(); Ui.home() }
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp)) {
            Preview()

            SectionTitle("ערכות מוכנות")
            // a ready-made look replaces everything, so it asks first (a stray tap while scrolling used to wipe the design)
            Chips(Look.presets.map { it.first }, -1) { askPreset = it }

            SectionTitle("גופן")
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Look.fonts.forEachIndexed { i, f ->
                    Column(Modifier.clip(RoundedCornerShape(14.dp)).background(if (Look.font == i) Look.accentColor else Color(0x22FFFFFF))
                        .clickable { ch { Look.font = i } }.padding(horizontal = 14.dp, vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("אבג 123", color = Color.White, fontSize = 20.sp, style = LocalTextStyle.current.copy(fontFamily = f.family))
                        Text(f.name, color = Color.White, fontSize = 13.sp, style = LocalTextStyle.current.copy(fontFamily = f.family))
                    }
                }
            }
            SliderRow("גודל טקסט", "${(Look.textScale * 100).toInt()}%", Look.textScale, 0.8f..1.4f) { ch { Look.textScale = it } }

            SectionTitle("סמלים")
            SliderRow("גודל סמלים בדף", "${Look.iconSize}", Look.iconSize.toFloat(), 40f..80f) { ch { Look.iconSize = it.toInt() } }
            val dk = if (Look.dockIconSize > 0) Look.dockIconSize else Look.iconSize
            SliderRow("גודל סמלים בסרגל התחתון", "$dk", dk.toFloat(), 36f..80f) { ch { Look.dockIconSize = it.toInt() } }
            Toggle("הקטנה אוטומטית רק כשדף לא נכנס במסך", Look.autoFit) { ch { Look.autoFit = it } }
            Text("שטח פנוי בדף", color = Soft, fontSize = 13.sp)
            Chips(listOf("ללא", "ריווח בין השורות", "הגדלת הסמלים", "סמלים למטה"), Look.fillMode) { ch { Look.fillMode = it } }
            Text("צורה", color = Color.White, fontSize = 14.sp)
            Chips(Look.shapes, Look.shape) { ch { Look.shape = it } }
            Text("אפליקציות בשורה", color = Color.White, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp))
            Chips(listOf("3", "4", "5", "6"), Store.cols - 3) { Store.cols = it + 3; Store.save() }
            Text("שורות בדף", color = Color.White, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp))
            Chips(listOf("אוטומטי", "4", "5", "6", "7"), if (Store.rows == 0) 0 else Store.rows - 3) { Store.rows = if (it == 0) 0 else it + 3; Store.save() }
            Text("שמות מתחת לסמלים", color = Color.White, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp))
            Chips(listOf("בלי שמות", "שורה אחת", "שתי שורות"), Look.labelLines) { ch { Look.labelLines = it; Look.labels = it > 0 } }
            Toggle("נקודת עדכון על האפליקציות שלי", Look.showBadges) { ch { Look.showBadges = it } }

            SectionTitle("רקע")
            Chips(listOf("הטפט של הטלפון", "צבע אחיד", "מעבר צבעים"), Look.bgMode) { ch { Look.bgMode = it } }
            when (Look.bgMode) {
                0 -> SliderRow("החשכת הטפט", "${(Look.bgDim * 100).toInt()}%", Look.bgDim, 0f..0.85f) { ch { Look.bgDim = it } }
                1 -> Swatches(Look.solids.map { Brush.linearGradient(listOf(Color(it), Color(it))) }, Look.bgSolid) { ch { Look.bgSolid = it } }
                else -> {
                    Swatches(Look.gradients.map { g -> Brush.linearGradient(g.map { Color(it) }) }, Look.bgGradient) { ch { Look.bgGradient = it } }
                    Text(Look.gradientNames[Look.bgGradient], color = Soft, fontSize = 13.sp)
                }
            }

            Toggle("רקע לפי שעה (חם בערב, כהה בלילה)", Look.timeBg) { ch { Look.timeBg = it } }

            SectionTitle("כרטיסים ושדות")
            Chips(Look.cardStyles, Look.cardStyle) { ch { Look.cardStyle = it } }
            SliderRow("אטימות", "${(Look.cardAlpha * 100).toInt()}%", Look.cardAlpha, 0.15f..1f) { ch { Look.cardAlpha = it } }
            SliderRow("עיגול פינות", "${Look.corner}", Look.corner.toFloat(), 0f..36f) { ch { Look.corner = it.toInt() } }

            SectionTitle("צבע הדגשה")
            val ctx2 = androidx.compose.ui.platform.LocalContext.current
            Toggle("לפי צבעי הטפט (אוטומטי)", Look.accentAuto) { ch { Look.accentAuto = it; if (it) Look.readWallpaper(ctx2) } }
            Swatches(Look.accents.map { Brush.linearGradient(listOf(Color(it), Color(it))) }, Look.accent) { ch { Look.accent = it } }

            SectionTitle("מסכים")
            Toggle("מצב אחד (בלי בית / עבודה)", Look.singleMode) { ch { Look.singleMode = it } }
            Toggle("שעון, בחירת מצב ולו״ז קבועים למעלה", Look.fixedTop) { ch { Look.fixedTop = it } }
            if (!Look.fixedTop) Text("כבוי: הדפים פנויים כמו בסמסונג. מוסיפים \"שעון\", \"בחירת מצב\" ו\"חלון הלו״ז\" כווידג'טים לאיזה דף שרוצים.",
                color = Soft, fontSize = 13.sp)
            Text("סגנון השעון הגדול", color = Color.White, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp))
            Chips(listOf("דק", "נטוי ומודגש (כמו בסמסונג)", "עבה"), Look.clockStyle) { ch { Look.clockStyle = it } }
            Toggle("שורת בית/עבודה ופגישה הבאה מתחת לשעון", Look.clockContext) { ch { Look.clockContext = it } }
            Text("צבע השעון", color = Color.White, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp))
            Chips(listOf("לבן", "שקוף ועדין (מתמזג ברקע)", "בצבע ההדגשה"), Look.clockColor) { ch { Look.clockColor = it } }

            SectionTitle("פס הניווט התחתון")
            val actN = androidx.compose.ui.platform.LocalContext.current as? MainActivity
            Chips(listOf("לבן על הטפט", "פס לבן", "פס שחור"), Look.navBar) { ch { Look.navBar = it }; actN?.applyBars() }

            SectionTitle("מספרים על הסמלים")
            Chips(listOf("בלי", "נקודה", "מספר"), Look.badges) { ch { Look.badges = it } }
            val ctx = androidx.compose.ui.platform.LocalContext.current
            if (Look.badges > 0 && !Badges.enabled(ctx)) Pill("צריך לאשר גישה להתראות – הקש כאן", Modifier.fillMaxWidth(),
                bg = Color(0x55F97316)) { Badges.openSettings(ctx) }

            SectionTitle("תיקיות")
            Chips(listOf("צבעוניות", "אפורות כמו בסמסונג", "זכוכית נקייה"), Look.folderLook) { ch { Look.folderLook = it } }
            Chips(listOf("תצוגה 2×2", "תצוגה 3×3"), if (Look.folderGrid == 9) 1 else 0) { ch { Look.folderGrid = if (it == 1) 9 else 4 } }
            Text("צורה", color = Color.White, fontSize = 14.sp)
            Chips(listOf("מעוגלת", "עיגול", "ריבוע", "כמו הסמלים"), Look.folderShape) { ch { Look.folderShape = it } }
            Text("מסגרת", color = Color.White, fontSize = 14.sp)
            Chips(listOf("בלי", "דקה", "בולטת"), Look.folderBorder) { ch { Look.folderBorder = it } }
            val fa = if (Look.folderAlpha >= 0f) Look.folderAlpha else -1f
            SliderRow("שקיפות", if (fa < 0f) "לפי הסגנון" else "${(fa * 100).toInt()}%", if (fa < 0f) 0.4f else fa, 0.05f..1f) { ch { Look.folderAlpha = it } }
            Text("גוון", color = Color.White, fontSize = 14.sp)
            val tints = listOf(0L, 0xFFFFFFFF, 0xFFB9BCC2, 0xFF1F2937, 0xFF6366F1, 0xFF3B82F6, 0xFF14B8A6, 0xFF22C55E, 0xFFEAB308, 0xFFF97316, 0xFFEC4899)
            Swatches(tints.map { if (it == 0L) Brush.linearGradient(listOf(Color(0xFF888888), Color(0xFF333333))) else SolidColor(Color(it)) },
                tints.indexOf(Look.folderTint).coerceAtLeast(0)) { ch { Look.folderTint = tints[it] } }
            Text("תיקייה פתוחה", color = Color.White, fontSize = 14.sp)
            Chips(listOf("רשימה נגללת", "עמודים (החלקה לצדדים)"), if (Look.folderPaged) 1 else 0) { ch { Look.folderPaged = it == 1 } }
            Pill("איפוס סגנון התיקיות", bg = Color(0x1FFFFFFF)) { ch { Look.folderBorder = if (Look.folderLook == 2) 1 else 0; Look.folderAlpha = -1f; Look.folderTint = 0L; Look.folderShape = 0 } }

            SectionTitle("פריסה והתנהגות")
            Text("אפליקציות בשורה בתיקייה", color = Color.White, fontSize = 14.sp)
            Chips(listOf("3", "4", "5"), Look.folderCols - 3) { ch { Look.folderCols = it + 3 } }
            Toggle("נעילת פריסה (בלי גרירת סמלים)", Look.lockLayout) { ch { Look.lockLayout = it } }
            Toggle("החלקה למטה פותחת את ההתראות", Look.swipeNotif) { ch { Look.swipeNotif = it } }
            Toggle("אפליקציות חדשות נוספות למסך הבית", Look.autoAdd) { ch { Look.autoAdd = it } }

            SectionTitle("מה מוצג במסך")
            Toggle("שעון", Look.showClock) { ch { Look.showClock = it } }
            Toggle("תאריך וברכה", Look.showGreeting) { ch { Look.showGreeting = it } }
            Toggle("שורת \"עכשיו / בעוד\"", Look.showNow) { ch { Look.showNow = it } }
            Toggle("בחירת מצב (בית / עבודה / נהיגה)", Look.showModeBar) { ch { Look.showModeBar = it } }
            Toggle("חלון הלו״ז – מסך הבית", Store.showCal[Mode.HOME] != false) { Store.setShowCal(Mode.HOME, it) }
            Toggle("חלון הלו״ז – מסך העבודה", Store.showCal[Mode.WORK] != false) { Store.setShowCal(Mode.WORK, it) }
            Toggle("שורת החיפוש", Look.showSearch) { ch { Look.showSearch = it } }
            Toggle("הסרגל התחתון", Look.showDock) { ch { Look.showDock = it } }
            Toggle("נקודות הדפים", Look.showDots) { ch { Look.showDots = it } }
            Toggle("רטט בגרירה ובלחיצה ארוכה", Look.haptics) { ch { Look.haptics = it } }

            Spacer(Modifier.height(16.dp))
            Pill("איפוס העיצוב לברירת המחדל", Modifier.fillMaxWidth(), bg = Color(0x55DC2626)) { askPreset = -2 }
            Spacer(Modifier.height(30.dp))
        }
    }
}

/**
 * A live mini home screen (proposal 8): the real clock in the chosen style,
 * the mode bar, a card with icons from the main page (folder and badge
 * included when there are any), the search row and the dock. Display only —
 * nothing here is tappable and no data changes.
 */
@Composable
private fun Preview() {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            kotlinx.coroutines.delay(1000L * (60 - (now / 1000 % 60)))
        }
    }
    val mode = Store.mode(now)
    val pageApps = Store.pagesOf(mode).getOrNull(Store.mainOf(mode))?.apps
        ?.filter { !Store.isGap(it) && Apps.tile(it) != null } ?: emptyList()
    // one folder first (so folder look is visible), then the rest of the row
    val cols = Store.cols.coerceIn(3, 6)
    val rowKeys = (pageApps.filter { it.startsWith("folder:") }.take(1) +
        pageApps.filter { !it.startsWith("folder:") }).take(cols)
    val dockKeys = Store.dock.filter { Apps.tile(it) != null }
    val clockStyle = when (Look.clockStyle) {
        1 -> LocalTextStyle.current.copy(fontFamily = FontFamily.Serif, fontStyle = FontStyle.Italic, fontWeight = FontWeight.Bold)
        2 -> LocalTextStyle.current.copy(fontWeight = FontWeight.Bold)
        else -> LocalTextStyle.current.copy(fontWeight = FontWeight.Light)
    }.copy(shadow = textShadow)
    val clockCol = when (Look.clockColor) { 1 -> Color.White.copy(alpha = 0.72f); 2 -> Look.accentColor; else -> Color.White }
    val fmt = java.text.SimpleDateFormat("HH:mm", java.util.Locale("he"))
    val dateFmt = java.text.SimpleDateFormat("EEEE, d בMMMM", java.util.Locale("he"))
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp))
        .background(if (Look.bgMode == 0) Brush.linearGradient(listOf(Color(0xFF334155), Color(0xFF1E293B))) else Look.background())
        .semantics(mergeDescendants = true) { contentDescription = "תצוגה מקדימה של מסך הבית" }) {
        if (Look.bgMode == 0) Box(Modifier.matchParentSize().background(Look.background()))
        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            if (Look.showClock) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(fmt.format(java.util.Date(now)), color = clockCol, fontSize = 40.sp, style = clockStyle, maxLines = 1)
                    if (Look.showGreeting) Text("  " + dateFmt.format(java.util.Date(now)), color = Soft, fontSize = 13.sp,
                        style = LocalTextStyle.current.copy(shadow = textShadow), modifier = Modifier.padding(bottom = 8.dp))
                }
            }
            if (Look.showModeBar && !Look.singleMode) {
                Row(Modifier.fillMaxWidth().padding(top = 8.dp).clip(Look.cardShape).background(Glass).padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf("🏠  בית" to (mode == Mode.HOME), "💼  עבודה" to (mode == Mode.WORK), "🚗  נהיגה" to false)
                        .forEach { (label, on) ->
                            Box(Modifier.weight(1f).clip(RoundedCornerShape(20.dp))
                                .background(if (on) Look.accentColor else Color.Transparent).padding(vertical = 7.dp),
                                contentAlignment = Alignment.Center) {
                                Text(label, color = Color.White, fontSize = 13.sp,
                                    fontWeight = if (on) FontWeight.Bold else FontWeight.Normal)
                            }
                        }
                }
            }
            if (rowKeys.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(top = 10.dp).clip(Look.cardShape)
                .background(Glass).padding(horizontal = 6.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceEvenly) {
                rowKeys.forEach {
                    AppIcon(it, size = (Look.iconSize * 0.62f).dp, label = Look.labelLines > 0, interactive = false, a11y = false)
                }
            }
            if (Look.showDots) Row(Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.Center) {
                repeat(Store.pagesOf(mode).size.coerceIn(1, 8)) { i ->
                    Box(Modifier.padding(horizontal = 3.dp).size(if (i == Store.mainOf(mode)) 8.dp else 6.dp)
                        .clip(CircleShape).background(if (i == Store.mainOf(mode)) Color.White else Color(0x80FFFFFF)))
                }
            }
            if (Look.showSearch) Row(Modifier.fillMaxWidth().padding(top = 8.dp).clip(Look.cardShape)
                .background(Glass).padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text("🔍  חיפוש אפליקציות ואנשי קשר", color = Soft, fontSize = 13.sp)
            }
            if (Look.showDock && dockKeys.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(top = 8.dp)
                .clip(Look.cardShape).background(Glass).padding(horizontal = 6.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceEvenly) {
                dockKeys.forEach {
                    AppIcon(it, size = ((if (Look.dockIconSize > 0) Look.dockIconSize else Look.iconSize) * 0.62f).dp,
                        label = false, interactive = false, a11y = false)
                }
            }
        }
    }
}

@Composable
private fun Chips(items: List<String>, sel: Int, onPick: (Int) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEachIndexed { i, s -> Pill(s, bg = if (i == sel) Look.accentColor else Color(0x22FFFFFF)) { onPick(i) } }
    }
}

@Composable
private fun Swatches(brushes: List<Brush>, sel: Int, onPick: (Int) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        brushes.forEachIndexed { i, b ->
            // 38dp dot, 48dp touch area overflowing into the 10dp gap (pitch is exactly 48)
            Box(Modifier.size(38.dp), contentAlignment = Alignment.Center) {
                Box(Modifier.requiredSize(48.dp).clip(CircleShape)
                    .semantics(mergeDescendants = true) {
                        contentDescription = "בחירת צבע"
                        if (i == sel) stateDescription = "נבחר"
                    }.clickable { onPick(i) }, contentAlignment = Alignment.Center) {
                    Box(Modifier.size(38.dp).clip(CircleShape).background(b)
                        .border(if (i == sel) 3.dp else 1.dp, if (i == sel) Color.White else Color(0x44FFFFFF), CircleShape))
                }
            }
        }
    }
}

@Composable
private fun SliderRow(label: String, value: String, v: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 4.dp)) {
        Row { Text(label, color = Color.White, fontSize = 14.sp, modifier = Modifier.weight(1f)); Text(value, color = Soft, fontSize = 13.sp) }
        Slider(value = v, onValueChange = onChange, valueRange = range)
    }
}

@Composable
private fun Toggle(label: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Color.White, fontSize = 15.sp, modifier = Modifier.weight(1f))
        Switch(checked = on, onCheckedChange = onChange)
    }
}

@Suppress("unused") private val keepW = Modifier.width(1.dp)

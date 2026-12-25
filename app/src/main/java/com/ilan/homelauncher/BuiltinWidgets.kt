package com.ilan.homelauncher

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Environment
import android.os.StatFs
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** The launcher's own widgets */
@Composable
fun BuiltinWidget(w: WidgetRef) {
    when (w.kind) {
        "clock" -> ClockWidget(w.h)
        "modes" -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { ModeBar(Store.mode()) }
        "schedule" -> Box(Modifier.fillMaxSize()) { CalendarCard(System.currentTimeMillis()) }
        "agenda" -> AgendaWidget()
        "battery" -> BatteryWidget()
        "note" -> NoteWidget(w.id)
        else -> Text("ווידג'ט לא מוכר", color = Soft)
    }
}

private val heb = Locale("he")

/** Big clock; style from the design settings (1 = bold serif italic like the Samsung clock) */
@Composable
private fun ClockWidget(h: Int) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(1000L * (60 - (now / 1000 % 60))) } }
    val c = LocalContext.current
    val big = (h * 0.56f).coerceIn(40f, 150f)
    val style = when (Look.clockStyle) {
        1 -> LocalTextStyle.current.copy(fontFamily = FontFamily.Serif, fontStyle = FontStyle.Italic, fontWeight = FontWeight.Bold)
        2 -> LocalTextStyle.current.copy(fontWeight = FontWeight.Bold)
        else -> LocalTextStyle.current.copy(fontWeight = FontWeight.Light)
    }.copy(shadow = textShadow)
    Column(Modifier.fillMaxSize().clickable {
        runCatching { c.startActivity(Intent(android.provider.AlarmClock.ACTION_SHOW_ALARMS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }, verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        val clockCol = when (Look.clockColor) { 1 -> Color.White.copy(alpha = 0.72f); 2 -> Look.accentColor; else -> Color.White }
        Text(SimpleDateFormat("HH:mm", heb).format(Date(now)), color = clockCol, fontSize = big.sp,
            style = if (Look.clockColor == 1) style.copy(shadow = androidx.compose.ui.graphics.Shadow(Color(0x55000000), blurRadius = 24f)) else style, maxLines = 1)
        Text(SimpleDateFormat("EEEE, d MMMM", heb).format(Date(now)), color = Color(0xDDFFFFFF), fontSize = (big * 0.3f).coerceIn(14f, 34f).sp,
            style = LocalTextStyle.current.copy(shadow = textShadow, letterSpacing = 2.sp))
        if (Look.clockContext) ContextLine(now)
    }
}

/**
 * Under the big clock: where you are in the day — "💼 עבודה · מערך הפרחים עד 18:00 · הבא: ועדה 13:00".
 * Tap = switch home / work (until the end of the day).
 */
@Composable
private fun ContextLine(now: Long) {
    val c = LocalContext.current
    val next by produceState<Ev?>(null, now / 300_000L, Ui.resumed) {
        value = withContext(Dispatchers.IO) { Data.events(c, max = 6, days = 1).firstOrNull { !it.allDay && it.end > System.currentTimeMillis() } }
    }
    val mode = Store.mode(now)
    val parts = mutableListOf<String>()
    if (!Look.singleMode) {
        val rule = Store.activeRule(now)
        parts += if (mode == Mode.WORK) "💼 " + (rule?.let { "${it.label} עד %02d:%02d".format(it.to / 60, it.to % 60) } ?: "עבודה") else "🏠 בית"
    }
    next?.let { e ->
        val today = java.util.Calendar.getInstance().apply { timeInMillis = now }.get(java.util.Calendar.DAY_OF_YEAR) ==
            java.util.Calendar.getInstance().apply { timeInMillis = e.begin }.get(java.util.Calendar.DAY_OF_YEAR)
        val t = if (e.begin <= now) "עכשיו: " + e.title else (if (today) "" else "מחר ") + SimpleDateFormat("HH:mm", heb).format(Date(e.begin)) + " " + e.title
        parts += t
    }
    if (parts.isEmpty()) return
    Text(parts.joinToString("  ·  "), color = Color.White, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
        style = LocalTextStyle.current.copy(shadow = textShadow),
        modifier = Modifier.padding(top = 8.dp).clip(RoundedCornerShape(16.dp)).background(Color(0x33000000))
            .clickable {
                if (!Look.singleMode) Store.pickMode(if (mode == Mode.WORK) Mode.HOME else Mode.WORK)
                else next?.let { Data.openEvent(c, it) }
            }.padding(horizontal = 12.dp, vertical = 5.dp))
}

@Composable
private fun AgendaWidget() {
    val c = LocalContext.current
    val events by produceState(emptyList<Ev>(), Ui.resumed) { value = withContext(Dispatchers.IO) { Data.events(c, max = 40, days = 14) } }
    val granted = Data.has(c, Manifest.permission.READ_CALENDAR)
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        Ui.resumed++
        if (!ok) Apps.toast(c, "בלי גישה ליומן לא יוצגו אירועים בלו״ז")
    }
    Column(Modifier.fillMaxSize()) {
        Text("הלו״ז · שבועיים קרובים", color = Look.accentColor, fontSize = 13.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.clickable { Data.openCalendar(c) }.padding(bottom = 4.dp))
        if (!granted) Text("הקש כדי לאפשר גישה ליומן", color = Look.accentColor, fontSize = 14.sp,
            modifier = Modifier.clickable {
                // asked before and Android won't show the dialog again -> app settings, like a permanent denial
                val prefs = c.getSharedPreferences("ui", Context.MODE_PRIVATE)
                val act = c as? Activity
                if (prefs.getBoolean("calPermAsked", false) && act != null &&
                    !act.shouldShowRequestPermissionRationale(Manifest.permission.READ_CALENDAR)) {
                    runCatching {
                        c.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            android.net.Uri.parse("package:" + c.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                } else {
                    prefs.edit().putBoolean("calPermAsked", true).apply()
                    perm.launch(Manifest.permission.READ_CALENDAR)
                }
            }.padding(vertical = 12.dp))
        else if (events.isEmpty()) Text("אין אירועים", color = Soft, fontSize = 14.sp)
        val fmt = SimpleDateFormat("EEEE d/M", heb)
        val rows = events.mapIndexed { i, e ->
            val d = fmt.format(Date(e.begin))
            Triple(e, d, i == 0 || d != fmt.format(Date(events[i - 1].begin)))
        }
        LazyColumn(Modifier.fillMaxSize()) {
            items(rows, key = { it.first.id.toString() + "_" + it.first.begin }) { (e, day, first) ->
                Column {
                    if (first) Text(day, color = Soft, fontSize = 13.sp,
                            style = LocalTextStyle.current.copy(shadow = textShadow), modifier = Modifier.padding(top = 6.dp))
                    Row(Modifier.fillMaxWidth().clickable { Data.openEvent(c, e) }.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.width(3.dp).height(22.dp).clip(RoundedCornerShape(2.dp)).background(Look.accentColor))
                        Spacer(Modifier.width(8.dp))
                        Text(if (e.allDay) "כל היום" else SimpleDateFormat("HH:mm", heb).format(Date(e.begin)), color = Soft, fontSize = 13.sp,
                            modifier = Modifier.width(52.dp))
                        Text(e.title, color = Color.White, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
private fun BatteryWidget() {
    val c = LocalContext.current
    val info by produceState(Triple(0, false, 0f), Ui.resumed) {
        while (true) {
            value = withContext(Dispatchers.IO) {
                val b = c.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                val lvl = b?.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) ?: 0
                val scale = b?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
                val plugged = (b?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
                val st = StatFs(Environment.getDataDirectory().path)
                val free = st.availableBytes.toFloat() / st.totalBytes
                Triple(lvl * 100 / scale.coerceAtLeast(1), plugged, free)
            }
            delay(60_000)
        }
    }
    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Meter("סוללה" + if (info.second) " ⚡" else "", info.first / 100f, "${info.first}%", Modifier.weight(1f),
            "סוללה ${info.first}%" + (if (info.second) ", נטענת" else "") + ", הקש להגדרות סוללה") {
            openSysSettings(c, Intent.ACTION_POWER_USAGE_SUMMARY)
        }
        Meter("אחסון פנוי", info.third, "${(info.third * 100).toInt()}%", Modifier.weight(1f),
            "אחסון פנוי ${(info.third * 100).toInt()}%, הקש להגדרות אחסון") {
            openSysSettings(c, Settings.ACTION_INTERNAL_STORAGE_SETTINGS)
        }
    }
}

/** Opens a system settings screen, falling back to the main settings list */
private fun openSysSettings(c: Context, action: String) {
    runCatching { c.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        .onFailure { runCatching { c.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
}

@Composable
private fun Meter(label: String, v: Float, text: String, modifier: Modifier, desc: String, onClick: () -> Unit) {
    Column(modifier.fillMaxHeight().clip(RoundedCornerShape(12.dp))
        .semantics(mergeDescendants = true) { contentDescription = desc }
        .clickable(onClick = onClick), verticalArrangement = Arrangement.Center) {
        Row { Text(label, color = Soft, fontSize = 13.sp, modifier = Modifier.weight(1f)); Text(text, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold) }
        Spacer(Modifier.height(6.dp))
        Box(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)).background(Color(0x33FFFFFF))) {
            Box(Modifier.fillMaxWidth(v.coerceIn(0.02f, 1f)).fillMaxHeight().clip(RoundedCornerShape(5.dp))
                .background(if (v < 0.15f) Color(0xFFEF4444) else Look.accentColor))
        }
    }
}

/** "עודכן היום 18:20" / "עודכן אתמול 18:20" / "עודכן 12.12 18:20" */
private fun noteUpdatedText(t: Long): String {
    val cal = java.util.Calendar.getInstance(); val day = java.util.Calendar.getInstance().apply { timeInMillis = t }
    val same = cal.get(java.util.Calendar.YEAR) == day.get(java.util.Calendar.YEAR) &&
        cal.get(java.util.Calendar.DAY_OF_YEAR) == day.get(java.util.Calendar.DAY_OF_YEAR)
    cal.add(java.util.Calendar.DAY_OF_YEAR, -1)
    val yest = cal.get(java.util.Calendar.YEAR) == day.get(java.util.Calendar.YEAR) &&
        cal.get(java.util.Calendar.DAY_OF_YEAR) == day.get(java.util.Calendar.DAY_OF_YEAR)
    val hm = SimpleDateFormat("HH:mm", heb).format(Date(t))
    return "עודכן " + when { same -> "היום $hm"; yest -> "אתמול $hm"
        else -> SimpleDateFormat("d.M", heb).format(Date(t)) + " $hm" }
}

/** Note background palette (index 1..8 in NoteMeta.bg; 0 = like the cards) */
private val noteBgs = listOf(
    Color(0xFFFFF3B0), Color(0xFFD9F2D0), Color(0xFFD6ECFF), Color(0xFFFFDCE8),
    Color(0xFFE9E2FF), Color(0xFFFFE3C2), Color(0xFF1E3A5F), Color(0xFF14532D))
private val noteBgNames = listOf("צהוב", "ירוק בהיר", "תכלת", "ורוד", "סגול בהיר", "כתום בהיר", "כחול כהה", "ירוק כהה")
private val noteSizes = listOf(13.sp, 15.sp, 18.sp, 21.sp)
private val noteSizeNames = listOf("קטן", "רגיל", "גדול", "גדול מאוד")
/** Note fonts: 0 = like the app, then the bundled Hebrew fonts (no downloads) */
private fun noteFont(i: Int): FontFamily = when (i) {
    1 -> Look.fonts[1].family   // היבו
    2 -> Look.fonts[2].family   // רוביק
    3 -> Look.fonts[4].family   // ורלה עגול
    4 -> Look.fonts[7].family   // פרנק רוהל
    else -> Look.fonts[Look.font.coerceIn(0, Look.fonts.lastIndex)].family
}
private val noteFontNames = listOf("כמו האפליקציה", "היבו", "רוביק", "ורלה עגול", "פרנק רוהל")

/** Dark text on a light note background, white on a dark one */
private fun noteInk(bg: Color): Color {
    val lum = 0.299f * bg.red + 0.587f * bg.green + 0.114f * bg.blue
    return if (lum > 0.6f) Color(0xFF1F2937) else Color.White
}

@Composable
private fun NoteChip(label: String, sel: Boolean, font: FontFamily? = null, onPick: () -> Unit) {
    Text(label, color = if (sel) Color.White else Soft, fontSize = 14.sp,
        fontFamily = font, fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal,
        modifier = Modifier.clip(RoundedCornerShape(16.dp))
            .background(if (sel) Look.accentColor else Color(0x22FFFFFF))
            .clickable(onClick = onPick).padding(horizontal = 12.dp, vertical = 7.dp))
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun NoteWidget(id: Int) {
    var t by remember(id) { mutableStateOf(Store.notes[id] ?: "") }
    val meta = Store.noteMeta[id] ?: NoteMeta()
    var rename by remember(id) { mutableStateOf(false) }
    var styling by remember(id) { mutableStateOf(false) }
    // Display mode by default: plain text, no blinking cursor, no focus (so returning
    // home from another app never raises the keyboard). Tap the note to edit it.
    var editing by remember(id) { mutableStateOf(false) }
    val noteFocus = remember(id) { androidx.compose.ui.focus.FocusRequester() }
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    LaunchedEffect(editing) {
        if (editing) { delay(120); runCatching { noteFocus.requestFocus() } }
    }
    // Leaving the launcher mid-edit (or mid-search) ends the edit: back home is clean.
    LaunchedEffect(Ui.resumed) { editing = false }
    // A restore can replace the text under us; follow it while not editing.
    LaunchedEffect(Store.notes[id]) { if (!editing) t = Store.notes[id] ?: "" }
    if (rename) {
        var title by remember(id) { mutableStateOf(meta.title) }
        androidx.compose.material3.AlertDialog(onDismissRequest = { rename = false }, containerColor = Color(0xFF172033),
            title = { Text("שם הפתק") },
            text = {
                androidx.compose.material3.OutlinedTextField(title, { title = it }, singleLine = true,
                    label = { Text("למשל: קניות, רעיונות…") }, modifier = Modifier.fillMaxWidth())
            },
            confirmButton = { androidx.compose.material3.TextButton(onClick = { Store.setNoteTitle(id, title); rename = false }) { Text("שמירה") } },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { rename = false }) { Text("ביטול") } })
    }
    if (styling) {
        androidx.compose.material3.AlertDialog(onDismissRequest = { styling = false }, containerColor = Color(0xFF172033),
            title = { Text("עיצוב הפתק") },
            text = {
                Column {
                    Text("רקע", color = Soft, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        // "like the cards": a glass circle with a slash look via the label under the row
                        Box(Modifier.width(34.dp).height(34.dp).clip(androidx.compose.foundation.shape.CircleShape)
                            .background(Glass)
                            .then(if (meta.bg == 0) Modifier.clip(androidx.compose.foundation.shape.CircleShape) else Modifier)
                            .clickable { Store.setNoteLook(id, bg = 0) }
                            .semantics(mergeDescendants = true) { contentDescription = "רקע כמו הכרטיסים" },
                            contentAlignment = Alignment.Center) {
                            Text(if (meta.bg == 0) "✓" else "∅", color = Color.White, fontSize = 15.sp)
                        }
                        noteBgs.take(4).forEachIndexed { i, col ->
                            Box(Modifier.width(34.dp).height(34.dp).clip(androidx.compose.foundation.shape.CircleShape)
                                .background(col).clickable { Store.setNoteLook(id, bg = i + 1) }
                                .semantics(mergeDescendants = true) { contentDescription = "רקע " + noteBgNames[i] },
                                contentAlignment = Alignment.Center) {
                                if (meta.bg == i + 1) Text("✓", color = noteInk(col), fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        noteBgs.drop(4).forEachIndexed { i, col ->
                            Box(Modifier.width(34.dp).height(34.dp).clip(androidx.compose.foundation.shape.CircleShape)
                                .background(col).clickable { Store.setNoteLook(id, bg = i + 5) }
                                .semantics(mergeDescendants = true) { contentDescription = "רקע " + noteBgNames[i + 4] },
                                contentAlignment = Alignment.Center) {
                                if (meta.bg == i + 5) Text("✓", color = noteInk(col), fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    Text(if (meta.bg == 0) "הרקע: כמו הכרטיסים" else "הרקע: " + noteBgNames[meta.bg - 1],
                        color = Soft, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
                    Spacer(Modifier.height(14.dp))
                    Text("גודל כתב", color = Soft, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        noteSizeNames.forEachIndexed { i, n -> NoteChip(n, meta.size == i) { Store.setNoteLook(id, size = i) } }
                    }
                    Spacer(Modifier.height(14.dp))
                    Text("סוג כתב", color = Soft, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        noteFontNames.take(3).forEachIndexed { i, n -> NoteChip(n, meta.font == i, noteFont(i)) { Store.setNoteLook(id, font = i) } }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        noteFontNames.drop(3).forEachIndexed { i, n -> NoteChip(n, meta.font == i + 3, noteFont(i + 3)) { Store.setNoteLook(id, font = i + 3) } }
                    }
                }
            },
            confirmButton = { androidx.compose.material3.TextButton(onClick = { styling = false }) { Text("סיום ✓") } })
    }
    val bg = if (meta.bg in 1..8) noteBgs[meta.bg - 1] else null
    val ink = bg?.let { noteInk(it) } ?: Color.White
    val softInk = bg?.let { noteInk(it).copy(alpha = 0.65f) } ?: Soft
    val titleInk = bg?.let { noteInk(it) } ?: Look.accentColor
    Column(Modifier.fillMaxSize()
        .then(if (bg != null) Modifier.clip(RoundedCornerShape(14.dp)).background(bg).padding(horizontal = 12.dp, vertical = 8.dp) else Modifier)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            // long-press the title (or tap the pencil) to name the note
            Text("📝 " + meta.title.takeIf { it.isNotBlank() }.orEmpty().ifEmpty { "פתק" }, color = titleInk, fontSize = 13.sp,
                fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
                    .combinedClickable(onClick = {}, onLongClick = { rename = true })
                    .padding(vertical = 2.dp))
            if (meta.updated > 0L)
                Text("  ·  " + noteUpdatedText(meta.updated), color = softInk, fontSize = 12.sp, maxLines = 1)
            Spacer(Modifier.weight(1f))
            if (editing) Text("סיום ✓", color = titleInk, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(RoundedCornerShape(10.dp))
                    .clickable { editing = false; focusManager.clearFocus() }
                    .semantics(mergeDescendants = true) { contentDescription = "סיום עריכת הפתק" }
                    .padding(horizontal = 10.dp, vertical = 4.dp))
            Text("🎨", fontSize = 15.sp,
                modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable { styling = true }
                    .semantics(mergeDescendants = true) { contentDescription = "עיצוב הפתק" }
                    .padding(horizontal = 8.dp, vertical = 4.dp))
            Text("✎", color = softInk, fontSize = 15.sp,
                modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable { rename = true }
                    .semantics(mergeDescendants = true) { contentDescription = "שם הפתק" }
                    .padding(horizontal = 10.dp, vertical = 4.dp))
        }
        Box(Modifier.fillMaxSize().padding(top = 4.dp)) {
            if (editing) {
                if (t.isEmpty()) Text("הקש כדי לכתוב…", color = softInk, fontSize = noteSizes[meta.size])
                BasicTextField(value = t, onValueChange = { t = it; Store.setNote(id, it) },
                    textStyle = LocalTextStyle.current.copy(color = ink, fontSize = noteSizes[meta.size],
                        fontFamily = noteFont(meta.font), lineHeight = noteSizes[meta.size] * 1.35f),
                    cursorBrush = SolidColor(if (bg != null) ink else Look.accentColor),
                    modifier = Modifier.fillMaxSize().focusRequester(noteFocus))
            } else {
                // plain text, no cursor; tapping enters edit mode
                Text(t.ifEmpty { "הקש כדי לכתוב…" },
                    color = if (t.isEmpty()) softInk else ink,
                    fontSize = noteSizes[meta.size], fontFamily = noteFont(meta.font),
                    lineHeight = noteSizes[meta.size] * 1.35f, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxSize()
                        .semantics(mergeDescendants = true) { contentDescription = "פתק, הקש לעריכה" }
                        .clickable { editing = true })
            }
        }
    }
}

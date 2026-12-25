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

@Composable
private fun NoteWidget(id: Int) {
    var t by remember(id) { mutableStateOf(Store.notes[id] ?: "") }
    Column(Modifier.fillMaxSize()) {
        Text("📝 פתק", color = Look.accentColor, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        Box(Modifier.fillMaxSize().padding(top = 4.dp)) {
            if (t.isEmpty()) Text("הקש כדי לכתוב…", color = Soft, fontSize = 15.sp)
            BasicTextField(value = t, onValueChange = { t = it; Store.setNote(id, it) },
                textStyle = LocalTextStyle.current.copy(color = Color.White, fontSize = 15.sp),
                cursorBrush = SolidColor(Look.accentColor), modifier = Modifier.fillMaxSize())
        }
    }
}

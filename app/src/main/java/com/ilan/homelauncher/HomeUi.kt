package com.ilan.homelauncher

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private val he = Locale("he")
private fun hm(t: Long) = SimpleDateFormat("HH:mm", he).format(Date(t))
private fun hm(min: Int) = "%02d:%02d".format(min / 60, min % 60)

@Composable
fun HomeScreen(act: MainActivity) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Ui.resumed) {
        while (true) { now = System.currentTimeMillis(); delay(15_000) }
    }
    val mode = Store.mode(now)
    val scroll = rememberScrollState()
    LaunchedEffect(Ui.homePressed) { if (Ui.homePressed > 0) scroll.animateScrollTo(0) }

    // swipe down at the top → notifications, swipe up at the bottom → all apps
    var pull by remember { mutableFloatStateOf(0f) }
    val conn = remember {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput) {
                    if (available.y != 0f) pull = if (pull == 0f || (available.y > 0) == (pull > 0)) pull + available.y else available.y
                    if (pull > 160f) { pull = 0f; act.expandNotifications() }
                    if (pull < -160f) { pull = 0f; if (!Ui.edit) Ui.screen = Screen.DRAWER }
                }
                return Offset.Zero
            }
            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity { pull = 0f; return Velocity.Zero }
        }
    }

    Column(Modifier.fillMaxSize().background(Color(0x33000000)).statusBarsPadding().navigationBarsPadding()) {
        Column(Modifier.weight(1f).fillMaxWidth().nestedScroll(conn).verticalScroll(scroll)
            .pointerInput(Unit) { detectTapGestures(onLongPress = { Ui.edit = true }) }
            .padding(horizontal = 16.dp)) {
            Header(now, mode)
            ModeBar(mode)
            if (Store.showCal[mode] != false) CalendarCard(now)
            (Store.widgets[mode] ?: emptyList()).forEach { w -> androidx.compose.runtime.key(w.id) { WidgetBox(w, mode) } }
            FavGrid(mode)
            if (Ui.edit) EditBar(mode)
            Spacer(Modifier.height(24.dp))
        }
        Dock()
    }
}

@Composable
private fun Header(now: Long, mode: Mode) {
    val h = Calendar.getInstance().apply { timeInMillis = now }.get(Calendar.HOUR_OF_DAY)
    val greet = when (h) { in 5..11 -> "בוקר טוב"; in 12..16 -> "צהריים טובים"; in 17..20 -> "ערב טוב"; else -> "לילה טוב" }
    val sh = TextStyle(shadow = textShadow)
    Row(Modifier.fillMaxWidth().padding(top = 18.dp), verticalAlignment = Alignment.Top) {
        Column(Modifier.weight(1f)) {
            Text(hm(now), color = Color.White, fontSize = 64.sp, fontWeight = FontWeight.Light, style = sh)
            Text(SimpleDateFormat("EEEE, d בMMMM", he).format(Date(now)), color = Color.White, fontSize = 17.sp, style = sh)
            Text("$greet, אילן", color = Soft, fontSize = 15.sp, style = sh, modifier = Modifier.padding(top = 2.dp))
        }
        if (Ui.edit) RoundBtn(Icons.Default.Check, "סיום עריכה", Accent) { Ui.edit = false }
        else {
            RoundBtn(Icons.Default.Edit, "עריכה") { Ui.edit = true }
            Spacer(Modifier.width(8.dp))
            RoundBtn(Icons.Default.Settings, "הגדרות") { Ui.screen = Screen.SETTINGS }
        }
    }
    val active = Store.activeRule(now)
    val soon = Store.soonRule(now)
    val line = when {
        active != null -> "🟣  עכשיו: ${active.label} · עד ${hm(active.to)}"
        soon != null -> "⏱  בעוד ${soon.second} דק׳: ${soon.first.label}"
        else -> null
    }
    if (line != null) Text(line, color = Color.White, fontSize = 14.sp, style = sh,
        modifier = Modifier.padding(top = 10.dp).clip(RoundedCornerShape(20.dp)).background(Glass).padding(horizontal = 12.dp, vertical = 6.dp))
}

@Composable
fun RoundBtn(icon: ImageVector, desc: String, bg: Color = Glass, onClick: () -> Unit) {
    Box(Modifier.size(42.dp).clip(CircleShape).background(bg).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, desc, tint = Color.White, modifier = Modifier.size(22.dp))
    }
}

@Composable
private fun ModeBar(mode: Mode) {
    val c = LocalContext.current
    Row(Modifier.fillMaxWidth().padding(top = 14.dp).clip(RoundedCornerShape(24.dp)).background(Glass).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Seg("🏠  בית", mode == Mode.HOME, Accent) { Store.pickMode(Mode.HOME) }
        Seg("💼  עבודה", mode == Mode.WORK, Work) { Store.pickMode(Mode.WORK) }
        Seg("🚗  נהיגה", false, Color.Transparent) { Apps.openPackage(c, "com.ilan.carlauncher") }
    }
    val manual = Store.manualMode != null && Store.manualUntil > System.currentTimeMillis()
    if (Store.auto && manual) Text("נבחר ידנית עד סוף היום · לחץ על המצב השני לחזרה לאוטומטי", color = Soft, fontSize = 11.sp,
        style = TextStyle(shadow = textShadow), modifier = Modifier.padding(top = 4.dp, start = 8.dp))
}

@Composable
private fun RowScope.Seg(label: String, on: Boolean, color: Color, onClick: () -> Unit) =
    Box(Modifier.weight(1f).clip(RoundedCornerShape(20.dp)).background(if (on) color else Color.Transparent)
        .clickable(onClick = onClick).padding(vertical = 9.dp), contentAlignment = Alignment.Center) {
        Text(label, color = Color.White, fontSize = 15.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal)
    }

@Composable
private fun Card(modifier: Modifier = Modifier, content: @Composable () -> Unit) =
    Box(modifier.fillMaxWidth().padding(top = 12.dp).clip(RoundedCornerShape(20.dp)).background(Glass).padding(14.dp)) { content() }

@Composable
private fun CalendarCard(now: Long) {
    val c = LocalContext.current
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { Ui.resumed++ }
    val bucket = now / 300_000L
    val events by produceState(emptyList<Ev>(), Ui.resumed, bucket) { value = withContext(Dispatchers.IO) { Data.events(c) } }
    val granted = Data.has(c, Manifest.permission.READ_CALENDAR)
    Card {
        Column {
            Row(Modifier.fillMaxWidth().clickable { Data.openCalendar(c) }, verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.DateRange, null, tint = Accent, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("הלו״ז", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.weight(1f))
                Text("ליומן ›", color = Soft, fontSize = 12.sp)
            }
            Spacer(Modifier.height(6.dp))
            when {
                !granted -> Text("הקש כאן כדי לאפשר גישה ליומן", color = Accent, fontSize = 14.sp,
                    modifier = Modifier.clickable { perm.launch(Manifest.permission.READ_CALENDAR) }.padding(vertical = 6.dp))
                events.isEmpty() -> Text("אין אירועים עד מחר 🎉", color = Soft, fontSize = 14.sp, modifier = Modifier.padding(vertical = 4.dp))
                else -> {
                    val today = Calendar.getInstance().apply { timeInMillis = now }.get(Calendar.DAY_OF_YEAR)
                    var lastDay = -1
                    events.forEach { e ->
                        val d = Calendar.getInstance().apply { timeInMillis = maxOf(e.begin, now) }.get(Calendar.DAY_OF_YEAR)
                        if (d != today && d != lastDay) Text("מחר", color = Soft, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
                        lastDay = d
                        val nowOn = e.begin <= now && !e.allDay
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { Data.openEvent(c, e) }.padding(vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.width(3.dp).height(30.dp).clip(RoundedCornerShape(2.dp)).background(if (nowOn) Color(0xFFF97316) else Work))
                            Spacer(Modifier.width(10.dp))
                            Text(if (e.allDay) "כל היום" else hm(e.begin), color = if (nowOn) Color(0xFFFDBA74) else Soft,
                                fontSize = 13.sp, modifier = Modifier.width(54.dp))
                            Column(Modifier.weight(1f)) {
                                Text(e.title, color = Color.White, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (e.where.isNotBlank()) Text(e.where, color = Soft, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WidgetBox(w: WidgetRef, mode: Mode) {
    val info = remember(w.id) { Widgets.mgr.getAppWidgetInfo(w.id) }
    Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
        if (Ui.edit) Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(GlassStrong).padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(info?.loadLabel(LocalContext.current.packageManager) ?: "ווידג'ט", color = Color.White, fontSize = 13.sp,
                modifier = Modifier.weight(1f).padding(start = 6.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            SmallBtn("▲") { Store.moveWidget(mode, w.id, -1) }
            SmallBtn("▼") { Store.moveWidget(mode, w.id, 1) }
            SmallBtn("−") { Store.resizeWidget(mode, w.id, -30) }
            SmallBtn("＋") { Store.resizeWidget(mode, w.id, 30) }
            IconButton(onClick = { Widgets.remove(mode, w.id) }) { Icon(Icons.Default.Close, "הסרה", tint = Color(0xFFF87171)) }
        }
        if (info == null) {
            Card { Text("הווידג'ט כבר לא זמין (האפליקציה הוסרה?). היכנס לעריכה כדי להסיר אותו.", color = Soft, fontSize = 13.sp) }
        } else BoxWithConstraints(Modifier.fillMaxWidth().height(w.h.dp).clip(RoundedCornerShape(20.dp))) {
            val wDp = maxWidth.value.toInt()
            AndroidView(modifier = Modifier.fillMaxSize(), factory = { ctx ->
                Widgets.host.createView(ctx, w.id, info).apply { setAppWidget(w.id, info) }
            }, update = { v ->
                runCatching { v.updateAppWidgetOptions(Widgets.sizeOptions(wDp, w.h)) }
            })
        }
    }
}

@Composable
fun SmallBtn(s: String, onClick: () -> Unit) =
    Box(Modifier.size(36.dp).clip(CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Text(s, color = Color.White, fontSize = 17.sp)
    }

@Composable
private fun FavGrid(mode: Mode) {
    val keys = (Store.favs[mode] ?: emptyList()).filter { Apps.tile(it) != null }
    if (keys.isEmpty() && !Ui.edit) return
    Card {
        Column {
            Text(if (mode == Mode.WORK) "לעבודה" else "לבית", color = Soft, fontSize = 12.sp, modifier = Modifier.padding(bottom = 4.dp))
            if (keys.isEmpty()) Text("אין עדיין אפליקציות במסך הזה – הוסף למטה", color = Soft, fontSize = 13.sp)
            keys.chunked(Store.cols).forEach { row ->
                Row(Modifier.fillMaxWidth()) {
                    row.forEach { k -> Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { AppIcon(k, from = PickTarget.Fav(mode)) } }
                    repeat(Store.cols - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun EditBar(mode: Mode) {
    Card {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("עריכת מסך ה${mode.title}", color = Color.White, fontWeight = FontWeight.Bold)
            Text("לחיצה ארוכה על אפליקציה: הזזה, הסרה והוספה למסך השני", color = Soft, fontSize = 12.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("＋ אפליקציה", Modifier.weight(1f)) { Ui.pick = PickTarget.Fav(mode); Ui.screen = Screen.DRAWER }
                Pill("＋ ווידג'ט", Modifier.weight(1f)) { Ui.widgetMode = mode; Ui.screen = Screen.PICK_WIDGET }
                Pill("＋ לסרגל", Modifier.weight(1f)) { Ui.pick = PickTarget.Dock; Ui.screen = Screen.DRAWER }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("הצג את הלו״ז במסך הזה", color = Color.White, fontSize = 14.sp, modifier = Modifier.weight(1f))
                Switch(checked = Store.showCal[mode] != false, onCheckedChange = { Store.setShowCal(mode, it) })
            }
        }
    }
}

@Composable
fun Pill(s: String, modifier: Modifier = Modifier, bg: Color = Color(0x33FFFFFF), onClick: () -> Unit) =
    Box(modifier.clip(RoundedCornerShape(18.dp)).background(bg).clickable(onClick = onClick).padding(vertical = 10.dp, horizontal = 12.dp),
        contentAlignment = Alignment.Center) { Text(s, color = Color.White, fontSize = 14.sp, maxLines = 1) }

@Composable
private fun Dock() {
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
        // search pill doubles as the way into all apps
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Glass)
            .clickable { Ui.pick = null; Ui.screen = Screen.DRAWER }.padding(horizontal = 16.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Search, null, tint = Soft, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text("חיפוש אפליקציות ואנשי קשר", color = Soft, fontSize = 15.sp, modifier = Modifier.weight(1f))
            Icon(Icons.Default.KeyboardArrowUp, null, tint = Soft)
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(Glass).padding(horizontal = 6.dp),
            horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            Store.dock.filter { Apps.tile(it) != null }.forEach { k -> AppIcon(k, size = 50.dp, label = false, from = PickTarget.Dock) }
            Box(Modifier.padding(vertical = 6.dp).size(50.dp).clip(CircleShape).background(Color(0x22FFFFFF))
                .clickable { Ui.pick = null; Ui.screen = Screen.DRAWER }, contentAlignment = Alignment.Center) {
                Icon(Icons.Default.Menu, "כל האפליקציות", tint = Color.White)
            }
        }
    }
}

@Suppress("unused") private val keepIcons = listOf(Icons.Default.Add, Icons.Default.KeyboardArrowDown)

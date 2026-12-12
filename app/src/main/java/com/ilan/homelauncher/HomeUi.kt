package com.ilan.homelauncher

import android.Manifest
import android.appwidget.AppWidgetProviderInfo
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material3.LocalTextStyle
import androidx.compose.ui.geometry.Rect
import kotlinx.coroutines.launch
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.runtime.mutableStateOf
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

    Column(Modifier.fillMaxSize().background(Look.background()).statusBarsPadding().navigationBarsPadding()) {
        // fixed top: clock, mode switch, small schedule window. Swipe down here = notifications
        Column(Modifier.fillMaxWidth()
            .drawerSwipe(onPullDown = if (Look.swipeNotif) ({ act.expandNotifications() }) else null)
            .padding(horizontal = 16.dp)) {
            if (Look.fixedTop) {
                Header(now, mode)
                if (Look.showModeBar && !Look.singleMode) ModeBar(mode)
                if (Store.showCal[mode] != false) CalendarCard(now)
            } else Spacer(Modifier.height(14.dp))   // free pages like Samsung: clock / modes / schedule are widgets
        }

        key(mode) {
            val count = Store.pagesOf(mode).size
            // in edit mode there is one more page at the end: "add a page"
            val ps = rememberPagerState(initialPage = Store.mainOf(mode), pageCount = { Store.pagesOf(mode).size + if (Ui.edit) 1 else 0 })
            Drag.pager = ps
            // Home button → the main page (🏠)
            LaunchedEffect(Ui.homePressed) { if (Ui.homePressed > 0) ps.animateScrollToPage(Store.mainOf(mode)) }
            // holding a dragged icon at the screen edge flips to the next / previous page
            val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
            LaunchedEffect(Drag.edge) {
                if (Drag.edge != 0) {
                    delay(450)
                    while (Drag.edge != 0 && Drag.key != null) {
                        val t = Drag.edgeTarget(rtl) ?: break
                        ps.animateScrollToPage(t)
                        delay(750)
                    }
                }
            }
            HorizontalPager(ps, Modifier.weight(1f).fillMaxWidth().onGloballyPositioned { Drag.pagerRect = it.boundsInRoot() },
                beyondViewportPageCount = 1) { i -> if (i < count) PageContent(act, mode, i) else AddPage(mode, ps) }
            if (Look.showDots && (count > 1 || Ui.edit || Drag.active)) Row(Modifier.fillMaxWidth().padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                repeat(count) { i ->
                    val on = i == ps.currentPage
                    if (i == Store.mainOf(mode) && count > 1) Text("⌂", color = if (on) Color.White else Color(0x99FFFFFF), fontSize = 13.sp,
                        modifier = Modifier.padding(horizontal = 2.dp))
                    else Box(Modifier.padding(horizontal = 3.dp).size(if (on) 9.dp else 7.dp).clip(CircleShape)
                        .background(if (on) Color.White else Color(0x80FFFFFF)))
                }
                if (Ui.edit) Text("＋", color = if (ps.currentPage >= count) Color.White else Color(0x99FFFFFF), fontSize = 14.sp,
                    modifier = Modifier.padding(horizontal = 4.dp))
            }
        }
        if (Ui.edit) EditToolbar(mode)
        Dock()
    }
}

/** The extra page shown in edit mode: tap to add a real page */
@Composable
private fun AddPage(mode: Mode, ps: androidx.compose.foundation.pager.PagerState) {
    val scope = rememberCoroutineScope()
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Column(Modifier.fillMaxWidth().clip(Look.cardShape).background(Glass)
            .clickable {
                val n = Store.pagesOf(mode).size
                Store.addPage(mode); scope.launch { ps.animateScrollToPage(n) }
            }.padding(vertical = 48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("＋", color = Color.White, fontSize = 48.sp)
            Text("הוספת דף למסך ה${mode.title}", color = Color.White, fontSize = 17.sp)
            Text("אחר כך: החלקה ימינה / שמאלה בין הדפים", color = Soft, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

/** One swipeable page: its widgets and its apps */
@Composable
private fun PageContent(act: MainActivity, mode: Mode, i: Int) {
    val page = Store.pagesOf(mode).getOrNull(i) ?: return
    val scroll = rememberScrollState()
    LaunchedEffect(Ui.homePressed) { if (Ui.homePressed > 0) scroll.animateScrollTo(0) }

    // swipe down at the top → notifications; swipe up past the end → the drawer follows the finger (DrawerMotion)
    var pull by remember { mutableFloatStateOf(0f) }
    val conn = remember {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && available.y > 0f && !DrawerMotion.dragging && Look.swipeNotif) {
                    pull += available.y
                    if (pull > 160f) { pull = -1e9f; act.expandNotifications() }
                }
                return Offset.Zero
            }
            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity { pull = 0f; return Velocity.Zero }
        }
    }
    Column(Modifier.fillMaxSize().nestedScroll(DrawerMotion.homeConnection).nestedScroll(conn).verticalScroll(scroll)
        .padding(horizontal = 16.dp)) {
        page.widgets.forEach { w -> key(w.id) { WidgetBox(w, mode, i) } }
        FavGrid(mode, i, Drag.appsFor(mode, i) ?: page.apps)
        Spacer(Modifier.height(80.dp))   // empty room so a long-press on the background is easy
    }
}

@Composable
private fun Header(now: Long, mode: Mode) {
    val h = Calendar.getInstance().apply { timeInMillis = now }.get(Calendar.HOUR_OF_DAY)
    val greet = when (h) { in 5..11 -> "בוקר טוב"; in 12..16 -> "צהריים טובים"; in 17..20 -> "ערב טוב"; else -> "לילה טוב" }
    val sh = LocalTextStyle.current.copy(shadow = textShadow)
    Row(Modifier.fillMaxWidth().padding(top = 18.dp), verticalAlignment = Alignment.Top) {
        Column(Modifier.weight(1f)) {
            if (Look.showClock) Text(hm(now), color = Color.White, fontSize = 54.sp, fontWeight = FontWeight.Light, style = sh)
            if (Look.showGreeting) {
                Text(SimpleDateFormat("EEEE, d בMMMM", he).format(Date(now)), color = Color.White, fontSize = 17.sp, style = sh)
                Text("$greet, אילן", color = Soft, fontSize = 15.sp, style = sh, modifier = Modifier.padding(top = 2.dp))
            }
        }
        if (Ui.edit) RoundBtn(Icons.Default.Check, "סיום עריכה", Accent) { Ui.edit = false }
        else {
            RoundBtn(Icons.Default.Edit, "תפריט מסך הבית") { Ui.homeMenu = true }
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
    if (line != null && Look.showNow) Text(line, color = Color.White, fontSize = 14.sp, style = sh,
        modifier = Modifier.padding(top = 10.dp).clip(Look.cardShape).background(Glass).padding(horizontal = 12.dp, vertical = 6.dp))
}

@Composable
fun RoundBtn(icon: ImageVector, desc: String, bg: Color = Glass, onClick: () -> Unit) {
    Box(Modifier.size(42.dp).clip(CircleShape).background(bg).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, desc, tint = Color.White, modifier = Modifier.size(22.dp))
    }
}

@Composable
fun ModeBar(mode: Mode) {
    val c = LocalContext.current
    Row(Modifier.fillMaxWidth().padding(top = 14.dp).clip(Look.cardShape).background(Glass).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Seg("🏠  בית", mode == Mode.HOME, Accent) { Store.pickMode(Mode.HOME) }
        Seg("💼  עבודה", mode == Mode.WORK, Work) { Store.pickMode(Mode.WORK) }
        Seg("🚗  נהיגה", false, Color.Transparent) { Apps.openPackage(c, "com.ilan.carlauncher") }
    }
    val manual = Store.manualMode != null && Store.manualUntil > System.currentTimeMillis()
    if (Store.auto && manual) Text("נבחר ידנית עד סוף היום · לחץ על המצב השני לחזרה לאוטומטי", color = Soft, fontSize = 11.sp,
        style = LocalTextStyle.current.copy(shadow = textShadow), modifier = Modifier.padding(top = 4.dp, start = 8.dp))
}

@Composable
private fun RowScope.Seg(label: String, on: Boolean, color: Color, onClick: () -> Unit) =
    Box(Modifier.weight(1f).clip(RoundedCornerShape(20.dp)).background(if (on) color else Color.Transparent)
        .clickable(onClick = onClick).padding(vertical = 9.dp), contentAlignment = Alignment.Center) {
        Text(label, color = Color.White, fontSize = 15.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal)
    }

@Composable
private fun Card(modifier: Modifier = Modifier, content: @Composable () -> Unit) =
    Box(modifier.fillMaxWidth().padding(top = 12.dp).clip(Look.cardShape).background(Glass).padding(14.dp)) { content() }

private fun dayLabel(t: Long, now: Long): String {
    val a = Calendar.getInstance().apply { timeInMillis = now }
    val b = Calendar.getInstance().apply { timeInMillis = t }
    val diff = ((b.apply { set(Calendar.HOUR_OF_DAY, 12) }.timeInMillis - a.apply { set(Calendar.HOUR_OF_DAY, 12) }.timeInMillis) / 86_400_000L).toInt()
    return when (diff) { 0 -> "היום"; 1 -> "מחר"; else -> SimpleDateFormat("EEEE", he).format(Date(t)) }
}

/** Small schedule window: shows the next meeting, scroll inside it for the following ones */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CalendarCard(now: Long) {
    val c = LocalContext.current
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { Ui.resumed++ }
    val bucket = now / 300_000L
    val events by produceState(emptyList<Ev>(), Ui.resumed, bucket) { value = withContext(Dispatchers.IO) { Data.events(c, max = 30, days = 7) } }
    val granted = Data.has(c, Manifest.permission.READ_CALENDAR)
    Box(Modifier.fillMaxWidth().padding(top = 10.dp).clip(Look.cardShape).background(Glass)
        .padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 6.dp)) {
        Column {
            Row(Modifier.fillMaxWidth().clickable { Data.openCalendar(c) }, verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.DateRange, null, tint = Accent, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(5.dp))
                Text("הלו״ז" + if (events.size > 1) " · ${events.size} בשבוע הקרוב" else "", color = Soft, fontSize = 12.sp, modifier = Modifier.weight(1f))
                if (events.size > 1) Text("גלול ↕", color = Soft, fontSize = 11.sp, modifier = Modifier.padding(end = 8.dp))
                Text("ליומן ›", color = Soft, fontSize = 11.sp)
            }
            val rowH = 50.dp
            when {
                !granted -> Text("הקש כאן כדי לאפשר גישה ליומן", color = Accent, fontSize = 14.sp,
                    modifier = Modifier.height(rowH).clickable { perm.launch(Manifest.permission.READ_CALENDAR) }.padding(vertical = 12.dp))
                events.isEmpty() -> Text("אין אירועים בשבוע הקרוב 🎉", color = Soft, fontSize = 14.sp, modifier = Modifier.height(rowH).padding(vertical = 12.dp))
                else -> {
                    val ls = rememberLazyListState()
                    LazyColumn(state = ls, flingBehavior = rememberSnapFlingBehavior(ls), modifier = Modifier.fillMaxWidth().height(rowH)) {
                        items(events, key = { it.id.toString() + "_" + it.begin }) { e ->
                            val nowOn = e.begin <= now && !e.allDay
                            Row(Modifier.fillMaxWidth().height(rowH).clickable { Data.openEvent(c, e) }, verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.width(3.dp).height(34.dp).clip(RoundedCornerShape(2.dp)).background(if (nowOn) Color(0xFFF97316) else Work))
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.width(62.dp)) {
                                    Text(if (nowOn) "עכשיו" else dayLabel(e.begin, now), color = Soft, fontSize = 11.sp, maxLines = 1)
                                    Text(if (e.allDay) "כל היום" else hm(e.begin), color = if (nowOn) Color(0xFFFDBA74) else Color.White, fontSize = 14.sp)
                                }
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
}

@Composable
private fun WidgetBox(w: WidgetRef, mode: Mode, page: Int) {
    val info = remember(w.id) { if (w.kind.isEmpty()) Widgets.mgr.getAppWidgetInfo(w.id) else null }
    val title = if (w.kind.isNotEmpty()) Widgets.builtins.firstOrNull { it.first == w.kind }?.second ?: "ווידג'ט" else null
    Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
        if (Ui.edit) Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(GlassStrong).padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(title ?: info?.loadLabel(LocalContext.current.packageManager) ?: "ווידג'ט", color = Color.White, fontSize = 13.sp,
                modifier = Modifier.weight(1f).padding(start = 6.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            SmallBtn("▲") { Store.moveWidget(mode, page, w.id, -1) }
            SmallBtn("▼") { Store.moveWidget(mode, page, w.id, 1) }
            SmallBtn("−") { Store.resizeWidget(mode, page, w.id, -30) }
            SmallBtn("＋") { Store.resizeWidget(mode, page, w.id, 30) }
            SmallBtn(if (w.card) "▣" else "▢") { Store.toggleWidgetCard(mode, page, w.id) }
            IconButton(onClick = { Widgets.remove(mode, page, w.id) }) { Icon(Icons.Default.Close, "הסרה", tint = Color(0xFFF87171)) }
        }
        val frame = Modifier.fillMaxWidth().height(w.h.dp).clip(Look.cardShape)
            .then(if (w.card) Modifier.background(Glass).padding(10.dp) else Modifier)
        if (w.kind == "pending") PendingWidget(w, mode, page)
        else if (w.kind.isNotEmpty()) Box(frame) { BuiltinWidget(w) }
        else if (info == null) {
            Card { Text("הווידג'ט כבר לא זמין (האפליקציה הוסרה?). היכנס לעריכה כדי להסיר אותו.", color = Soft, fontSize = 13.sp) }
        } else BoxWithConstraints(frame) {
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
private fun FavGrid(mode: Mode, page: Int, apps: List<String>) {
    val keys = apps.filter { Apps.tile(it) != null }
    if (keys.isEmpty() && !Ui.edit && !Drag.active) return
    Card {
        Column {
            if (keys.isEmpty()) Text(if (Drag.active) "שחרר כאן כדי להוסיף לדף הזה" else "אין עדיין אפליקציות בדף הזה – הוסף למטה",
                color = Soft, fontSize = 13.sp, modifier = Modifier.padding(vertical = 18.dp))
            IconGrid(keys, Store.cols, Slot.P(mode, page), Look.iconSize.dp, label = true, modifier = Modifier.fillMaxWidth())
        }
    }
}

/** A widget that came with an imported layout: one tap adds the real widget in its place */
@Composable
private fun PendingWidget(w: WidgetRef, mode: Mode, page: Int) {
    val c = LocalContext.current
    val info = remember(w.prov, Apps.all) { Widgets.findProvider(w.prov) }
    val name = info?.let { Widgets.appLabel(c, it.provider.packageName) + " · " + it.loadLabel(c.packageManager) } ?: w.prov
    Box(Modifier.fillMaxWidth().height(w.h.dp.coerceAtMost(140.dp)).clip(Look.cardShape)
        .background(Look.accentColor.copy(alpha = 0.25f))
        .clickable {
            val a = c as? MainActivity
            if (info != null && a != null) Widgets.add(a, info, mode, page, replace = w)
            else Apps.toast(c, "הווידג'ט לא נמצא בטלפון")
        }.padding(14.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("＋  הקש להוספת הווידג'ט", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Text(name, color = Soft, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Shown while editing a page ("עריכת דף"): widget controls appear on the widgets, page tools here */
@Composable
private fun EditToolbar(mode: Mode) {
    val ps = Drag.pager
    val count = Store.pagesOf(mode).size
    val page = (ps?.currentPage ?: 0).coerceAtMost(count - 1)
    var askDelete by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp).clip(Look.cardShape).background(Look.cardColor(0.2f)).padding(6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("דף ${page + 1}/$count", color = Color.White, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 6.dp))
        if (page > 0) SmallBtn("→") { Store.movePage(mode, page, -1) }
        if (page < count - 1) SmallBtn("←") { Store.movePage(mode, page, 1) }
        if (count > 1) Pill(if (Store.mainOf(mode) == page) "⌂ ראשי" else "⌂ קבע כראשי",
            bg = if (Store.mainOf(mode) == page) Look.accentColor.copy(alpha = 0.5f) else Color(0x33FFFFFF)) { Store.setMain(mode, page) }
        if (count > 1) Pill("🗑", bg = Color(0x55DC2626)) { askDelete = true }
        Spacer(Modifier.weight(1f))
        Pill("✓ סיום", bg = Look.accentColor) { Ui.edit = false }
    }
    if (askDelete) AlertDialog(onDismissRequest = { askDelete = false }, containerColor = Color(0xFF172033),
        title = { Text("למחוק את דף ${page + 1}?") },
        text = { Text("האפליקציות והווידג'טים שבדף הזה יוסרו מהמסך (האפליקציות עצמן נשארות בטלפון).") },
        confirmButton = { TextButton(onClick = { askDelete = false; Widgets.release(Store.removePage(mode, page)) }) { Text("מחיקה") } },
        dismissButton = { TextButton(onClick = { askDelete = false }) { Text("ביטול") } })
}

@Composable
fun Pill(s: String, modifier: Modifier = Modifier, bg: Color = Color(0x33FFFFFF), onClick: () -> Unit) =
    Box(modifier.clip(RoundedCornerShape(18.dp)).background(bg).clickable(onClick = onClick).padding(vertical = 10.dp, horizontal = 12.dp),
        contentAlignment = Alignment.Center) { Text(s, color = Color.White, fontSize = 14.sp, maxLines = 1) }

@Composable
private fun Dock() {
    Column(Modifier.fillMaxWidth()
        // swipe up from the bottom of the screen = the drawer comes up with the finger
        .drawerSwipe()
        .padding(horizontal = 12.dp, vertical = 8.dp)) {
        if (Look.showSearch) {
            Row(Modifier.fillMaxWidth().clip(Look.cardShape).background(Glass)
                .clickable { Ui.pick = null; Ui.screen = Screen.DRAWER }.padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Search, null, tint = Soft, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text("חיפוש אפליקציות ואנשי קשר", color = Soft, fontSize = 15.sp, modifier = Modifier.weight(1f))
                Icon(Icons.Default.KeyboardArrowUp, null, tint = Soft)
            }
            Spacer(Modifier.height(8.dp))
        }
        if (Look.showDock || Drag.active) Row(Modifier.fillMaxWidth().onGloballyPositioned { Drag.dockRect = it.boundsInRoot() }
            .clip(Look.cardShape).background(if (Drag.active) Look.cardColor(0.2f) else Glass)
            .padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically) {
            val keys = (Drag.dockList() ?: Store.dock).filter { Apps.tile(it) != null }
            if (keys.isEmpty()) Text("גרור לכאן אפליקציות", color = Soft, fontSize = 13.sp,
                modifier = Modifier.weight(1f).padding(vertical = 20.dp, horizontal = 12.dp))
            else IconGrid(keys, keys.size, Slot.D, (Look.iconSize * 0.93f).dp, label = false, modifier = Modifier.weight(1f).padding(vertical = 2.dp))
        } else Box(Modifier.fillMaxWidth().height(28.dp).onGloballyPositioned { Drag.dockRect = Rect.Zero }) {
            Box(Modifier.align(Alignment.Center).size(width = 48.dp, height = 5.dp).clip(CircleShape).background(Color(0x88FFFFFF)))
        }
    }
}

@Suppress("unused") private val keepIcons = listOf(Icons.Default.Add, Icons.Default.KeyboardArrowDown)

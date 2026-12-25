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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onSizeChanged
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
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

    Box(Modifier.fillMaxSize().background(Look.background()).background(Look.timeShade(now))) {
    Column(Modifier.fillMaxSize().graphicsLayer {
            val p = 1f - DrawerMotion.pos          // 0 = home, 1 = drawer open
            alpha = 1f - p
            translationY = -p * 120f
            scaleX = 1f - p * 0.06f; scaleY = scaleX
        }.statusBarsPadding().navigationBarsPadding()) {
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
                    delay(700)
                    while (Drag.edge != 0 && Drag.key != null) {
                        val t = Drag.edgeTarget(rtl) ?: break
                        ps.animateScrollToPage(t)
                        delay(1000)
                    }
                }
            }
            HorizontalPager(ps, Modifier.weight(1f).fillMaxWidth().onGloballyPositioned { Drag.pagerRect = it.boundsInRoot() },
                beyondViewportPageCount = 1, userScrollEnabled = Ui.resizing == 0,
                // a light flick is enough to turn the page, and it lands softly without a bounce
                flingBehavior = androidx.compose.foundation.pager.PagerDefaults.flingBehavior(ps,
                    snapAnimationSpec = androidx.compose.animation.core.spring(dampingRatio = 1f, stiffness = 500f),
                    snapPositionalThreshold = 0.22f),
                key = { it }) { i -> if (i < count) PageContent(act, mode, i) else AddPage(mode, ps) }
            // the current page's name, when it has one (set in page edit)
            Store.pagesOf(mode).getOrNull(ps.currentPage)?.name?.takeIf { it.isNotBlank() }?.let { pn ->
                Text(pn, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                    style = LocalTextStyle.current.copy(shadow = textShadow),
                    modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 2.dp))
            }
            // the dots row is also the way into the home menu (tap), so it is reachable even when a page is full
            if (Look.showDots) Row(Modifier.fillMaxWidth().clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                    indication = null) { if (!Ui.edit) Ui.homeMenu = true }
                    .semantics(mergeDescendants = true) {
                        contentDescription = "דף ${ps.currentPage + 1} מתוך $count" + if (!Ui.edit) ", הקש לתפריט הבית" else ""
                    }.padding(vertical = 6.dp),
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
                Text("  ⋯", color = Color(0xAAFFFFFF), fontSize = 14.sp)
            }
        }
        if (Ui.edit) EditToolbar(mode)
        Dock()
    }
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
                if (source == NestedScrollSource.UserInput && available.y > 0f && !DrawerMotion.dragging && Look.swipeNotif && !Ui.touchWidget) {
                    pull += available.y
                    if (pull > 160f) { pull = -1e9f; act.expandNotifications() }
                }
                return Offset.Zero
            }
            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity { pull = 0f; return Velocity.Zero }
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // --- the page is laid out from fixed numbers, not by trial and error (that used to leave icons shrunk) ---
        // the widgets are measured once; the icons share what is left: rows per page if set, else the rows there are
        val geo = page.widgets.map { if (Ui.resizing == it.id) ResizeState.geom ?: it else it }
        val rows = widgetRows(geo)
        val widgetsH = rows.sumOf { r -> r.maxOf { it.h } + 8 }
        val keys = Store.visible(Drag.appsFor(mode, i) ?: page.apps)
        // rows count only up to the last icon that is shown: empty cells / apps that are gone at the end don't take up rows
        val shown = keys.indexOfLast { !Store.isGap(it) } + 1
        val nReal = ((shown + Store.cols - 1) / Store.cols).coerceAtLeast(1)
        val fixedRows = Store.rows > 0
        val rowsCount = if (fixedRows) maxOf(Store.rows, nReal) else nReal
        val dens = LocalDensity.current.density
        val viewH = constraints.maxHeight
        val sigW = "$mode/$i/$widgetsH/${geo.size}/$viewH"
        var widgetsPx by remember(sigW) { mutableIntStateOf(FitCache.w[sigW] ?: (widgetsH * dens).toInt()) }
        val cardPad = if (Look.cardStyle == 3) 8f else 40f
        val gridPx = (viewH - widgetsPx - (cardPad + 6f) * dens).coerceAtLeast(0f)
        val slotDp = gridPx / rowsCount / dens                      // height one row may take
        val labelH = when (Look.labelLines) { 2 -> 4f + 34f * Look.textScale; 1 -> 4f + 17f * Look.textScale; else -> 0f }
        val fm = Look.fillMode
        val cellW = (maxWidth.value - (if (Look.cardStyle == 3) 8f else 60f)) / Store.cols
        val fitIcon = (slotDp - labelH - 16f)                        // the biggest icon a row can hold
        val chosen = Look.iconSize.toFloat()
        val iconFit = when {
            fm == 2 && !fixedRows -> fitIcon.coerceAtMost(cellW - 8f).coerceAtLeast(28f)   // "bigger icons": fill the room
            Look.autoFit || fixedRows -> fitIcon.coerceIn(28f, chosen)
            else -> chosen
        }
        val rowPx = when {
            fixedRows -> (slotDp * dens).toInt()                                              // each set row gets an equal share
            fm == 1 || fm == 2 -> (minOf(slotDp, iconFit + labelH + 16f + 60f) * dens).toInt() // spread, at most 60dp extra a row
            else -> 0
        }
        val topGap = if (fm == 3 && !fixedRows) ((slotDp - (iconFit + labelH + 16f)).coerceAtLeast(0f) * rowsCount) else 0f
        Column(Modifier.fillMaxSize().nestedScroll(DrawerMotion.homeConnection).nestedScroll(conn).verticalScroll(scroll, enabled = !Ui.touchWidget)
            .then(if (Ui.resizing != 0) Modifier.pointerInput(Unit) { detectTapGestures { Ui.resizing = 0 } } else Modifier)
            .padding(horizontal = if (Look.cardStyle == 3) 4.dp else 16.dp)) {
            Column(Modifier.onSizeChanged { sz ->
                if (kotlin.math.abs(sz.height - widgetsPx) > 1) { widgetsPx = sz.height; FitCache.w[sigW] = sz.height }
            }) { rows.forEach { row -> WidgetRow(row, mode, i) } }
            if (topGap > 0f) Spacer(Modifier.height(topGap.dp))
            FavGrid(mode, i, Drag.appsFor(mode, i) ?: page.apps, iconFit.dp, 0, rowPx)
        }
    }
}

/** Widgets whose sides don't overlap share a row (two half-width widgets side by side) */
private fun widgetRows(ws: List<WidgetRef>): List<List<WidgetRef>> {
    val out = mutableListOf<MutableList<WidgetRef>>()
    for (w in ws) {
        val cur = out.lastOrNull()
        if (cur != null && cur.none { o -> w.x < o.x + o.w - 0.001f && o.x < w.x + w.w - 0.001f }) cur += w
        else out += mutableListOf(w)
    }
    return out
}

/** Live size/place of the widget being resized (saved when a handle is let go) */
object ResizeState { var geom by mutableStateOf<WidgetRef?>(null) }

@Composable
private fun WidgetRow(row: List<WidgetRef>, mode: Mode, page: Int) {
    BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 8.dp).height(row.maxOf { it.h }.dp),
        contentAlignment = AbsoluteAlignment.TopLeft) {
        val W = maxWidth
        val wPx = constraints.maxWidth.toFloat()
        row.forEach { r ->
            key(r.id) {
                Box(Modifier.absoluteOffset(x = W * r.x).width(W * r.w).height(r.h.dp)
                    .onGloballyPositioned { Drag.widgetRects[r.id] = it.boundsInRoot() }) {
                    DisposableEffect(r.id) { onDispose { Drag.widgetRects.remove(r.id) } }
                    WidgetBox(r, mode, page)
                    if (Ui.resizing == r.id) ResizeFrame(r, mode, page, wPx)
                }
            }
        }
    }
}

/** Samsung-style frame: drag the sides / corners to resize, the middle to move; ✓ to finish */
@Composable
private fun ResizeFrame(r0: WidgetRef, mode: Mode, page: Int, rowPx: Float) {
    val density = LocalDensity.current.density
    val stored = Store.pagesOf(mode).getOrNull(page)?.widgets?.firstOrNull { it.id == r0.id } ?: r0
    if (ResizeState.geom?.id != r0.id) ResizeState.geom = stored
    fun upd(f: (WidgetRef) -> WidgetRef) { ResizeState.geom = f(ResizeState.geom ?: stored) }
    fun snap(v: Float) = listOf(0f, 0.25f, 1f / 3, 0.5f, 2f / 3, 0.75f, 1f).firstOrNull { kotlin.math.abs(it - v) < 0.035f } ?: v
    fun commit() {
        val g = ResizeState.geom ?: return
        val x = snap(g.x).coerceIn(0f, 0.8f); val w = snap(g.x + g.w).coerceIn(x + 0.2f, 1f) - x
        Store.setWidgetGeom(mode, page, g.id, g.h, x, w)
        ResizeState.geom = Store.pagesOf(mode).getOrNull(page)?.widgets?.firstOrNull { it.id == g.id }
    }
    // edges: which sides a handle moves (left, top, right, bottom)
    @Composable
    fun BoxScope.Handle(al: Alignment, l: Boolean = false, t: Boolean = false, rt: Boolean = false, b: Boolean = false) {
        // 48dp touch area around the same 16dp dot, offset so the dot stays where it was
        val ox = when { l -> (-9).dp; rt -> 9.dp; else -> 0.dp }
        val oy = when { t -> (-9).dp; b -> 9.dp; else -> 0.dp }
        Box(Modifier.align(al).offset(x = ox, y = oy).size(48.dp)
            .semantics { contentDescription = "ידית שינוי גודל הווידג'ט" }.pointerInput(Unit) {
            detectDragGestures(onDragEnd = { commit() }, onDragCancel = { commit() }) { ch, d ->
                ch.consume()
                upd { g ->
                    var x = g.x; var w = g.w; var h = g.h.toFloat()
                    if (l) { val nx = (x + d.x / rowPx).coerceIn(0f, x + w - 0.2f); w += x - nx; x = nx }
                    if (rt) w = (w + d.x / rowPx).coerceIn(0.2f, 1f - x)
                    if (t) h -= d.y / density
                    if (b) h += d.y / density
                    g.copy(x = x, w = w, h = h.toInt().coerceIn(48, 700))
                }
            }
        }, contentAlignment = Alignment.Center) {
            Box(Modifier.size(16.dp).clip(CircleShape).background(Color.White).border(3.dp, Look.accentColor, CircleShape))
        }
    }
    var moveY by remember { mutableFloatStateOf(0f) }
    Box(Modifier.fillMaxSize()) {
        // the middle: only moves sideways (up/down is done with ▲ ▼, a drag used to swap widgets by accident)
        Box(Modifier.fillMaxSize().padding(14.dp).border(2.dp, Look.accentColor, Look.cardShape)
            .background(Look.accentColor.copy(alpha = 0.12f), Look.cardShape)
            .pointerInput(Unit) {
                detectHorizontalDragGestures(onDragEnd = { commit() }) { ch, dx ->
                    ch.consume()
                    upd { g -> g.copy(x = (g.x + dx / rowPx).coerceIn(0f, 1f - g.w)) }
                }
            })
        Handle(AbsoluteAlignment.TopLeft, l = true, t = true); Handle(Alignment.TopCenter, t = true); Handle(AbsoluteAlignment.TopRight, rt = true, t = true)
        Handle(AbsoluteAlignment.CenterLeft, l = true); Handle(AbsoluteAlignment.CenterRight, rt = true)
        Handle(AbsoluteAlignment.BottomLeft, l = true, b = true); Handle(Alignment.BottomCenter, b = true); Handle(AbsoluteAlignment.BottomRight, rt = true, b = true)
        Row(Modifier.align(Alignment.Center).clip(RoundedCornerShape(20.dp)).background(Color(0xEE172033)).padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            val ws = Store.pagesOf(mode).getOrNull(page)?.widgets ?: emptyList()
            val idx = ws.indexOfFirst { it.id == r0.id }
            if (idx > 0) Pill("▲", bg = Color(0x33FFFFFF), desc = "הזזת הווידג'ט למעלה") { commit(); Store.moveWidget(mode, page, r0.id, -1) }
            if (idx in 0 until ws.size - 1) Pill("▼", bg = Color(0x33FFFFFF), desc = "הזזת הווידג'ט למטה") { commit(); Store.moveWidget(mode, page, r0.id, 1) }
            Pill(if (r0.card) "▣ רקע" else "▢ רקע", bg = Color(0x33FFFFFF)) { Store.toggleWidgetCard(mode, page, r0.id) }
            Pill("🗑", bg = Color(0x55DC2626), desc = "מחיקת הווידג'ט") { Ui.resizing = 0; ResizeState.geom = null; Widgets.remove(mode, page, r0.id) }
            Pill("✓", bg = Look.accentColor, desc = "סיום שינוי הגודל") { commit(); Ui.resizing = 0; ResizeState.geom = null }
        }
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
    // 48dp touch area, the drawn circle stays 42dp
    Box(Modifier.size(48.dp).clip(CircleShape).semantics(mergeDescendants = true) {}.clickable(onClick = onClick),
        contentAlignment = Alignment.Center) {
        Box(Modifier.size(42.dp).clip(CircleShape).background(bg), contentAlignment = Alignment.Center) {
            Icon(icon, desc, tint = Color.White, modifier = Modifier.size(22.dp))
        }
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
    if (Store.auto && manual) {
        // clear manual state (proposal 17): a chip that says until when, and is itself the way back
        val until = java.text.SimpleDateFormat("HH:mm", he).format(java.util.Date(Store.manualUntil - 60_000))
        Row(Modifier.padding(top = 6.dp, start = 4.dp).clip(RoundedCornerShape(16.dp)).background(Glass)
            .semantics(mergeDescendants = true) { contentDescription = "מצב ידני עד $until, הקש לחזרה לאוטומטי" }
            .clickable { Store.backToAuto() }.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text("✋ ידני עד $until · חזרה לאוטומטי", color = Color.White, fontSize = 13.sp,
                style = LocalTextStyle.current.copy(shadow = textShadow))
        }
    }
}

@Composable
private fun RowScope.Seg(label: String, on: Boolean, color: Color, onClick: () -> Unit) =
    Box(Modifier.weight(1f).clip(RoundedCornerShape(20.dp)).background(if (on) color else Color.Transparent)
        .clickable(onClick = onClick).padding(vertical = 9.dp), contentAlignment = Alignment.Center) {
        Text(label, color = Color.White, fontSize = 15.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal)
    }

@Composable
private fun Card(modifier: Modifier = Modifier, content: @Composable () -> Unit) =
    // with see-through cards (like Samsung) the icons use the whole width
    if (Look.cardStyle == 3) Box(modifier.fillMaxWidth().padding(top = 4.dp)) { content() }
    else Box(modifier.fillMaxWidth().padding(top = 12.dp).clip(Look.cardShape).background(Glass).padding(14.dp)) { content() }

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
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        Ui.resumed++
        if (!granted) Apps.toast(c, "בלי גישה ליומן לא יוצגו אירועים בלו״ז")
    }
    val bucket = now / 300_000L
    val events by produceState(emptyList<Ev>(), Ui.resumed, bucket) { value = withContext(Dispatchers.IO) { Data.events(c, max = 30, days = 7) } }
    val granted = Data.has(c, Manifest.permission.READ_CALENDAR)
    Box(Modifier.fillMaxWidth().padding(top = 10.dp).clip(Look.cardShape).background(Glass)
        .padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 6.dp)) {
        Column {
            Row(Modifier.fillMaxWidth().clickable { Data.openCalendar(c) }, verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.DateRange, null, tint = Accent, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(5.dp))
                Text("הלו״ז" + if (events.size > 1) " · ${events.size} בשבוע הקרוב" else "", color = Soft, fontSize = 13.sp,
                    style = LocalTextStyle.current.copy(shadow = textShadow), modifier = Modifier.weight(1f))
                if (events.size > 1) Text("גלול ↕", color = Soft, fontSize = 13.sp,
                    style = LocalTextStyle.current.copy(shadow = textShadow), modifier = Modifier.padding(end = 8.dp))
                Text("ליומן ›", color = Soft, fontSize = 13.sp, style = LocalTextStyle.current.copy(shadow = textShadow))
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
                                    Text(if (nowOn) "עכשיו" else dayLabel(e.begin, now), color = Soft, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                        style = LocalTextStyle.current.copy(shadow = textShadow))
                                    Text(if (e.allDay) "כל היום" else hm(e.begin), color = if (nowOn) Color(0xFFFDBA74) else Color.White, fontSize = 14.sp)
                                }
                                Column(Modifier.weight(1f)) {
                                    Text(e.title, color = Color.White, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (e.where.isNotBlank()) Text(e.where, color = Soft, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                        style = LocalTextStyle.current.copy(shadow = textShadow))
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
    Column(Modifier.fillMaxSize()) {
        if (Ui.edit && Ui.resizing == 0) Row(Modifier.fillMaxWidth().background(GlassStrong, RoundedCornerShape(14.dp)).padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(title ?: info?.loadLabel(LocalContext.current.packageManager) ?: "ווידג'ט", color = Color.White, fontSize = 13.sp,
                modifier = Modifier.weight(1f).padding(start = 6.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            SmallBtn("▲", "הזזת הווידג'ט למעלה") { Store.moveWidget(mode, page, w.id, -1) }
            SmallBtn("▼", "הזזת הווידג'ט למטה") { Store.moveWidget(mode, page, w.id, 1) }
            SmallBtn("−", "הקטנת גובה הווידג'ט") { Store.resizeWidget(mode, page, w.id, -30) }
            SmallBtn("＋", "הגדלת גובה הווידג'ט") { Store.resizeWidget(mode, page, w.id, 30) }
            SmallBtn(if (w.card) "▣" else "▢", "רקע לווידג'ט") { Store.toggleWidgetCard(mode, page, w.id) }
            IconButton(onClick = { Widgets.remove(mode, page, w.id) }) { Icon(Icons.Default.Close, "הסרה", tint = Color(0xFFF87171)) }
        }
        val frame = Modifier.fillMaxWidth().weight(1f).clip(Look.cardShape)
            .then(if (w.card) Modifier.background(Glass).padding(10.dp) else Modifier)
        if (w.kind == "pending") PendingWidget(w, mode, page)
        else if (w.kind.isNotEmpty()) Box(frame) { BuiltinWidget(w) }
        else if (info == null) {
            Card { Text("הווידג'ט כבר לא זמין (האפליקציה הוסרה?). היכנס לעריכה כדי להסיר אותו.", color = Soft, fontSize = 13.sp) }
        } else BoxWithConstraints(frame) {
            val wDp = maxWidth.value.toInt(); val hDp = maxHeight.value.toInt()
            AndroidView(modifier = Modifier.fillMaxSize(), factory = { ctx ->
                Widgets.host.createView(ctx, w.id, info).apply { setAppWidget(w.id, info) }
            }, update = { v ->
                // the widget hears its real size, so e.g. "מסך בית" switches to its one-line look when short
                runCatching { v.updateAppWidgetOptions(Widgets.sizeOptions(wDp, hDp)) }
            })
        }
    }
}

@Composable
fun SmallBtn(s: String, desc: String? = null, onClick: () -> Unit) =
    // the row keeps its 36dp height; the touch area overflows to 48dp around the same glyph
    Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.requiredSize(48.dp).clip(CircleShape)
            .semantics(mergeDescendants = true) {
                contentDescription = desc ?: when (s) {
                    "▲" -> "למעלה"; "▼" -> "למטה"; "−" -> "הפחתה"; "＋", "+" -> "הוספה"
                    "→" -> "הקודם"; "←" -> "הבא"; else -> s
                }
            }.clickable(onClick = onClick), contentAlignment = Alignment.Center) {
            Text(s, color = Color.White, fontSize = 17.sp)
        }
    }

@Composable
private fun FavGrid(mode: Mode, page: Int, apps: List<String>, icon: androidx.compose.ui.unit.Dp = Look.iconSize.dp, extraRowPx: Int = 0, rowPx: Int = 0) {
    // empty cells at the end aren't drawn (they'd add blank rows); while dragging they stay so they can be filled
    val keys = Store.visible(apps).let { v -> if (Drag.active) v else v.dropLastWhile { Store.isGap(it) } }
    if (keys.none { !Store.isGap(it) } && !Ui.edit && !Drag.active) return
    Card {
        Column {
            if (keys.none { !Store.isGap(it) }) Text(if (Drag.active) "שחרר כאן כדי להוסיף לדף הזה" else "אין עדיין אפליקציות בדף הזה – הוסף למטה",
                color = Soft, fontSize = 13.sp, style = LocalTextStyle.current.copy(shadow = textShadow), modifier = Modifier.padding(vertical = 18.dp))
            IconGrid(keys, Store.cols, Slot.P(mode, page), icon, label = true, modifier = Modifier.fillMaxWidth(), extraRowPx = extraRowPx, rowPx = rowPx)
        }
    }
}

/** A widget that came with an imported layout: one tap adds the real widget in its place */
@Composable
private fun PendingWidget(w: WidgetRef, mode: Mode, page: Int) {
    val c = LocalContext.current
    val info = remember(w.prov, Apps.all) { Widgets.findProvider(w.prov, exact = true) }
    var choose by remember { mutableStateOf(false) }
    val name = info?.let { Widgets.appLabel(c, it.provider.packageName) + " · " + it.loadLabel(c.packageManager) }
        ?: (Widgets.appLabel(c, w.prov.substringBefore("/")) + " · בחירת ווידג'ט")
    if (choose) AlertDialog(onDismissRequest = { choose = false }, containerColor = Color(0xFF172033),
        title = { Text("איזה ווידג'ט של ${Widgets.appLabel(c, w.prov.substringBefore("/"))}?") },
        text = {
            Column {
                Widgets.ofPackage(w.prov).forEach { pi ->
                    TextButton(onClick = { choose = false; (c as? MainActivity)?.let { Widgets.add(it, pi, mode, page, replace = w) } },
                        modifier = Modifier.fillMaxWidth()) { Text(pi.loadLabel(c.packageManager), color = Color.White, modifier = Modifier.fillMaxWidth()) }
                }
            }
        },
        confirmButton = { TextButton(onClick = { choose = false }) { Text("ביטול") } })
    Box(Modifier.fillMaxWidth().height(w.h.dp.coerceAtMost(140.dp)).clip(Look.cardShape)
        .background(Look.accentColor.copy(alpha = 0.25f))
        .clickable {
            val a = c as? MainActivity
            if (info != null && a != null) Widgets.add(a, info, mode, page, replace = w)
            else if (Widgets.ofPackage(w.prov).isNotEmpty()) choose = true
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
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp).background(Look.cardColor(0.2f), Look.cardShape).padding(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
    Row(Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("דף ${page + 1}/$count", color = Color.White, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 6.dp))
        if (page > 0) SmallBtn("→", "הזזת הדף למיקום הקודם") { Store.movePage(mode, page, -1) }
        if (page < count - 1) SmallBtn("←", "הזזת הדף למיקום הבא") { Store.movePage(mode, page, 1) }
        if (count > 1) Pill(if (Store.mainOf(mode) == page) "⌂ ראשי" else "⌂ קבע כראשי",
            bg = if (Store.mainOf(mode) == page) Look.accentColor.copy(alpha = 0.5f) else Color(0x33FFFFFF)) { Store.setMain(mode, page) }
        if (count > 1) Pill("🗑", bg = Color(0x55DC2626), desc = "מחיקת הדף") { askDelete = true }
        Spacer(Modifier.weight(1f))
        Pill("✓ סיום", bg = Look.accentColor) { Ui.edit = false }
    }
    // the page's name (shown above the dots); empty = no name
    if ((ps?.currentPage ?: 0) < count) {
        var pname by remember(mode, page) { mutableStateOf(Store.pagesOf(mode).getOrNull(page)?.name ?: "") }
        androidx.compose.foundation.text.BasicTextField(value = pname,
            onValueChange = { pname = it; Store.setPageName(mode, page, it) },
            singleLine = true, cursorBrush = androidx.compose.ui.graphics.SolidColor(Look.accentColor),
            textStyle = LocalTextStyle.current.copy(color = Color.White, fontSize = 15.sp),
            decorationBox = { inner ->
                Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0x1FFFFFFF))
                    .padding(horizontal = 12.dp, vertical = 9.dp)) {
                    if (pname.isEmpty()) Text("שם הדף (למשל: עבודה, משפחה) – לא חובה", color = Soft, fontSize = 14.sp)
                    inner()
                }
            })
    }
    // adding to this page without leaving edit mode (proposal 16);
    // hidden on the extra "add a page" page, where there is no page to add to yet
    if ((ps?.currentPage ?: 0) < count) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Pill("＋ אפליקציה", Modifier.weight(1f)) { Ui.pick = PickTarget.Fav(mode, page); Ui.screen = Screen.DRAWER }
        Pill("＋ ווידג'ט", Modifier.weight(1f)) { Ui.widgetMode = mode; Ui.widgetPage = page; Ui.screen = Screen.PICK_WIDGET }
        Pill("＋ תיקייה", Modifier.weight(1f)) {
            val fk = Store.newFolder(emptyList(), "תיקייה חדשה")
            Store.addFav(mode, page, fk); Ui.openFolder = fk
        }
    }
    }
    if (askDelete) AlertDialog(onDismissRequest = { askDelete = false }, containerColor = Color(0xFF172033),
        title = { Text("למחוק את דף ${page + 1}?") },
        text = { Text("האפליקציות והווידג'טים שבדף הזה יוסרו מהמסך (האפליקציות עצמן נשארות בטלפון).") },
        confirmButton = { TextButton(onClick = { askDelete = false; Widgets.release(Store.removePage(mode, page)) }) { Text("מחיקה") } },
        dismissButton = { TextButton(onClick = { askDelete = false }) { Text("ביטול") } })
}

@Composable
fun Pill(s: String, modifier: Modifier = Modifier, bg: Color = Color(0x33FFFFFF), desc: String? = null, onClick: () -> Unit) =
    Box(modifier.clip(RoundedCornerShape(18.dp)).background(bg)
        .then(if (desc != null) Modifier.semantics(mergeDescendants = true) { contentDescription = desc } else Modifier)
        .clickable(onClick = onClick).padding(vertical = 10.dp, horizontal = 12.dp),
        contentAlignment = Alignment.Center) { Text(s, color = Color.White, fontSize = 14.sp, maxLines = 1) }

@Composable
private fun Dock() {
    Column(Modifier.fillMaxWidth()
        // swipe up from the bottom of the screen = the drawer comes up with the finger
        .drawerSwipe()
        .padding(horizontal = 12.dp, vertical = 8.dp)) {
        if (Look.showSearch) {
            Row(Modifier.fillMaxWidth().clip(Look.cardShape).background(Glass)
                // tapping "search" means typing: open the drawer with the keyboard up (swipe-up stays keyboard-free)
                .clickable { Ui.pick = null; Ui.searchFocus++; Ui.screen = Screen.DRAWER }
                .semantics(mergeDescendants = true) { contentDescription = "חיפוש אפליקציות ואנשי קשר, הקש כדי לחפש" }
                .padding(horizontal = 16.dp, vertical = 10.dp),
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
            else IconGrid(keys, keys.size, Slot.D, (if (Look.dockIconSize > 0) Look.dockIconSize else Look.iconSize).dp, label = false, modifier = Modifier.weight(1f).padding(vertical = 2.dp))
        } else Box(Modifier.fillMaxWidth().height(28.dp).onGloballyPositioned { Drag.dockRect = Rect.Zero }) {
            Box(Modifier.align(Alignment.Center).size(width = 48.dp, height = 5.dp).clip(CircleShape).background(Color(0x88FFFFFF)))
        }
    }
}

@Suppress("unused") private val keepIcons = listOf(Icons.Default.Add, Icons.Default.KeyboardArrowDown)

object FitCache { val map = HashMap<String, Float>(); val extra = HashMap<String, Int>(); val w = HashMap<String, Int>() }

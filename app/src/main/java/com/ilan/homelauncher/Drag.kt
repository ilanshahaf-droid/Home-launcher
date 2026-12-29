package com.ilan.homelauncher

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector2D
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.key
import kotlinx.coroutines.launch

/** Where an icon lives */
sealed class Slot {
    data class P(val mode: Mode, val page: Int) : Slot()   // a page of the home screen
    data object D : Slot()                                 // the dock
    data object W : Slot()                                 // the all-apps drawer
    data class F(val folder: String) : Slot()              // inside an open folder
}

/**
 * One global drag layer (like Samsung / Pixel launchers):
 * long-press an icon anywhere → it lifts and follows the finger; the icons around it slide aside;
 * it can move between pages (hold at the screen edge), between a page and the dock, out of the drawer,
 * or onto "הסרה". Long-press and release without moving opens the app menu.
 */
object Drag {
    class Entry(val key: String, val slot: Slot, val rect: Rect)

    val icons = HashMap<String, Entry>()
    val widgetRects = HashMap<Int, Rect>()          // widgets on screen, for long-press → resize
    var dockRect = Rect.Zero
    var pagerRect = Rect.Zero
    var removeRect = Rect.Zero
    var pager: PagerState? = null

    var key by mutableStateOf<String?>(null)
    var active by mutableStateOf(false)
    var pos by mutableStateOf(Offset.Zero)
    var overRemove by mutableStateOf(false)
    var edge by mutableIntStateOf(0)                  // -1 = finger at the left edge, 1 = right edge
    var mode by mutableStateOf(Mode.HOME)
    var work by mutableStateOf(mapOf<Int, List<String>>())
    var dock by mutableStateOf(listOf<String>())
    var source: Slot? = null
    var mergeKey by mutableStateOf<String?>(null)     // icon under the finger's center → drop makes a folder
    // a reorder waits until the finger rests on a spot for a moment (so you can pass over icons, or aim at one to make a folder)
    private var pendingSig = ""
    private var pendingAt = 0L
    private var pendingAct: (() -> Unit)? = null
    private var start = Offset.Zero
    private var moved = false
    private var pagesBefore = 0
    var haptic: HapticFeedback? = null

    fun id(slot: Slot, key: String) = when (slot) {
        is Slot.P -> "p" + slot.mode.key + slot.page + "|" + key
        Slot.D -> "d|$key"
        Slot.W -> "w|$key"
        is Slot.F -> "f" + slot.folder + "|" + key
    }

    /** The list to draw while dragging (null = draw the saved one) */
    fun appsFor(m: Mode, page: Int): List<String>? = if (key != null && active && m == mode) work[page] ?: emptyList() else null
    fun dockList(): List<String>? = if (key != null && active) dock else null
    fun isLifted(k: String) = active && key == k

    private fun usable(slot: Slot) = when (slot) {
        Slot.W -> Ui.screen == Screen.DRAWER && Ui.pick == null && DrawerMotion.pos <= 0.001f
        is Slot.F -> Ui.screen == Screen.HOME && Ui.openFolder == slot.folder
        else -> Ui.screen == Screen.HOME && DrawerMotion.pos >= 0.999f && !Ui.homeMenu && Ui.openFolder == null
    }

    fun hit(p: Offset): Entry? = if (Ui.menuFor != null) null else icons.values.firstOrNull { !Store.isGap(it.key) && it.rect.contains(p) && usable(it.slot) }

    private fun buzz(t: HapticFeedbackType = HapticFeedbackType.TextHandleMove) { if (Look.haptics) haptic?.performHapticFeedback(t) }

    // the layout as it was when the drag started: each new spot is worked out from it,
    // so hovering over many cells on the way doesn't leave a trail of empty cells and moved icons
    private var baseWork = mapOf<Int, List<String>>()
    private var baseDock = listOf<String>()
    private fun propose(sig: String, act: () -> Unit) {
        if (sig != pendingSig) { pendingSig = sig; pendingAt = System.currentTimeMillis(); pendingAct = { work = baseWork; dock = baseDock; act() } }
    }
    private fun clearPending() { pendingSig = ""; pendingAct = null }
    /** Called every ~50ms while dragging */
    fun tick() {
        val a = pendingAct ?: return
        if (System.currentTimeMillis() - pendingAt >= 170) { clearPending(); a() }
    }

    fun begin(e: Entry, finger: Offset) {
        key = e.key; source = e.slot; pos = finger; start = finger; moved = false
        overRemove = false; edge = 0; mergeKey = null; clearPending()
        if (e.slot != Slot.W && e.slot !is Slot.F) activate()
    }

    private fun activate() {
        mode = Store.mode()
        val pages = Store.pagesOf(mode)
        pagesBefore = pages.size
        // everything is kept, also icons that can't be shown right now (an app being updated, the list still loading);
        // they used to be dropped here and were then lost for good when the drag was saved
        work = pages.mapIndexed { i, p -> i to p.apps }.toMap()
        dock = Store.dock
        baseWork = work; baseDock = dock
        active = true
        if (source == Slot.W) { Ui.drawerQuery = ""; Ui.screen = Screen.HOME }
        if (source is Slot.F) Ui.openFolder = null          // dragging out of a folder: the folder closes, the page shows
    }

    fun move(finger: Offset, slop: Float, edgePx: Float) {
        pos = finger
        if (!moved && (finger - start).getDistance() > slop) moved = true
        if (!active) { if (moved) activate() else return }
        val k = key ?: return
        overRemove = false   // removing is done from the menu, not by dragging
        edge = 0
        if (overRemove) { mergeKey = null; clearPending(); return }
        when {
            dockRect.contains(finger) -> { mergeKey = null; hoverDock(k, finger) }
            pagerRect.contains(finger) -> {
                edge = when { finger.x < pagerRect.left + edgePx -> -1; finger.x > pagerRect.right - edgePx -> 1; else -> 0 }
                if (edge == 0) hoverPage(k, finger) else { mergeKey = null; clearPending() }
            }
            else -> { mergeKey = null; clearPending() }
        }
    }

    private fun currentPage() = pager?.currentPage ?: 0

    private fun nearest(slot: Slot, inList: List<String>, finger: Offset, slack: Float): Entry? =
        icons.values.filter { it.slot == slot && it.key in inList }
            .minByOrNull { (it.rect.center - finger).getDistanceSquared() }
            ?.takeIf { it.rect.inflate(slack).contains(finger) }

    /** Which grid cell (index in the page list) the finger is over, worked out from where the page's icons are */
    private fun cellAt(page: Int, list: List<String>, finger: Offset): Int? {
        val slot = Slot.P(mode, page)
        val cols = Store.cols
        // the grid is found from any icons that are on screen – the first cell may itself be empty
        // (it used to be the only anchor, so a page whose first cell was empty had no empty cells to drop into)
        val placed = list.mapIndexedNotNull { i, k ->
            if (Store.isGap(k)) null else icons.values.firstOrNull { it.slot == slot && it.key == k }?.rect?.let { i to it }
        }
        val (ai, a) = placed.firstOrNull() ?: return null
        val ar = ai / cols; val ac = ai % cols
        val sameRow = placed.firstOrNull { (i, _) -> i / cols == ar && i % cols != ac }
        val dx = sameRow?.let { (i, r) -> (r.center.x - a.center.x) / (i % cols - ac) }?.takeIf { kotlin.math.abs(it) > 4f }
            ?: if (placed.size > 1) placed.firstOrNull { (i, _) -> i % cols != ac }?.let { (i, r) -> (r.center.x - a.center.x) / (i % cols - ac) }
                ?.takeIf { kotlin.math.abs(it) > 4f } ?: -a.width else -a.width   // right-to-left by default
        val otherRow = placed.firstOrNull { (i, _) -> i / cols != ar }
        val dy = otherRow?.let { (i, r) -> (r.center.y - a.center.y) / (i / cols - ar) }?.takeIf { it > 4f } ?: a.height
        val col = ac + kotlin.math.round((finger.x - a.center.x) / dx).toInt()
        val row = ar + kotlin.math.round((finger.y - a.center.y) / dy).toInt()
        if (col !in 0 until cols || row < 0) return null
        val rows = maxOf((list.size + cols - 1) / cols, Store.rows)
        if (row > rows) return null              // at most one row past the last one (or the rows chosen in the design)
        if (finger.y > pagerRect.bottom) return null
        return row * cols + col
    }

    /** Takes k out (on a page its cell stays, empty) and returns where it was on the pages (page, index) */
    private fun takeOut(k: String): Pair<Int, Int>? {
        var at: Pair<Int, Int>? = null
        work = work.mapValues { (i, l) -> val x = l.indexOf(k); if (x >= 0) { at = i to x; l.toMutableList().also { it[x] = Store.newGap() } } else l }
        dock = dock - k
        return at
    }

    private fun hoverPage(k: String, finger: Offset) {
        val page = currentPage()
        val list = work[page] ?: emptyList()
        // an empty cell – between icons or after the last one: the icon goes exactly there
        val cell = cellAt(page, list, finger)
        // a cell that looks empty: a real gap, or an app that can't be shown (gone / not loaded) – that one is kept, not lost
        if (cell != null && (cell >= list.size || Store.isGap(list[cell]) || Apps.tile(list[cell]) == null)) {
            propose("pcell$page:$cell") {
                val from = takeOut(k)
                val l = (work[page] ?: emptyList()).toMutableList()
                while (l.size < cell) l += Store.newGap()
                val hidden = l.getOrNull(cell)?.takeIf { !Store.isGap(it) && it != k }
                if (cell < l.size) l[cell] = k else l += k
                work = work + (page to l)
                if (hidden != null) {
                    // the invisible app takes the dragged icon's old cell (or the end of this page)
                    if (from != null) work = work + (from.first to work[from.first]!!.toMutableList().also { it[from.second] = hidden })
                    else work = work + (page to work[page]!! + hidden)
                }
                buzz()
            }
            return
        }
        val near = nearest(Slot.P(mode, page), list, finger, 20f)
        if (near != null && near.key != k && !k.startsWith("folder:") && !Store.isGap(near.key) &&
            near.rect.deflate(near.rect.width * 0.27f).contains(finger)) {
            // aiming at the middle of another icon: drop = folder
            if (mergeKey != near.key) { mergeKey = near.key; buzz() }
            clearPending(); return
        }
        mergeKey = null
        if (near != null) {
            if (near.key == k) { clearPending(); return }
            val target = near.key
            // fixed places: the dragged icon takes this cell; an icon that was there moves to the dragged one's old cell
            propose("p$page:$target") {
                val idx = (work[page] ?: emptyList()).indexOf(target)
                if (idx >= 0) {
                    val from = takeOut(k)
                    val l = (work[page] ?: emptyList()).toMutableList()
                    l[idx] = k
                    if (!Store.isGap(target)) {
                        // the icon that was there takes the dragged one's old cell when it was on this page;
                        // otherwise it stays on this page (first empty cell, or the end) – never sent to another page
                        if (from != null && from.first == page) l[from.second] = target
                        else { val g = l.indexOfFirst { Store.isGap(it) }; if (g >= 0) l[g] = target else l += target }
                    }
                    work = work + (page to l); buzz()
                }
            }
        } else if (k !in list) {
            // empty space on the page: into the first empty cell, or after the last icon
            propose("pend$page") {
                takeOut(k)
                val l = (work[page] ?: emptyList()).toMutableList()
                val g = l.indexOfFirst { Store.isGap(it) }
                if (g >= 0) l[g] = k else l += k
                work = work + (page to l); buzz()
            }
        } else clearPending()
    }

    private fun hoverDock(k: String, finger: Offset) {
        val near = nearest(Slot.D, dock, finger, 40f)
        if (near != null && near.key == k) { clearPending(); return }
        val target = near?.key
        propose("d:$target") {
            if (k in dock) {
                if (target != null) {
                    val idx = dock.indexOf(target)
                    if (idx >= 0) { dock = (dock - k).toMutableList().also { it.add(idx.coerceIn(0, it.size), k) }; buzz() }
                }
            } else if (dock.size < 5) {
                val idx = if (target == null) dock.size else dock.indexOf(target).coerceAtLeast(0)
                takeOut(k)
                dock = dock.toMutableList().also { it.add(idx.coerceIn(0, it.size), k) }; buzz()
            } else if (target != null && target in dock) {
                // dock is full: swap with the icon under the finger, which goes to where the dragged one was
                val at = takeOut(k)
                val idx = dock.indexOf(target)
                dock = dock.toMutableList().also { it[idx] = k }
                val (pg, pi) = at ?: (currentPage() to (work[currentPage()]?.size ?: 0))
                val l = (work[pg] ?: emptyList()).toMutableList(); if (pi < l.size) l[pi] = target else l += target
                work = work + (pg to l); buzz()
            }
        }
    }

    /** Called when the edge-hold timer fires: returns the page to scroll to, adding a page past the last one */
    fun edgeTarget(rtl: Boolean): Int? {
        val ps = pager ?: return null
        val forward = if (rtl) edge < 0 else edge > 0
        val t = ps.currentPage + if (forward) 1 else -1
        if (t < 0) return null
        if (t >= Store.pagesOf(mode).size) {
            if (work[ps.currentPage].isNullOrEmpty()) return null   // don't stack empty pages
            Store.addPage(mode); work = work + (t to emptyList())
        }
        return t
    }

    fun end() {
        val k = key
        edge = 0
        if (k == null) return reset()
        if (!moved) {
            // a long press without moving: the app menu
            val from = when (val s = source) { is Slot.P -> PickTarget.Fav(s.mode, s.page); Slot.D -> PickTarget.Dock; is Slot.F -> PickTarget.InFolder(s.folder); else -> null }
            reset(); MenuState.ctx = MenuCtx(k, from); Ui.menuFor = k; return
        }
        if (!active) return reset()
        pendingAct?.let { clearPending(); it() }   // a reorder that was about to happen
        val m = mergeKey
        val fromFolder = (source as? Slot.F)?.folder
        if (fromFolder != null && m == fromFolder) { reset(); return }   // dropped back on its own folder: nothing changes
        if (m != null && !overRemove) {
            takeOut(k)
            if (m.startsWith("folder:")) Store.addToFolder(m, k)
            else {
                val fk = Store.newFolder(listOf(m, k))
                work = work.mapValues { (_, l) -> l.map { if (it == m) fk else it } }
                dock = dock.map { if (it == m) fk else it }
            }
        }
        if (overRemove) takeOut(k)
        else if (m == null && work.values.none { k in it } && k !in dock) {
            // dropped from the drawer on nothing in particular: end of the current page
            val p = currentPage(); val l = (work[p] ?: emptyList()).toMutableList()
            val g = l.indexOfFirst { Store.isGap(it) }; if (g >= 0) l[g] = k else l += k
            work = work + (p to l)
        }
        // save
        val pages = Store.pagesOf(mode)
        work.forEach { (i, l) -> if (i < pages.size && pages[i].apps != l) Store.setApps(mode, i, l) }
        if (Store.dock != dock) Store.updateDock(dock)
        if (fromFolder != null) Store.removeFromFolder(fromFolder, k)      // it now lives on the page (or another folder)
        // pages added while dragging that stayed empty go away
        for (i in Store.pagesOf(mode).size - 1 downTo pagesBefore) {
            val pg = Store.pagesOf(mode).getOrNull(i) ?: continue
            if (pg.apps.none { !Store.isGap(it) } && pg.widgets.isEmpty()) Store.removePage(mode, i)
        }
        buzz(HapticFeedbackType.LongPress)
        reset()
    }

    fun reset() { key = null; active = false; overRemove = false; edge = 0; source = null; mergeKey = null; clearPending() }
}

/** The single gesture loop that runs above everything (installed on the root) */
suspend fun PointerInputScope.dragGestures() {
    val slop = viewConfiguration.touchSlop
    val edgePx = 14.dp.toPx()   // only the very edge turns the page (the outer column of icons must stay reachable)
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val onIcon = Drag.hit(down.position)
        val onPage = Ui.screen == Screen.HOME && DrawerMotion.pos >= 0.999f && Drag.pagerRect.contains(down.position) && Ui.resizing == 0
        if (onIcon == null && !onPage) return@awaitEachGesture
        if (onIcon == null && Ui.openFolder != null) return@awaitEachGesture   // an open folder covers the page
        // wait for a long press; any movement or lift first = an ordinary tap / scroll
        val r = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
            var res = 0
            while (res == 0) {
                val ch = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id }
                res = when {
                    ch == null || !ch.pressed -> 1
                    (ch.position - down.position).getDistance() > slop -> {
                        val d = ch.position - down.position
                        // swipe up on an icon that has a notification: show it (instead of the drawer)
                        if (onIcon != null && Look.notifPreview && onIcon.slot != Slot.W && d.y < 0 && kotlin.math.abs(d.y) > kotlin.math.abs(d.x) * 1.3f
                            && Notifs.of(onIcon.key) != null) 3 else 2
                    }
                    else -> 0
                }
            }
            res
        }
        if (r == 3 && onIcon != null) {
            if (Look.haptics) Drag.haptic?.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            Ui.notifFor = onIcon.key
            while (true) {   // swallow the rest of the swipe
                val ev = awaitPointerEvent(PointerEventPass.Initial)
                ev.changes.forEach { it.consume() }
                if (ev.changes.none { it.pressed }) break
            }
            return@awaitEachGesture
        }
        if (r != null) return@awaitEachGesture
        if (onIcon == null) {
            if (Look.haptics) Drag.haptic?.performHapticFeedback(HapticFeedbackType.LongPress)
            // long press on a widget: its resize frame; on an empty spot: the home-screen menu
            val wid = Drag.widgetRects.entries.firstOrNull { it.value.contains(down.position) }?.key
            if (wid != null && !Look.lockLayout) Ui.resizing = wid
            else if (!Ui.edit) Ui.homeMenu = true
            return@awaitEachGesture
        }
        if (Look.haptics) Drag.haptic?.performHapticFeedback(HapticFeedbackType.LongPress)
        if (Look.lockLayout && onIcon.slot != Slot.W) {   // layout locked: just the app menu (the menu says it is locked)
            val from = when (val sl = onIcon.slot) { is Slot.P -> PickTarget.Fav(sl.mode, sl.page); Slot.D -> PickTarget.Dock; is Slot.F -> PickTarget.InFolder(sl.folder); else -> null }
            MenuState.ctx = MenuCtx(onIcon.key, from); Ui.menuFor = onIcon.key
            // the rest of this touch stays here, so it doesn't flip the page or open the drawer behind the menu
            while (true) {
                val ev = awaitPointerEvent(PointerEventPass.Initial)
                ev.changes.forEach { it.consume() }
                if (ev.changes.none { it.pressed }) break
            }
            return@awaitEachGesture
        }
        if (onIcon.slot != Slot.W) {
            val from = when (val sl = onIcon.slot) { is Slot.P -> PickTarget.Fav(sl.mode, sl.page); Slot.D -> PickTarget.Dock; is Slot.F -> PickTarget.InFolder(sl.folder); else -> null }
            MenuState.ctx = MenuCtx(onIcon.key, from); Ui.menuFor = onIcon.key
            // still holding: moving the finger turns it into a drag (like Samsung)
            // the page and the pager must not take this finger meanwhile (they used to flip the page / open the drawer)
            var startDrag = false
            while (true) {
                val ev = awaitPointerEvent(PointerEventPass.Initial)
                ev.changes.forEach { it.consume() }
                val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                if (!ch.pressed) break
                if ((ch.position - down.position).getDistance() > slop * 2f) { startDrag = true; break }
            }
            if (!startDrag) return@awaitEachGesture
            Ui.menuFor = null
        }
        Drag.begin(onIcon, down.position)
        try {
            while (true) {
                val ch = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                ch.consume()
                if (!ch.pressed) break
                Drag.move(ch.position, slop, edgePx)
            }
        } finally { Drag.end() }
    }
}

/** Registers an icon's place on screen so the drag layer can find it */
fun Modifier.dragSlot(slot: Slot, key: String): Modifier = composed {
    val id = Drag.id(slot, key)
    DisposableEffect(id) { onDispose { Drag.icons.remove(id) } }
    onGloballyPositioned { Drag.icons[id] = Drag.Entry(key, slot, it.boundsInRoot()) }
}

/** Slides an item smoothly to its new place when the list around it changes */
fun Modifier.animatePlacement(): Modifier = composed {
    val scope = rememberCoroutineScope()
    var target by remember { mutableStateOf(IntOffset.Zero) }
    var anim by remember { mutableStateOf<Animatable<IntOffset, AnimationVector2D>?>(null) }
    this.onPlaced { target = it.positionInParent().round() }
        .absoluteOffset {
            if (!Drag.active) { anim = null; return@absoluteOffset IntOffset.Zero }
            val a = anim ?: Animatable(target, IntOffset.VectorConverter).also { anim = it }
            if (a.targetValue != target) scope.launch { a.animateTo(target, spring(stiffness = Spring.StiffnessMediumLow)) }
            a.value - target
        }
}

/** A grid of icons in one layout, so icons glide between rows too */
@Composable
fun IconGrid(keys: List<String>, cols: Int, slot: Slot, iconSize: Dp, label: Boolean, modifier: Modifier = Modifier, extraRowPx: Int = 0, rowPx: Int = 0) {
    val n = cols.coerceAtLeast(1)
    Layout(modifier = modifier, content = {
        keys.forEach { k ->
            key(k) {
                val merge = Drag.mergeKey == k
                val sc by animateFloatAsState(if (merge) 1.18f else 1f, label = "merge")
                Box(Modifier.animatePlacement().dragSlot(slot, k)
                    .graphicsLayer { alpha = if (Drag.isLifted(k)) 0f else 1f; scaleX = sc; scaleY = sc },
                    contentAlignment = Alignment.Center) {
                    if (merge) Box(Modifier.matchParentSize().clip(RoundedCornerShape(18.dp)).background(Look.accentColor.copy(alpha = 0.35f)))
                    if (Store.isGap(k)) {
                        // an empty cell keeps its place; while dragging it shows faintly so you can aim at it
                        Box(Modifier.size(iconSize, iconSize + if (label && Look.labels) (6f + 17f * Look.textScale).dp else 0.dp)
                            .clip(RoundedCornerShape(16.dp)).background(if (Drag.active) Color(0x22FFFFFF) else Color.Transparent))
                    } else AppIcon(k, size = iconSize, label = label && Look.labels)
                }
            }
        }
    }) { ms, c ->
        val w = if (c.hasBoundedWidth) c.maxWidth else (n * 80.dp.roundToPx())
        val cw = w / n
        val ps = ms.map { it.measure(Constraints(minWidth = cw, maxWidth = cw)) }
        val base = ps.maxOfOrNull { it.height } ?: 0
        val rowH = maxOf(base, if (rowPx > 0) rowPx else base + extraRowPx)   // the row height the page worked out (never less than the icon needs)
        val rows = (ps.size + n - 1) / n
        layout(w, rows * rowH) { ps.forEachIndexed { i, p -> p.placeRelative((i % n) * cw, (i / n) * rowH + (rowH - base) / 2) } }
    }
}

/** The lifted icon that follows the finger, and the "remove" target at the top */
@Composable
fun DragOverlay() {
    val k = Drag.key ?: return
    if (!Drag.active) return
    if (Drag.mergeKey != null) {
        val bg by animateFloatAsState(if (Drag.overRemove) 1f else 0.55f, label = "rm")
        Box(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 40.dp, vertical = 6.dp).height(52.dp)
            .clip(RoundedCornerShape(26.dp)).background(Look.accentColor.copy(alpha = bg)),
            contentAlignment = Alignment.Center) {
            Text("שחרר ליצירת תיקייה 📁",
                color = Color.White, fontSize = 15.sp)
        }
    }
    val size = 58.dp
    // absolute coordinates: the screen is RTL, and a normal offset would mirror the x axis
    Box(Modifier.fillMaxSize().wrapContentSize(AbsoluteAlignment.TopLeft, unbounded = true)
        .absoluteOffset { (Drag.pos - Offset(size.toPx() / 2, size.toPx() / 2)).round() }
        .graphicsLayer { scaleX = 1.12f; scaleY = 1.12f; alpha = if (Drag.overRemove) 0.5f else 1f }
        .shadow(12.dp, RoundedCornerShape(18.dp))) {
        AppIcon(k, size = size, label = false, interactive = false, a11y = false)
    }
}

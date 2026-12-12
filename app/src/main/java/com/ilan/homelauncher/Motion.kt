package com.ilan.homelauncher

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * The all-apps drawer follows the finger: pos 1 = closed (below the screen), 0 = fully open.
 * Swipe up from the home screen pulls it up; swipe down when its list is at the top pushes it back down.
 */
object DrawerMotion {
    var pos by mutableFloatStateOf(1f)
    var heightPx = 2000f
    var dragging = false
    private var lastDy = 0f
    var target = 1f
        private set
    private var job: Job? = null
    var scope: CoroutineScope? = null

    val visible get() = pos < 0.999f || Ui.screen == Screen.DRAWER

    fun dragBy(dyPx: Float) {
        job?.cancel(); dragging = true
        if (dyPx != 0f) lastDy = dyPx
        pos = (pos + dyPx / heightPx).coerceIn(0f, 1f)
    }

    /** Finger lifted: open or close according to the speed (px/s, + = down), or else the position */
    fun settle(velocity: Float = 0f) {
        if (!dragging) return
        dragging = false
        val t = when {
            velocity < -350f -> 0f
            velocity > 350f -> 1f
            // a slow swipe goes the way the finger was last moving, once past a small distance
            lastDy < 0f -> if (pos < 0.88f) 0f else 1f
            else -> if (pos > 0.12f) 1f else 0f
        }
        animateTo(t, velocity / heightPx)
    }

    fun animateTo(t: Float, v: Float = 0f) {
        job?.cancel()
        target = t
        if (t == 0f && Ui.screen != Screen.DRAWER) Ui.screen = Screen.DRAWER
        if (t == 1f && Ui.screen == Screen.DRAWER) {
            val f = (Ui.pick as? PickTarget.Into)?.folder
            Ui.home(); if (f != null) Ui.openFolder = f
        }
        val s = scope ?: run { pos = t; return }
        job = s.launch {
            animate(pos, t, v, spring(dampingRatio = 1f, stiffness = 900f)) { value, _ -> pos = value }
        }
    }

    /** For the home pages: pull up past the end = open the drawer */
    val homeConnection = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            // drawer partly up and the finger goes back down: move the drawer, not the page
            if (dragging && pos < 1f && available.y > 0f) { dragBy(available.y); return Offset(0f, available.y) }
            return Offset.Zero
        }
        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            if (source == NestedScrollSource.UserInput && available.y < 0f && !Ui.edit && Drag.key == null) {
                dragBy(available.y); return Offset(0f, available.y)
            }
            return Offset.Zero
        }
        override suspend fun onPreFling(available: Velocity): Velocity {
            if (dragging) { settle(available.y); return available }
            return Velocity.Zero
        }
    }

    /** For the drawer list: pull down when at the top = close the drawer (from anywhere on the list) */
    val drawerConnection = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            if (dragging && pos > 0f && available.y < 0f) { dragBy(available.y); return Offset(0f, available.y) }
            return Offset.Zero
        }
        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            if (source == NestedScrollSource.UserInput && available.y > 0f) { dragBy(available.y); return Offset(0f, available.y) }
            return Offset.Zero
        }
        override suspend fun onPreFling(available: Velocity): Velocity {
            if (dragging) { settle(available.y); return available }
            return Velocity.Zero
        }
    }
}

/**
 * Vertical swipes on a non-scrolling area (clock, dock, drawer header).
 * Up (or any direction in the drawer) moves the drawer with the finger; onPullDown, if given, fires on a downward pull instead.
 */
fun Modifier.drawerSwipe(inDrawer: Boolean = false, onPullDown: (() -> Unit)? = null): Modifier = pointerInput(inDrawer, onPullDown != null) {
    val vt = VelocityTracker()
    var mode = 0          // 0 undecided, 1 drawer, 2 pull-down action
    var pulled = 0f
    detectVerticalDragGestures(
        onDragStart = { vt.resetTracking(); mode = 0; pulled = 0f },
        onDragEnd = { if (mode == 1) DrawerMotion.settle(vt.calculateVelocity().y) },
        onDragCancel = { if (mode == 1) DrawerMotion.settle(0f) }
    ) { ch, d ->
        vt.addPosition(ch.uptimeMillis, ch.position)
        if (mode == 0) mode = if (inDrawer || d < 0f || onPullDown == null) 1 else 2
        if (mode == 1) { if (!Ui.edit && Drag.key == null) { ch.consume(); DrawerMotion.dragBy(d) } }
        else { pulled += d; if (pulled > 110f) { pulled = -1e9f; onPullDown?.invoke() } }
    }
}

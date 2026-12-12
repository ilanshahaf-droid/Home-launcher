package com.ilan.homelauncher

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.zIndex
import kotlin.math.roundToInt

/**
 * A grid of app icons that can be reordered by long-press and drag.
 * Tap = open, long-press without moving = the app menu, long-press + move = drag to a new place.
 */
@Composable
fun ReorderGrid(keys: List<String>, cols: Int, from: PickTarget, iconSize: Dp, label: Boolean,
                onReorder: (List<String>) -> Unit, modifier: Modifier = Modifier) {
    val c = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val latestKeys by rememberUpdatedState(keys)
    val latestCols by rememberUpdatedState(cols)
    val latestReorder by rememberUpdatedState(onReorder)
    val latestFrom by rememberUpdatedState(from)

    // state that must survive recompositions while a drag is running
    val live = remember { mutableStateOf(keys) }
    var dragKey by remember { mutableStateOf<String?>(null) }
    var off by remember { mutableStateOf(Offset.Zero) }
    var cell by remember { mutableStateOf(IntSize(1, 1)) }

    val shown = if (dragKey != null) live.value else keys
    Column(modifier) {
        shown.chunked(cols.coerceAtLeast(1)).forEach { row ->
            Row(Modifier.fillMaxWidth()) {
                row.forEach { k ->
                    val dragging = dragKey == k
                    Box(Modifier.weight(1f)
                        .onSizeChanged { cell = it }
                        .zIndex(if (dragging) 1f else 0f)
                        .graphicsLayer {
                            if (dragging) { translationX = off.x; translationY = off.y; scaleX = 1.15f; scaleY = 1.15f; alpha = 0.92f }
                        }
                        .pointerInput(k) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                // 1 = tap, 2 = moved / taken by a scroll, null = long press
                                val r = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                                    var res = 0
                                    while (res == 0) {
                                        val ch = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
                                        res = when {
                                            ch == null -> 2
                                            !ch.pressed -> if (ch.isConsumed) 2 else 1
                                            ch.isConsumed || (ch.position - down.position).getDistance() > viewConfiguration.touchSlop -> 2
                                            else -> 0
                                        }
                                    }
                                    res
                                }
                                if (r == 1) { Apps.open(c, k); return@awaitEachGesture }
                                if (r == 2) return@awaitEachGesture

                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                live.value = latestKeys
                                dragKey = k; off = Offset.Zero
                                var moved = false
                                while (true) {
                                    val ch = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                                    if (!ch.pressed) { ch.consume(); break }
                                    off += ch.positionChange(); ch.consume()
                                    if (off.getDistance() > 28f) moved = true
                                    val l = live.value; val n = latestCols.coerceAtLeast(1)
                                    val idx = l.indexOf(k); if (idx < 0) continue
                                    val w = cell.width.toFloat().coerceAtLeast(1f); val h = cell.height.toFloat().coerceAtLeast(1f)
                                    val dir = if (rtl) -1 else 1          // in RTL, index grows to the left
                                    val col = idx % n; val rowI = idx / n
                                    val rows = (l.size + n - 1) / n
                                    val tCol = (col + dir * (off.x / w).roundToInt()).coerceIn(0, n - 1)
                                    val tRow = (rowI + (off.y / h).roundToInt()).coerceIn(0, rows - 1)
                                    val t = (tRow * n + tCol).coerceIn(0, l.size - 1)
                                    if (t != idx) {
                                        live.value = l.toMutableList().apply { removeAt(idx); add(t, k) }
                                        // keep the icon under the finger after it jumped to its new cell
                                        off -= Offset(dir * (t % n - col) * w, (t / n - rowI) * h)
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                }
                                val result = live.value
                                dragKey = null; off = Offset.Zero
                                if (moved) { if (result != latestKeys) latestReorder(result) }
                                else { MenuState.ctx = MenuCtx(k, latestFrom); Ui.menuFor = k }
                            }
                        }, contentAlignment = Alignment.Center) {
                        AppIcon(k, size = iconSize, label = label, from = from, interactive = false)
                    }
                }
                repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

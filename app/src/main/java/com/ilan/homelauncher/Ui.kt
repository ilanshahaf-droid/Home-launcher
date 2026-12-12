package com.ilan.homelauncher

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

val Glass = Color(0xB3101826)
val GlassStrong = Color(0xF00B1220)
val Accent = Color(0xFF14B8A6)
val Work = Color(0xFF6366F1)
val Soft = Color(0xFFB6C2D4)
val textShadow = Shadow(Color(0x99000000), blurRadius = 8f)

/** Context menu target: which app, and where it was long-pressed */
data class MenuCtx(val key: String, val from: PickTarget?)

object MenuState { var ctx: MenuCtx? = null }

@Composable
fun Root(act: MainActivity) {
    MaterialTheme(colorScheme = darkColorScheme(primary = Accent, secondary = Work)) {
        val haptic = LocalHapticFeedback.current
        Drag.haptic = haptic
        Box(Modifier.fillMaxSize().pointerInput(Unit) { dragGestures() }) {
            AnimatedContent(targetState = Ui.screen, label = "screen", transitionSpec = {
                if (targetState == Screen.DRAWER) (slideInVertically { it / 6 } + fadeIn()) togetherWith fadeOut()
                else fadeIn() togetherWith fadeOut()
            }) { s ->
                when (s) {
                    Screen.HOME -> HomeScreen(act)
                    Screen.DRAWER -> DrawerScreen()
                    Screen.SETTINGS -> SettingsScreen()
                    Screen.PICK_WIDGET -> WidgetPicker(act)
                }
            }
            DragOverlay()
            if (Ui.menuFor != null) AppMenu()
        }
    }
}

@Composable
fun rememberIcon(key: String): ImageBitmap? {
    val c = LocalContext.current
    val all = Apps.all
    val v by produceState<ImageBitmap?>(null, key, all) { value = withContext(Dispatchers.IO) { Apps.icon(c, key) } }
    return v
}

/** An app or web-app icon with optional label and an update dot */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AppIcon(key: String, size: Dp = 54.dp, label: Boolean = true, from: PickTarget? = null,
            onClick: (() -> Unit)? = null, modifier: Modifier = Modifier, interactive: Boolean = true) {
    val c = LocalContext.current
    val t = Apps.tile(key) ?: return
    val hasUpdate = t.pkg != null && Updates.available.containsKey(t.pkg)
    // long-press / drag is handled by the global drag layer (Drag.kt); here only the tap
    val click = if (!interactive) Modifier else Modifier.combinedClickable(
        onClick = { if (onClick != null) onClick() else Apps.open(c, key) })
    Column(modifier
        .clip(RoundedCornerShape(14.dp))
        .then(click)
        .padding(vertical = 6.dp, horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Box {
            if (t.web && t.iconRes != 0) {
                Image(painterResource(t.iconRes), t.label, Modifier.size(size).shadow(4.dp, RoundedCornerShape(size * 0.28f))
                    .clip(RoundedCornerShape(size * 0.28f)))
            } else if (t.web) {
                Box(Modifier.size(size).shadow(4.dp, RoundedCornerShape(size * 0.3f)).clip(RoundedCornerShape(size * 0.3f))
                    .background(Brush.linearGradient(listOf(t.color, t.color.copy(alpha = 0.75f)))),
                    contentAlignment = Alignment.Center) {
                    Text(t.label.take(2), color = Color.White, fontWeight = FontWeight.Bold, fontSize = (size.value * 0.34f).sp)
                }
            } else {
                val bmp = rememberIcon(key)
                if (bmp != null) Image(bmp, t.label, Modifier.size(size))
                else Box(Modifier.size(size).clip(RoundedCornerShape(size * 0.3f)).background(Color(0x33FFFFFF)))
            }
            if (hasUpdate) Box(Modifier.align(Alignment.TopStart).offset((-2).dp, (-2).dp).size(14.dp)
                .clip(CircleShape).background(Color(0xFFF97316)))
        }
        if (label) {
            Spacer(Modifier.height(4.dp))
            Text(t.label, color = Color.White, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center, style = TextStyle(shadow = textShadow), modifier = Modifier.width(size + 18.dp))
        }
    }
}

@Composable
fun AppMenu() {
    val c = LocalContext.current
    val ctx = MenuState.ctx ?: return
    val key = ctx.key
    val t = Apps.tile(key) ?: run { Ui.menuFor = null; return }
    val close = { Ui.menuFor = null }
    val items = mutableListOf<Pair<String, () -> Unit>>()
    fun item(label: String, act: () -> Unit) { items += label to act }
    val pkg = t.pkg
    if (pkg != null && Updates.available.containsKey(pkg)) item("⬇  עדכון זמין – להורדה") { Updates.download(c, pkg) }
    val from = ctx.from
    if (from is PickTarget.Fav) {
        val count = Store.pagesOf(from.m).size
        item("→  הזזה ימינה") { Store.moveFav(from.m, from.page, key, -1) }
        item("←  הזזה שמאלה") { Store.moveFav(from.m, from.page, key, 1) }
        if (from.page > 0) item("⇥  העברה לדף הקודם") { Store.moveToPage(from.m, from.page, from.page - 1, key) }
        if (from.page < count - 1) item("⇤  העברה לדף הבא") { Store.moveToPage(from.m, from.page, from.page + 1, key) }
        item("✕  הסרה מהמסך") { Store.removeFav(from.m, from.page, key) }
    }
    for (m in Mode.entries) if (key !in Store.allApps(m))
        item("＋  הוספה למסך ה${m.title}") { Store.addFav(m, 0, key) }
    if (from is PickTarget.Dock) item("✕  הסרה מהסרגל התחתון") { Store.updateDock(Store.dock - key) }
    else if (key !in Store.dock && Store.dock.size < 5) item("＋  הוספה לסרגל התחתון") { Store.updateDock(Store.dock + key) }
    if (pkg != null) {
        item("ⓘ  פרטי האפליקציה") { Apps.info(c, pkg) }
        if (from == null) item("◌  הסתרה מרשימת האפליקציות") { Store.hide(pkg) }
        item("🗑  הסרת התקנה") { Apps.uninstall(c, pkg) }
    }
    AlertDialog(onDismissRequest = close, confirmButton = { TextButton(onClick = close) { Text("סגירה") } },
        title = { Text(t.label) }, containerColor = Color(0xFF172033),
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                items.forEach { (label, act) ->
                    TextButton(onClick = { act(); close() }, modifier = Modifier.fillMaxWidth()) {
                        Text(label, Modifier.fillMaxWidth(), color = Color.White, fontSize = 16.sp)
                    }
                }
            }
        })
}

@Composable
fun SectionTitle(s: String, modifier: Modifier = Modifier) =
    Text(s, color = Soft, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = modifier.padding(top = 18.dp, bottom = 6.dp))

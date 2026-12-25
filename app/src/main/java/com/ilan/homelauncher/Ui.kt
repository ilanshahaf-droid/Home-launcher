package com.ilan.homelauncher

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.LocalOverscrollConfiguration
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.delay
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.absoluteOffset
import androidx.core.graphics.drawable.toBitmap
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.LocalTextStyle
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

val Glass: Color get() = Look.cardColor()
val GlassStrong: Color get() = Color(0xF00B1220)
val Accent: Color get() = Look.accentColor
val Work = Color(0xFF6366F1)
val Soft = Color(0xFFCBD8EA)   // bright enough to read on a see-through card over a light wallpaper
val textShadow = Shadow(Color(0x99000000), blurRadius = 8f)

/** Context menu target: which app, and where it was long-pressed */
data class MenuCtx(val key: String, val from: PickTarget?)

object MenuState { var ctx: MenuCtx? = null }

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Root(act: MainActivity) {
    val base = LocalDensity.current
    // text size and font from the design settings apply everywhere
    CompositionLocalProvider(LocalDensity provides Density(base.density, base.fontScale * Look.textScale)) {
    MaterialTheme(colorScheme = darkColorScheme(primary = Accent, secondary = Work)) {
        CompositionLocalProvider(LocalTextStyle provides LocalTextStyle.current.copy(fontFamily = Look.family),
            LocalOverscrollConfiguration provides null) {
        val haptic = LocalHapticFeedback.current
        Drag.haptic = haptic
        // Back on the home screen (or returning from another app) no text field keeps
        // focus, so the keyboard never rises by itself; only tapping search opens it.
        val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
        LaunchedEffect(Ui.resumed, Ui.screen) {
            if (Ui.screen == Screen.HOME) focusManager.clearFocus()
        }
        LaunchedEffect(Drag.key) { while (Drag.key != null) { delay(50); Drag.tick() } }
        val scope = rememberCoroutineScope()
        DrawerMotion.scope = scope
        // a Home / Back / button that changes the screen moves the drawer (unless a finger is moving it)
        LaunchedEffect(Ui.screen) {
            if (!DrawerMotion.dragging) {
                val want = if (Ui.screen == Screen.DRAWER) 0f else 1f
                if (DrawerMotion.target != want || DrawerMotion.pos != want) DrawerMotion.animateTo(want)
            }
        }
        Box(Modifier.fillMaxSize().onSizeChanged { DrawerMotion.heightPx = it.height.toFloat().coerceAtLeast(1f) }
            .pointerInput(Unit) { dragGestures() }.pointerInput(Unit) { homeGestures(act) }.pointerInput(Unit) { widgetTouch() }) {
            val main = Ui.screen == Screen.HOME || Ui.screen == Screen.DRAWER
            AnimatedContent(targetState = main, label = "screen", transitionSpec = { fadeIn() togetherWith fadeOut() }) { isMain ->
                if (isMain) Box(Modifier.fillMaxSize()) {
                    HomeScreen(act)
                    if (DrawerMotion.visible) {
                        // dim the home screen as the drawer comes up, then the drawer itself, following the finger
                        Box(Modifier.fillMaxSize().graphicsLayer { alpha = (1f - DrawerMotion.pos) }.background(Color(0x88000000)))
                        // the drawer rises with the finger and fades in, so there is no hard edge sliding over the home screen
                        Box(Modifier.fillMaxSize().graphicsLayer {
                            val p = DrawerMotion.pos
                            translationY = p * size.height * 0.35f
                            alpha = (1f - p * 1.25f).coerceIn(0f, 1f)
                        }) { DrawerScreen() }
                    }
                } else when (Ui.screen) {
                    Screen.SETTINGS -> SettingsScreen()
                    Screen.DESIGN -> DesignScreen()
                    Screen.PICK_WIDGET -> WidgetPicker(act)
                    else -> {}
                }
            }
            DragOverlay()
            if (Ui.homeMenu) HomeMenu()
            if (Ui.openFolder != null) FolderDialog()
            if (Ui.menuFor != null) AppMenu()
            if (Ui.notifFor != null) NotifPopup()
            UndoBar()
        }
        }
    }
    }
}

@Composable
fun rememberIcon(key: String): ImageBitmap? {
    val c = LocalContext.current
    val all = Apps.all
    val v by produceState<ImageBitmap?>(null, key, all, Look.shape) { value = withContext(Dispatchers.IO) { Apps.icon(c, key) } }
    return v
}

/** An app or web-app icon with optional label and an update dot */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AppIcon(key: String, size: Dp = 54.dp, label: Boolean = true, from: PickTarget? = null,
            onClick: (() -> Unit)? = null, modifier: Modifier = Modifier, interactive: Boolean = true, a11y: Boolean = true) {
    val c = LocalContext.current
    val t = Apps.tile(key) ?: return
    val hasUpdate = t.pkg != null && Updates.available.containsKey(t.pkg)
    // long-press / drag is handled by the global drag layer (Drag.kt); here only the tap
    val click = if (!interactive || t.cell != 0) Modifier else Modifier.combinedClickable(
        onClick = {
            when {
                onClick != null -> onClick()
                t.pendingProv.isNotEmpty() -> {
                    val info = Widgets.findProvider(t.pendingProv)
                    val a = c as? MainActivity
                    if (info != null && a != null) Widgets.addCell(a, info, key) else Apps.toast(c, "הווידג'ט לא נמצא בטלפון")
                }
                else -> Apps.open(c, key)
            }
        })
    // one TalkBack stop per icon: name, folder size, notification count, update
    val badgeCount = if (Look.badges == 0) 0 else Badges.of(key)
    val desc = buildString {
        append(t.label)
        if (t.folder != null) append(", תיקייה, ${t.folder.apps.size} אפליקציות")
        if (badgeCount > 0) append(if (badgeCount == 1) ", התראה אחת" else ", $badgeCount התראות")
        if (hasUpdate && Look.showBadges) append(", עדכון זמין")
    }
    Column(modifier
        .clip(RoundedCornerShape(14.dp))
        .then(click)
        .then(if (a11y) Modifier.semantics(mergeDescendants = true) { contentDescription = desc } else Modifier)
        .padding(vertical = 6.dp, horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Box {
            val webShape = if (Look.shape == 0) RoundedCornerShape(size * 0.28f) else Look.iconShape(size)
            when {
                t.cell != 0 -> CellWidget(t.cell, size)
                t.pendingProv.isNotEmpty() -> Box(Modifier.size(size).clip(RoundedCornerShape(size * 0.3f))
                    .background(Look.accentColor.copy(alpha = 0.35f)), contentAlignment = Alignment.Center) {
                    Text("＋", color = Color.White, fontSize = (size.value * 0.45f).sp)
                }
                t.folder != null -> {
                    // 2×2 or 3×3 preview of the apps inside; colored, or grey glass like Samsung
                    val n = if (Look.folderGrid == 9) 3 else 2
                    val gap = size * (if (n == 3) 0.04f else 0.06f)
                    val mini = (size * (if (n == 3) 0.78f else 0.76f) - gap * (n - 1)) / n
                    val fShape = when (Look.folderShape) {
                        1 -> CircleShape
                        2 -> RoundedCornerShape(size * 0.14f)
                        3 -> webShape
                        else -> RoundedCornerShape(size * 0.34f)
                    }
                    Box(Modifier.size(size).then(if (Look.folderLook == 2 || Look.folderBorder > 0) Modifier else Modifier.shadow(4.dp, fShape)).clip(fShape)
                        .background(folderBg(t.folder, t.color))
                        .then(when (Look.folderBorder) {
                            1 -> Modifier.border(1.dp, Color(0x66FFFFFF), fShape)
                            2 -> Modifier.border(2.dp, Color(0xCCFFFFFF), fShape)
                            else -> Modifier
                        }),
                        contentAlignment = Alignment.Center) {
                        Column(verticalArrangement = Arrangement.spacedBy(gap)) {
                            t.folder.apps.filter { Apps.tile(it) != null }.take(n * n).chunked(n).forEach { row ->
                                androidx.compose.foundation.layout.Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                                    row.forEach { MiniIcon(it, mini) }
                                }
                            }
                        }
                    }
                }
                t.web && t.iconRes != 0 -> Image(painterResource(t.iconRes), null, Modifier.size(size).shadow(4.dp, webShape).clip(webShape))
                t.web -> Box(Modifier.size(size).shadow(4.dp, webShape).clip(webShape)
                    .background(Brush.linearGradient(listOf(t.color, t.color.copy(alpha = 0.75f)))),
                    contentAlignment = Alignment.Center) {
                    Text(t.label.take(2), color = Color.White, fontWeight = FontWeight.Bold, fontSize = (size.value * 0.34f).sp)
                }
                else -> {
                    val bmp = rememberIcon(key)
                    if (bmp != null) Image(bmp, null, Modifier.size(size).clip(Look.iconShape(size)))
                    else Box(Modifier.size(size).clip(RoundedCornerShape(size * 0.3f)).background(Color(0x33FFFFFF)))
                }
            }
            if (hasUpdate && Look.showBadges) Box(Modifier.align(Alignment.TopStart).offset((-2).dp, (-2).dp).size(14.dp)
                .clip(CircleShape).background(Color(0xFFF97316)))
            // notification count (like Samsung): top corner, number or dot
            val count = badgeCount
            if (count > 0) Box(Modifier.align(Alignment.TopEnd).offset(4.dp, (-4).dp)
                .size(if (Look.badges == 2) (size * 0.36f).coerceAtLeast(18.dp) else 12.dp)
                .clip(CircleShape).background(Color(0xFFF4511E)), contentAlignment = Alignment.Center) {
                if (Look.badges == 2) Text(if (count > 99) "99+" else count.toString(), color = Color.White,
                    fontSize = (size.value * 0.2f).coerceAtLeast(10f).sp, fontWeight = FontWeight.Bold, maxLines = 1)
            }
        }
        if (label && Look.labelLines > 0) {
            Spacer(Modifier.height(4.dp))
            val fl = t.folder
            val lines = Look.labelLines
            // two-line names reserve the full two-line height so rows stay aligned
            Text(t.label, color = if (fl != null && fl.labelColor != 0L) Color(fl.labelColor) else Color.White,
                fontSize = if (fl != null && fl.labelSize > 0f) fl.labelSize.sp else 13.sp, maxLines = lines, overflow = TextOverflow.Ellipsis,
                lineHeight = 16.sp,
                textAlign = TextAlign.Center, style = LocalTextStyle.current.copy(shadow = textShadow),
                modifier = Modifier.width(size + 18.dp).then(if (lines == 2) Modifier.height((34f * Look.textScale).dp) else Modifier))
        }
    }
}

/** A small (1×1) widget shown in a grid cell instead of an icon, e.g. the contacts "מועדפים" widget */
@Composable
fun CellWidget(id: Int, size: Dp) {
    val info = androidx.compose.runtime.remember(id) { Widgets.mgr.getAppWidgetInfo(id) }
    if (info == null) { Box(Modifier.size(size).clip(RoundedCornerShape(size * 0.3f)).background(Color(0x33FFFFFF))); return }
    // takes exactly an icon's room in the layout (so its label lines up with the row), the widget itself may spill a little
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
    androidx.compose.ui.viewinterop.AndroidView(modifier = Modifier.requiredSize(size + 12.dp), factory = { ctx ->
        Widgets.host.createView(ctx, id, info).apply { setAppWidget(id, info); setPadding(0, 0, 0, 0) }
    }, update = { v -> runCatching { v.updateAppWidgetOptions(Widgets.sizeOptions(size.value.toInt() + 12, size.value.toInt() + 12)) } })
    }
}

/** A folder's own background (from its ⋯ settings), else the design default */
fun folderBg(f: Folder, base: Color): Color {
    var def = when (Look.folderLook) { 1 -> Color(0xCCB9BCC2); 2 -> Color(0x40FFFFFF); else -> base.copy(alpha = 0.55f) }
    if (Look.folderTint != 0L) def = Color(Look.folderTint).copy(alpha = def.alpha)
    if (Look.folderAlpha >= 0f) def = def.copy(alpha = Look.folderAlpha)
    val c = if (f.bg != 0L) Color(f.bg).copy(alpha = def.alpha) else def
    return if (f.alpha >= 0f) c.copy(alpha = f.alpha) else c
}

/** Small icon used inside a folder tile */
@Composable
fun MiniIcon(key: String, size: Dp) {
    val t = Apps.tile(key) ?: return
    when {
        t.web && t.iconRes != 0 -> Image(painterResource(t.iconRes), null, Modifier.size(size).clip(RoundedCornerShape(size * 0.28f)))
        t.web -> Box(Modifier.size(size).clip(RoundedCornerShape(size * 0.28f)).background(t.color))
        else -> { val b = rememberIcon(key); if (b != null) Image(b, null, Modifier.size(size)) else Spacer(Modifier.size(size)) }
    }
}

@Composable
fun AppMenu() {
    val c = LocalContext.current
    val ctx = MenuState.ctx ?: return
    val key = ctx.key
    val t = Apps.tile(key) ?: run { Ui.menuFor = null; return }
    val close = { Ui.menuFor = null }
    val pkg = t.pkg
    val from = ctx.from
    val isFolder = key.startsWith("folder:")
    var sub by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(0) }   // 0 main, 1 folders, 2 more
    val sc = androidx.compose.runtime.remember(pkg) { if (pkg != null && !isFolder) Shortcuts.of(c, pkg) else emptyList() }
    val nf = if (isFolder) null else Notifs.of(key)

    // the buttons at the bottom: folder, delete (from the screen), remove (uninstall), details
    data class Act(val icon: String, val label: String, val run: () -> Unit, val keepOpen: Boolean = false)
    val acts = mutableListOf<Act>()
    if (isFolder) acts += Act("✎", "עריכה", { Ui.openFolder = key })
    else if (from is PickTarget.Fav || from is PickTarget.InFolder) acts += Act("▣", "תיקייה", { sub = 1 }, true)
    if (pkg != null && !isFolder && Apps.canUninstall(c, pkg)) acts += Act("🗑", "הסרה", { Apps.uninstall(c, pkg) })
    when {
        from is PickTarget.Fav -> acts += Act("⊖", "מחיקה", { val b = Store.toJson().toString(); Store.removeFav(from.m, from.page, key); Ui.undo = "\"${t.label}\" הוסר מהמסך" to b })
        from is PickTarget.InFolder -> acts += Act("⊖", "מחיקה", { val b = Store.toJson().toString(); Store.removeFromFolder(from.folder, key); Ui.undo = "\"${t.label}\" הוסר מהתיקייה" to b })
        from is PickTarget.Dock -> acts += Act("⊖", "מחיקה", { val b = Store.toJson().toString(); Store.updateDock(Store.dock - key); Ui.undo = "\"${t.label}\" הוסר מהסרגל" to b })
    }
    if (pkg != null && !isFolder) acts += Act("ⓘ", "פרטים", { Apps.info(c, pkg) })
    val more = emptyList<Pair<String, () -> Unit>>()

    val r = Drag.icons.values.firstOrNull { it.key == key }?.rect
    val dens = androidx.compose.ui.platform.LocalDensity.current
    val ink = Color(0xFF1B1D22)
    Box(Modifier.fillMaxSize().background(Color(0x33000000)).clickable(interactionSource = androidx.compose.runtime.remember {
        androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null) { close() }) {
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
            val screenH = maxHeight; val screenW = maxWidth
            val w = (screenW * 0.69f).coerceIn(250.dp, 300.dp)
            val iconTop = with(dens) { (r?.top ?: 300f).toDp() }
            val iconBottom = with(dens) { (r?.bottom ?: 360f).toDp() }
            val cx = with(dens) { ((r?.center?.x) ?: 400f).toDp() }
            val x = (cx - w / 2).coerceIn(10.dp, screenW - w - 10.dp)
            val below = iconTop < screenH * 0.42f
            val shape = RoundedCornerShape(30.dp)
            Column(Modifier
                .align(if (below) androidx.compose.ui.AbsoluteAlignment.TopLeft else androidx.compose.ui.AbsoluteAlignment.BottomLeft)
                .then(if (below) Modifier.padding(top = (iconBottom - 18.dp).coerceAtLeast(0.dp)) else Modifier.padding(bottom = (screenH - iconTop - 6.dp).coerceAtLeast(0.dp)))
                .absoluteOffset(x = x)
                .width(w).heightIn(max = screenH * 0.62f)
                .shadow(16.dp, shape).clip(shape)
                .background(Color(0xF0E9EBEF))
                .clickable(interactionSource = androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null) {}) {
                // title: app name and ⓘ (like Samsung)
                androidx.compose.foundation.layout.Row(Modifier.fillMaxWidth().padding(start = 22.dp, end = 14.dp, top = 16.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(t.label, color = ink, fontSize = 19.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    if (pkg != null && !isFolder) Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
                        Box(Modifier.requiredSize(48.dp).clip(CircleShape)
                            .semantics(mergeDescendants = true) { contentDescription = "פרטי האפליקציה" }
                            .clickable { close(); Apps.info(c, pkg) }, contentAlignment = Alignment.Center) {
                            Text("ⓘ", color = ink, fontSize = 22.sp)
                        }
                    }
                }
                Column(Modifier.weight(1f, fill = false).verticalScroll(androidx.compose.foundation.rememberScrollState())) {
                    if (sub == 1) {
                        MenuRow("‹", "חזרה", ink, dim = true) { sub = 0 }
                        if (from is PickTarget.Fav) {
                            MenuRow("＋", "תיקייה חדשה", ink) { close(); Ui.openFolder = Store.makeFolderAt(from.m, from.page, key) }
                            Store.allApps(from.m).filter { it.startsWith("folder:") }.forEach { fk ->
                                MenuRow("📁", Store.folder(fk)?.name ?: "", ink) { close(); Store.removeFav(from.m, from.page, key); Store.addToFolder(fk, key) }
                            }
                        }
                        if (from is PickTarget.InFolder) {   // move to another folder
                            Store.allApps(Store.mode()).filter { it.startsWith("folder:") && it != from.folder }.forEach { fk ->
                                MenuRow("📁", Store.folder(fk)?.name ?: "", ink) { close(); Store.removeFromFolder(from.folder, key); Store.addToFolder(fk, key) }
                            }
                        }
                    } else sc.forEach { s ->
                        val ic = androidx.compose.runtime.remember(s.id) { Shortcuts.icon(c, s)?.let { d -> runCatching { d.toBitmap(72, 72).asImageBitmap() }.getOrNull() } }
                        androidx.compose.foundation.layout.Row(Modifier.fillMaxWidth().clickable { close(); Shortcuts.start(c, s) }
                            .padding(horizontal = 20.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(34.dp).clip(CircleShape).background(Color.White), contentAlignment = Alignment.Center) {
                                if (ic != null) Image(ic, null, Modifier.size(24.dp))
                            }
                            Spacer(Modifier.width(14.dp))
                            Text((s.shortLabel ?: s.longLabel ?: "").toString(), color = ink, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                if (sub == 0 && Look.lockLayout && !isFolder) androidx.compose.foundation.layout.Row(Modifier.fillMaxWidth()
                    .clickable { Look.lockLayout = false; Look.save(); Apps.toast(c, "הסידור פתוח – לחיצה ארוכה וגרירה מזיזה סמלים") }
                    .padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("🔒", fontSize = 15.sp); Spacer(Modifier.width(10.dp))
                    Text("הסידור נעול, אי אפשר לגרור · הקש לביטול", color = ink.copy(alpha = 0.7f), fontSize = 13.sp)
                }
                if (sub == 0) {
                    // bottom strip with outline buttons
                    androidx.compose.foundation.layout.Row(Modifier.fillMaxWidth().padding(top = 8.dp).background(Color(0x14000000))
                        .padding(horizontal = 6.dp, vertical = 10.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                        acts.filter { it.label != "פרטים" }.forEach { a ->
                            Column(Modifier.weight(1f).clip(RoundedCornerShape(14.dp))
                                .clickable { if (!a.keepOpen) close(); a.run() }.padding(vertical = 4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(a.icon, color = ink, fontSize = 21.sp)
                                Text(a.label, color = ink, fontSize = 13.sp, maxLines = 1, softWrap = false)
                            }
                        }
                    }
                } else Spacer(Modifier.height(10.dp))
            }
        }
    }
}

@Composable
private fun MenuRow(icon: String, label: String, ink: Color, dim: Boolean = false, onClick: () -> Unit) {
    androidx.compose.foundation.layout.Row(Modifier.fillMaxWidth().clickable { onClick() }.padding(horizontal = 20.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(icon, color = if (dim) ink.copy(alpha = 0.5f) else ink, fontSize = 16.sp, modifier = Modifier.width(26.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, color = if (dim) ink.copy(alpha = 0.5f) else ink, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}


@Composable
fun SectionTitle(s: String, modifier: Modifier = Modifier) =
    Text(s, color = Soft, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = modifier.padding(top = 18.dp, bottom = 6.dp))

/** One notification, as a card */
@Composable
fun NotifCard(n: Notif, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color(0x22FFFFFF)).clickable { onClick() }.padding(12.dp)) {
        val ago = ((System.currentTimeMillis() - n.time) / 60000).toInt()
        Text(if (ago < 1) "עכשיו" else if (ago < 60) "לפני $ago דק׳" else android.text.format.DateFormat.format("HH:mm", n.time).toString(),
            color = Soft, fontSize = 13.sp)
        if (n.title.isNotEmpty()) Text(n.title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (n.text.isNotEmpty()) Text(n.text, color = Color(0xDDFFFFFF), fontSize = 14.sp, maxLines = 4, overflow = TextOverflow.Ellipsis)
    }
}

/** Swipe up on an icon with a badge: its latest notification pops up over the icon */
@Composable
fun NotifPopup() {
    val c = LocalContext.current
    val key = Ui.notifFor ?: return
    val n = Notifs.of(key) ?: run { Ui.notifFor = null; return }
    val t = Apps.tile(key)
    val r = Drag.icons.values.firstOrNull { it.key == key }?.rect
    val close = { Ui.notifFor = null }
    Box(Modifier.fillMaxSize().background(Color(0x55000000)).clickable(interactionSource = androidx.compose.runtime.remember {
        androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null) { close() }) {
        val dens = androidx.compose.ui.platform.LocalDensity.current
        val top = with(dens) { ((r?.top ?: 600f).toDp() - 170.dp).coerceAtLeast(40.dp) }
        Column(Modifier.padding(top = top, start = 20.dp, end = 20.dp).fillMaxWidth().clip(RoundedCornerShape(22.dp))
            .background(Color(0xF0172033)).padding(12.dp)) {
            Text(t?.label ?: "", color = Soft, fontSize = 13.sp, modifier = Modifier.padding(start = 4.dp, bottom = 6.dp))
            NotifCard(n) { close(); Notifs.open(n, c) }
            val count = Badges.of(key)
            if (count > 1) Text("ועוד ${count - 1} התראות", color = Soft, fontSize = 13.sp, modifier = Modifier.padding(start = 4.dp, top = 6.dp))
        }
    }
}

/** "Removed · undo" for a few seconds after an icon is deleted from the screen */
@Composable
fun UndoBar() {
    val u = Ui.undo ?: return
    androidx.compose.runtime.LaunchedEffect(u) { kotlinx.coroutines.delay(6000); if (Ui.undo == u) Ui.undo = null }
    Box(Modifier.fillMaxSize().navigationBarsPadding().padding(bottom = 120.dp), contentAlignment = Alignment.BottomCenter) {
        androidx.compose.foundation.layout.Row(Modifier.padding(horizontal = 20.dp).clip(RoundedCornerShape(18.dp)).background(Color(0xF0222A3A))
            .padding(start = 18.dp, end = 6.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(u.first, color = Color.White, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            Spacer(Modifier.width(12.dp))
            Box(Modifier.clip(RoundedCornerShape(14.dp)).clickable { Store.restore(u.second); Ui.undo = null }
                .padding(horizontal = 14.dp, vertical = 8.dp)) { Text("↶ ביטול", color = Look.accentColor, fontSize = 14.sp, fontWeight = FontWeight.Bold) }
        }
    }
}

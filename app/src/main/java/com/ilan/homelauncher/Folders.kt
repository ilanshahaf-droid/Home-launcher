package com.ilan.homelauncher

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.material3.Slider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned

private val FOLDER_BGS = listOf(0L, 0xFFFFFFFF, 0xFFB9BCC2, 0xFF1F2937, 0xFF6366F1, 0xFF14B8A6, 0xFF22C55E, 0xFFF97316, 0xFFEC4899, 0xFFEAB308, 0xFF3B82F6)
private val FOLDER_TEXT = listOf(0L, 0xFFFFFFFF, 0xFFE5E7EB, 0xFF111827, 0xFFFDE68A, 0xFFA5F3FC, 0xFFFBCFE8)

/** A row of color dots; 0 = "default" (shown as a crossed dot) */
@Composable
private fun Swatch(colors: List<Long>, sel: Long, onPick: (Long) -> Unit) {
    // each dot keeps its 28dp look inside a 48dp touch cell (pitch 48, so neighbours never steal the tap)
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp)) {
        colors.forEach { col ->
            Box(Modifier.size(48.dp).clip(CircleShape)
                .semantics(mergeDescendants = true) {
                    contentDescription = if (col == 0L) "ברירת מחדל" else "בחירת צבע"
                    if (col == sel) stateDescription = "נבחר"
                }.clickable { onPick(col) }, contentAlignment = Alignment.Center) {
                Box(Modifier.size(28.dp).clip(CircleShape).background(if (col == 0L) Color(0x22FFFFFF) else Color(col))
                    .border(if (col == sel) 3.dp else 1.dp, if (col == sel) Look.accentColor else Color(0x55FFFFFF), CircleShape),
                    contentAlignment = Alignment.Center) {
                    if (col == 0L) Text("∅", color = Color.White, fontSize = 13.sp)
                }
            }
        }
    }
}

/**
 * An open folder, kept calm: the name and the apps. Everything else (rename, color, add / remove, ungroup)
 * is behind "⋯". Long-press an app for its two actions.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FolderDialog() {
    val c = LocalContext.current
    val key = Ui.openFolder ?: return
    val f = Store.folder(key) ?: run { Ui.openFolder = null; return }
    val id = Store.folderId(key)
    var name by remember(key) { mutableStateOf(f.name) }
    var tools by remember(key) { mutableStateOf(false) }
    var sel by remember(key) { mutableStateOf<String?>(null) }
    val close = { Ui.openFolder = null }
    val apps = f.apps.filter { Apps.tile(it) != null }

    // opens by growing out of the folder icon (like Samsung)
    val from = Drag.icons.values.firstOrNull { it.key == key }?.rect
    var shown by remember(key) { mutableStateOf(false) }
    LaunchedEffect(key) { shown = true }
    val t by animateFloatAsState(if (shown) 1f else 0f, spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow), label = "folder")
    var panel by remember { mutableStateOf(Rect.Zero) }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f * t.coerceIn(0f, 1f)))
        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { close() }) {
        Column(Modifier.align(Alignment.Center).padding(22.dp).fillMaxWidth()
            .onGloballyPositioned { panel = it.boundsInRoot() }
            .graphicsLayer {
                val ox = if (from != null && panel.width > 0f) (from.center.x - panel.left) / panel.width else 0.5f
                val oy = if (from != null && panel.height > 0f) (from.center.y - panel.top) / panel.height else 0.5f
                transformOrigin = TransformOrigin(ox, oy)
                val sc = 0.12f + 0.88f * t; scaleX = sc; scaleY = sc; alpha = t.coerceIn(0f, 1f)
            }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { }
            .clip(RoundedCornerShape(30.dp)).background(Color(0xE6131A27))
            .border(1.dp, Color(0x22FFFFFF), RoundedCornerShape(30.dp)).padding(horizontal = 14.dp, vertical = 18.dp)) {
            // title row: name (editable when the tools are open) + ⋯
            Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (tools) BasicTextField(value = name, onValueChange = { name = it; Store.setFolder(id, f.copy(name = it.ifBlank { "תיקייה" })) },
                    singleLine = true, cursorBrush = SolidColor(Look.accentColor),
                    textStyle = LocalTextStyle.current.copy(color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold),
                    modifier = Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(Color(0x1FFFFFFF)).padding(horizontal = 10.dp, vertical = 6.dp))
                else Text(f.name, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Box(Modifier.size(38.dp), contentAlignment = Alignment.Center) {
                    Box(Modifier.requiredSize(48.dp).clip(CircleShape)
                        .semantics(mergeDescendants = true) {
                            contentDescription = if (tools) "סיום עריכת התיקייה" else "כלי התיקייה"
                        }.clickable { tools = !tools; sel = null }, contentAlignment = Alignment.Center) {
                        Box(Modifier.size(38.dp).clip(CircleShape).background(if (tools) Look.accentColor else Color(0x1FFFFFFF)),
                            contentAlignment = Alignment.Center) {
                            Text(if (tools) "✓" else "⋯", color = Color.White, fontSize = 20.sp)
                        }
                    }
                }
            }

            AnimatedVisibility(tools) {
                Column(Modifier.padding(top = 12.dp).heightIn(max = 300.dp).verticalScroll(rememberScrollState())) {
                    // the folder's own look: background color, see-through, name size and color
                    Text("צבע רקע", color = Soft, fontSize = 13.sp, modifier = Modifier.padding(start = 6.dp))
                    Swatch(FOLDER_BGS, f.bg) { Store.setFolder(id, f.copy(bg = it)) }
                    Text("שקיפות · ${(((if (f.alpha >= 0f) f.alpha else folderBg(f, Color.Gray).alpha)) * 100).toInt()}%", color = Soft, fontSize = 13.sp,
                        modifier = Modifier.padding(start = 6.dp, top = 6.dp))
                    Slider(value = if (f.alpha >= 0f) f.alpha else folderBg(f, Color.Gray).alpha, valueRange = 0.05f..1f,
                        onValueChange = { Store.setFolder(id, f.copy(alpha = it)) }, modifier = Modifier.padding(horizontal = 6.dp))
                    Text("גודל השם · ${if (f.labelSize > 0f) f.labelSize.toInt() else 13}", color = Soft, fontSize = 13.sp, modifier = Modifier.padding(start = 6.dp))
                    Slider(value = if (f.labelSize > 0f) f.labelSize else 13f, valueRange = 9f..18f,
                        onValueChange = { Store.setFolder(id, f.copy(labelSize = it)) }, modifier = Modifier.padding(horizontal = 6.dp))
                    Text("צבע השם", color = Soft, fontSize = 13.sp, modifier = Modifier.padding(start = 6.dp))
                    Swatch(FOLDER_TEXT, f.labelColor) { Store.setFolder(id, f.copy(labelColor = it)) }
                    Pill("איפוס לעיצוב הכללי", bg = Color(0x1FFFFFFF), modifier = Modifier.padding(top = 6.dp)) {
                        Store.setFolder(id, f.copy(bg = 0, alpha = -1f, labelSize = 0f, labelColor = 0))
                    }
                    // one-time sort of the current order (not a persistent mode)
                    Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Pill("מיון לפי שם", Modifier.weight(1f), bg = Color(0x1FFFFFFF)) {
                            Store.setFolder(id, f.copy(apps = f.apps.sortedBy { Apps.tile(it)?.label?.lowercase() ?: "￿" }))
                        }
                        Pill("מיון לפי שימוש", Modifier.weight(1f), bg = Color(0x1FFFFFFF)) {
                            Store.setFolder(id, f.copy(apps = f.apps.sortedWith(
                                compareByDescending<String> { Usage.total(it) }.thenBy { Apps.tile(it)?.label?.lowercase() ?: "" })))
                        }
                    }
                    Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Pill("＋ הוספה / הסרה", Modifier.weight(1f), bg = Look.accentColor.copy(alpha = 0.55f)) {
                            Ui.pick = PickTarget.Into(key); close(); Ui.screen = Screen.DRAWER
                        }
                        Pill("פירוק התיקייה", bg = Color(0x26FFFFFF)) { Store.ungroup(Store.mode(), key); close() }
                    }
                }
            }

            Spacer(Modifier.size(14.dp))
            if (apps.isEmpty()) Text("התיקייה ריקה – הקש ＋ הוספה למטה", color = Soft, fontSize = 14.sp,
                modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp), textAlign = TextAlign.Center)
            val cell: @Composable (String, Modifier) -> Unit = { k, m ->
                Box(m.clip(RoundedCornerShape(16.dp)).dragSlot(Slot.F(key), k)
                    .clickable { close(); Apps.open(c, k) }.semantics(mergeDescendants = true) {},
                    contentAlignment = Alignment.Center) {
                    AppIcon(k, size = 54.dp, label = true, interactive = false)
                }
            }
            if (Look.folderPaged && apps.size > Look.folderCols * 4) {
                // pages side by side (4 rows each) with dots, like Samsung
                val pages = apps.chunked(Look.folderCols * 4)
                val fps = androidx.compose.foundation.pager.rememberPagerState { pages.size }
                androidx.compose.foundation.pager.HorizontalPager(fps, Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) { pi ->
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        pages[pi].chunked(Look.folderCols).forEach { row ->
                            Row(Modifier.fillMaxWidth()) {
                                row.forEach { k -> cell(k, Modifier.weight(1f)) }
                                repeat(Look.folderCols - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(top = 10.dp)
                    .semantics(mergeDescendants = true) { contentDescription = "עמוד ${fps.currentPage + 1} מתוך ${pages.size}" },
                    horizontalArrangement = Arrangement.Center) {
                    repeat(pages.size) { d ->
                        Box(Modifier.padding(horizontal = 4.dp).size(7.dp).clip(CircleShape)
                            .background(if (fps.currentPage == d) Color.White else Color(0x55FFFFFF)))
                    }
                }
            } else Column(Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                apps.chunked(Look.folderCols).forEach { row ->
                    Row(Modifier.fillMaxWidth()) {
                        row.forEach { k ->
                            cell(k, Modifier.weight(1f))
                        }
                        repeat(Look.folderCols - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
            // a visible way to add apps, without opening the tools first
            Pill("＋ הוספה", Modifier.fillMaxWidth().padding(top = 12.dp), bg = Look.accentColor.copy(alpha = 0.55f)) {
                Ui.pick = PickTarget.Into(key); close(); Ui.screen = Screen.DRAWER
            }
            // long press on an app: its regular menu; holding and moving drags it out of the folder
        }
    }
}

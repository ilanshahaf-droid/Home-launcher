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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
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
import androidx.compose.ui.window.Dialog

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

    Dialog(onDismissRequest = close) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(30.dp)).background(Color(0xE6131A27))
            .border(1.dp, Color(0x22FFFFFF), RoundedCornerShape(30.dp)).padding(horizontal = 14.dp, vertical = 18.dp)) {
            // title row: name (editable when the tools are open) + ⋯
            Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (tools) BasicTextField(value = name, onValueChange = { name = it; Store.setFolder(id, f.copy(name = it.ifBlank { "תיקייה" })) },
                    singleLine = true, cursorBrush = SolidColor(Look.accentColor),
                    textStyle = LocalTextStyle.current.copy(color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold),
                    modifier = Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(Color(0x1FFFFFFF)).padding(horizontal = 10.dp, vertical = 6.dp))
                else Text(f.name, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Box(Modifier.size(38.dp).clip(CircleShape).background(if (tools) Look.accentColor else Color(0x1FFFFFFF))
                    .clickable { tools = !tools; sel = null }, contentAlignment = Alignment.Center) {
                    Text(if (tools) "✓" else "⋯", color = Color.White, fontSize = 20.sp)
                }
            }

            AnimatedVisibility(tools) {
                Column(Modifier.padding(top = 12.dp)) {
                    if (Look.folderLook == 0) Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Apps.folderColors.forEachIndexed { i, col ->
                            Box(Modifier.size(26.dp).clip(CircleShape).background(Color(col))
                                .then(if (i == f.color) Modifier.border(3.dp, Color.White, CircleShape) else Modifier)
                                .clickable { Store.setFolder(id, f.copy(color = i)) })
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
            if (apps.isEmpty()) Text("התיקייה ריקה · ⋯ ← הוספה", color = Soft, fontSize = 14.sp,
                modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp), textAlign = TextAlign.Center)
            Column(Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                apps.chunked(Look.folderCols).forEach { row ->
                    Row(Modifier.fillMaxWidth()) {
                        row.forEach { k ->
                            Box(Modifier.weight(1f).clip(RoundedCornerShape(16.dp))
                                .background(if (sel == k) Look.accentColor.copy(alpha = 0.3f) else Color.Transparent)
                                .combinedClickable(onClick = { if (sel != null) sel = null else { close(); Apps.open(c, k) } },
                                    onLongClick = { sel = if (sel == k) null else k }),
                                contentAlignment = Alignment.Center) {
                                AppIcon(k, size = 54.dp, label = true, interactive = false)
                            }
                        }
                        repeat(Look.folderCols - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
            val s = sel
            AnimatedVisibility(s != null) {
                Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill("הוצאה לדף", Modifier.weight(1f), bg = Color(0x26FFFFFF)) {
                        if (s != null) {
                            val m = Store.mode()
                            val page = Store.find(m, key)?.first ?: 0
                            Store.removeFromFolder(key, s); Store.addFav(m, page, s); sel = null
                            if (Store.folder(key)?.apps.isNullOrEmpty()) { Store.ungroup(m, key); close() }
                        }
                    }
                    Pill("הסרה מהתיקייה", Modifier.weight(1f), bg = Color(0x40DC2626)) {
                        if (s != null) { Store.removeFromFolder(key, s); sel = null }
                    }
                }
            }
        }
    }
}

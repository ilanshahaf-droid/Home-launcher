package com.ilan.homelauncher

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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog

/** The popup of an open folder: rename, color, its apps, add / take out apps */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FolderDialog() {
    val c = LocalContext.current
    val key = Ui.openFolder ?: return
    val f = Store.folder(key) ?: run { Ui.openFolder = null; return }
    val id = Store.folderId(key)
    var name by remember(key) { mutableStateOf(f.name) }
    var sel by remember(key) { mutableStateOf<String?>(null) }
    val close = { Ui.openFolder = null }

    Dialog(onDismissRequest = close) {
        Column(Modifier.fillMaxWidth().clip(Look.cardShape).background(Color(0xF2151C2A)).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            TextField(value = name, onValueChange = { name = it; Store.setFolder(id, f.copy(name = it.ifBlank { "תיקייה" })) },
                singleLine = true, textStyle = androidx.compose.material3.LocalTextStyle.current.copy(fontSize = 20.sp, fontWeight = FontWeight.Bold),
                colors = TextFieldDefaults.colors(focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent),
                modifier = Modifier.fillMaxWidth())
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Apps.folderColors.forEachIndexed { i, col ->
                    Box(Modifier.size(28.dp).clip(CircleShape).background(Color(col))
                        .then(if (i == f.color) Modifier.border(3.dp, Color.White, CircleShape) else Modifier)
                        .clickable { Store.setFolder(id, f.copy(color = i)) })
                }
            }
            if (f.apps.isEmpty()) Text("התיקייה ריקה", color = Soft, fontSize = 14.sp)
            // long folders scroll inside the popup
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
            f.apps.filter { Apps.tile(it) != null }.chunked(Look.folderCols).forEach { row ->
                Row(Modifier.fillMaxWidth()) {
                    row.forEach { k ->
                        Box(Modifier.weight(1f).clip(RoundedCornerShape(14.dp))
                            .background(if (sel == k) Look.accentColor.copy(alpha = 0.3f) else Color.Transparent)
                            .combinedClickable(onClick = { close(); Apps.open(c, k) }, onLongClick = { sel = if (sel == k) null else k }),
                            contentAlignment = Alignment.Center) {
                            AppIcon(k, size = 50.dp, label = true, interactive = false)
                        }
                    }
                    repeat(Look.folderCols - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            }
            val s = sel
            if (s != null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("הוצאה לדף", Modifier.weight(1f)) {
                    val m = Store.mode()
                    val page = Store.find(m, key)?.first ?: 0
                    Store.removeFromFolder(key, s); Store.addFav(m, page, s); sel = null
                    if (Store.folder(key)?.apps.isNullOrEmpty()) { Store.ungroup(m, key); close() }
                }
                Pill("הסרה מהתיקייה", Modifier.weight(1f), bg = Color(0x55DC2626)) {
                    Store.removeFromFolder(key, s); sel = null
                }
            } else Text("הקשה פותחת · לחיצה ארוכה בוחרת אפליקציה להוצאה", color = Soft, fontSize = 12.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("＋ הוספה / הסרה של אפליקציות", Modifier.weight(1f), bg = Look.accentColor.copy(alpha = 0.6f)) {
                    Ui.pick = PickTarget.Into(key); close(); Ui.screen = Screen.DRAWER
                }
                Pill("פירוק", bg = Color(0x33FFFFFF)) { Store.ungroup(Store.mode(), key); close() }
            }
            Spacer(Modifier.height(2.dp))
        }
    }
}

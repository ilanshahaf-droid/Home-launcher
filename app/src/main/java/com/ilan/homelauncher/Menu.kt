package com.ilan.homelauncher

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

private data class It(val icon: String, val label: String, val act: () -> Unit)

/** The small menu that a long press on an empty spot of the home screen opens (like Samsung's) */
@Composable
fun HomeMenu() {
    val scope = rememberCoroutineScope()
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val t by animateFloatAsState(if (shown) 1f else 0f, spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMedium), label = "menu")
    val mode = Store.mode()
    val count = Store.pagesOf(mode).size
    val page = (Drag.pager?.currentPage ?: 0).coerceIn(0, count - 1)
    val close = { Ui.homeMenu = false }

    val items = listOf(
        It("＋", "אפליקציה") { close(); Ui.pick = PickTarget.Fav(mode, page); Ui.screen = Screen.DRAWER },
        It("🧩", "ווידג'ט") { close(); Ui.widgetMode = mode; Ui.widgetPage = page; Ui.screen = Screen.PICK_WIDGET },
        It("📁", "תיקייה") {
            close()
            val fk = Store.newFolder(emptyList(), "תיקייה חדשה")
            Store.addFav(mode, page, fk); Ui.openFolder = fk
        },
        It("📄", "דף חדש") {
            close(); Store.addPage(mode)
            Drag.pager?.let { ps -> scope.launch { ps.animateScrollToPage(count) } }
        },
        It("✏️", "עריכת דף") { close(); Ui.edit = true },
        It("🎨", "עיצוב") { close(); Ui.screen = Screen.DESIGN },
        It("⚙️", "הגדרות") { close(); Ui.screen = Screen.SETTINGS },
        It(if (Look.lockLayout) "🔒" else "🔓", if (Look.lockLayout) "פריסה נעולה" else "נעילת פריסה") {
            Look.lockLayout = !Look.lockLayout; Look.save()
        },
    )

    Box(Modifier.fillMaxSize()
        .graphicsLayer { alpha = t }
        .background(Color(0x66000000))
        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { close() }) {
        Column(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(14.dp).fillMaxWidth()
            .graphicsLayer { scaleX = 0.9f + 0.1f * t; scaleY = 0.9f + 0.1f * t; translationY = (1f - t) * 80f }
            .clip(RoundedCornerShape(28.dp)).background(Color(0xF0172033))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { }
            .padding(vertical = 14.dp, horizontal = 8.dp)) {
            Text("מסך ה${mode.title} · דף ${page + 1} מתוך $count", color = Soft, fontSize = 13.sp,
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp), textAlign = TextAlign.Center)
            items.chunked(4).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    row.forEach { item ->
                        Column(Modifier.weight(1f).clip(RoundedCornerShape(18.dp))
                            .semantics(mergeDescendants = true) { contentDescription = item.label }
                            .clickable { item.act() }.padding(vertical = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(Modifier.size(52.dp).clip(RoundedCornerShape(16.dp)).background(Look.accentColor.copy(alpha = 0.22f)),
                                contentAlignment = Alignment.Center) { Text(item.icon, fontSize = 24.sp, color = Color.White) }
                            Spacer(Modifier.height(6.dp))
                            Text(item.label, color = Color.White, fontSize = 13.sp, textAlign = TextAlign.Center, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

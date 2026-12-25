package com.ilan.homelauncher

import android.Manifest
import android.content.Context
import android.app.SearchManager
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun DrawerScreen() {
    val c = LocalContext.current
    val focus = LocalFocusManager.current
    val q = Ui.drawerQuery
    val pick = Ui.pick
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        Ui.resumed++
        if (!granted) Apps.toast(c, "בלי גישה לאנשי הקשר החיפוש לא יכלול אותם")
    }
    val people by produceState(emptyList<Person>(), q, Ui.resumed) {
        value = if (pick != null || q.length < 2) emptyList() else withContext(Dispatchers.IO) { Data.people(c, q) }
    }

    val ql = q.trim().lowercase()
    val apps = Apps.all.filter { it.pkg !in Store.hidden }
    val mine = apps.filter { it.pkg.startsWith("com.ilan.") }
    // smart search: best matches first; word starts, initials ("וו" → וואטסאפ), and text typed in the wrong keyboard
    val foundApps = if (ql.isEmpty()) apps else apps.map { it to Smart.score(it.label, it.pkg, ql) }.filter { it.second > 0 }
        .sortedByDescending { it.second }.map { it.first }
    val foundWeb = if (ql.isEmpty()) Apps.web else Apps.web.map { it to Smart.score(it.name, "", ql) }.filter { it.second > 0 }
        .sortedByDescending { it.second }.map { it.first }
    val calc = if (pick == null) Smart.calc(q) else null
    val sets = if (pick == null) Smart.settingsFor(ql) else emptyList()
    val suggested = if (ql.isEmpty() && pick == null && Look.suggest) remember(Ui.resumed) { Usage.suggestions(Store.cols + 1) } else emptyList()
    val focusReq = remember { androidx.compose.ui.focus.FocusRequester() }
    // only a fresh bump (tap on the search row / two-finger swipe) raises the keyboard;
    // re-entering the drawer by swiping up must not replay an old bump
    androidx.compose.runtime.LaunchedEffect(Ui.searchFocus) {
        if (Ui.searchFocus > SearchFocusDone.v) {
            SearchFocusDone.v = Ui.searchFocus
            kotlinx.coroutines.delay(250); runCatching { focusReq.requestFocus() }
        }
    }
    val noResults = ql.isNotEmpty() && pick == null && foundApps.isEmpty() && foundWeb.isEmpty() &&
        people.isEmpty() && calc == null && sets.isEmpty()

    fun chosen(key: String) {
        when (pick) {
            is PickTarget.Fav -> Store.addFav(pick.m, pick.page, key)
            PickTarget.Dock -> if (Store.dock.size < 5) Store.updateDock(Store.dock + key) else Apps.toast(c, "בסרגל יש כבר 5 אפליקציות")
            is PickTarget.Into -> {   // choosing apps for a folder: tap toggles, the drawer stays open
                if (key.startsWith("folder:")) return
                if (Store.folder(pick.folder)?.apps?.contains(key) == true) Store.removeFromFolder(pick.folder, key) else Store.addToFolder(pick.folder, key)
                return
            }
            is PickTarget.InFolder, null -> Apps.open(c, key)
        }
        if (pick != null) Ui.home() else { Ui.drawerQuery = "" ; Ui.screen = Screen.HOME }
    }

    Column(Modifier.fillMaxSize().background(GlassStrong).statusBarsPadding().navigationBarsPadding().imePadding()
        .drawerSwipe(inDrawer = true)) {
        if (pick != null) Text(
            when (pick) {
                is PickTarget.Fav -> "בחר מה להוסיף למסך ה${pick.m.title}"
                PickTarget.Dock -> "בחר אפליקציה לסרגל התחתון"
                is PickTarget.Into -> "הקש על אפליקציות כדי להוסיף / להוריד מ\"${Store.folder(pick.folder)?.name ?: ""}\" · ✓ לסיום"
                is PickTarget.InFolder -> ""
            },
            color = Accent, fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.padding(start = 18.dp, top = 12.dp))
        Box(Modifier.fillMaxWidth().height(30.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.size(width = 44.dp, height = 5.dp).clip(CircleShape).background(Color(0x88FFFFFF)))
        }
        if (pick == null) {
            val uiPrefs = remember { c.getSharedPreferences("ui", Context.MODE_PRIVATE) }
            var tipHidden by remember { mutableStateOf(uiPrefs.getBoolean("drawerTipHidden", false)) }
            if (!tipHidden) Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 6.dp, top = 4.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text("טיפ: לחיצה ארוכה על אפליקציה וגרירה מניחה אותה ישר במסך הבית או בסרגל התחתון",
                    color = Soft, fontSize = 13.sp, modifier = Modifier.weight(1f))
                Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
                    Box(Modifier.requiredSize(48.dp).clip(CircleShape)
                        .semantics(mergeDescendants = true) { contentDescription = "סגירת הטיפ" }
                        .clickable { tipHidden = true; uiPrefs.edit().putBoolean("drawerTipHidden", true).apply() },
                        contentAlignment = Alignment.Center) { Text("✕", color = Soft, fontSize = 14.sp) }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            TextField(value = q, onValueChange = { Ui.drawerQuery = it }, singleLine = true,
                placeholder = { Text(if (pick == null) "חיפוש אפליקציות, אתרים ואנשי קשר" else "חיפוש") },
                leadingIcon = { Icon(Icons.Default.Search, null) },
                trailingIcon = { if (q.isNotEmpty()) IconButton(onClick = { Ui.drawerQuery = "" }) { Icon(Icons.Default.Close, "ניקוי") } },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = {
                    focus.clearFocus()
                    (foundApps.firstOrNull()?.key ?: foundWeb.firstOrNull()?.key?.let { Apps.shown(it) })?.let { chosen(it) }
                }),
                shape = RoundedCornerShape(24.dp),
                colors = TextFieldDefaults.colors(focusedContainerColor = Color(0x33FFFFFF), unfocusedContainerColor = Color(0x22FFFFFF),
                    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent),
                modifier = Modifier.weight(1f).focusRequester(focusReq))
            Spacer(Modifier.width(8.dp))
            if (pick is PickTarget.Into) RoundBtn(Icons.Default.Check, "סיום", Accent) { Ui.home(); Ui.openFolder = pick.folder }
            else RoundBtn(Icons.Default.Close, "סגירה") { Ui.home() }
        }

        val cols = Store.cols + 1
        // pulling down when the list is at the top closes the drawer, following the finger (from anywhere on the list)
        LazyVerticalGrid(GridCells.Fixed(cols), Modifier.fillMaxSize().nestedScroll(DrawerMotion.drawerConnection).padding(horizontal = 8.dp)) {
            fun header(s: String) = item(span = { GridItemSpan(maxLineSpan) }) { SectionTitle(s, Modifier.padding(start = 8.dp)) }

            if (calc != null) item(span = { GridItemSpan(maxLineSpan) }) {
                val cb = androidx.compose.ui.platform.LocalClipboardManager.current
                Row(Modifier.fillMaxWidth().padding(8.dp).clip(RoundedCornerShape(16.dp)).background(Accent.copy(alpha = 0.25f))
                    .clickable { cb.setText(androidx.compose.ui.text.AnnotatedString(calc)); Apps.toast(c, "הועתק: $calc") }
                    .padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("🧮", fontSize = 20.sp); Spacer(Modifier.width(10.dp))
                    Text("= $calc", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Text("הקש להעתקה", color = Soft, fontSize = 13.sp)
                }
            }
            if (sets.isNotEmpty()) {
                header("הגדרות")
                items(sets, key = { "s$it" }, span = { GridItemSpan(maxLineSpan) }) { a ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 3.dp).clip(RoundedCornerShape(14.dp))
                        .background(Color(0x1AFFFFFF)).clickable { Smart.openSetting(c, a) }.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text("⚙️", fontSize = 18.sp); Spacer(Modifier.width(10.dp))
                        Text(Smart.settingNames[a] ?: a, color = Color.White, fontSize = 15.sp)
                    }
                }
            }
            if (suggested.isNotEmpty()) {
                header("מוצעות לך עכשיו")
                items(suggested, key = { "g$it" }) { k -> AppIcon(k, size = 50.dp, onClick = { chosen(k) }, modifier = Modifier.dragSlot(Slot.W, k)) }
            }
            if (ql.isNotEmpty() && pick == null) {
                if (!Data.has(c, Manifest.permission.READ_CONTACTS)) item(span = { GridItemSpan(maxLineSpan) }) {
                    Text("הקש כדי לחפש גם באנשי הקשר", color = Accent, fontSize = 14.sp,
                        modifier = Modifier.clickable { perm.launch(Manifest.permission.READ_CONTACTS) }.padding(12.dp))
                }
                if (people.isNotEmpty()) {
                    header("אנשי קשר")
                    items(people, key = { "p" + it.id }, span = { GridItemSpan(maxLineSpan) }) { p -> PersonRow(p) }
                }
            }
            if (ql.isEmpty() && mine.isNotEmpty()) {
                header("האפליקציות שלי")
                items(mine, key = { "m" + it.key }) { a -> AppIcon(a.key, size = 50.dp, onClick = { chosen(a.key) }, modifier = Modifier.dragSlot(Slot.W, a.key).then(inFolderMark(a.key))) }
            }
            if (foundWeb.isNotEmpty()) {
                header("האתרים שלי")
                items(foundWeb, key = { "w" + it.key }) { w ->
                    val k = Apps.shown(w.key)   // the installed web app when there is one (its own name and icon)
                    AppIcon(k, size = 50.dp, onClick = { chosen(k) }, modifier = Modifier.dragSlot(Slot.W, k).then(inFolderMark(k)))
                }
            }
            if (foundApps.isNotEmpty()) {
                header(if (ql.isEmpty()) "כל האפליקציות" else "אפליקציות")
                items(foundApps, key = { "a" + it.key }) { a -> AppIcon(a.key, size = 50.dp, onClick = { chosen(a.key) }, modifier = Modifier.dragSlot(Slot.W, a.key).then(inFolderMark(a.key))) }
            }
            if (noResults) item(span = { GridItemSpan(maxLineSpan) }) {
                Text("לא נמצאו אפליקציות או אנשי קשר ל״${q.trim()}״", color = Soft, fontSize = 14.sp,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp))
            }
            if (ql.isNotEmpty() && pick == null) item(span = { GridItemSpan(maxLineSpan) }) {
                Row(Modifier.fillMaxWidth().padding(8.dp).clip(RoundedCornerShape(16.dp)).background(Color(0x22FFFFFF))
                    .clickable {
                        runCatching {
                            c.startActivity(Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, q).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }.onFailure {
                            runCatching { c.startActivity(Intent(Intent.ACTION_VIEW,
                                android.net.Uri.parse("https://www.google.com/search?q=" + android.net.Uri.encode(q))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        }
                    }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Search, null, tint = Accent)
                    Spacer(Modifier.width(10.dp))
                    Text("חיפוש בגוגל: $q", color = Color.White, fontSize = 15.sp)
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }) { Spacer(Modifier.size(40.dp)) }
        }
    }
}

/** Highlights apps that are already in the folder being edited */
@Composable
private fun inFolderMark(key: String): Modifier {
    val p = Ui.pick
    return if (p is PickTarget.Into && Store.folder(p.folder)?.apps?.contains(key) == true)
        Modifier.clip(RoundedCornerShape(14.dp)).background(Accent.copy(alpha = 0.35f)) else Modifier
}

@Composable
private fun PersonRow(p: Person) {
    val c = LocalContext.current
    var pendingCall by remember { mutableStateOf<String?>(null) }
    val callPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val number = pendingCall; pendingCall = null
        if (number != null) {
            if (!granted) Apps.toast(c, "בלי הרשאת חיוג השיחה תיפתח בחייגן")
            Data.call(c, number)   // granted = direct call, denied = dialer, as before
        }
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 3.dp).clip(RoundedCornerShape(14.dp))
        .background(Color(0x1AFFFFFF)).clickable { Data.openPerson(c, p) }.padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(36.dp).clip(CircleShape).background(Work), contentAlignment = Alignment.Center) {
            Icon(Icons.Default.Person, null, tint = Color.White, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(p.name, color = Color.White, fontSize = 15.sp)
            if (!p.phone.isNullOrBlank()) Text(p.phone, color = Soft, fontSize = 13.sp)
        }
        val ph = p.phone
        if (!ph.isNullOrBlank()) {
            IconButton(onClick = { Smart.sms(c, ph) },
                modifier = Modifier.semantics { contentDescription = "שליחת הודעה ל${p.name}" }) { Text("💬", fontSize = 18.sp) }
            IconButton(onClick = {
                if (Data.has(c, Manifest.permission.CALL_PHONE)) Data.call(c, ph)
                else { pendingCall = ph; callPerm.launch(Manifest.permission.CALL_PHONE) }
            }) { Icon(Icons.Default.Call, "חיוג ל${p.name}", tint = Accent) }
        }
    }
}

@Suppress("unused") private val keepArr = Arrangement.Center

/** Last search-focus bump already handled, so swiping the drawer up later stays keyboard-free */
private object SearchFocusDone { var v = 0 }

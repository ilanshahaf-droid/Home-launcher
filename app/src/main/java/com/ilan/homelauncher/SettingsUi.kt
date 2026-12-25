package com.ilan.homelauncher

import android.appwidget.AppWidgetProviderInfo
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.Calendar

private val dayNames = mapOf(
    Calendar.SUNDAY to "א׳", Calendar.MONDAY to "ב׳", Calendar.TUESDAY to "ג׳", Calendar.WEDNESDAY to "ד׳",
    Calendar.THURSDAY to "ה׳", Calendar.FRIDAY to "ו׳", Calendar.SATURDAY to "ש׳")
private fun hhmm(m: Int) = "%02d:%02d".format(m / 60, m % 60)

/** "היום 21:40" / "אתמול 21:40" / "12.12 21:40" for the backup status line */
private fun whenText(t: Long): String {
    val cal = Calendar.getInstance(); val day = Calendar.getInstance().apply { timeInMillis = t }
    val sameDay = cal.get(Calendar.YEAR) == day.get(Calendar.YEAR) &&
        cal.get(Calendar.DAY_OF_YEAR) == day.get(Calendar.DAY_OF_YEAR)
    cal.add(Calendar.DAY_OF_YEAR, -1)
    val yesterday = cal.get(Calendar.YEAR) == day.get(Calendar.YEAR) &&
        cal.get(Calendar.DAY_OF_YEAR) == day.get(Calendar.DAY_OF_YEAR)
    val hm = android.text.format.DateFormat.format("HH:mm", t)
    return when {
        sameDay -> "היום $hm"
        yesterday -> "אתמול $hm"
        else -> android.text.format.DateFormat.format("dd.MM HH:mm", t).toString()
    }
}

@Composable
private fun Box2(content: @Composable () -> Unit) =
    Box(Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(18.dp)).background(Color(0x1FFFFFFF)).padding(14.dp)) { content() }

@Composable
private fun ToggleRow(title: String, sub: String? = null, checked: Boolean, onChange: (Boolean) -> Unit) =
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, fontSize = 15.sp)
            if (sub != null) Text(sub, color = Soft, fontSize = 13.sp)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }

@Composable
fun SettingsScreen() {
    val c = LocalContext.current
    var upd by remember { mutableStateOf("") }
    var importReport by remember { mutableStateOf<List<String>?>(null) }

    val exportFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) runCatching {
            c.contentResolver.openOutputStream(uri)?.use { it.write(Store.toJson().put("look", Look.toJson()).toString(2).toByteArray()) }
            Apps.toast(c, "הסידור נשמר לקובץ")
        }.onFailure { Apps.toast(c, "השמירה נכשלה") }
    }
    val importFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runCatching {
            val s = c.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) } ?: error("empty")
            val j = JSONObject(s)
            if (j.optBoolean("layoutImport")) {
                // a layout made from screenshots: apps by name, widgets to add with one tap
                val missing = Apps.resolveImport(j)
                val old = Store.pages.values.flatten().flatMap { p -> p.widgets.map { it.id } }
                Store.load(j, keepWidgets = false); Store.save()
                Widgets.release(old)
                j.optJSONObject("look")?.let { Look.load(it); Look.save() }
                importReport = missing
            } else {
                Store.load(j, keepWidgets = true); Store.save()
                j.optJSONObject("look")?.let { Look.load(it); Look.save() }
            }
            Apps.toast(c, "הסידור שוחזר (הווידג'טים נשארו כמו שהם)")
        }.onFailure { Apps.toast(c, "הקובץ לא תקין") }
    }

    LaunchedEffect(Unit) { Updates.checkIfDue(c) }
    var cat by remember { mutableStateOf(0) }       // 0 = the list of topics
    var setQuery by remember { mutableStateOf("") } // search inside the settings (proposal 12)
    androidx.activity.compose.BackHandler(enabled = cat != 0) { cat = 0 }
    Column(Modifier.fillMaxSize().background(GlassStrong).statusBarsPadding().navigationBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (cat != 0) Box(Modifier.size(48.dp).clip(CircleShape)
                .semantics(mergeDescendants = true) { contentDescription = "חזרה לרשימת ההגדרות" }
                .clickable { cat = 0 }, contentAlignment = Alignment.Center) {
                Text("→", color = Color.White, fontSize = 22.sp)
            }
            Text(if (cat == 0) "הגדרות · הבית שלי" else SettingsCats.first { it.id == cat }.let { it.icon + "  " + it.title },
                color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f).padding(start = 6.dp))
            Pill("סיום ✓", bg = Look.accentColor) {
                val ok = Store.saveNow() && Look.saveNow()
                Apps.toast(c, if (ok) "השינויים נשמרו ✓" else "השמירה נכשלה – נסה שוב"); if (ok) Ui.home()
            }
            Spacer(Modifier.width(8.dp))
            RoundBtn(Icons.Default.Close, "סגירה") { Store.saveNow(); Ui.home() }
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp)) {
            when (cat) {
                0 -> {
                    SetupCard { cat = it }
                    // search inside the settings: type a setting's name, tap to jump to its screen
                    Spacer(Modifier.height(4.dp))
                    OutlinedTextField(setQuery, { setQuery = it }, singleLine = true,
                        label = { Text("חיפוש הגדרה") }, placeholder = { Text("למשל: טפט, מחוות, גיבוי…") },
                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp))
                    val q = setQuery.trim()
                    if (q.isNotEmpty()) {
                        val hits = SettingsIndex.filter { e ->
                            e.title.contains(q, ignoreCase = true) || e.keywords.contains(q, ignoreCase = true)
                        }
                        if (hits.isEmpty()) Text("לא נמצאו הגדרות ל\u201d$q\u201d", color = Soft, fontSize = 14.sp,
                            modifier = Modifier.padding(vertical = 12.dp))
                        hits.forEach { e ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(18.dp)).background(Color(0x14FFFFFF))
                                .clickable { setQuery = ""; if (e.cat == 2) Ui.screen = Screen.DESIGN else cat = e.cat }
                                .padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(e.title, color = Color.White, fontSize = 15.sp)
                                    Text(SettingsCats.first { it.id == e.cat }.title, color = Soft, fontSize = 13.sp)
                                }
                                Text("‹", color = Soft, fontSize = 22.sp)
                            }
                        }
                    } else SettingsCats.forEach { cc ->
                        if (cc.id == 8 && CrashLog.text() == null) return@forEach
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(18.dp)).background(Color(0x14FFFFFF))
                            .clickable { if (cc.id == 2) Ui.screen = Screen.DESIGN else cat = cc.id }.padding(horizontal = 14.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(42.dp).clip(CircleShape).background(Color(cc.color)), contentAlignment = Alignment.Center) { Text(cc.icon, fontSize = 20.sp) }
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text(cc.title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                                Text(cc.sub, color = Soft, fontSize = 13.sp, maxLines = 2)
                            }
                            if (cc.id == 6 && Updates.available.isNotEmpty()) {
                                Box(Modifier.size(26.dp).clip(CircleShape).background(Color(0xFFF97316))
                                    .semantics(mergeDescendants = true) {
                                        contentDescription = "${Updates.available.size} עדכונים זמינים"
                                    }, contentAlignment = Alignment.Center) {
                                    Text("${Updates.available.size}", color = Color.White, fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold)
                                }
                                Spacer(Modifier.width(8.dp))
                            }
                            Text("‹", color = Soft, fontSize = 22.sp)
                        }
                    }
                    // backup status, visible without entering the backup screen (proposal 21)
                    Spacer(Modifier.height(10.dp))
                    val failed = Cloud.lastFailed > Cloud.lastSaved && Cloud.lastFailed > 0L
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
                        .background(if (failed) Color(0x33DC2626) else Color(0x14FFFFFF))
                        .clickable {
                            if (failed || Cloud.lastSaved == 0L) Cloud.backup(force = true) { ok ->
                                Apps.toast(c, if (ok) "גובה לענן ✓" else "הגיבוי נכשל – בדוק חיבור")
                            } else cat = 7
                        }.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(when {
                            Cloud.busy -> "☁️  מגבה לענן…"
                            failed -> "☁️  הגיבוי האחרון נכשל (${whenText(Cloud.lastFailed)}) – הקש לניסיון חוזר"
                            Cloud.lastSaved == 0L -> "☁️  עוד לא גובה לענן – הקש לגיבוי"
                            else -> "☁️  גיבוי אחרון: ${whenText(Cloud.lastSaved)} ✓"
                        }, color = if (failed) Color(0xFFFCA5A5) else Soft, fontSize = 14.sp,
                            modifier = Modifier.weight(1f))
                        Text("‹", color = Soft, fontSize = 22.sp)
                    }
                }
                1 -> {
            Box2 {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("כדי שכפתור הבית יפתח את \"הבית שלי\", בחר בו כאפליקציית דף הבית.", color = Color.White, fontSize = 14.sp)
                    Pill("בחירת אפליקציית דף הבית", bg = Accent) {
                        runCatching { c.startActivity(Intent(Settings.ACTION_HOME_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                            .onFailure { runCatching { c.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
                    }
                }
            }

            SectionTitle("תצוגה")
            Box2 {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("שטח פנוי בדף (מעל הסרגל התחתון)", color = Color.White, fontSize = 15.sp)
                    listOf("ללא – הסמלים צמודים למעלה", "ריווח בין השורות", "הגדלת הסמלים", "הסמלים למטה, ליד הסרגל").chunked(2).forEachIndexed { r, pair ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            pair.forEachIndexed { j, l ->
                                val v = r * 2 + j
                                Pill(l, Modifier.weight(1f), bg = if (Look.fillMode == v) Accent else Color(0x33FFFFFF)) { Look.fillMode = v; Look.save() }
                            }
                        }
                    }
                    Text("פס הניווט התחתון", color = Color.White, fontSize = 15.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("לבן על הטפט", "פס לבן", "פס שחור").forEachIndexed { v, l ->
                            Pill(l, Modifier.weight(1f), bg = if (Look.navBar == v) Accent else Color(0x33FFFFFF)) {
                                Look.navBar = v; Look.save(); (c as? MainActivity)?.applyBars()
                            }
                        }
                    }
                    Text("שורות בדף", color = Color.White, fontSize = 15.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(0, 4, 5, 6, 7).forEach { v ->
                            Pill(if (v == 0) "אוטו׳" else "$v", Modifier.weight(1f), bg = if (Store.rows == v) Accent else Color(0x33FFFFFF)) { Store.rows = v; Store.save() }
                        }
                    }
                    Text("אפליקציות בשורה", color = Color.White, fontSize = 15.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (n in 3..5) Pill("$n", Modifier.weight(1f), bg = if (Store.cols == n) Accent else Color(0x33FFFFFF)) {
                            Store.cols = n; Store.save()
                        }
                    }
                    ToggleRow("הלו״ז במסך הבית", checked = Store.showCal[Mode.HOME] != false) { Store.setShowCal(Mode.HOME, it) }
                    ToggleRow("הלו״ז במסך העבודה", checked = Store.showCal[Mode.WORK] != false) { Store.setShowCal(Mode.WORK, it) }
                }
            }

                }
                3 -> {
            SectionTitle("מצב עבודה / בית")
            Box2 {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ToggleRow("מעבר אוטומטי לפי הלו״ז", "בשעות שלמטה המסך עובר למצב עבודה", Store.auto) { Store.changeAuto(it) }
                    Store.rules.forEachIndexed { i, r -> RuleRow(i, r) }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Pill("＋ שעות עבודה", Modifier.weight(1f)) {
                            Store.updateRules(Store.rules + Rule(Calendar.SUNDAY, 9 * 60, 14 * 60, "עבודה"))
                        }
                        Pill("איפוס ללו״ז שלי", Modifier.weight(1f)) { Store.updateRules(Store.defaultRules) }
                    }
                }
            }

                }
                4 -> {
            SectionTitle("מחוות")
            Box2 {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    fun set(f: () -> Unit) { f(); Look.save() }
                    ToggleRow("החלקה למטה – התראות", checked = Look.swipeNotif) { set { Look.swipeNotif = it } }
                    ToggleRow("הקשה כפולה על מקום ריק – כיבוי מסך", "בפעם הראשונה צריך להפעיל את \"הבית שלי\" בהגדרות הנגישות",
                        checked = Look.gDoubleLock) { set { Look.gDoubleLock = it } }
                    ToggleRow("שתי אצבעות למעלה – חיפוש", checked = Look.gTwoUp) { set { Look.gTwoUp = it } }
                    ToggleRow("שתי אצבעות למטה – התראות", checked = Look.gTwoDown) { set { Look.gTwoDown = it } }
                    ToggleRow("צביטה – תפריט ההוספה וההגדרות", checked = Look.gPinch) { set { Look.gPinch = it } }
                    ToggleRow("החלקה למעלה על סמל עם התראה – הצגת ההתראה", checked = Look.notifPreview) { set { Look.notifPreview = it; if (!it) Notifs.last.clear() } }
                    ToggleRow("אפליקציות מוצעות במגירה (לפי השעה)", checked = Look.suggest) { set { Look.suggest = it } }
                }
            }

                }
                5 -> {
            SectionTitle("אפליקציות מוסתרות")
            Box2 {
                Column {
                    if (Store.hidden.isEmpty()) Text("אין. אפשר להסתיר אפליקציה בלחיצה ארוכה עליה ברשימת האפליקציות.", color = Soft, fontSize = 13.sp)
                    Store.hidden.forEach { pkg ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(Widgets.appLabel(c, pkg), color = Color.White, fontSize = 15.sp, modifier = Modifier.weight(1f))
                            Pill("הצגה") { Store.unhide(pkg) }
                        }
                    }
                }
            }

                }
                6 -> {
            SectionTitle("עדכונים לאפליקציות שלי")
            Box2 {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("נקודה כתומה על אייקון = יש גרסה חדשה ב-GitHub. לחיצה ארוכה עליו ← הורדה.", color = Soft, fontSize = 13.sp)
                    Updates.available.keys.forEach { pkg ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(Widgets.appLabel(c, pkg), color = Color.White, fontSize = 15.sp, modifier = Modifier.weight(1f))
                            Pill("הורדה", bg = Color(0xFFF97316)) { Updates.download(c, pkg) }
                        }
                    }
                    Pill("בדיקה עכשיו") {
                        upd = "בודק…"
                        Updates.checkIfDue(c, force = true) { n -> upd = if (n == 0) "הכול מעודכן ✓" else "נמצאו $n עדכונים" }
                    }
                    if (upd.isNotEmpty()) Text(upd, color = Soft, fontSize = 13.sp)
                }
            }

                }
                7 -> {
            SectionTitle("גיבוי הסידור")
            Box2 {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill("שמירה לקובץ", Modifier.weight(1f)) { exportFile.launch("home-launcher-backup.json") }
                    Pill("שחזור מקובץ", Modifier.weight(1f)) { importFile.launch(arrayOf("application/json", "text/plain", "*/*")) }
                }
            }
            SectionTitle("שחזור סידור קודם")
            Box2 {
                var showAll by remember { mutableStateOf(false) }
                var ask by remember { mutableStateOf<Pair<Long, String>?>(null) }
                val hist = remember { Store.history() }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Pill("החזרת הדף הראשי לסדר של סמסונג", Modifier.fillMaxWidth(), bg = Accent) {
                        Apps.toast(c, if (Store.restoreMainOrder()) "הדף הראשי חזר לסדר המקורי ✓" else "לא נמצאו האפליקציות של הדף הראשי")
                    }
                    Text("אם הסידור התבלגן – בחר איך הוא היה לפני כן:", color = Soft, fontSize = 13.sp)
                    if (hist.isEmpty()) Text("עוד אין שינויים שמורים", color = Soft, fontSize = 13.sp)
                    (if (showAll) hist else hist.take(5)).forEach { h ->
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0x14FFFFFF)).clickable { ask = h }
                            .padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("לפני השינוי של " + android.text.format.DateFormat.format("dd.MM  HH:mm", h.first), color = Color.White,
                                fontSize = 15.sp, modifier = Modifier.weight(1f))
                            Text("↺ שחזור", color = Accent, fontSize = 14.sp)
                        }
                    }
                    if (hist.size > 5 && !showAll) Pill("עוד ${hist.size - 5}") { showAll = true }
                }
                ask?.let { h ->
                    androidx.compose.material3.AlertDialog(onDismissRequest = { ask = null }, containerColor = Color(0xFF172033),
                        title = { Text("לשחזר את הסידור?") },
                        text = { Text("הדפים, הסרגל התחתון והתיקיות יחזרו למצב של " + android.text.format.DateFormat.format("dd.MM HH:mm", h.first) +
                            ". אפשר לבטל אחר כך מאותה רשימה.") },
                        confirmButton = { androidx.compose.material3.TextButton(onClick = { Store.restore(h.second); ask = null; Apps.toast(c, "שוחזר ✓"); Ui.home() }) { Text("שחזור") } },
                        dismissButton = { androidx.compose.material3.TextButton(onClick = { ask = null }) { Text("ביטול") } })
                }
            }

            SectionTitle("גיבוי לענן")
            Box2 {
                var restoreCode by remember { mutableStateOf("") }
                var askRestore by remember { mutableStateOf<JSONObject?>(null) }
                var showCode by remember { mutableStateOf(false) }
                var askNewCode by remember { mutableStateOf(false) }
                var renewing by remember { mutableStateOf(false) }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ToggleRow("גיבוי אוטומטי", "בכל יציאה מדף הבית, רק אם משהו השתנה", checked = Look.cloudAuto) { Look.cloudAuto = it; Look.save() }
                    Text("הגיבוי מוצפן בטלפון לפני השליחה לענן – בשרת נשמר רק קובץ מוצפן, והמפתח הוא הקוד שלך.", color = Soft, fontSize = 13.sp)
                    Text("הקוד שלך (שמור אותו – איתו משחזרים בטלפון חדש):", color = Soft, fontSize = 13.sp)
                    Text(if (showCode) Cloud.code else "••••-••••-••••-••••", color = Color.White, fontSize = 17.sp,
                        fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Pill(if (showCode) "הסתרה" else "הצגה", Modifier.weight(1f)) { showCode = !showCode }
                        Pill("העתקה", Modifier.weight(1f)) {
                            // mark the copy as sensitive so Android 13+ hides it in the clipboard preview
                            val clip = android.content.ClipData.newPlainText("קוד גיבוי", Cloud.code)
                            if (android.os.Build.VERSION.SDK_INT >= 33) {
                                clip.description.extras = android.os.PersistableBundle().apply {
                                    putBoolean(android.content.ClipDescription.EXTRA_IS_SENSITIVE, true)
                                }
                            }
                            val cm = c.getSystemService(android.content.ClipboardManager::class.java)
                            cm?.setPrimaryClip(clip)
                            Apps.toast(c, "הקוד הועתק")
                        }
                        Pill(if (renewing) "מחדש…" else "קוד חדש", Modifier.weight(1f)) {
                            if (!renewing) askNewCode = true
                        }
                    }
                    Text(when {
                        renewing -> "יוצר קוד חדש ומגבה לענן…"
                        Cloud.busy -> "מגבה…"
                        Cloud.lastFailed > Cloud.lastSaved && Cloud.lastFailed > 0L ->
                            "הגיבוי האחרון נכשל (${whenText(Cloud.lastFailed)}) – בדוק חיבור ונסה שוב"
                        Cloud.lastSaved == 0L -> "עוד לא גובה"
                        else -> "גיבוי אחרון: ${whenText(Cloud.lastSaved)} ✓"
                    }, color = if (Cloud.lastFailed > Cloud.lastSaved) Color(0xFFFCA5A5) else Soft, fontSize = 13.sp)
                    Pill("גיבוי עכשיו", bg = Accent) { if (!renewing) Cloud.backup(force = true) { ok -> Apps.toast(c, if (ok) "גובה לענן ✓" else "הגיבוי נכשל – בדוק חיבור") } }
                    androidx.compose.material3.OutlinedTextField(restoreCode, { restoreCode = it.uppercase() }, singleLine = true,
                        label = { Text("שחזור מקוד") }, modifier = Modifier.fillMaxWidth())
                    Pill("שחזור") {
                        if (!renewing) {
                            val code = restoreCode.ifBlank { Cloud.code }
                            Cloud.load(code) { j, err -> if (j == null) Apps.toast(c, err ?: "לא נמצא גיבוי לקוד הזה") else askRestore = j }
                        }
                    }
                }
                if (askNewCode) {
                    androidx.compose.material3.AlertDialog(onDismissRequest = { askNewCode = false }, containerColor = Color(0xFF172033),
                        title = { Text("ליצור קוד חדש?") },
                        text = { Text("ייווצר קוד חדש, והגיבוי יעלה לענן תחת הקוד החדש. רק אחרי שההעלאה תצליח, הקוד החדש יחליף את הקוד הנוכחי בטלפון הזה. אם ההעלאה תיכשל, שום דבר לא ישתנה. הגיבוי הישן יישאר בשרת תחת הקוד הישן עד שיימחק משם.") },
                        confirmButton = { androidx.compose.material3.TextButton(onClick = {
                            askNewCode = false
                            if (!renewing) {
                                renewing = true; showCode = false
                                val started = Cloud.renewCode { ok ->
                                    renewing = false
                                    if (ok) { restoreCode = ""; Apps.toast(c, "נוצר קוד חדש ✓ רשום אותו מחוץ לטלפון") }
                                    else Apps.toast(c, "חידוש הקוד נכשל – הקוד הנוכחי נשאר כמו שהיה")
                                }
                                if (!started) { renewing = false; Apps.toast(c, "גיבוי אחר מתבצע כרגע – נסה שוב בעוד רגע") }
                            }
                        }) { Text("יצירת קוד חדש") } },
                        dismissButton = { androidx.compose.material3.TextButton(onClick = { askNewCode = false }) { Text("ביטול") } })
                }
                askRestore?.let { j ->
                    val otherCode = restoreCode.isNotBlank() &&
                        CloudCrypto.canonicalCode(restoreCode) != CloudCrypto.canonicalCode(Cloud.code)
                    androidx.compose.material3.AlertDialog(onDismissRequest = { askRestore = null }, containerColor = Color(0xFF172033),
                        title = { Text("לשחזר את הגיבוי?") },
                        text = { Text("הסידור והעיצוב יוחלפו בגיבוי. הווידג'טים שבטלפון הזה יישארו." +
                            if (otherCode) " שים לב: הקוד שהקלדת יהפוך לקוד הנוכחי של הטלפון הזה." else "") },
                        confirmButton = { androidx.compose.material3.TextButton(onClick = {
                            Store.load(j, keepWidgets = true); Store.save()
                            j.optJSONObject("look")?.let { Look.load(it); Look.save() }
                            if (restoreCode.isNotBlank()) Cloud.setCode(restoreCode)
                            askRestore = null; Apps.toast(c, "שוחזר ✓")
                        }) { Text("שחזור") } },
                        dismissButton = { androidx.compose.material3.TextButton(onClick = { askRestore = null }) { Text("ביטול") } })
                }
            }

                }
                8 -> {
            CrashLog.text()?.let { log ->
                SectionTitle("קריסה אחרונה")
                Box2 {
                    val cbC = androidx.compose.ui.platform.LocalClipboardManager.current
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(log.lineSequence().take(3).joinToString("\n"), color = Soft, fontSize = 13.sp, maxLines = 3)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Pill("העתקה (לשלוח לClaude)", Modifier.weight(1f), bg = Accent) { cbC.setText(androidx.compose.ui.text.AnnotatedString(log)); Apps.toast(c, "הועתק") }
                            Pill("ניקוי") { CrashLog.clear(); Apps.toast(c, "נוקה") }
                        }
                    }
                }
            }

                }
            }

            importReport?.let { miss ->
                androidx.compose.material3.AlertDialog(onDismissRequest = { importReport = null }, containerColor = Color(0xFF172033),
                    title = { Text("הסידור נטען ✓") },
                    text = {
                        Text(if (miss.isEmpty()) "כל האפליקציות נמצאו. בדפים יש עכשיו כרטיסי \"הקש להוספת הווידג'ט\" – הקשה על כל אחד מוסיפה אותו."
                        else "לא נמצאו בטלפון (${miss.size}): " + miss.joinToString(", ") + "\n\nכל השאר נטען. בדפים יש כרטיסי \"הקש להוספת הווידג'ט\".")
                    },
                    confirmButton = { androidx.compose.material3.TextButton(onClick = { importReport = null; Ui.home() }) { Text("למסך הבית") } })
            }
            val ver = remember { runCatching { c.packageManager.getPackageInfo(c.packageName, 0).versionName }.getOrNull() ?: "" }
            Text("הבית שלי · גרסה $ver", color = Soft, fontSize = 13.sp, modifier = Modifier.padding(vertical = 20.dp).align(Alignment.CenterHorizontally))
        }
    }
}


/** "כדי שהכול יעבוד": the four approvals the launcher needs, each with a direct link when missing.
 *  Dismissible once everything is ✓; it comes back by itself if something is revoked. */
@Composable
private fun SetupCard(onGoCat: (Int) -> Unit) {
    val c = LocalContext.current
    val resumed = Ui.resumed   // recompute after returning from a system settings screen
    val homeOk = remember(resumed) {
        runCatching {
            val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            c.packageManager.resolveActivity(i, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)
                ?.activityInfo?.packageName == c.packageName
        }.getOrDefault(false)
    }
    val notifOk = remember(resumed) { Badges.enabled(c) }
    val a11yOk = remember(resumed) {
        val flat = Settings.Secure.getString(c.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: ""
        flat.split(':').any { it.contains(c.packageName) && it.contains("LockService") }
    }
    val codeOk = Cloud.hasCode
    val allOk = homeOk && notifOk && a11yOk && codeOk
    val prefs = remember { c.getSharedPreferences("ui", android.content.Context.MODE_PRIVATE) }
    var hidden by remember { mutableStateOf(prefs.getBoolean("setupCardHidden", false)) }
    if (allOk && hidden) return
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(18.dp))
        .background(Color(0x1FFFFFFF)).padding(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("כדי שהכול יעבוד", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f))
            if (allOk) Text("✕", color = Soft, fontSize = 16.sp,
                modifier = Modifier.clip(RoundedCornerShape(10.dp))
                    .semantics(mergeDescendants = true) { contentDescription = "סגירת הכרטיס" }
                    .clickable { hidden = true; prefs.edit().putBoolean("setupCardHidden", true).apply() }
                    .padding(horizontal = 10.dp, vertical = 4.dp))
        }
        Spacer(Modifier.height(6.dp))
        @Composable
        fun item(ok: Boolean, label: String, hint: String, act: () -> Unit) {
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                .then(if (ok) Modifier else Modifier.clickable { act() })
                .padding(horizontal = 6.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (ok) "✓" else "○", color = if (ok) Color(0xFF4ADE80) else Color(0xFFF97316),
                    fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(28.dp))
                Column(Modifier.weight(1f)) {
                    Text(label, color = Color.White, fontSize = 15.sp)
                    if (!ok) Text(hint, color = Soft, fontSize = 13.sp)
                }
                if (!ok) Text("‹", color = Soft, fontSize = 22.sp)
            }
        }
        item(homeOk, "„הבית שלי” היא מסך הבית", "הקש לבחירת אפליקציית דף הבית") {
            runCatching { c.startActivity(Intent(Settings.ACTION_HOME_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                .onFailure { runCatching { c.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
        }
        item(notifOk, "גישה להתראות (תגים)", "הקש לאישור גישה להתראות") { Badges.openSettings(c) }
        item(a11yOk, "נגישות להקשה כפולה (כיבוי מסך)", "הקש להפעלת „הבית שלי” בנגישות") {
            runCatching { c.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
        item(codeOk, "קוד גיבוי לענן", "הקש ליצירת קוד וגיבוי") { onGoCat(7) }
    }
}

@Composable
private fun RuleRow(i: Int, r: Rule) {
    fun set(n: Rule) = Store.updateRules(Store.rules.toMutableList().also { it[i] = n })
    val c = LocalContext.current
    var dayMenu by remember { mutableStateOf(false) }
    val weekdays = listOf(Calendar.SUNDAY, Calendar.MONDAY, Calendar.TUESDAY, Calendar.WEDNESDAY, Calendar.THURSDAY)
    val covered = weekdays.all { d -> Store.rules.any { it.day == d && it.from == r.from && it.to == r.to && it.label == r.label } }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color(0x14FFFFFF)).padding(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box {
                Pill("יום ${dayNames[r.day] ?: "?"} ▾") { dayMenu = true }
                DropdownMenu(expanded = dayMenu, onDismissRequest = { dayMenu = false }) {
                    listOf("ראשון", "שני", "שלישי", "רביעי", "חמישי", "שישי", "שבת").forEachIndexed { j, name ->
                        DropdownMenuItem(
                            text = { Text("יום $name" + if (r.day == j + 1) "  ✓" else "") },
                            onClick = { dayMenu = false; set(r.copy(day = j + 1)) })
                    }
                }
            }
            Spacer(Modifier.width(6.dp))
            SmallBtn("−", "הפחתת חצי שעה מתחילת העבודה") { set(r.copy(from = (r.from - 30).coerceAtLeast(0))) }
            Text(hhmm(r.from), color = Color.White, fontSize = 14.sp)
            SmallBtn("+", "הוספת חצי שעה לתחילת העבודה") { set(r.copy(from = (r.from + 30).coerceAtMost(r.to - 30))) }
            Text("–", color = Soft)
            SmallBtn("−", "הפחתת חצי שעה מסוף העבודה") { set(r.copy(to = (r.to - 30).coerceAtLeast(r.from + 30))) }
            Text(hhmm(r.to), color = Color.White, fontSize = 14.sp)
            SmallBtn("+", "הוספת חצי שעה לסוף העבודה") { set(r.copy(to = (r.to + 30).coerceAtMost(24 * 60))) }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { Store.updateRules(Store.rules.filterIndexed { j, _ -> j != i }) }) {
                Icon(Icons.Default.Delete, "מחיקה", tint = Color(0xFFF87171))
            }
        }
        var label by remember(i, r.label) { mutableStateOf(r.label) }
        OutlinedTextField(value = label, onValueChange = { label = it; set(r.copy(label = it)) }, singleLine = true,
            label = { Text("שם (יופיע בראש המסך)") }, modifier = Modifier.fillMaxWidth())
        if (!covered) Pill("שכפול לימים א׳–ה׳", Modifier.padding(top = 6.dp)) {
            val add = weekdays
                .filter { d -> Store.rules.none { it.day == d && it.from == r.from && it.to == r.to && it.label == r.label } }
                .map { d -> r.copy(day = d) }
            Store.updateRules((Store.rules + add).sortedWith(compareBy({ it.day }, { it.from })))
            Apps.toast(c, "שוכפל לימים א׳–ה׳ ✓")
        }
    }
}

/** One widget in the picker, with its names resolved once (search + grouping, proposal 15) */
private class WidgetEntry(val info: AppWidgetProviderInfo, val app: String, val label: String)

/** List of all widgets on the phone, Ilan's own apps first; searchable, grouped by app when searching */
@Composable
fun WidgetPicker(act: MainActivity) {
    val c = LocalContext.current
    val list by produceState(emptyList<WidgetEntry>()) {
        value = withContext(Dispatchers.IO) {
            Widgets.providers(c).map { info ->
                WidgetEntry(info, Widgets.appLabel(c, info.provider.packageName),
                    runCatching { info.loadLabel(c.packageManager) }.getOrDefault(info.provider.className))
            }
        }
    }
    var query by remember { mutableStateOf("") }
    val q = query.trim()
    val builtins = Widgets.builtins.filter { q.isEmpty() || it.second.contains(q, ignoreCase = true) }
    val shown = if (q.isEmpty()) list else list.filter { e ->
        e.app.contains(q, ignoreCase = true) || e.label.contains(q, ignoreCase = true) ||
            e.info.provider.packageName.contains(q, ignoreCase = true)
    }
    fun pick(info: AppWidgetProviderInfo, label: String) {
        val d = c.resources.displayMetrics.density
        val small = info.minWidth / d <= 110 && info.minHeight / d <= 110
        Ui.home()
        if (small) {
            // a 1×1 widget (a button) sits in the app grid like an icon
            val key = "p1:${info.provider.packageName}/${info.provider.className.substringAfterLast('.')}|$label"
            Store.addFav(Ui.widgetMode, Ui.widgetPage, key)
            Widgets.addCell(act, info, key)
        } else { Ui.edit = true; Widgets.add(act, info, Ui.widgetMode, Ui.widgetPage) }
    }
    Column(Modifier.fillMaxSize().background(GlassStrong).statusBarsPadding().navigationBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("הוספת ווידג'ט למסך ה${Ui.widgetMode.title} · דף ${Ui.widgetPage + 1}", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f).padding(start = 6.dp))
            RoundBtn(Icons.Default.Close, "סגירה") { Ui.home() }
        }
        OutlinedTextField(query, { query = it }, singleLine = true,
            label = { Text("חיפוש ווידג'ט") }, placeholder = { Text("שם אפליקציה או ווידג'ט…") },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp))
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
            if (builtins.isNotEmpty()) {
                item { SectionTitle("ווידג'טים של הבית שלי") }
                items(builtins.size) { bi ->
                    val (kind, label) = builtins[bi]
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(16.dp)).background(Color(0x1FFFFFFF))
                        .clickable { Widgets.addBuiltin(kind, Ui.widgetMode, Ui.widgetPage); Ui.home() }.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(when (kind) { "clock" -> "🕘"; "agenda" -> "📅"; "battery" -> "🔋"; "modes" -> "🔀"; "schedule" -> "🗓"; else -> "📝" }, fontSize = 30.sp)
                        Spacer(Modifier.width(14.dp))
                        Text(label, color = Color.White, fontSize = 15.sp)
                    }
                }
            }
            val firstOther = shown.indexOfFirst { !it.info.provider.packageName.startsWith("com.ilan.") }
            items(shown.size, key = { shown[it].info.provider.flattenToString() }) { idx ->
                val e = shown[idx]; val info = e.info
                if (q.isEmpty()) {
                    if (idx == 0 && firstOther != 0) SectionTitle("הווידג'טים שלי")
                    if (idx == firstOther) SectionTitle("ווידג'טים של אפליקציות אחרות")
                } else if (idx == 0 || shown[idx - 1].info.provider.packageName != info.provider.packageName) {
                    // searching: one header per app, its widgets under it
                    SectionTitle(e.app)
                }
                val prev by produceState<ImageBitmap?>(null, info) {
                    value = withContext(Dispatchers.IO) {
                        runCatching {
                            (info.loadPreviewImage(c, 0) ?: info.loadIcon(c, 0))?.let { d ->
                                val w = d.intrinsicWidth.coerceIn(1, 480); val h = d.intrinsicHeight.coerceIn(1, 480)
                                d.toBitmap(w, h).asImageBitmap()
                            }
                        }.getOrNull()
                    }
                }
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(16.dp)).background(Color(0x1FFFFFFF))
                    .clickable { pick(info, e.label) }.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(72.dp), contentAlignment = Alignment.Center) {
                        prev?.let { Image(it, null, Modifier.size(72.dp)) }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        if (q.isEmpty()) Text(e.app, color = Soft, fontSize = 13.sp)
                        Text(e.label, color = Color.White, fontSize = 15.sp)
                        val d = c.resources.displayMetrics.density
                        Text("${(info.minWidth / d).toInt()}×${(info.minHeight / d).toInt()}dp", color = Soft, fontSize = 13.sp)
                    }
                }
            }
            if (q.isNotEmpty() && builtins.isEmpty() && shown.isEmpty()) item {
                Text("לא נמצאו ווידג'טים ל\u201d$q\u201d", color = Soft, fontSize = 14.sp,
                    modifier = Modifier.padding(vertical = 16.dp))
            }
            item { Spacer(Modifier.height(30.dp)) }
        }
    }
}

/** The topics of the settings screen */
class SettingsCat(val id: Int, val icon: String, val title: String, val sub: String, val color: Long)
val SettingsCats = listOf(
    SettingsCat(1, "🏠", "דף הבית ותצוגה", "אפליקציית דף הבית, שטח פנוי בדף, פס הניווט, אפליקציות בשורה, הלו״ז", 0xFF3B5BDB),
    SettingsCat(2, "🎨", "עיצוב", "גופן, גודל טקסט וסמלים, רקע, כרטיסים, תיקיות, צבעים", 0xFF7048E8),
    SettingsCat(3, "💼", "מצב עבודה / בית", "מעבר אוטומטי לפי שעות העבודה", 0xFFE8590C),
    SettingsCat(4, "👆", "מחוות", "החלקות, הקשה כפולה, צביטה, תצוגת התראות, הצעות", 0xFF0CA678),
    SettingsCat(5, "🙈", "אפליקציות מוסתרות", "מה לא מופיע במגירה", 0xFF495057),
    SettingsCat(6, "⬇️", "עדכונים", "גרסאות חדשות של האפליקציות שלי", 0xFF1C7ED6),
    SettingsCat(7, "💾", "גיבוי ושחזור", "קובץ, ענן, חזרה לסידור קודם", 0xFF2F9E44),
    SettingsCat(8, "⚠️", "קריסה אחרונה", "פרטי התקלה לשליחה", 0xFFC92A2A),
)

/** One searchable setting: its name, extra words to find it by, and the category screen it lives on (2 = design) */
class SettingsEntry(val title: String, val keywords: String, val cat: Int)
val SettingsIndex = listOf(
    // דף הבית ותצוגה (1)
    SettingsEntry("אפליקציית דף הבית", "מסך בית ברירת מחדל לאונצר", 1),
    SettingsEntry("כדי שהכול יעבוד", "אישורים נגישות התראות מסך בית בדיקה", 1),
    SettingsEntry("שטח פנוי בדף", "ריווח שורות סמלים למטה", 1),
    SettingsEntry("פס הניווט התחתון", "ניווט לבן שחור כפתורים", 1),
    SettingsEntry("שורות בדף", "שורות גובה", 1),
    SettingsEntry("אפליקציות בשורה", "עמודות רוחב", 1),
    SettingsEntry("הלו״ז במסך הבית / העבודה", "יומן אירועים לוז", 1),
    // עיצוב (2)
    SettingsEntry("ערכות מוכנות", "ערכת נושא מראה", 2),
    SettingsEntry("גופן", "פונט אותיות", 2),
    SettingsEntry("סמלים: צורה וגודל", "אייקונים עיגול מרובע", 2),
    SettingsEntry("רקע וטפט", "טפט תמונה צבע רקע", 2),
    SettingsEntry("כרטיסים ושדות", "שקיפות כרטיס", 2),
    SettingsEntry("צבע הדגשה", "צבע ראשי מבטא", 2),
    SettingsEntry("שעון וברכה במסך הבית", "שעה תאריך בוקר טוב", 2),
    SettingsEntry("מספרים על הסמלים (תגי התראות)", "תגים התראות מספר", 2),
    SettingsEntry("תיקיות: צורה, מסגרת וגוון", "תיקייה צבע", 2),
    SettingsEntry("אפליקציות בשורה בתיקייה", "תיקייה עמודות", 2),
    SettingsEntry("מה מוצג במסך", "חיפוש סרגל נקודות מצב", 2),
    // מצב עבודה / בית (3)
    SettingsEntry("מעבר אוטומטי לפי הלו״ז", "עבודה שעות אוטומטי", 3),
    SettingsEntry("שעות עבודה", "ימים שעות כללים", 3),
    // מחוות (4)
    SettingsEntry("החלקה למטה – התראות", "מחווה התראות", 4),
    SettingsEntry("הקשה כפולה – כיבוי מסך", "נעילה נגישות כיבוי", 4),
    SettingsEntry("שתי אצבעות למעלה – חיפוש", "מחווה חיפוש", 4),
    SettingsEntry("שתי אצבעות למטה – התראות", "מחווה התראות", 4),
    SettingsEntry("צביטה – תפריט ההוספה", "מחווה תפריט", 4),
    SettingsEntry("החלקה למעלה על סמל – הצגת התראה", "תצוגת התראה", 4),
    SettingsEntry("אפליקציות מוצעות במגירה", "הצעות מגירה שעה", 4),
    // אפליקציות מוסתרות (5)
    SettingsEntry("אפליקציות מוסתרות", "הסתרה הצגה מגירה", 5),
    // עדכונים (6)
    SettingsEntry("עדכונים לאפליקציות שלי", "גרסה חדשה הורדה", 6),
    // גיבוי ושחזור (7)
    SettingsEntry("שמירה לקובץ / שחזור מקובץ", "קובץ ייצוא ייבוא", 7),
    SettingsEntry("שחזור סידור קודם", "היסטוריה ביטול חזרה", 7),
    SettingsEntry("גיבוי לענן וקוד שחזור", "ענן קוד מוצפן", 7),
    SettingsEntry("גיבוי אוטומטי", "ענן אוטומטי", 7),
)

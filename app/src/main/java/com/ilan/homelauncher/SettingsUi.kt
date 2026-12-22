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
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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

@Composable
private fun Box2(content: @Composable () -> Unit) =
    Box(Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(18.dp)).background(Color(0x1FFFFFFF)).padding(14.dp)) { content() }

@Composable
private fun ToggleRow(title: String, sub: String? = null, checked: Boolean, onChange: (Boolean) -> Unit) =
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, fontSize = 15.sp)
            if (sub != null) Text(sub, color = Soft, fontSize = 12.sp)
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

    var cat by remember { mutableStateOf(0) }       // 0 = the list of topics
    androidx.activity.compose.BackHandler(enabled = cat != 0) { cat = 0 }
    Column(Modifier.fillMaxSize().background(GlassStrong).statusBarsPadding().navigationBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (cat != 0) Box(Modifier.size(40.dp).clip(CircleShape).clickable { cat = 0 }, contentAlignment = Alignment.Center) {
                Text("→", color = Color.White, fontSize = 22.sp)
            }
            Text(if (cat == 0) "הגדרות · הבית שלי" else SettingsCats.first { it.id == cat }.let { it.icon + "  " + it.title },
                color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f).padding(start = 6.dp))
            Pill("💾 שמירה", bg = Look.accentColor) {
                val ok = Store.saveNow() && Look.saveNow()
                Apps.toast(c, if (ok) "השינויים נשמרו ✓" else "השמירה נכשלה – נסה שוב"); if (ok) Ui.home()
            }
            Spacer(Modifier.width(8.dp))
            RoundBtn(Icons.Default.Close, "סגירה") { Store.saveNow(); Ui.home() }
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp)) {
            when (cat) {
                0 -> {
                    // the main list: one row per topic
                    Spacer(Modifier.height(4.dp))
                    SettingsCats.forEach { cc ->
                        if (cc.id == 8 && CrashLog.text() == null) return@forEach
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(18.dp)).background(Color(0x14FFFFFF))
                            .clickable { if (cc.id == 2) Ui.screen = Screen.DESIGN else cat = cc.id }.padding(horizontal = 14.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(42.dp).clip(CircleShape).background(Color(cc.color)), contentAlignment = Alignment.Center) { Text(cc.icon, fontSize = 20.sp) }
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text(cc.title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                                Text(cc.sub, color = Soft, fontSize = 12.sp, maxLines = 2)
                            }
                            Text("‹", color = Soft, fontSize = 22.sp)
                        }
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
                    ToggleRow("החלקה למעלה על סמל עם התראה – הצגת ההתראה", checked = Look.notifPreview) { set { Look.notifPreview = it } }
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
                val cb = androidx.compose.ui.platform.LocalClipboardManager.current
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ToggleRow("גיבוי אוטומטי", "בכל יציאה מדף הבית, רק אם משהו השתנה", checked = Look.cloudAuto) { Look.cloudAuto = it; Look.save() }
                    Text("הקוד שלך (שמור אותו – איתו משחזרים בטלפון חדש):", color = Soft, fontSize = 13.sp)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(Cloud.code, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        Pill("העתקה") { cb.setText(androidx.compose.ui.text.AnnotatedString(Cloud.code)); Apps.toast(c, "הקוד הועתק") }
                    }
                    Text(if (Cloud.busy) "מגבה…" else if (Cloud.lastSaved == 0L) "עוד לא גובה"
                        else "גיבוי אחרון: " + android.text.format.DateFormat.format("dd.MM HH:mm", Cloud.lastSaved), color = Soft, fontSize = 13.sp)
                    Pill("גיבוי עכשיו", bg = Accent) { Cloud.backup(force = true) { ok -> Apps.toast(c, if (ok) "גובה לענן ✓" else "הגיבוי נכשל – בדוק חיבור") } }
                    androidx.compose.material3.OutlinedTextField(restoreCode, { restoreCode = it.uppercase() }, singleLine = true,
                        label = { Text("שחזור מקוד") }, modifier = Modifier.fillMaxWidth())
                    Pill("שחזור") {
                        val code = restoreCode.ifBlank { Cloud.code }
                        Cloud.load(code) { j -> if (j == null) Apps.toast(c, "לא נמצא גיבוי לקוד הזה") else askRestore = j }
                    }
                }
                askRestore?.let { j ->
                    androidx.compose.material3.AlertDialog(onDismissRequest = { askRestore = null }, containerColor = Color(0xFF172033),
                        title = { Text("לשחזר את הגיבוי?") },
                        text = { Text("הסידור והעיצוב יוחלפו בגיבוי. הווידג'טים שבטלפון הזה יישארו.") },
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
                        Text(log.lineSequence().take(3).joinToString("\n"), color = Soft, fontSize = 12.sp, maxLines = 3)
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
            Text("הבית שלי · גרסה $ver", color = Soft, fontSize = 12.sp, modifier = Modifier.padding(vertical = 20.dp).align(Alignment.CenterHorizontally))
        }
    }
}

@Composable
private fun RuleRow(i: Int, r: Rule) {
    fun set(n: Rule) = Store.updateRules(Store.rules.toMutableList().also { it[i] = n })
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color(0x14FFFFFF)).padding(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Pill("יום ${dayNames[r.day] ?: "?"}") { set(r.copy(day = if (r.day >= Calendar.SATURDAY) Calendar.SUNDAY else r.day + 1)) }
            Spacer(Modifier.width(6.dp))
            SmallBtn("−") { set(r.copy(from = (r.from - 30).coerceAtLeast(0))) }
            Text(hhmm(r.from), color = Color.White, fontSize = 14.sp)
            SmallBtn("+") { set(r.copy(from = (r.from + 30).coerceAtMost(r.to - 30))) }
            Text("–", color = Soft)
            SmallBtn("−") { set(r.copy(to = (r.to - 30).coerceAtLeast(r.from + 30))) }
            Text(hhmm(r.to), color = Color.White, fontSize = 14.sp)
            SmallBtn("+") { set(r.copy(to = (r.to + 30).coerceAtMost(24 * 60))) }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { Store.updateRules(Store.rules.filterIndexed { j, _ -> j != i }) }) {
                Icon(Icons.Default.Delete, "מחיקה", tint = Color(0xFFF87171))
            }
        }
        var label by remember(i, r.label) { mutableStateOf(r.label) }
        OutlinedTextField(value = label, onValueChange = { label = it; set(r.copy(label = it)) }, singleLine = true,
            label = { Text("שם (יופיע בראש המסך)") }, modifier = Modifier.fillMaxWidth())
    }
}

/** List of all widgets on the phone, Ilan's own apps first */
@Composable
fun WidgetPicker(act: MainActivity) {
    val c = LocalContext.current
    val list by produceState(emptyList<AppWidgetProviderInfo>()) { value = withContext(Dispatchers.IO) { Widgets.providers(c) } }
    Column(Modifier.fillMaxSize().background(GlassStrong).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("הוספת ווידג'ט למסך ה${Ui.widgetMode.title} · דף ${Ui.widgetPage + 1}", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f).padding(start = 6.dp))
            RoundBtn(Icons.Default.Close, "סגירה") { Ui.home() }
        }
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
            item { SectionTitle("ווידג'טים של הבית שלי") }
            items(Widgets.builtins.size) { bi ->
                val (kind, label) = Widgets.builtins[bi]
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(16.dp)).background(Color(0x1FFFFFFF))
                    .clickable { Widgets.addBuiltin(kind, Ui.widgetMode, Ui.widgetPage); Ui.home() }.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(when (kind) { "clock" -> "🕘"; "agenda" -> "📅"; "battery" -> "🔋"; "modes" -> "🔀"; "schedule" -> "🗓"; else -> "📝" }, fontSize = 30.sp)
                    Spacer(Modifier.width(14.dp))
                    Text(label, color = Color.White, fontSize = 15.sp)
                }
            }
            val firstOther = list.indexOfFirst { !it.provider.packageName.startsWith("com.ilan.") }
            items(list.size, key = { list[it].provider.flattenToString() }) { idx ->
                val info = list[idx]
                if (idx == 0 && firstOther != 0) SectionTitle("הווידג'טים שלי")
                if (idx == firstOther) SectionTitle("ווידג'טים של אפליקציות אחרות")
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
                    .clickable {
                        val d = c.resources.displayMetrics.density
                        val small = info.minWidth / d <= 110 && info.minHeight / d <= 110
                        Ui.home()
                        if (small) {
                            // a 1×1 widget (a button) sits in the app grid like an icon
                            val key = "p1:${info.provider.packageName}/${info.provider.className.substringAfterLast('.')}|${info.loadLabel(c.packageManager)}"
                            Store.addFav(Ui.widgetMode, Ui.widgetPage, key)
                            Widgets.addCell(act, info, key)
                        } else { Ui.edit = true; Widgets.add(act, info, Ui.widgetMode, Ui.widgetPage) }
                    }.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(72.dp), contentAlignment = Alignment.Center) {
                        prev?.let { Image(it, null, Modifier.size(72.dp)) }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(Widgets.appLabel(c, info.provider.packageName), color = Soft, fontSize = 12.sp)
                        Text(info.loadLabel(c.packageManager), color = Color.White, fontSize = 15.sp)
                        val d = c.resources.displayMetrics.density
                        Text("${(info.minWidth / d).toInt()}×${(info.minHeight / d).toInt()}dp", color = Soft, fontSize = 11.sp)
                    }
                }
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

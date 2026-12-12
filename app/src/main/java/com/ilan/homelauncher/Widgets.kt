package com.ilan.homelauncher

import android.app.Activity
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.content.Intent
import android.os.Bundle

/** Hosts real Android widgets (e.g. the "מסך בית אחד" widget of סדר יום) inside the launcher */
object Widgets {
    const val REQ_BIND = 7101
    const val REQ_CONF = 7102
    lateinit var host: AppWidgetHost
    lateinit var mgr: AppWidgetManager

    private var pendingId = -1
    private var pendingMode = Mode.HOME
    private var pendingPage = 0
    private var pendingReplace: WidgetRef? = null
    private var pendingCell: String? = null    // a "p1:" grid key that becomes "w1:<id>|<label>"
    private var pendingCellNext: String? = null

    fun init(c: Context) {
        if (::host.isInitialized) return
        mgr = AppWidgetManager.getInstance(c.applicationContext)
        host = AppWidgetHost(c.applicationContext, 1024)
    }

    /** Widgets from Ilan's own apps first, then by app name */
    fun providers(c: Context): List<AppWidgetProviderInfo> = mgr.installedProviders.sortedWith(
        compareBy<AppWidgetProviderInfo>({ if (it.provider.packageName.startsWith("com.ilan.")) 0 else 1 },
            { appLabel(c, it.provider.packageName) }, { it.loadLabel(c.packageManager) }))

    fun appLabel(c: Context, pkg: String) = runCatching {
        c.packageManager.getApplicationLabel(c.packageManager.getApplicationInfo(pkg, 0)).toString()
    }.getOrDefault(pkg)

    fun defaultHeight(c: Context, info: AppWidgetProviderInfo): Int {
        val d = c.resources.displayMetrics.density
        return (info.minHeight / d).toInt().coerceIn(90, 420)
    }

    /** Adds a small widget into a grid cell (replacing a "p1:" placeholder) */
    fun addCell(a: Activity, info: AppWidgetProviderInfo, cellKey: String) {
        pendingCellNext = cellKey; add(a, info, Store.mode(), 0)
    }

    fun add(a: Activity, info: AppWidgetProviderInfo, mode: Mode, page: Int, replace: WidgetRef? = null) {
        val id = host.allocateAppWidgetId()
        pendingId = id; pendingMode = mode; pendingPage = page; pendingReplace = replace
        pendingCell = pendingCellNext; pendingCellNext = null
        if (mgr.bindAppWidgetIdIfAllowed(id, info.provider)) configure(a, id, info)
        else runCatching {
            @Suppress("DEPRECATION")
            a.startActivityForResult(Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider), REQ_BIND)
        }.onFailure { host.deleteAppWidgetId(id); Apps.toast(a, "לא ניתן להוסיף את הווידג'ט") }
    }

    private fun configure(a: Activity, id: Int, info: AppWidgetProviderInfo) {
        if (info.configure == null) { finish(a, id); return }
        try { host.startAppWidgetConfigureActivityForResult(a, id, 0, REQ_CONF, null) }
        catch (e: Exception) { finish(a, id) }
    }

    private fun finish(c: Context, id: Int) {
        val info = mgr.getAppWidgetInfo(id) ?: run { host.deleteAppWidgetId(id); return }
        val cellKey = pendingCell
        if (cellKey != null) {
            Store.replaceKey(cellKey, "w1:$id|" + cellKey.substringAfter("|", "ווידג'ט"))
            pendingCell = null; pendingId = -1; return
        }
        val r = pendingReplace
        if (r != null) Store.replaceWidget(pendingMode, pendingPage, r.id, WidgetRef(id, r.h, card = r.card))
        else Store.addWidget(pendingMode, pendingPage, WidgetRef(id, defaultHeight(c, info)))
        pendingReplace = null
        pendingId = -1
    }

    /** Call from Activity.onActivityResult; returns true if handled */
    fun onResult(a: Activity, req: Int, res: Int): Boolean {
        if (req != REQ_BIND && req != REQ_CONF) return false
        val id = pendingId
        if (id < 0) return true
        if (res != Activity.RESULT_OK) { host.deleteAppWidgetId(id); pendingId = -1; return true }
        if (req == REQ_BIND) mgr.getAppWidgetInfo(id)?.let { configure(a, id, it) } ?: host.deleteAppWidgetId(id)
        else finish(a, id)
        return true
    }

    fun remove(m: Mode, page: Int, id: Int) {
        Store.removeWidget(m, page, id)
        release(listOf(id))
    }

    /** Frees widget ids that are no longer on any page */
    fun release(ids: List<Int>) = ids.filter { it > 0 && !Store.widgetInUse(it) }.forEach { runCatching { host.deleteAppWidgetId(it) } }

    /** The widgets of Ilan's own apps (סדר יום, אנשי הקשר, פסק זמן, הבלוטות'…) */
    fun mine(c: Context) = providers(c).filter { it.provider.packageName.startsWith("com.ilan.") }

    /** "package" or "package/Class" (class may be short, e.g. ".HubWidgetRow") → the provider on this phone */
    /** exact = when a class was named and is not found, return null (the user then picks) instead of the app's first widget */
    fun findProvider(prov: String, exact: Boolean = false): AppWidgetProviderInfo? {
        if (prov.isBlank()) return null
        val pkg = prov.substringBefore("/"); val cls = prov.substringAfter("/", "")
        val all = mgr.installedProviders.filter { it.provider.packageName == pkg }
        if (cls.isEmpty()) return if (exact && all.size > 1) null else all.firstOrNull()
        return all.firstOrNull { it.provider.className == cls || it.provider.className.endsWith(cls) }
            ?: all.firstOrNull { it.provider.className.contains(cls.removeSuffix("Provider").removePrefix("."), ignoreCase = true) }
            ?: if (exact) null else all.firstOrNull()
    }
    fun ofPackage(prov: String) = mgr.installedProviders.filter { it.provider.packageName == prov.substringBefore("/") }

    /** The launcher's own widgets */
    val builtins = listOf("clock" to "שעון ותאריך גדולים", "modes" to "בחירת מצב (בית / עבודה / נהיגה)", "schedule" to "חלון הלו״ז הקטן",
        "agenda" to "הלו״ז – רשימה מלאה", "battery" to "סוללה ואחסון", "note" to "פתק מהיר")
    fun addBuiltin(kind: String, m: Mode, page: Int) {
        val id = -((System.currentTimeMillis() % 1_000_000_000L).toInt() + 1)
        val h = when (kind) { "clock" -> 190; "agenda" -> 230; "battery" -> 110; "modes" -> 66; "schedule" -> 96; else -> 160 }
        Store.addWidget(m, page, WidgetRef(id, h, kind, card = kind !in setOf("clock", "modes", "schedule")))
    }

    fun sizeOptions(wDp: Int, hDp: Int) = Bundle().apply {
        putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, wDp)
        putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, wDp)
        putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, hDp)
        putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, hDp)
    }
}

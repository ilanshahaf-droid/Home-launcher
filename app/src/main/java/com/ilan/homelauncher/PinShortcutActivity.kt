package com.ilan.homelauncher

import android.app.Activity
import android.app.AlertDialog
import android.content.pm.LauncherApps
import android.os.Bundle
import android.widget.Toast

/**
 * Chrome's "Add to home screen" (and any app's "pin shortcut") lands here when "הבית שלי" is the home app.
 * Nothing is added without Ilan's explicit approval in the dialog.
 * The shortcut goes to the end of the main page of the current mode.
 */
class PinShortcutActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Store.init(this); Look.init(this)
        Apps.appCtx = applicationContext
        val la = getSystemService(LauncherApps::class.java)
        val req = runCatching { la.getPinItemRequest(intent) }.getOrNull()
        val info = req?.shortcutInfo
        if (req == null || req.requestType != LauncherApps.PinItemRequest.REQUEST_TYPE_SHORTCUT || info == null || !req.isValid) {
            finish(); return
        }
        val appLabel = runCatching {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(info.`package`, 0)).toString()
        }.getOrDefault(info.`package`)
        val icon = runCatching { la.getShortcutIconDrawable(info, resources.displayMetrics.densityDpi) }.getOrNull()
        AlertDialog.Builder(this)
            .setIcon(icon)
            .setTitle("להוסיף למסך הבית?")
            .setMessage("\"${info.shortLabel}\" מהאפליקציה $appLabel יתווסף למסך הבית.")
            .setPositiveButton("הוספה") { _, _ ->
                if (req.accept()) {
                    val key = "sc:" + info.`package` + "/" + info.id
                    val m = Store.mode()
                    Store.addFav(m, Store.mainOf(m), key)
                    Toast.makeText(this, "\"${info.shortLabel}\" נוסף למסך הבית", Toast.LENGTH_SHORT).show()
                }
                finish()
            }
            .setNegativeButton("ביטול") { _, _ -> finish() }
            .setOnCancelListener { finish() }
            .show()
    }
}

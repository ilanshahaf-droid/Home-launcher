package com.ilan.homelauncher

import android.app.Activity
import android.content.pm.LauncherApps
import android.os.Bundle
import android.widget.Toast

/**
 * Chrome's "Add to home screen" (and any app's "pin shortcut") lands here when "הבית שלי" is the home app.
 * The shortcut goes to the end of the main page of the current mode.
 */
class PinShortcutActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Store.init(this); Look.init(this)
        Apps.appCtx = applicationContext
        val req = runCatching { getSystemService(LauncherApps::class.java).getPinItemRequest(intent) }.getOrNull()
        val info = req?.shortcutInfo
        if (req != null && req.requestType == LauncherApps.PinItemRequest.REQUEST_TYPE_SHORTCUT && info != null && req.isValid && req.accept()) {
            val key = "sc:" + info.`package` + "/" + info.id
            val m = Store.mode()
            Store.addFav(m, Store.mainOf(m), key)
            Toast.makeText(this, "\"${info.shortLabel}\" נוסף למסך הבית", Toast.LENGTH_SHORT).show()
        }
        finish()
    }
}

package com.ilan.homelauncher

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.compose.runtime.mutableStateMapOf

/** Unread counts per app, from the notifications (like Samsung's number badges) */
object Badges {
    val counts = mutableStateMapOf<String, Int>()

    fun enabled(c: Context): Boolean {
        val flat = Settings.Secure.getString(c.contentResolver, "enabled_notification_listeners") ?: return false
        return flat.contains(ComponentName(c, BadgeListener::class.java).flattenToString())
    }

    fun openSettings(c: Context) = runCatching {
        c.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** The count shown on a key: an app, or the sum of a folder's apps */
    fun of(key: String): Int {
        if (key.startsWith("folder:")) return Store.folder(key)?.apps?.sumOf { of(it) } ?: 0
        // a pinned link (Chrome "add to home screen") belongs to Chrome's package – Chrome's notifications aren't about it
        if (key.startsWith("sc:")) return 0
        val pkg = Apps.tile(key)?.pkg ?: return 0
        return counts[pkg] ?: 0
    }

    fun rebuild(list: Array<StatusBarNotification>?) {
        val m = HashMap<String, Int>()
        list?.forEach { sbn ->
            val n = sbn.notification
            if (sbn.isOngoing || (n.flags and android.app.Notification.FLAG_GROUP_SUMMARY) != 0) return@forEach
            if (n.category == android.app.Notification.CATEGORY_SERVICE || n.category == android.app.Notification.CATEGORY_TRANSPORT) return@forEach
            m[sbn.packageName] = (m[sbn.packageName] ?: 0) + (if (n.number > 0) n.number else 1)
        }
        counts.keys.retainAll(m.keys)
        counts.putAll(m)
        if (!Look.notifPreview) { Notifs.last.clear(); return }
        // newest notification of each app, for the preview
        val last = HashMap<String, Notif>()
        list?.forEach { sbn ->
            val n = sbn.notification
            if (sbn.isOngoing || (n.flags and android.app.Notification.FLAG_GROUP_SUMMARY) != 0) return@forEach
            val ex = n.extras
            val title = ex?.getCharSequence(android.app.Notification.EXTRA_TITLE)?.toString() ?: ""
            val text = (ex?.getCharSequence(android.app.Notification.EXTRA_BIG_TEXT) ?: ex?.getCharSequence(android.app.Notification.EXTRA_TEXT))?.toString() ?: ""
            if (title.isEmpty() && text.isEmpty()) return@forEach
            val cur = last[sbn.packageName]
            if (cur == null || sbn.postTime > cur.time) last[sbn.packageName] = Notif(sbn.packageName, title, text, sbn.postTime, n.contentIntent)
        }
        Notifs.last.keys.retainAll(last.keys)
        Notifs.last.putAll(last)
    }
}

class BadgeListener : NotificationListenerService() {
    private fun refresh() = runCatching {
        val a = activeNotifications
        android.os.Handler(mainLooper).post { Badges.rebuild(a) }
    }
    override fun onListenerConnected() {
        // the listener can bind before MainActivity runs; load the look settings
        // so the notification-preview choice is known before anything is kept
        runCatching { Look.init(this) }
        refresh()
    }
    override fun onNotificationPosted(sbn: StatusBarNotification?) { refresh() }
    override fun onNotificationRemoved(sbn: StatusBarNotification?) { refresh() }
}

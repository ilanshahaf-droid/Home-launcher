package com.ilan.homelauncher

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.mutableStateMapOf
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/**
 * Checks the fixed "latest" GitHub release of each of Ilan's Android apps.
 * If the release is newer than the installed copy, the app's icon gets a dot and its menu an "update" item.
 */
object Updates {
    private const val OWNER = "ilanshahaf-droid"
    val repos = mapOf(
        "com.ilan.reminders" to "Reminders",
        "com.ilan.contacts" to "Contacts",
        "com.ilan.messages" to "Messages",
        "com.ilan.vault" to "My-vault",
        "com.ilan.btmanager" to "Bluetooth-manager",
        "com.ilan.carlauncher" to "Car-launcher",
        "com.ilan.timeout" to "Time-out",
        "com.ilan.homelauncher" to "Home-launcher",
    )

    /** package -> direct APK link of a newer build */
    val available = mutableStateMapOf<String, String>()
    @Volatile private var running = false

    fun forget(pkg: String) { available.remove(pkg) }

    fun checkIfDue(c: Context, force: Boolean = false, done: ((Int) -> Unit)? = null) {
        val p = c.getSharedPreferences("updates", Context.MODE_PRIVATE)
        val last = p.getLong("last", 0)
        if (running || (!force && System.currentTimeMillis() - last < 3 * 3600_000L)) {
            // restore the last known result without hitting the network
            if (available.isEmpty()) restore(c)
            return
        }
        running = true
        val app = c.applicationContext
        Thread {
            val found = mutableMapOf<String, String>()
            for ((pkg, repo) in repos) {
                val installedAt = runCatching { app.packageManager.getPackageInfo(pkg, 0).lastUpdateTime }.getOrNull() ?: continue
                runCatching {
                    val con = URL("https://api.github.com/repos/$OWNER/$repo/releases/tags/latest").openConnection() as HttpURLConnection
                    con.connectTimeout = 10000; con.readTimeout = 10000
                    con.setRequestProperty("Accept", "application/vnd.github+json")
                    if (con.responseCode != 200) return@runCatching
                    val j = JSONObject(con.inputStream.bufferedReader().readText())
                    val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
                    val published = fmt.parse(j.optString("published_at"))?.time ?: return@runCatching
                    val assets = j.optJSONArray("assets") ?: return@runCatching
                    val apk = (0 until assets.length()).map { assets.getJSONObject(it) }
                        .filter { it.optString("name").endsWith(".apk") }
                        .sortedBy { val n = it.optString("name").lowercase(); if ("watch" in n || "wear" in n) 1 else 0 }
                        .firstOrNull()?.optString("browser_download_url") ?: return@runCatching
                    // 15 minutes of slack: the installed build is usually downloaded right after it was published
                    if (published > installedAt + 15 * 60_000L) found[pkg] = apk
                }
            }
            p.edit().putLong("last", System.currentTimeMillis())
                .putString("found", JSONObject(found as Map<*, *>).toString()).apply()
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                available.clear(); available.putAll(found); running = false; done?.invoke(found.size)
            }
        }.start()
    }

    private fun restore(c: Context) {
        val s = c.getSharedPreferences("updates", Context.MODE_PRIVATE).getString("found", null) ?: return
        runCatching {
            val j = JSONObject(s)
            j.keys().forEach { pkg ->
                val installedAt = runCatching { c.packageManager.getPackageInfo(pkg, 0).lastUpdateTime }.getOrNull()
                val checkedAt = c.getSharedPreferences("updates", Context.MODE_PRIVATE).getLong("last", 0)
                // skip apps that were updated after the check
                if (installedAt != null && installedAt < checkedAt) available[pkg] = j.getString(pkg)
            }
        }
    }

    fun download(c: Context, pkg: String) {
        val url = available[pkg] ?: return
        runCatching { c.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}

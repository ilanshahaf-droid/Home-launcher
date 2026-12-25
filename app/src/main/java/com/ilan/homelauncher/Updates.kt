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
 *
 * Stage 4 hardening: a download link is only ever offered when it is an
 * https URL on github.com (under this owner's repo) or on
 * objects.githubusercontent.com, the asset name looks like a plain APK
 * file name, and — when a versionCode is encoded in the asset name, the
 * release name or the tag — it is compared with the installed versionCode
 * instead of trusting the publish date.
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

    /** A plain APK file name: no path, no spaces, nothing exotic. */
    private fun assetNameOk(name: String): Boolean =
        name.length in 5..120 && name.lowercase().endsWith(".apk") &&
            name.all { it.isLetterOrDigit() || it in "._-+" }

    /**
     * Only GitHub's own download hosts, over https. On github.com the path
     * must be a release download of the expected repo; the objects host
     * serves signed, opaque paths, so only the host is checked there.
     */
    fun downloadUrlOk(url: String, repo: String? = null): Boolean {
        val u = runCatching { java.net.URI(url) }.getOrNull() ?: return false
        if (u.scheme != "https" || u.userInfo != null) return false
        return when (u.host?.lowercase()) {
            "github.com" -> {
                val path = u.path ?: return false
                if (repo != null) path.startsWith("/$OWNER/$repo/releases/download/")
                else path.startsWith("/$OWNER/") && "/releases/download/" in path
            }
            "objects.githubusercontent.com" -> true
            else -> false
        }
    }

    /**
     * A versionCode explicitly encoded in a name, e.g. "app-v49.apk",
     * "Home-launcher-49.apk", "vc49", "versionCode=49". Returns null when
     * nothing explicit is there — dates and version names are not guessed.
     */
    fun encodedVersionCode(vararg texts: String): Long? {
        val patterns = listOf(
            Regex("""(?i)(?:versioncode|vc)[-_.= ]?(\d{1,6})\b"""),
            Regex("""(?i)(?:^|[-_.])v(\d{1,6})(?:[-_.]|$)"""),
            Regex("""-(\d{1,6})\.apk$""", RegexOption.IGNORE_CASE),
        )
        for (t in texts) for (re in patterns) {
            re.find(t)?.groupValues?.get(1)?.toLongOrNull()?.let { return it }
        }
        return null
    }

    fun checkIfDue(c: Context, force: Boolean = false, done: ((Int) -> Unit)? = null) {
        val p = c.getSharedPreferences("updates", Context.MODE_PRIVATE)
        val last = p.getLong("last", 0)
        if (running || (!force && System.currentTimeMillis() - last < 3 * 3600_000L)) {
            // restore the last known result without hitting the network
            if (available.isEmpty()) restore(c)
            done?.invoke(available.size)
            return
        }
        running = true
        val app = c.applicationContext
        Thread {
            val found = mutableMapOf<String, String>()
            for ((pkg, repo) in repos) {
                val info = runCatching { app.packageManager.getPackageInfo(pkg, 0) }.getOrNull() ?: continue
                val installedAt = info.lastUpdateTime
                val installedCode = if (android.os.Build.VERSION.SDK_INT >= 28) info.longVersionCode
                    else @Suppress("DEPRECATION") info.versionCode.toLong()
                runCatching {
                    val con = URL("https://api.github.com/repos/$OWNER/$repo/releases/tags/latest").openConnection() as HttpURLConnection
                    con.connectTimeout = 10000; con.readTimeout = 10000
                    con.setRequestProperty("Accept", "application/vnd.github+json")
                    if (con.responseCode != 200) return@runCatching
                    val j = JSONObject(con.inputStream.bufferedReader().readText())
                    val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
                    val published = fmt.parse(j.optString("published_at"))?.time ?: return@runCatching
                    val assets = j.optJSONArray("assets") ?: return@runCatching
                    val apkAssets = (0 until assets.length()).map { assets.getJSONObject(it) }
                        .filter { assetNameOk(it.optString("name")) }
                        .filter { downloadUrlOk(it.optString("browser_download_url"), repo) }
                        .sortedBy { val n = it.optString("name").lowercase(); if ("watch" in n || "wear" in n) 1 else 0 }
                    val asset = apkAssets.firstOrNull() ?: return@runCatching
                    val apk = asset.optString("browser_download_url")
                    // Prefer an explicit versionCode over the publish date:
                    // a re-published old build must not look like an update.
                    val encoded = encodedVersionCode(
                        asset.optString("name"), j.optString("tag_name"), j.optString("name"))
                    val newer = if (encoded != null) encoded > installedCode
                        // 15 minutes of slack: the installed build is usually downloaded right after it was published
                        else published > installedAt + 15 * 60_000L
                    if (newer) found[pkg] = apk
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
                val url = j.getString(pkg)
                // a stored link from before the hardening (or a tampered one) is re-checked
                if (!downloadUrlOk(url, repos[pkg])) return@forEach
                val installedAt = runCatching { c.packageManager.getPackageInfo(pkg, 0).lastUpdateTime }.getOrNull()
                val checkedAt = c.getSharedPreferences("updates", Context.MODE_PRIVATE).getLong("last", 0)
                // skip apps that were updated after the check
                if (installedAt != null && installedAt < checkedAt) available[pkg] = url
            }
        }
    }

    fun download(c: Context, pkg: String) {
        val url = available[pkg] ?: return
        // last line of defence: never open a link that fails the checks,
        // whatever put it in the map
        if (!downloadUrlOk(url, repos[pkg])) { available.remove(pkg); return }
        runCatching { c.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}

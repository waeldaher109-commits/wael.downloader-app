package wael.downloader.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import wael.downloader.BuildConfig
import java.net.HttpURLConnection
import java.net.URL

/** نسخة جديدة متاحة للتحديث. */
data class UpdateInfo(
    val versionName: String,
    val versionCode: Int,
    val url: String,
    val notes: String?
)

/**
 * يتحقق من وجود تحديث للبرنامج عبر ملف JSON صغير (على GitHub مثلًا).
 *
 * يدعم شكلين:
 * 1) ملف بسيط:  {"versionCode": 9, "versionName": "3.4", "url": "https://...apk", "notes": "..."}
 * 2) GitHub Releases API: {"tag_name": "v3.4", "body": "...", "assets": [{"browser_download_url": "..."}]}
 *
 * الرابط يُضبط في `build.gradle.kts` عبر UPDATE_URL ويُقرأ من BuildConfig.
 */
object UpdateChecker {

    private const val PREFS = "wael_update"
    private const val KEY_LAST = "last_check"
    private const val SIX_HOURS = 6 * 60 * 60 * 1000L

    /** يتحقق مرة كل 6 ساعات تلقائيًا، أو فورًا عند force = true. */
    suspend fun check(context: Context, force: Boolean = false): UpdateInfo? =
        withContext(Dispatchers.IO) {
            val endpoint = BuildConfig.UPDATE_URL.trim()
            if (endpoint.isEmpty()) return@withContext null

            val prefs = context.applicationContext
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val now = System.currentTimeMillis()
            if (!force && now - prefs.getLong(KEY_LAST, 0L) < SIX_HOURS) return@withContext null
            prefs.edit().putLong(KEY_LAST, now).apply()

            val raw = runCatching { fetch(endpoint) }.getOrNull() ?: return@withContext null
            parse(raw)
        }

    private fun fetch(endpoint: String): String {
        val connection = URL(endpoint).openConnection() as HttpURLConnection
        connection.connectTimeout = 8000
        connection.readTimeout = 8000
        connection.instanceFollowRedirects = true
        connection.setRequestProperty(
            "User-Agent",
            "WaelDownloader/${BuildConfig.VERSION_NAME}"
        )
        return try {
            if (connection.responseCode !in 200..299) {
                throw IllegalStateException("HTTP ${connection.responseCode}")
            }
            connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            runCatching { connection.disconnect() }
        }
    }

    private fun parse(raw: String): UpdateInfo? = runCatching {
        val root = JSONObject(raw.trim())

        val assets = root.optJSONArray("assets")
        val assetUrl = if (assets != null && assets.length() > 0) {
            assets.getJSONObject(0).optString("browser_download_url")
        } else {
            ""
        }
        val url = root.optString("url").ifBlank { assetUrl }
        val name = root.optString("versionName")
            .ifBlank { root.optString("tag_name").removePrefix("v") }
            .ifBlank { root.optString("name").removePrefix("v") }
        val code = root.optInt("versionCode", root.optInt("version_code", 0))
        val notes = root.optString("notes")
            .ifBlank { root.optString("body") }
            .takeIf { it.isNotBlank() }

        if (name.isBlank() || url.isBlank()) return null

        val newer = if (code > 0) {
            code > BuildConfig.VERSION_CODE
        } else {
            compare(name, BuildConfig.VERSION_NAME) > 0
        }
        if (newer) UpdateInfo(name, code, url, notes) else null
    }.getOrNull()

    /** مقارنة إصدارات على طريقة 3.4.1 > 3.3 */
    private fun compare(a: String, b: String): Int {
        val left = a.split('.', '-')
        val right = b.split('.', '-')
        for (index in 0 until maxOf(left.size, right.size)) {
            val l = left.getOrNull(index)?.toIntOrNull() ?: 0
            val r = right.getOrNull(index)?.toIntOrNull() ?: 0
            if (l != r) return l.compareTo(r)
        }
        return 0
    }
}

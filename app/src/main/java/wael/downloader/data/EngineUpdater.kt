package wael.downloader.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import wael.downloader.BuildConfig
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * تحديث yt-dlp بشكل موثوق.
 *
 * محدّث المكتبة الافتراضي يعتمد على Jackson وواجهات قد تفشل؛ هنا ننزّل
 * الملف مباشرة من GitHub بإعدادات اتصال سليمة ونضعه حيث تتوقعه المكتبة.
 */
object EngineUpdater {

    private const val DIRECT = "https://github.com/yt-dlp/yt-dlp/releases/latest/download/yt-dlp"
    private const val API = "https://api.github.com/repos/yt-dlp/yt-dlp/releases/latest"
    private const val UA = "WaelDownloader/${BuildConfig.VERSION_NAME}"

    sealed interface Result {
        data class Done(val tag: String?) : Result
        data class UpToDate(val tag: String?) : Result
        data class Failed(val message: String) : Result
    }

    suspend fun update(context: Context): Result = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        val info = runCatching { fetchReleaseInfo() }.getOrNull()
        val remoteTag = info?.first
        val localTag = runCatching { readLocalTag(app) }.getOrNull()
        if (!remoteTag.isNullOrBlank() && remoteTag == localTag) {
            return@withContext Result.UpToDate(remoteTag)
        }

        val url = info?.second ?: DIRECT
        val file = fetchBinary(url) ?: return@withContext Result.Failed("download failed")

        val installed = runCatching { install(app, file, remoteTag) }.getOrElse { e ->
            file.delete()
            return@withContext Result.Failed(e.message ?: "install failed")
        }
        file.delete()
        if (installed) {
            EngineBundle.keepUserUpdate(app)
            Result.Done(remoteTag)
        } else {
            Result.Failed("invalid engine file")
        }
    }

    /** تحديث قسري (يتجاهل مقارنة الوسم). */
    suspend fun forceUpdate(context: Context): Result = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        val info = runCatching { fetchReleaseInfo() }.getOrNull()
        val url = info?.second ?: DIRECT
        val tag = info?.first
        val file = fetchBinary(url) ?: return@withContext Result.Failed("download failed")
        val installed = runCatching { install(app, file, tag) }.getOrDefault(false)
        file.delete()
        if (installed) {
            EngineBundle.keepUserUpdate(app)
            Result.Done(tag)
        } else {
            Result.Failed("invalid engine file")
        }
    }

    private fun fetchBinary(url: String): File? {
        val first = runCatching { download(url) }.getOrNull()
        if (first != null) return first
        if (url == DIRECT) return null
        return runCatching { download(DIRECT) }.getOrNull()
    }

    private fun fetchReleaseInfo(): Pair<String?, String?> {
        val conn = (URL(API).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true
            connectTimeout = 15_000
            readTimeout = 20_000
            setRequestProperty("User-Agent", UA)
            setRequestProperty("Accept", "application/vnd.github+json")
        }
        return try {
            if (conn.responseCode !in 200..299) return null to null
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val root = JSONObject(body)
            val tag = root.optString("tag_name").takeIf { it.isNotBlank() }
            var dl: String? = null
            val assets = root.optJSONArray("assets")
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val a = assets.getJSONObject(i)
                    if (a.optString("name") == "yt-dlp") {
                        dl = a.optString("browser_download_url").takeIf { it.isNotBlank() }
                        break
                    }
                }
            }
            tag to (dl ?: DIRECT)
        } finally {
            runCatching { conn.disconnect() }
        }
    }

    private fun download(url: String): File {
        var current = url
        var redirects = 0
        while (true) {
            val conn = (URL(current).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 20_000
                readTimeout = 60_000
                setRequestProperty("User-Agent", UA)
            }
            try {
                val code = conn.responseCode
                if (code in 300..399) {
                    val loc = conn.getHeaderField("Location") ?: throw IllegalStateException("redirect")
                    current = URL(URL(current), loc).toString()
                    if (++redirects > 8) throw IllegalStateException("too many redirects")
                    continue
                }
                if (code !in 200..299) throw IllegalStateException("HTTP $code")
                val tmp = File.createTempFile("ytdlp-", ".bin")
                conn.inputStream.use { input ->
                    tmp.outputStream().use { out -> input.copyTo(out, 128 * 1024) }
                }
                return tmp
            } finally {
                runCatching { conn.disconnect() }
            }
        }
    }

    private fun install(app: Context, file: File, tag: String?): Boolean {
        if (!isValid(file)) return false
        val base = File(app.noBackupFilesDir, "youtubedl-android/yt-dlp")
        base.mkdirs()
        val target = File(base, "yt-dlp")
        file.inputStream().use { i -> target.outputStream().use { o -> i.copyTo(o) } }
        runCatching { target.setExecutable(true, false) }
        runCatching { target.setReadable(true, true) }

        // حدّث تفضيلات المكتبة حتى لا تعتقد أن الإصدار قديم.
        val prefs = app.getSharedPreferences("youtubedl-android", Context.MODE_PRIVATE)
        val edit = prefs.edit()
        if (!tag.isNullOrBlank()) {
            edit.putString("dlpVersion", tag)
            edit.putString("dlpVersionName", tag)
        }
        edit.apply()
        return true
    }

    private fun isValid(file: File): Boolean {
        if (!file.isFile || file.length() < 1024 * 1024) return false
        val head = ByteArray(4)
        val n = runCatching { file.inputStream().use { it.read(head) } }.getOrDefault(0)
        if (n < 2) return false
        val pk = head[0] == 'P'.code.toByte() && head[1] == 'K'.code.toByte()
        val sh = head[0] == '#'.code.toByte() && head[1] == '!'.code.toByte()
        return pk || sh
    }

    private fun readLocalTag(app: Context): String? {
        val prefs = app.getSharedPreferences("youtubedl-android", Context.MODE_PRIVATE)
        return prefs.getString("dlpVersion", null) ?: prefs.getString("dlpVersionName", null)
    }
}

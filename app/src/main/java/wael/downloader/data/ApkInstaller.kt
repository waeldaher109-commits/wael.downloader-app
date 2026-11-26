package wael.downloader.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import wael.downloader.BuildConfig
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * تنزيل تحديث التطبيق ثم فتح مثبّت أندرويد عليه.
 *
 * التثبيت فوق النسخة القديمة يعمل تلقائيًا بشرطين:
 * 1) نفس مفتاح التوقيع (المشروع موقّع الآن بمفتاح ثابت مرفق بالمستودع).
 * 2) رقم إصدار أكبر (versionCode).
 */
object ApkInstaller {

    private const val MIME = "application/vnd.android.package-archive"

    /** ينزّل ملف الـAPK إلى الكاش ويعيده، أو null عند الفشل. */
    suspend fun download(context: Context, url: String): File? = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        dir.listFiles()?.forEach { runCatching { it.delete() } }
        val target = File(dir, "wael-update.apk")

        val connection = runCatching {
            (URL(url).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = 20_000
                readTimeout = 60_000
                setRequestProperty("User-Agent", "WaelDownloader/${BuildConfig.VERSION_NAME}")
            }
        }.getOrNull() ?: return@withContext null

        try {
            if (connection.responseCode !in 200..299) return@withContext null
            connection.inputStream.use { input ->
                target.outputStream().use { output -> input.copyTo(output, 128 * 1024) }
            }
        } catch (t: Throwable) {
            return@withContext null
        } finally {
            runCatching { connection.disconnect() }
        }

        // ملف أصغر من ميغابايت = صفحة خطأ وليس تطبيقًا.
        if (target.length() < 1024 * 1024) return@withContext null
        target
    }

    /**
     * يفتح مثبّت الحزمة. يعيد false إذا احتاج التطبيق إذن «تثبيت تطبيقات غير معروفة»
     * (ونفتح شاشة الإذن للمستخدم مباشرة).
     */
    fun install(context: Context, apk: File): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !context.packageManager.canRequestPackageInstalls()
        ) {
            runCatching {
                context.startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:${context.packageName}")
                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
            return false
        }

        val uri = runCatching {
            FileProvider.getUriForFile(context, "${context.packageName}.updates", apk)
        }.getOrNull() ?: return false

        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, MIME)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching { context.startActivity(intent) }.isSuccess
    }
}

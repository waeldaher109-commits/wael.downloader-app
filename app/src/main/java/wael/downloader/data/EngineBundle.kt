package wael.downloader.data

import android.content.Context
import java.io.File

/**
 * إصدار yt-dlp المدمج داخل التطبيق (res/raw/ytdlp).
 *
 * المكتبة تنقل الملف إلى مجلد التطبيق **مرة واحدة فقط** عند أول تشغيل،
 * لذلك عند إصدار نسخة أحدث من المحرك داخل الـAPK نحذف النسخة القديمة
 * قبل التهيئة لتُستخرج النسخة الجديدة. ويُحفظ ما طُبّق حتى لا نمحو
 * تحديثًا نزّله المستخدم يدويًا من الإعدادات.
 */
object EngineBundle {

    const val VERSION = "2026.10.26+mutagen1"

    private const val PREFS = "wael_engine_bundle"
    private const val KEY = "applied"

    /** يحذف نسخة المحرك القديمة إن اختلفت عن المدمجة. استدعه قبل YoutubeDL.init. */
    fun sync(context: Context) {
        val app = context.applicationContext
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getString(KEY, null) == VERSION) return

        runCatching {
            File(app.noBackupFilesDir, "youtubedl-android/yt-dlp").deleteRecursively()
        }
        prefs.edit().putString(KEY, VERSION).apply()
    }

    /** بعد نجاح تحديث يدوي للمحرك، لا تُعِد استخراج النسخة المدمجة فوقه. */
    fun keepUserUpdate(context: Context) {
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY, VERSION)
            .apply()
    }
}

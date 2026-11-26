package wael.downloader.util

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import java.util.Locale

/**
 * لغة التطبيق (عربي/إنجليزي) بغض النظر عن لغة النظام.
 * تُطبَّق عبر attachBaseContext فتتبدّل كل الموارد والاتجاه (RTL/LTR) تلقائيًا.
 */
object LanguageManager {

    const val ARABIC = "ar"
    const val ENGLISH = "en"

    private const val PREFS = "wael_language"
    private const val KEY = "language"

    fun current(context: Context): String {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return prefs.getString(KEY, ARABIC) ?: ARABIC
    }

    fun isEnglish(context: Context): Boolean = current(context) == ENGLISH

    fun save(context: Context, code: String) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY, code)
            .apply()
    }

    /** يحفظ اللغة ويعيد بناء الشاشة الحالية لتُطبَّق فورًا. */
    fun apply(context: Context, code: String) {
        save(context, code)
        var cursor: Context? = context
        while (cursor is ContextWrapper) {
            if (cursor is Activity) {
                cursor.recreate()
                return
            }
            cursor = cursor.baseContext
        }
    }

    /** نسخة من السياق بلغة التطبيق المختارة (للاستخدام خارج الواجهة). */
    fun wrap(base: Context): Context {
        val locale = Locale(current(base))
        Locale.setDefault(locale)
        val configuration = Configuration(base.resources.configuration)
        configuration.setLocale(locale)
        configuration.setLayoutDirection(locale)
        return base.createConfigurationContext(configuration)
    }
}

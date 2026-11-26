package wael.downloader.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class AppSettings(
    val defaultVideoHeight: Int = 1080,
    val defaultAudioKbps: Int = 192,
    val notifications: Boolean = true
)

/** إعدادات بسيطة محفوظة في SharedPreferences. */
object SettingsStore {

    private const val PREFS = "nova_settings"

    private val _state = MutableStateFlow(AppSettings())
    val state: StateFlow<AppSettings> = _state.asStateFlow()

    private var prefs: SharedPreferences? = null

    fun init(context: Context) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs = p
        _state.value = AppSettings(
            defaultVideoHeight = p.getInt("video_height", 1080),
            defaultAudioKbps = p.getInt("audio_kbps", 192),
            notifications = p.getBoolean("notifications", true)
        )
    }

    fun setDefaultVideoHeight(height: Int) {
        prefs?.edit()?.putInt("video_height", height)?.apply()
        _state.value = _state.value.copy(defaultVideoHeight = height)
    }

    fun setDefaultAudioKbps(kbps: Int) {
        prefs?.edit()?.putInt("audio_kbps", kbps)?.apply()
        _state.value = _state.value.copy(defaultAudioKbps = kbps)
    }

    fun setNotifications(enabled: Boolean) {
        prefs?.edit()?.putBoolean("notifications", enabled)?.apply()
        _state.value = _state.value.copy(notifications = enabled)
    }
}

package wael.downloader.data

import android.content.Context
import com.yausername.youtubedl_android.YoutubeDL
import wael.downloader.R
import wael.downloader.util.LanguageManager
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface EngineState {
    data object Initializing : EngineState
    data class Ready(val version: String) : EngineState
    data class Failed(val message: String) : EngineState
}

/**
 * يهيّئ محرك التحميل (yt-dlp) و ffmpeg مرة واحدة عند بدء التطبيق.
 */
object Engine {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow<EngineState>(EngineState.Initializing)
    val state: StateFlow<EngineState> = _state.asStateFlow()

    private var ready = CompletableDeferred<Unit>()
    private var started = false

    fun prepare(context: Context) {
        if (started) return
        started = true
        val app = context.applicationContext
        scope.launch {
            // استخراج نسخة المحرك المدمجة الجديدة عند أول تشغيل بعد التحديث.
            EngineBundle.sync(app)
            val result = runCatching {
                YoutubeDL.getInstance().init(app)
                // إصلاح مكتبات ffmpeg والتحقق منها بتشغيل فعلي (داخل مجلد المكتبات).
                runCatching { FfmpegBin.warmUp(app) }
                YoutubeDL.getInstance().version(app) ?: "yt-dlp"
            }
            result
                .onSuccess { version ->
                    _state.value = EngineState.Ready(version)
                    if (!ready.isCompleted) ready.complete(Unit)
                }
                .onFailure { throwable ->
                    _state.value = EngineState.Failed(
                        throwable.message
                            ?: LanguageManager.wrap(app).getString(R.string.engine_init_failed)
                    )
                    if (!ready.isCompleted) ready.completeExceptionally(throwable)
                }
        }
    }

    suspend fun await() = ready.await()

    /** إعادة المحاولة بعد فشل التهيئة (مثلًا عند عدم توفر الإنترنت في أول تشغيل). */
    fun retry(context: Context) {
        started = false
        ready = CompletableDeferred()
        _state.value = EngineState.Initializing
        prepare(context)
    }

    private var autoUpdateTried = false

    /**
     * تحديث تلقائي مرة واحدة في الجلسة، يُستدعى عند فشل التحميل بسبب حجب يوتيوب.
     * يعيد true إذا نجح التحديث (فيمكن إعادة المحاولة بإصدار أحدث).
     */
    suspend fun tryAutoUpdate(context: Context): Boolean = withContext(Dispatchers.IO) {
        if (autoUpdateTried) return@withContext false
        autoUpdateTried = true
        val ok = runCatching {
            when (EngineUpdater.update(context)) {
                is EngineUpdater.Result.Done -> true
                is EngineUpdater.Result.UpToDate -> false
                is EngineUpdater.Result.Failed -> {
                    // محاولة أخيرة عبر محدّث المكتبة.
                    YoutubeDL.getInstance()
                        .updateYoutubeDL(context.applicationContext, YoutubeDL.UpdateChannel.STABLE) ==
                        YoutubeDL.UpdateStatus.DONE
                }
            }
        }.getOrDefault(false)

        runCatching { YoutubeDL.getInstance().version(context.applicationContext) }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?.let { _state.value = EngineState.Ready(it) }
        if (ok) EngineBundle.keepUserUpdate(context)
        ok
    }

    /**
     * تحديث yt-dlp إلى أحدث إصدار. يعيد وصفًا للنتيجة.
     *
     * كل شيء هنا على خيط الخلفية: الشبكة وتشغيل بيثون ممنوعان على الخيط
     * الرئيسي في أندرويد (كانا يرميان استثناءً فيظهر «تعذّر التحديث» دائمًا).
     */
    suspend fun update(context: Context): String = withContext(Dispatchers.IO) {
        runCatching { await() }
        val res = LanguageManager.wrap(context)
        val app = context.applicationContext
        runCatching {
            val result = EngineUpdater.forceUpdate(app)
            val version = runCatching { YoutubeDL.getInstance().version(app) }.getOrNull()
                ?.takeIf { it.isNotBlank() }
            val fresh = if (version.isNullOrBlank()) "" else " ($version)"
            when (result) {
                is EngineUpdater.Result.Done -> {
                    EngineBundle.keepUserUpdate(app)
                    val tag = result.tag?.let { " $it" } ?: fresh
                    _state.value = EngineState.Ready(version ?: result.tag ?: "yt-dlp")
                    res.getString(R.string.engine_update_done, tag)
                }
                is EngineUpdater.Result.UpToDate -> {
                    val tag = result.tag?.let { " ($it)" } ?: fresh
                    res.getString(R.string.engine_update_current, tag)
                }
                is EngineUpdater.Result.Failed -> {
                    // محاولة أخيرة عبر محدّث المكتبة إن فشل المحدّث المباشر.
                    val status = runCatching {
                        YoutubeDL.getInstance().updateYoutubeDL(app, YoutubeDL.UpdateChannel.STABLE)
                    }.getOrNull()
                    if (status == YoutubeDL.UpdateStatus.DONE) {
                        EngineBundle.keepUserUpdate(app)
                        val v = runCatching { YoutubeDL.getInstance().version(app) }.getOrNull().orEmpty()
                        _state.value = EngineState.Ready(v.ifBlank { "yt-dlp" })
                        res.getString(R.string.engine_update_done, if (v.isBlank()) "" else " ($v)")
                    } else {
                        res.getString(R.string.engine_update_failed, friendlyUpdateError(res, result.message))
                    }
                }
            }
        }.getOrElse { res.getString(R.string.engine_update_failed, friendlyUpdateError(res, it)) }
    }

    /** ترجمة سبب فشل التحديث إلى جملة مفهومة بدل رسائل إنجليزية خام. */
    private fun friendlyUpdateError(res: android.content.Context, t: Throwable): String =
        friendlyUpdateError(res, t.message)

    private fun friendlyUpdateError(res: android.content.Context, reason: String?): String {
        val msg = (reason ?: "").lowercase()
        return if (msg.contains("http") || msg.contains("download failed") ||
            msg.contains("timeout") || msg.contains("unable to resolve") ||
            msg.contains("network") || msg.contains("connect")
        ) {
            res.getString(R.string.engine_update_network)
        } else {
            reason ?: res.getString(R.string.engine_update_network)
        }
    }
}

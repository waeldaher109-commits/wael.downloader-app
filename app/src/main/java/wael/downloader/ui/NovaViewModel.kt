package wael.downloader.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import wael.downloader.R
import wael.downloader.data.AnalyzedMedia
import wael.downloader.data.AppEvents
import wael.downloader.data.DownloadBus
import wael.downloader.data.DownloadJob
import wael.downloader.data.DownloadRequest
import wael.downloader.data.Engine
import wael.downloader.data.JobStatus
import wael.downloader.data.LibraryStore
import wael.downloader.data.MediaKind
import wael.downloader.data.SettingsStore
import wael.downloader.data.UpdateChecker
import wael.downloader.data.UpdateInfo
import wael.downloader.data.YtDlp
import wael.downloader.data.audioQualityLabel
import wael.downloader.data.videoQualityLabel
import wael.downloader.service.DownloadService
import wael.downloader.util.Formatters
import wael.downloader.util.LanguageManager
import wael.downloader.data.ApkInstaller
import wael.downloader.data.FfmpegBin
import wael.downloader.data.LibraryItem
import wael.downloader.util.MediaSaver
import java.io.File
import java.util.UUID

sealed interface MetaState {
    data object Idle : MetaState
    data object Loading : MetaState
    data class Ready(val media: AnalyzedMedia) : MetaState
    data class Error(val message: String) : MetaState
}

class NovaViewModel(app: Application) : AndroidViewModel(app) {

    private val context = app.applicationContext

    private fun tr(id: Int, vararg args: Any): String =
        LanguageManager.wrap(getApplication()).getString(id, *args)

    val engine = Engine.state
    val jobs = DownloadBus.jobs
    val library = LibraryStore.items
    val settings = SettingsStore.state

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages

    var link by mutableStateOf("")
        private set
    var kind by mutableStateOf(MediaKind.VIDEO)
        private set
    var videoHeight by mutableStateOf(SettingsStore.state.value.defaultVideoHeight)
        private set
    var audioKbps by mutableStateOf(SettingsStore.state.value.defaultAudioKbps)
        private set
    var metaState by mutableStateOf<MetaState>(MetaState.Idle)
        private set
    var updatingEngine by mutableStateOf(false)
        private set

    /** نص حالة أدوات ffmpeg — يظهر في الإعدادات للتشخيص. */
    var ffmpegStatus by mutableStateOf<String?>(null)
        private set

    /** لغة الترجمة/الترجمة التلقائية للفيديو (null = بدون). */
    var subtitleLang by mutableStateOf<String?>(null)
        private set

    /** تحديث متاح للتطبيق نفسه (null = لا يوجد). */
    var updateInfo by mutableStateOf<UpdateInfo?>(null)
    var installingUpdate by mutableStateOf(false)
        private set
    var checkingUpdate by mutableStateOf(false)
        private set

    /** صيغ الملف لآخر رابط تم تحليله — لحساب الحجم المتوقع لكل جودة. */
    private var formats: JSONArray? = null
    private var durationSeconds = 0

    /** تخزين مؤقت لبيانات التحليل: نفس الرابط لا يُطلب من الشبكة مرتين. */
    private var cachedInfo: JSONObject? = null
    private var cachedUrl: String? = null
    private var cachedAt = 0L

    init {
        viewModelScope.launch {
            AppEvents.messages.collect { message -> _messages.tryEmit(message) }
        }
        // فحص التحديثات بهدوء عند فتح التطبيق (مرة كل 6 ساعات).
        viewModelScope.launch {
            updateInfo = runCatching { UpdateChecker.check(context) }.getOrNull()
        }
        refreshFfmpeg()
    }

    // ------------------------------------------------------- ffmpeg check

    /** فحص فعلي لأدوات ffmpeg (تشغيل ffmpeg -version) وتحديث النص المعروض. */
    fun refreshFfmpeg() {
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                FfmpegBin.reset()
                FfmpegBin.available(context)
            }
            ffmpegStatus = if (ok) {
                tr(R.string.ffmpeg_ready, FfmpegBin.lastVersion(context) ?: "")
            } else {
                tr(R.string.ffmpeg_not_ready, FfmpegBin.reason(context) ?: tr(R.string.ffmpeg_unknown))
            }
        }
    }

    // ---------------------------------------------------------- updates
    fun checkForUpdates() {
        if (checkingUpdate) return
        checkingUpdate = true
        viewModelScope.launch {
            val info = runCatching { UpdateChecker.check(context, force = true) }.getOrNull()
            updateInfo = info
            checkingUpdate = false
            _messages.tryEmit(
                if (info == null) tr(R.string.update_none)
                else tr(R.string.update_found, info.versionName)
            )
        }
    }

    /** ينزّل الـAPK ثم يفتح المثبّت ليُثبَّت فوق النسخة الحالية. */
    fun openUpdate() {
        val info = updateInfo ?: return
        if (installingUpdate) return
        installingUpdate = true
        viewModelScope.launch {
            _messages.tryEmit(tr(R.string.update_downloading))
            val apk = runCatching { ApkInstaller.download(context, info.url) }.getOrNull()
            installingUpdate = false
            if (apk == null) {
                _messages.tryEmit(tr(R.string.update_install_failed))
                runCatching {
                    context.startActivity(
                        Intent(Intent.ACTION_VIEW, Uri.parse(info.url))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
                return@launch
            }
            if (ApkInstaller.install(context, apk)) {
                updateInfo = null
            } else {
                _messages.tryEmit(tr(R.string.update_allow_install))
            }
        }
    }

    fun dismissUpdate() {
        updateInfo = null
    }

    // ------------------------------------------------------------- input

    fun updateLink(value: String) {
        link = value
        if (metaState !is MetaState.Idle) metaState = MetaState.Idle
    }

    fun selectKind(value: MediaKind) {
        kind = value
        recalcSize()
    }

    fun setVideoQuality(height: Int) {
        videoHeight = height
        recalcSize()
    }

    fun setAudioQuality(kbps: Int) {
        audioKbps = kbps
        recalcSize()
    }

    fun chooseSubtitleLang(code: String?) {
        subtitleLang = code
    }

    /** يستقبل رابطًا مشاركًا من تطبيق آخر. */
    fun acceptSharedText(text: String?) {
        val url = Formatters.extractUrl(text) ?: return
        link = url
        metaState = MetaState.Idle
        analyze()
    }

    // ---------------------------------------------------------- analysis

    fun analyze() {
        if (metaState is MetaState.Loading) return
        val url = Formatters.extractUrl(link)
        if (url == null) {
            metaState = MetaState.Error(tr(R.string.error_invalid_url))
            return
        }
        link = url
        metaState = MetaState.Loading

        viewModelScope.launch {
            val result = runCatching {
                Engine.await()
                withContext(Dispatchers.IO) { loadInfo(url) }
            }
            result
                .onSuccess { info ->
                    formats = info.optJSONArray("formats")
                    durationSeconds = info.optInt("duration", 0)
                    val title = info.optString("title").takeIf { it.isNotBlank() }
                        ?: info.optString("fulltitle").takeIf { it.isNotBlank() }
                        ?: url
                    metaState = MetaState.Ready(
                        AnalyzedMedia(
                            url = info.optString("webpage_url").takeIf { it.isNotBlank() } ?: url,
                            title = title,
                            thumbnail = info.optString("thumbnail").takeIf { it.isNotBlank() },
                            durationSeconds = durationSeconds,
                            uploader = info.optString("uploader").takeIf { it.isNotBlank() },
                            site = info.optString("extractor").takeIf { it.isNotBlank() }
                                ?: Formatters.hostOf(url),
                            sizeBytes = estimateSize()
                        )
                    )
                }
                .onFailure { throwable ->
                    formats = null
                    val message = if (throwable is IllegalStateException &&
                        throwable.message?.contains("Deferred") == true
                    ) {
                        tr(R.string.error_engine_pending)
                    } else {
                        Formatters.friendlyError(LanguageManager.wrap(getApplication()), throwable.message)
                    }
                    metaState = MetaState.Error(message)
                }
        }
    }

    /** يجلب بيانات الفيديو كاملة (JSON) لنعرف المدة وأحجام الصيغ. */
    private suspend fun loadInfo(url: String): JSONObject {
        val cached = cachedInfo
        if (cached != null && cachedUrl == url &&
            System.currentTimeMillis() - cachedAt < 10 * 60 * 1000L
        ) {
            return cached
        }

        runCatching { FfmpegBin.prepare(context) }

        suspend fun fetch(extractorArgs: String?): JSONObject {
            val request = YoutubeDLRequest(url)
            request.addOption("--dump-single-json")
            request.addOption("--no-cache-dir")
            request.addOption("--no-warnings")
            request.addOption("--no-playlist")
            request.addOption("--socket-timeout", "12")
            request.addOption("--retries", "2")
            request.addOption("--extractor-retries", "1")
            request.addOption("--no-check-formats")
            FfmpegBin.jsRuntime(context)?.let { request.addOption("--js-runtimes", "quickjs:$it") }
            FfmpegBin.location(context)?.let { request.addOption("--ffmpeg-location", it) }
            extractorArgs?.let { request.addOption("--extractor-args", it) }

            // نشغّل yt-dlp مباشرة بمجلد أدوات متحقّق منه؛ إن تعذّر ذلك نعود للمكتبة.
            val direct = runCatching { YtDlp.execute(context, request.buildCommand()) }.getOrNull()
            val exitCode: Int
            val errText: String
            val outText: String
            if (direct != null) {
                exitCode = direct.exitCode
                errText = direct.err
                outText = direct.out
            } else {
                val response = YoutubeDL.getInstance().execute(request)
                exitCode = response.exitCode
                errText = response.err
                outText = response.out
            }
            if (exitCode != 0) {
                throw IllegalStateException(errText.ifBlank { outText })
            }
            val raw = outText.trim()
            val startIdx = raw.indexOf('{')
            if (startIdx < 0) throw IllegalStateException(tr(R.string.err_generic))
            return JSONObject(raw.substring(startIdx))
        }

        val attempts = listOf(
            "youtube:player_client=android,ios;formats=missing_pot",
            "youtube:player_client=android,web_safari;formats=missing_pot",
            "youtube:player_client=ios,web_safari;formats=missing_pot",
            null
        )
        var last: Throwable? = null
        for (args in attempts) {
            try {
                val info = fetch(args)
                cachedInfo = info
                cachedUrl = url
                cachedAt = System.currentTimeMillis()
                return info
            } catch (t: Throwable) {
                last = t
            }
        }
        throw last ?: IllegalStateException(tr(R.string.err_generic))
    }
    private fun recalcSize() {
        val ready = metaState as? MetaState.Ready ?: return
        val size = estimateSize()
        if (ready.media.sizeBytes != size) {
            metaState = MetaState.Ready(ready.media.copy(sizeBytes = size))
        }
    }

    /** الحجم المتوقع للملف النهائي حسب النوع والجودة المختارة. */
    private fun estimateSize(): Long {
        val array = formats ?: return 0L
        return if (kind == MediaKind.AUDIO) audioSize(array) else videoSize(array)
    }

    private fun allFormats(array: JSONArray): List<JSONObject> =
        (0 until array.length()).mapNotNull { index ->
            runCatching { array.getJSONObject(index) }.getOrNull()
        }

    private fun sizeOf(format: JSONObject): Long {
        format.optLong("filesize", 0L).takeIf { it > 0 }?.let { return it }
        format.optLong("filesize_approx", 0L).takeIf { it > 0 }?.let { return it }
        val tbr = format.optDouble("tbr", 0.0)
        if (tbr > 0 && durationSeconds > 0) {
            return (tbr * 1000.0 / 8.0 * durationSeconds).toLong()
        }
        return 0L
    }

    private fun isVideoFormat(format: JSONObject): Boolean {
        val vcodec = format.optString("vcodec", "none")
        return vcodec.isNotBlank() && vcodec != "none"
    }

    private fun isAudioOnly(format: JSONObject): Boolean {
        val acodec = format.optString("acodec", "none")
        val vcodec = format.optString("vcodec", "none")
        return acodec.isNotBlank() && acodec != "none" && (vcodec == "none" || vcodec.isBlank())
    }

    private fun videoSize(array: JSONArray): Long {
        val list = allFormats(array)
        val videos = list.filter { isVideoFormat(it) && it.optInt("height", 0) > 0 }
        if (videos.isEmpty()) return 0L

        val maxHeight = videos.maxOf { it.optInt("height", 0) }
        val target = if (videoHeight > 0) minOf(videoHeight, maxHeight) else maxHeight
        val bestVideo = videos
            .filter { it.optInt("height", 0) <= target }
            .maxWithOrNull(
                compareBy<JSONObject> { it.optInt("height", 0) }
                    .thenBy { if (it.optString("vcodec").startsWith("avc1")) 1 else 0 }
            )
            ?: videos.minByOrNull { it.optInt("height", 0) }
            ?: return 0L

        val audios = list.filter { isAudioOnly(it) }
        val bestAudio = audios.filter { it.optString("ext") == "m4a" }
            .maxByOrNull { it.optDouble("abr", 0.0) }
            ?: audios.maxByOrNull { it.optDouble("abr", 0.0) }

        return sizeOf(bestVideo) + (bestAudio?.let { sizeOf(it) } ?: 0L)
    }

    private fun audioSize(array: JSONArray): Long {
        val list = allFormats(array)
        val audios = list.filter { isAudioOnly(it) }
        if (audios.isEmpty()) {
            return list.maxOfOrNull { sizeOf(it) } ?: 0L
        }
        val best = audios.filter { it.optString("ext") == "m4a" }
            .maxByOrNull { it.optDouble("abr", 0.0) }
            ?: audios.maxByOrNull { it.optDouble("abr", 0.0) }
        return best?.let { sizeOf(it) } ?: 0L
    }

    // --------------------------------------------------------- downloads

    /** يعيد true إذا أُضيف الطلب إلى القائمة. */
    fun startDownload(): Boolean {
        val media = (metaState as? MetaState.Ready)?.media
        val url = media?.url ?: Formatters.extractUrl(link) ?: return false
        val title = media?.title
            ?: tr(R.string.title_fallback, Formatters.hostOf(url) ?: url)

        val height = if (kind == MediaKind.VIDEO) videoHeight else 0
        val bitrate = if (kind == MediaKind.AUDIO) audioKbps else 0
        val quality = if (kind == MediaKind.VIDEO) {
            videoQualityLabel(videoHeight)
        } else {
            audioQualityLabel(audioKbps)
        }

        DownloadService.enqueue(
            context,
            DownloadRequest(
                id = UUID.randomUUID().toString(),
                url = url,
                title = title,
                thumbnail = media?.thumbnail,
                kind = kind,
                height = height,
                bitrateKbps = bitrate,
                qualityLabel = quality,
                expectedSize = media?.sizeBytes ?: 0L,
                subtitleLang = if (kind == MediaKind.VIDEO) subtitleLang else null
            )
        )
        _messages.tryEmit(tr(R.string.msg_added))
        return true
    }

    fun cancelDownload(id: String) = DownloadService.cancel(context, id)

    fun pauseDownload(id: String) = DownloadService.pause(context, id)

    fun resumeDownload(id: String) = DownloadService.resume(context, id)

    /** يعيد تشغيل تحميل فاشل بنفس الإعدادات (يكمل من الملف الجزئي إن وُجد). */
    fun retryDownload(job: DownloadJob) {
        DownloadBus.update(job.id) {
            it.copy(
                status = JobStatus.QUEUED,
                progress = 0f,
                speed = null,
                etaSeconds = -1,
                error = null,
                errorRaw = null,
                fileUri = null,
                fileName = null
            )
        }
        DownloadService.enqueue(
            context,
            DownloadRequest(
                id = job.id,
                url = job.url,
                title = job.title,
                thumbnail = job.thumbnail,
                kind = job.kind,
                height = job.height,
                bitrateKbps = job.bitrateKbps,
                qualityLabel = job.qualityLabel,
                expectedSize = job.expectedSize,
                subtitleLang = job.subtitleLang
            )
        )
    }

    /** يفتح ملفًا مكتملاً في التطبيق المناسب. */
    fun openDownloaded(job: DownloadJob) {
        val uri = job.fileUri ?: return
        val opened = runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(Uri.parse(uri), job.kind.mime)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
        }.isSuccess
        if (!opened) _messages.tryEmit(tr(R.string.open_failed))
    }

    fun clearFinished() {
        DownloadBus.clearFinished()
    }

    // ----------------------------------------------------------- library

    fun removeLibraryItem(id: String) {
        LibraryStore.remove(context, id)
        _messages.tryEmit(tr(R.string.msg_removed))
    }

    fun clearLibrary() {
        LibraryStore.clearHistory(context, deleteFiles = false)
        _messages.tryEmit(tr(R.string.msg_history_cleared))
    }

    // ---------------------------------------------------- local convert

    /** تحويل فيديو (من المكتبة/ملف محلي) إلى MP3 وحفظه في الموسيقى. */
    fun convertLibraryItemToMp3(item: LibraryItem) {
        if (item.kind != MediaKind.VIDEO) return
        viewModelScope.launch {
            _messages.tryEmit(tr(R.string.convert_started))
            val result = runCatching {
                withContext(Dispatchers.IO) { convertUriToMp3(Uri.parse(item.uri), item.title) }
            }
            result
                .onSuccess { _messages.tryEmit(tr(R.string.convert_done)) }
                .onFailure { t ->
                    _messages.tryEmit(tr(R.string.convert_failed, t.message ?: ""))
                }
        }
    }

    fun convertVideoUriToMp3(uri: Uri, suggestedTitle: String?) {
        viewModelScope.launch {
            _messages.tryEmit(tr(R.string.convert_started))
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    convertUriToMp3(uri, suggestedTitle?.takeIf { it.isNotBlank() } ?: tr(R.string.convert_default_name))
                }
            }
            result
                .onSuccess { _messages.tryEmit(tr(R.string.convert_done)) }
                .onFailure { t ->
                    _messages.tryEmit(tr(R.string.convert_failed, t.message ?: ""))
                }
        }
    }

    private fun convertUriToMp3(sourceUri: Uri, title: String): LibraryItem {
        if (!FfmpegBin.available(context)) {
            val reason = FfmpegBin.reason(context)
            throw IllegalStateException(
                if (reason.isNullOrBlank()) tr(R.string.convert_no_ffmpeg)
                else tr(R.string.convert_no_ffmpeg) + " — " + reason
            )
        }
        val workDir = File(context.cacheDir, "convert").apply { mkdirs() }
        val input = File(workDir, "in_${System.currentTimeMillis()}.video")
        val output = File(workDir, "out_${System.currentTimeMillis()}.mp3")
        try {
            context.contentResolver.openInputStream(sourceUri)?.use { inp ->
                input.outputStream().use { out -> inp.copyTo(out, 64 * 1024) }
            } ?: throw IllegalStateException(tr(R.string.convert_open_failed))

            // محاولة تحويل إلى MP3 (جودة عالية، متوافق على نطاق واسع).
            val first = FfmpegBin.exec(
                context,
                listOf(
                    "-y", "-hide_banner", "-loglevel", "error",
                    "-i", input.absolutePath,
                    "-vn",
                    "-acodec", "libmp3lame",
                    "-q:a", "2",
                    output.absolutePath
                )
            )
            if (first == null || first.code != 0 || !output.exists() || output.length() == 0L) {
                // بديل متوافق إذا لم تتوفر libmp3lame.
                output.delete()
                val second = FfmpegBin.exec(
                    context,
                    listOf(
                        "-y", "-hide_banner", "-loglevel", "error",
                        "-i", input.absolutePath,
                        "-vn",
                        "-b:a", "192k",
                        output.absolutePath
                    )
                )
                if (second == null || second.code != 0 || !output.exists() || output.length() == 0L) {
                    val log = second?.log?.ifBlank { first?.log.orEmpty() }
                        ?: FfmpegBin.lastError(context).orEmpty()
                    throw IllegalStateException(ffmpegError(log))
                }
            }

            val displayName = Formatters.sanitizeFileName(title) + ".mp3"
            val saved = MediaSaver.save(context, output, MediaKind.AUDIO, displayName, "audio/mpeg")
            val duration = 0
            val item = LibraryItem(
                id = UUID.randomUUID().toString(),
                title = title,
                thumbnail = null,
                uri = saved.uri.toString(),
                fileName = saved.fileName,
                kind = MediaKind.AUDIO,
                qualityLabel = "MP3",
                sizeBytes = saved.sizeBytes,
                durationSeconds = duration,
                addedAt = System.currentTimeMillis()
            )
            LibraryStore.add(item)
            return item
        } finally {
            input.delete()
            output.delete()
        }
    }

    /** يختار رسالة خطأ مفهومة من مخرجات ffmpeg بدل رسائل المحمّل الخام. */
    private fun ffmpegError(log: String): String {
        val lines = log.lineSequence()
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .filterNot { it.contains("bionic/linker") || it.contains("CHECK ") }
            .toList()
        val error = lines.lastOrNull { it.contains("error", ignoreCase = true) }
            ?: lines.lastOrNull()
        return (error ?: tr(R.string.convert_failed_generic)).take(200)
    }

    // ---------------------------------------------------------- settings

    fun setDefaultVideoQuality(height: Int) {
        videoHeight = height
        SettingsStore.setDefaultVideoHeight(height)
        recalcSize()
    }

    fun setDefaultAudioQuality(kbps: Int) {
        audioKbps = kbps
        SettingsStore.setDefaultAudioKbps(kbps)
        recalcSize()
    }

    fun setNotifications(enabled: Boolean) = SettingsStore.setNotifications(enabled)

    fun retryEngine() = Engine.retry(context)

    fun updateEngine() {
        if (updatingEngine) return
        updatingEngine = true
        viewModelScope.launch {
            val message = runCatching { Engine.update(context) }
                .getOrElse { tr(R.string.engine_update_failed, it.message ?: "") }
            _messages.tryEmit(message)
            updatingEngine = false
        }
    }
}

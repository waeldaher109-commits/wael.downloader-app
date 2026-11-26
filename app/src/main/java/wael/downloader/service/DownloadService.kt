package wael.downloader.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import wael.downloader.MainActivity
import wael.downloader.R
import wael.downloader.data.AppEvents
import wael.downloader.data.Attempt
import wael.downloader.data.DownloadBus
import wael.downloader.data.DownloadJob
import wael.downloader.data.DownloadRequest
import wael.downloader.data.Engine
import wael.downloader.data.FfmpegBin
import wael.downloader.data.JobStatus
import wael.downloader.data.LibraryItem
import wael.downloader.data.LibraryStore
import wael.downloader.data.MediaKind
import wael.downloader.data.RequestBuilder
import wael.downloader.data.SettingsStore
import wael.downloader.data.SubtitleLanguages
import wael.downloader.data.YtDlp
import wael.downloader.util.Formatters
import wael.downloader.util.LanguageManager
import wael.downloader.util.MediaSaver
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

/**
 * خدمة أمامية تنفّذ قائمة التحميلات واحدًا تلو الآخر،
 * تعرض التقدّم في شريط التنبيهات وتُخطر عند اكتمال كل ملف،
 * وتدعم الإيقاف المؤقت والاستئناف من نفس النقطة.
 */
class DownloadService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var worker: Job? = null

    private var lastNotifyAt = 0L
    private var lastNotifyPercent = -1
    private var lastProgressAt = 0L

    private val manager: NotificationManager by lazy {
        getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    }

    /** سياق بلغة التطبيق المختارة (قد تختلف عن لغة النظام). */
    private val localized: Context by lazy { LanguageManager.wrap(this) }

    private fun tr(id: Int, vararg args: Any): String = localized.getString(id, *args)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannels()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CANCEL -> intent.getStringExtra(EXTRA_ID)?.let { cancelJob(it) }

            ACTION_PAUSE -> intent.getStringExtra(EXTRA_ID)?.let { pauseJob(it) }

            ACTION_RESUME -> {
                intent.getStringExtra(EXTRA_ID)?.let { resumeJob(it) }
                if (DownloadBus.jobs.value.any { it.isActive }) {
                    goForeground()
                    ensureWorker()
                } else {
                    stopSelf()
                }
            }

            else -> {
                intent?.toJob()?.let { DownloadBus.add(it) }
                if (DownloadBus.jobs.value.any { it.isActive }) {
                    goForeground()
                    ensureWorker()
                } else {
                    stopSelf()
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        worker?.cancel()
        scope.cancel()
        super.onDestroy()
    }

    // ---------------------------------------------------------------- queue

    private fun ensureWorker() {
        if (worker?.isActive == true) return

        worker = scope.launch {
            try {
                Engine.await()
            } catch (t: Throwable) {
                DownloadBus.jobs.value.filter { it.isActive }.forEach { job ->
                    fail(job.id, tr(R.string.error_engine_start))
                }
                finishIfIdle()
                return@launch
            }

            while (isActive) {
                val next = DownloadBus.jobs.value.firstOrNull { it.status == JobStatus.QUEUED } ?: break
                process(next)
            }
            finishIfIdle()
        }
    }

    private suspend fun process(job: DownloadJob) {
        val outDir = File(cacheDir, "jobs/${job.id}").apply { mkdirs() }
        DownloadBus.update(job.id) {
            it.copy(status = JobStatus.PREPARING, error = null, errorRaw = null, speed = null)
        }
        notifyNow(force = true)

        try {
            var produced = downloadWithFallbacks(job, outDir)

            DownloadBus.update(job.id) {
                it.copy(status = JobStatus.PROCESSING, progress = 100f, speed = null)
            }
            notifyNow(force = true)

            // الترجمة خطوة مستقلة بعد نجاح الفيديو: لا تُفشل التحميل أبدًا —
            // حتى أي استثناء غير متوقع فيها يعيد ملف الفيديو كما هو.
            produced = try {
                attachSubtitles(job, outDir, produced)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (t: Throwable) {
                produced
            }

            val extension = produced.extension.ifBlank { job.kind.extension }
            val displayName = Formatters.sanitizeFileName(job.title) + "." + extension
            val mime = mimeOf(job.kind, extension)
            val saved = MediaSaver.save(this, produced, job.kind, displayName, mime)
            val duration = readDuration(saved.uri)

            DownloadBus.update(job.id) {
                it.copy(
                    status = JobStatus.COMPLETED,
                    progress = 100f,
                    speed = null,
                    etaSeconds = -1,
                    downloadedBytes = saved.sizeBytes,
                    fileUri = saved.uri.toString(),
                    fileName = saved.fileName
                )
            }

            LibraryStore.add(
                LibraryItem(
                    id = job.id,
                    title = job.title,
                    thumbnail = job.thumbnail,
                    uri = saved.uri.toString(),
                    fileName = saved.fileName,
                    kind = job.kind,
                    qualityLabel = job.qualityLabel,
                    sizeBytes = saved.sizeBytes,
                    durationSeconds = duration,
                    addedAt = System.currentTimeMillis()
                )
            )

            AppEvents.send(tr(R.string.msg_downloaded, job.title.take(45)))
            notifyDone(job, saved.fileName)
        } catch (t: Throwable) {
            val current = DownloadBus.jobs.value.firstOrNull { it.id == job.id }
            when {
                current?.status == JobStatus.CANCELED -> Unit
                current?.status == JobStatus.PAUSED -> Unit
                t is CancellationException -> Unit
                else -> fail(job.id, Formatters.friendlyError(localized, t.message), t.message)
            }
        } finally {
            val current = DownloadBus.jobs.value.firstOrNull { it.id == job.id }
            // عند الإيقاف المؤقت نحتفظ بالملف الجزئي حتى يكمل الاستئناف من نفس النقطة.
            if (current?.status != JobStatus.PAUSED) outDir.deleteRecursively()
            notifyNow(force = true)
        }
    }

    // ------------------------------------------------------ download logic

    /**
     * يحاول التحميل عبر أكثر من عميل يوتيوب، ويحدّث المحرك تلقائيًا عند الحجب،
     * ويستخدم الملف المنزَّل بدل إعادته من الصفر إن فشلت المعالجة فقط.
     */
    private suspend fun downloadWithFallbacks(job: DownloadJob, outDir: File): File {
        val youtube = isYouTube(job.url)
        runCatching { FfmpegBin.prepare(this) }
        val ffmpegReady = FfmpegBin.available(this)
        val queue = RequestBuilder.chain(job.kind, youtube, ffmpegReady).toMutableList()

        var last: Throwable? = null
        var engineRefreshed = false
        var ffmpegAbandoned = false
        var index = 0

        while (index < queue.size) {
            val attempt = queue[index]
            index++
            if (isCanceled(job.id)) throw CancellationException("أُلغي التحميل")
            if (isPaused(job.id)) throw CancellationException("إيقاف مؤقت")
            try {
                return attemptDownload(job, outDir, attempt)
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                if (isCanceled(job.id) || isPaused(job.id)) throw CancellationException("أُلغي التحميل")
                last = t

                val text = t.message.orEmpty().lowercase()
                val postFailure = POST_FAILURE_HINTS.any { text.contains(it) }
                if (postFailure) {
                    if (ffmpegAbandoned) throw t
                    ffmpegAbandoned = true
                    // فشل الدمج/التحويل يعني أن ffmpeg غير صالح لهذه الجلسة.
                    FfmpegBin.markBroken()
                    // كل محاولات الدمج المتبقية ستفشل بنفس السبب: نُلغيها ونكمل
                    // بخطة لا تحتاج ffmpeg إطلاقًا (ملف واحد كامل الصوت والصورة).
                    // لم يعد هناك "إنقاذ" لملف ناقص بلا صوت.
                    queue.removeAll { it.needsFfmpeg }
                    queue.addAll(RequestBuilder.chain(job.kind, youtube, ffmpegReady = false))
                    purgeFragments(outDir)
                    index = 0
                }

                if (!isRetryable(t)) throw t
            }

            // بعد فشل عدة عملاء: نحدّث المحرك مرة واحدة ثم نكمل السلسلة.
            if (youtube && !engineRefreshed && attempt == Attempt.MWEB_MERGE) {
                engineRefreshed = Engine.tryAutoUpdate(this)
            }
        }

        throw last ?: IllegalStateException("فشل التحميل")
    }

    /** يحذف بقايا محاولة دمج فاشلة حتى لا يُسلَّم ملف فيديو بلا صوت. */
    private fun purgeFragments(outDir: File) {
        outDir.listFiles()?.forEach { file ->
            if (file.isFile && !file.name.endsWith(".part") && !file.name.endsWith(".ytdl")) {
                runCatching { file.delete() }
            }
        }
    }

    /**
     * يضمّن الترجمة داخل الفيديو بعد اكتمال التحميل، في خطوة معزولة تمامًا.
     *
     * الضمان لكل حالة فشل: يُعاد ملف الفيديو الأصلي كما هو مع رسالة واضحة،
     * فلا تفشل عملية التحميل، ولا يُعلَّم ffmpeg معطوبًا بسبب الترجمة وحدها.
     */
    private suspend fun attachSubtitles(job: DownloadJob, outDir: File, video: File): File {
        val lang = job.subtitleLang?.takeIf { it.isNotBlank() } ?: return video
        if (job.kind != MediaKind.VIDEO) return video

        if (!runCatching { FfmpegBin.available(this) }.getOrDefault(false)) {
            AppEvents.send(tr(R.string.subtitle_skipped))
            return video
        }

        val subDir = File(outDir, "subs").apply { mkdirs() }
        val subtitle = fetchSubtitle(job, subDir, lang)
        if (isCanceled(job.id) || isPaused(job.id)) throw CancellationException("أُلغي التحميل")
        if (subtitle == null) {
            subDir.deleteRecursively()
            AppEvents.send(tr(R.string.subtitle_not_found, subtitleLabel(lang)))
            return video
        }

        val merged = embedSubtitle(video, subtitle, outDir, lang)
        subDir.deleteRecursively()
        if (isCanceled(job.id) || isPaused(job.id)) throw CancellationException("أُلغي التحميل")
        if (merged == null) {
            AppEvents.send(tr(R.string.subtitle_failed_video_saved))
            return video
        }
        AppEvents.send(tr(R.string.subtitle_added))
        return merged
    }

    /** يجلب ملف الترجمة بأكثر من عميل، ويعيد أول ملف ترجمة ناتج فعليًا. */
    private suspend fun fetchSubtitle(job: DownloadJob, subDir: File, lang: String): File? {
        for (client in RequestBuilder.SUBTITLE_CLIENTS) {
            if (isCanceled(job.id) || isPaused(job.id)) return null
            val request = RequestBuilder.subtitleRequest(
                url = job.url,
                outDir = subDir,
                lang = lang,
                client = client,
                ffmpegLocation = FfmpegBin.location(this),
                jsRuntime = FfmpegBin.jsRuntime(this)
            )
            val direct = runCatching {
                YtDlp.execute(this, request.buildCommand(), job.id) { }
            }.getOrNull()
            if (direct == null) {
                // احتياط: مسار المكتبة إن تعذّر المشغّل المباشر.
                runCatching { YoutubeDL.getInstance().execute(request, job.id) }
            }
            subtitleFile(subDir)?.let { return it }
        }
        return null
    }

    /** أحدث ملف ترجمة حقيقي في المجلد (srt/vtt/ass/ssa). */
    private fun subtitleFile(dir: File): File? = dir.listFiles()
        ?.filter {
            it.isFile && it.length() > 0 &&
                it.extension.lowercase() in SUBTITLE_EXTENSIONS
        }
        ?.maxByOrNull { it.lastModified() }

    /**
     * يدمج ملف الترجمة داخل الفيديو عبر ffmpeg، ثم يتحقق فعليًا بـ ffprobe
     * من وجود مسار ترجمة داخل الملف الناتج. يعيد null عند أي فشل.
     */
    private fun embedSubtitle(video: File, subtitle: File, outDir: File, lang: String): File? {
        val mp4 = video.extension.lowercase() in setOf("mp4", "m4v")
        // اسم مختلف إجباريًا عن ملف الفيديو الأصلي: الاسم نفسه كان يعني حذف
        // الملف الأصلي قبل أن يقرأه ffmpeg (فيفشل الدمج دائمًا).
        val output = File(outDir, "${video.nameWithoutExtension}.subs.${if (mp4) "mp4" else "mkv"}")
        runCatching { if (output.exists()) output.delete() }

        val args = buildList {
            add("-y")
            add("-hide_banner")
            add("-loglevel")
            add("error")
            add("-i"); add(video.absolutePath)
            add("-i"); add(subtitle.absolutePath)
            add("-map"); add("0")
            add("-map"); add("1:0")
            add("-c"); add("copy")
            add("-c:s"); add(if (mp4) "mov_text" else "srt")
            add("-metadata:s:s:0"); add("language=${iso639Two(lang)}")
            if (mp4) {
                add("-movflags"); add("+faststart")
            }
            add(output.absolutePath)
        }

        val exec = FfmpegBin.exec(this, args) ?: return null
        if (exec.code != 0 || !output.isFile || output.length() <= 0) {
            runCatching { output.delete() }
            return null
        }

        // تحقق فعلي لا مجرد نجاح الأمر: مسار ترجمة موجود في الملف الناتج.
        val probe = FfmpegBin.probe(
            this,
            listOf(
                "-v", "error",
                "-select_streams", "s",
                "-show_entries", "stream=index",
                "-of", "csv=p=0",
                output.absolutePath
            )
        )
        val verified = if (probe == null) true else probe.code == 0 && probe.log.trim().isNotEmpty()
        if (!verified) {
            runCatching { output.delete() }
            return null
        }

        runCatching { video.delete() }
        return output
    }

    /** اسم اللغة بلغة واجهة التطبيق. */
    private fun subtitleLabel(code: String): String {
        val known = SubtitleLanguages.firstOrNull { it.code == code } ?: return code
        val arabic = localized.resources.configuration.locales[0].language != "en"
        return if (arabic) known.ar else known.en
    }

    /** رمز ISO 639-2 الذي يقبله حقل لغة الترجمة في MP4. */
    private fun iso639Two(code: String): String = when (code) {
        "ar" -> "ara"; "en" -> "eng"; "tr" -> "tur"; "fr" -> "fra"; "es" -> "spa"
        "de" -> "deu"; "it" -> "ita"; "pt" -> "por"; "ru" -> "rus"; "hi" -> "hin"
        "ur" -> "urd"; "id" -> "ind"; "ms" -> "msa"; "ja" -> "jpn"; "ko" -> "kor"
        "zh-Hans", "zh-Hant" -> "zho"; "nl" -> "nld"; "el" -> "ell"; "pl" -> "pol"
        "uk" -> "ukr"; "ro" -> "ron"; "th" -> "tha"; "vi" -> "vie"; "sv" -> "swe"
        "he" -> "heb"; "fa" -> "fas"; "bn" -> "ben"; "ta" -> "tam"; "te" -> "tel"
        "sw" -> "swa"; "fil" -> "fil"; "cs" -> "ces"; "hu" -> "hun"; "no" -> "nor"
        "da" -> "dan"; "fi" -> "fin"; else -> "und"
    }

    /** محاولة تحميل واحدة بخطة محددة. يعيد الملف الناتج. */
    private suspend fun attemptDownload(
        job: DownloadJob,
        outDir: File,
        attempt: Attempt
    ): File {
        DownloadBus.update(job.id) {
            if (it.progress >= 100f) {
                it.copy(status = JobStatus.PREPARING, speed = null)
            } else {
                it.copy(status = JobStatus.PREPARING, speed = null, etaSeconds = -1)
            }
        }
        notifyNow(force = true)

        val request = RequestBuilder.build(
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
                // الترجمة تُضاف في خطوة مستقلة بعد اكتمال الفيديو (attachSubtitles).
                subtitleLang = null
            ),
            outDir,
            attempt,
            // مسار ffmpeg التنفيذي داخل مجلد المكتبات الأصلية (المسار المسموح).
            FfmpegBin.location(this),
            FfmpegBin.jsRuntime(this)
        )

        // المشغّل المباشر يستخدم مجلد أدوات متحقّقًا منه (ffmpeg يعمل)،
        // والمكتبة احتياط إن تعذّر تشغيله.
        val direct = runCatching {
            YtDlp.execute(this, request.buildCommand(), job.id) { line ->
                onProgress(job.id, percentOf(line), etaOf(line), line)
            }
        }.getOrNull()

        if (direct != null) {
            if (direct.exitCode != 0) {
                throw IllegalStateException(direct.errorText.ifBlank { tr(R.string.err_generic) })
            }
        } else {
            val response = YoutubeDL.getInstance().execute(request, job.id) { percent, eta, line ->
                onProgress(job.id, percent, eta, line)
            }
            if (response.exitCode != 0) {
                throw IllegalStateException(response.err.ifBlank { response.out })
            }
        }

        return chooseOutput(outDir, job.kind)
            ?: throw IllegalStateException(tr(R.string.error_no_file))
    }

    /**
     * يختار الملف الناتج الحقيقي: يستبعد المؤقتات وملفات الصيغ الوسيطة
     * (`id.f137.mp4` / `id.f140.m4a`) التي قد تكون أكبر من الملف النهائي.
     */
    private fun chooseOutput(outDir: File, kind: MediaKind): File? {
        val files = outDir.listFiles()
            ?.filter {
                it.isFile && it.length() > 0 &&
                    !it.name.endsWith(".part") &&
                    !it.name.endsWith(".ytdl") &&
                    !it.name.endsWith(".temp") &&
                    !FRAGMENT_REGEX.containsMatchIn(it.name)
            }
            ?: return null
        val preferred = files.filter { file ->
            val ext = file.extension.lowercase()
            if (kind == MediaKind.AUDIO) ext in setOf("mp3", "m4a")
            else ext in setOf("mp4", "m4v", "webm", "mkv")
        }
        return (preferred.ifEmpty { files }).maxByOrNull { it.length() }
    }

    private fun isCanceled(id: String): Boolean =
        DownloadBus.jobs.value.firstOrNull { it.id == id }?.status == JobStatus.CANCELED

    private fun isPaused(id: String): Boolean =
        DownloadBus.jobs.value.firstOrNull { it.id == id }?.status == JobStatus.PAUSED

    private fun isYouTube(url: String): Boolean {
        val host = Formatters.hostOf(url) ?: return false
        return host.contains("youtube.com") || host == "youtu.be"
    }

    /** نوع MIME الحقيقي حسب امتداد الملف الناتج (قد يختلف عن المطلوب في البدائل). */
    private fun mimeOf(kind: MediaKind, extension: String): String =
        when (extension.lowercase()) {
            "mp4", "m4v" -> "video/mp4"
            "webm" -> if (kind == MediaKind.AUDIO) "audio/webm" else "video/webm"
            "mkv" -> "video/x-matroska"
            "m4a" -> "audio/mp4"
            "mp3" -> "audio/mpeg"
            "ogg", "opus" -> "audio/ogg"
            "aac" -> "audio/aac"
            "wav" -> "audio/wav"
            else -> kind.mime
        }

    /** هل يستحق هذا الخطأ إعادة المحاولة بعميل آخر أو بعد تحديث المحرك؟ */
    private fun isRetryable(t: Throwable): Boolean {
        val text = t.message?.lowercase().orEmpty()
        return RETRYABLE_HINTS.any { text.contains(it) }
    }

    private fun pauseJob(id: String) {
        val job = DownloadBus.jobs.value.firstOrNull { it.id == id } ?: return
        if (!job.isActive) return
        DownloadBus.update(id) {
            it.copy(status = JobStatus.PAUSED, speed = null, etaSeconds = -1)
        }
        runCatching { YoutubeDL.getInstance().destroyProcessById(id) }
        YtDlp.kill(id)
        AppEvents.send(tr(R.string.msg_paused))
        finishIfIdle()
    }

    private fun resumeJob(id: String) {
        val job = DownloadBus.jobs.value.firstOrNull { it.id == id } ?: return
        if (!job.isPaused && job.status != JobStatus.FAILED) return
        DownloadBus.update(id) {
            it.copy(
                status = JobStatus.QUEUED,
                error = null,
                errorRaw = null,
                speed = null,
                etaSeconds = -1
            )
        }
        AppEvents.send(tr(R.string.msg_resumed))
    }

    private fun cancelJob(id: String) {
        val job = DownloadBus.jobs.value.firstOrNull { it.id == id } ?: return
        if (job.isActive || job.isPaused) {
            DownloadBus.update(id) {
                it.copy(status = JobStatus.CANCELED, speed = null, etaSeconds = -1)
            }
        }
        runCatching { YoutubeDL.getInstance().destroyProcessById(id) }
        YtDlp.kill(id)
        File(cacheDir, "jobs/$id").deleteRecursively()
        AppEvents.send(tr(R.string.msg_canceled))
        finishIfIdle()
    }

    private fun fail(id: String, message: String, raw: String? = null) {
        DownloadBus.update(id) {
            it.copy(
                status = JobStatus.FAILED,
                error = message,
                errorRaw = raw,
                speed = null,
                etaSeconds = -1
            )
        }
        val title = DownloadBus.jobs.value.firstOrNull { it.id == id }?.title ?: tr(R.string.app_name)
        AppEvents.send(tr(R.string.msg_download_failed, title))
    }

    private fun finishIfIdle() {
        if (DownloadBus.jobs.value.any { it.isActive }) {
            notifyNow(force = true)
            return
        }
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    // ----------------------------------------------------------- progress

    private fun onProgress(id: String, percent: Float, etaSeconds: Long, line: String) {
        val now = SystemClock.elapsedRealtime()
        val value = percent.coerceIn(0f, 100f)
        if (now - lastProgressAt < 350 && value < 100f) return
        lastProgressAt = now

        val speed = SPEED_REGEX.find(line)?.groupValues?.getOrNull(1)?.trim()
        val total = SIZE_REGEX.find(line)?.let { match ->
            toBytes(match.groupValues[1], match.groupValues[2])
        } ?: 0L

        DownloadBus.update(id) { job ->
            if (!job.isActive) {
                job
            } else {
                val expected = if (total > 0) total else job.expectedSize
                val downloaded = when {
                    expected > 0 && value > 0 -> (expected * value / 100f).toLong()
                    else -> job.downloadedBytes
                }
                job.copy(
                    status = if (job.status == JobStatus.PREPARING) JobStatus.DOWNLOADING else job.status,
                    progress = maxOf(job.progress, value),
                    speed = speed ?: job.speed,
                    etaSeconds = etaSeconds,
                    expectedSize = expected,
                    downloadedBytes = maxOf(job.downloadedBytes, downloaded)
                )
            }
        }
        notifyNow()
    }

    private fun toBytes(value: String, unit: String): Long {
        val number = value.toDoubleOrNull() ?: return 0L
        val factor = when (unit.uppercase().replace("IB", "B")) {
            "KB" -> 1024.0
            "MB" -> 1024.0 * 1024
            "GB" -> 1024.0 * 1024 * 1024
            "TB" -> 1024.0 * 1024 * 1024 * 1024
            else -> 1.0
        }
        return (number * factor).toLong()
    }

    private fun readDuration(uri: Uri): Int {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(this, uri)
            (retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
                ?: 0L).div(1000L).toInt()
        } catch (t: Throwable) {
            0
        } finally {
            runCatching { retriever.release() }
        }
    }

    // -------------------------------------------------------- notification

    private fun goForeground() {
        val notification = buildProgressNotification()
        try {
            ServiceCompat.startForeground(
                this,
                NOTIF_PROGRESS,
                notification,
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                } else {
                    0
                }
            )
        } catch (t: Throwable) {
            runCatching { startForeground(NOTIF_PROGRESS, notification) }
        }
    }

    private fun notifyNow(force: Boolean = false) {
        val now = SystemClock.elapsedRealtime()
        val active = DownloadBus.jobs.value.firstOrNull { it.isActive }
        val percent = active?.progress?.toInt() ?: -1
        if (!force && now - lastNotifyAt < 900 && percent == lastNotifyPercent) return
        lastNotifyAt = now
        lastNotifyPercent = percent
        runCatching { manager.notify(NOTIF_PROGRESS, buildProgressNotification()) }
    }

    private fun buildProgressNotification(): Notification {
        val active = DownloadBus.jobs.value.firstOrNull { it.isActive }
        val queued = DownloadBus.jobs.value.count { it.status == JobStatus.QUEUED }

        val builder = NotificationCompat.Builder(this, CHANNEL_PROGRESS)
            .setSmallIcon(R.drawable.ic_stat_nova)
            .setColor(0xFF8B5CF6.toInt())
            .setContentTitle(active?.title?.take(60) ?: tr(R.string.app_name))
            .setContentText(describe(active))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openAppIntent())
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)

        if (active == null || active.status == JobStatus.PREPARING || active.progress <= 0f) {
            builder.setProgress(0, 0, true)
        } else {
            builder.setProgress(100, active.progress.toInt().coerceIn(0, 100), false)
        }

        if (active != null) {
            builder.addAction(0, getString(R.string.notif_pause), pauseIntent(active.id))
            builder.addAction(0, getString(R.string.notif_cancel), cancelIntent(active.id))
        }
        if (queued > 0) {
            builder.setSubText(tr(R.string.notif_waiting_count, queued))
        }
        return builder.build()
    }

    private fun describe(job: DownloadJob?): String {
        if (job == null) return tr(R.string.notif_preparing)
        return when (job.status) {
            JobStatus.QUEUED -> tr(R.string.notif_queued)
            JobStatus.PREPARING -> tr(R.string.notif_preparing)
            JobStatus.PROCESSING -> tr(R.string.notif_processing)
            JobStatus.PAUSED -> tr(R.string.notif_paused)
            JobStatus.DOWNLOADING -> buildString {
                append(job.progress.toInt()).append('%')
                job.speed?.let { append(" · ").append(it) }
                val eta = Formatters.formatEta(localized, job.etaSeconds)
                if (eta.isNotBlank()) append(" · ").append(eta)
            }

            else -> tr(R.string.notif_done_short)
        }
    }

    private fun notifyDone(job: DownloadJob, fileName: String) {
        if (!SettingsStore.state.value.notifications) return
        val notification = NotificationCompat.Builder(this, CHANNEL_DONE)
            .setSmallIcon(R.drawable.ic_stat_nova)
            .setColor(0xFF34D399.toInt())
            .setContentTitle(tr(R.string.notif_done_title))
            .setContentText(fileName)
            .setStyle(NotificationCompat.BigTextStyle().bigText(fileName))
            .setAutoCancel(true)
            .setContentIntent(openAppIntent())
            .build()
        runCatching { manager.notify(job.id.hashCode(), notification) }
    }

    private fun createChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val progress = NotificationChannel(
            CHANNEL_PROGRESS, tr(R.string.channel_progress),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            setShowBadge(false)
            enableVibration(false)
        }
        val done = NotificationChannel(
            CHANNEL_DONE, tr(R.string.channel_done),
            NotificationManager.IMPORTANCE_DEFAULT
        )
        manager.createNotificationChannel(progress)
        manager.createNotificationChannel(done)
    }

    private fun openAppIntent(): PendingIntent {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun cancelIntent(id: String): PendingIntent {
        val intent = Intent(this, DownloadService::class.java).apply {
            action = ACTION_CANCEL
            putExtra(EXTRA_ID, id)
        }
        return PendingIntent.getService(
            this,
            id.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun pauseIntent(id: String): PendingIntent {
        val intent = Intent(this, DownloadService::class.java).apply {
            action = ACTION_PAUSE
            putExtra(EXTRA_ID, id)
        }
        return PendingIntent.getService(
            this,
            id.hashCode() + 7,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun Intent.toJob(): DownloadJob? {
        val id = getStringExtra(EXTRA_ID) ?: return null
        val url = getStringExtra(EXTRA_URL) ?: return null
        return DownloadJob(
            id = id,
            url = url,
            title = getStringExtra(EXTRA_TITLE) ?: tr(R.string.app_name),
            thumbnail = getStringExtra(EXTRA_THUMB),
            kind = if (getStringExtra(EXTRA_KIND) == MediaKind.AUDIO.name) {
                MediaKind.AUDIO
            } else {
                MediaKind.VIDEO
            },
            qualityLabel = getStringExtra(EXTRA_QUALITY).orEmpty(),
            height = getIntExtra(EXTRA_HEIGHT, 0),
            bitrateKbps = getIntExtra(EXTRA_BITRATE, 0),
            expectedSize = getLongExtra(EXTRA_SIZE, 0L),
            subtitleLang = getStringExtra(EXTRA_SUBS)
        )
    }

    companion object {

        private const val ACTION_CANCEL = "wael.downloader.action.CANCEL"
        private const val ACTION_PAUSE = "wael.downloader.action.PAUSE"
        private const val ACTION_RESUME = "wael.downloader.action.RESUME"

        private const val EXTRA_ID = "extra_id"
        private const val EXTRA_URL = "extra_url"
        private const val EXTRA_TITLE = "extra_title"
        private const val EXTRA_THUMB = "extra_thumb"
        private const val EXTRA_KIND = "extra_kind"
        private const val EXTRA_QUALITY = "extra_quality"
        private const val EXTRA_HEIGHT = "extra_height"
        private const val EXTRA_BITRATE = "extra_bitrate"
        private const val EXTRA_SIZE = "extra_size"
        private const val EXTRA_SUBS = "extra_subs"

        private const val CHANNEL_PROGRESS = "nova_progress"
        private const val CHANNEL_DONE = "nova_done"
        private const val NOTIF_PROGRESS = 4201

        /** امتدادات ملفات الترجمة المقبولة بعد `--convert-subs srt`. */
        private val SUBTITLE_EXTENSIONS = setOf("srt", "vtt", "ass", "ssa")

        /** ملفات صيغ yt-dlp الوسيطة قبل الدمج: `name.f137.mp4`. */
        private val FRAGMENT_REGEX = Regex(
            """\.f\d+\.(mp4|m4v|webm|mkv|m4a|mp3|opus|aac|ogg)$""",
            RegexOption.IGNORE_CASE
        )

        private val PERCENT_REGEX = Regex("""\[download\]\s+([\d.]+)%""")
        private val ETA_REGEX = Regex("""ETA\s+(?:(\d+):)?(\d+):(\d+)""")

        /** نسبة التقدّم من سطر yt-dlp (للمشغّل المباشر). */
        private fun percentOf(line: String): Float =
            PERCENT_REGEX.find(line)?.groupValues?.getOrNull(1)?.toFloatOrNull() ?: 0f

        /** الثواني المتبقية من سطر yt-dlp. */
        private fun etaOf(line: String): Long {
            val match = ETA_REGEX.find(line) ?: return -1L
            val groups = match.groupValues
            val hours = groups.getOrNull(1)?.toLongOrNull() ?: 0L
            val minutes = groups.getOrNull(2)?.toLongOrNull() ?: 0L
            val seconds = groups.getOrNull(3)?.toLongOrNull() ?: 0L
            val total = hours * 3600 + minutes * 60 + seconds
            return if (total > 0) total else -1L
        }

        private val SPEED_REGEX = Regex("""at\s+([\d.]+\s*[A-Za-z]+/s)""")
        private val SIZE_REGEX = Regex("""of\s+~?\s*([\d.]+)\s*([KMGT]i?B)""")

        /** فشل بعد اكتمال التنزيل (معالجة/دمج/تحويل). */
        private val POST_FAILURE_HINTS = listOf(
            "postprocessing",
            "post-process",
            "ffmpeg",
            "ffprobe",
            "conversion failed",
            "error while merging"
        )

        /** مؤشرات على أن الخطأ مؤقت ويمكن حلّه بعميل آخر أو بإصدار أحدث من yt-dlp. */
        private val RETRYABLE_HINTS = listOf(
            "403",
            "forbidden",
            "unable to download",
            "requested format is not available",
            "no video formats",
            "sign in to confirm",
            "429",
            "too many requests",
            "unable to extract",
            "failed to extract",
            "postprocessing",
            "post-process",
            "ffmpeg",
            "conversion failed",
            "error while merging",
            "requested format",
            "needs to be reloaded",
            "video data",
            "only images",
            "storyboard"
        )

        /** يضيف الطلب إلى القائمة ويشغّل الخدمة. */
        fun enqueue(context: Context, request: DownloadRequest) {
            DownloadBus.add(
                DownloadJob(
                    id = request.id,
                    url = request.url,
                    title = request.title,
                    thumbnail = request.thumbnail,
                    kind = request.kind,
                    qualityLabel = request.qualityLabel,
                    height = request.height,
                    bitrateKbps = request.bitrateKbps,
                    expectedSize = request.expectedSize,
                    subtitleLang = request.subtitleLang
                )
            )

            val intent = Intent(context, DownloadService::class.java).apply {
                action = "wael.downloader.action.ENQUEUE"
                putExtra(EXTRA_ID, request.id)
                putExtra(EXTRA_URL, request.url)
                putExtra(EXTRA_TITLE, request.title)
                putExtra(EXTRA_THUMB, request.thumbnail)
                putExtra(EXTRA_KIND, request.kind.name)
                putExtra(EXTRA_QUALITY, request.qualityLabel)
                putExtra(EXTRA_HEIGHT, request.height)
                putExtra(EXTRA_BITRATE, request.bitrateKbps)
                putExtra(EXTRA_SIZE, request.expectedSize)
                putExtra(EXTRA_SUBS, request.subtitleLang)
            }

            runCatching {
                ContextCompat.startForegroundService(context, intent)
            }.onFailure {
                DownloadBus.update(request.id) { job ->
                    job.copy(
                        status = JobStatus.FAILED,
                        error = LanguageManager.wrap(context)
                            .getString(R.string.error_service_start)
                    )
                }
            }
        }

        fun cancel(context: Context, id: String) {
            val intent = Intent(context, DownloadService::class.java).apply {
                action = ACTION_CANCEL
                putExtra(EXTRA_ID, id)
            }
            runCatching { context.startService(intent) }
        }

        fun pause(context: Context, id: String) {
            val intent = Intent(context, DownloadService::class.java).apply {
                action = ACTION_PAUSE
                putExtra(EXTRA_ID, id)
            }
            runCatching { context.startService(intent) }
        }

        fun resume(context: Context, id: String) {
            val intent = Intent(context, DownloadService::class.java).apply {
                action = ACTION_RESUME
                putExtra(EXTRA_ID, id)
            }
            runCatching { ContextCompat.startForegroundService(context, intent) }
        }
    }
}

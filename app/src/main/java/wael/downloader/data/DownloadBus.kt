package wael.downloader.data

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * حالة قائمة التحميلات المشتركة بين الخدمة والواجهة، محفوظة على القرص
 * حتى لا تختفي القائمة عند إغلاق التطبيق أو قتله من الخلفية.
 */
object DownloadBus {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _jobs = MutableStateFlow<List<DownloadJob>>(emptyList())
    val jobs: StateFlow<List<DownloadJob>> = _jobs.asStateFlow()

    private var file: File? = null
    private var saveJob: Job? = null

    fun init(context: Context) {
        if (file != null) return
        val f = File(context.applicationContext.filesDir, "wael_jobs.json")
        file = f
        _jobs.value = read(f)
    }

    fun add(job: DownloadJob) {
        _jobs.update { list -> if (list.any { it.id == job.id }) list else list + job }
        persist()
    }

    fun update(id: String, block: (DownloadJob) -> DownloadJob) {
        var changed = false
        _jobs.update { list ->
            list.map {
                if (it.id == id) {
                    val next = block(it)
                    if (next != it) changed = true
                    next
                } else {
                    it
                }
            }
        }
        if (changed) persist()
    }

    fun clearFinished() {
        _jobs.update { list -> list.filter { it.isActive } }
        persist()
    }

    fun activeCount(): Int = _jobs.value.count { it.isActive }

    // ----------------------------------------------------------- storage

    /** كتابة مؤجلة حتى لا نكتب على القرص مع كل نبضة تقدّم. */
    private fun persist() {
        val snapshot = _jobs.value
        saveJob?.cancel()
        saveJob = scope.launch {
            delay(900)
            write(snapshot)
        }
    }

    private fun write(snapshot: List<DownloadJob>) {
        val f = file ?: return
        runCatching {
            val array = JSONArray()
            snapshot.takeLast(60).forEach { job ->
                array.put(
                    JSONObject().apply {
                        put("id", job.id)
                        put("url", job.url)
                        put("title", job.title)
                        put("thumbnail", job.thumbnail ?: "")
                        put("kind", job.kind.name)
                        put("quality", job.qualityLabel)
                        put("height", job.height)
                        put("bitrate", job.bitrateKbps)
                        put("status", job.status.name)
                        put("progress", job.progress.toDouble())
                        put("expected", job.expectedSize)
                        put("downloaded", job.downloadedBytes)
                        put("fileUri", job.fileUri ?: "")
                        put("fileName", job.fileName ?: "")
                        put("error", job.error ?: "")
                        put("subtitleLang", job.subtitleLang ?: "")
                    }
                )
            }
            f.writeText(array.toString())
        }
    }

    private fun read(f: File): List<DownloadJob> {
        if (!f.exists()) return emptyList()
        return runCatching {
            val array = JSONArray(f.readText())
            buildList {
                for (i in 0 until array.length()) {
                    val o = array.getJSONObject(i)
                    val stored = o.optString("status")
                    val status = runCatching { JobStatus.valueOf(stored) }
                        .getOrDefault(JobStatus.CANCELED)
                    // أي تحميل كان نشطًا عند إغلاق التطبيق يُعتبر متوقفًا، لا معلّقًا للأبد.
                    val finalStatus = when (status) {
                        in ACTIVE -> JobStatus.CANCELED
                        else -> status
                    }
                    add(
                        DownloadJob(
                            id = o.optString("id"),
                            url = o.optString("url"),
                            title = o.optString("title"),
                            thumbnail = o.optString("thumbnail").takeIf { it.isNotBlank() },
                            kind = if (o.optString("kind") == MediaKind.AUDIO.name) {
                                MediaKind.AUDIO
                            } else {
                                MediaKind.VIDEO
                            },
                            qualityLabel = o.optString("quality"),
                            height = o.optInt("height"),
                            bitrateKbps = o.optInt("bitrate"),
                            status = finalStatus,
                            progress = if (finalStatus == JobStatus.COMPLETED) 100f else 0f,
                            expectedSize = o.optLong("expected"),
                            downloadedBytes = o.optLong("downloaded"),
                            fileUri = o.optString("fileUri").takeIf { it.isNotBlank() },
                            fileName = o.optString("fileName").takeIf { it.isNotBlank() },
                            error = o.optString("error").takeIf { it.isNotBlank() },
                            subtitleLang = o.optString("subtitleLang").takeIf { it.isNotBlank() }
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private val ACTIVE = setOf(
        JobStatus.QUEUED,
        JobStatus.PREPARING,
        JobStatus.DOWNLOADING,
        JobStatus.PROCESSING
    )
}

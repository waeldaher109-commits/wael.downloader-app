package wael.downloader.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * مشغّل yt-dlp المباشر.
 *
 * نشغّل بيثون + yt-dlp بأنفسنا بنفس بيئة المكتبة (نفس المسارات ومتغيّرات
 * البيئة)، لكن بمسارات أدوات محسوبة من [FfmpegBin]: ffmpeg من مجلد المكتبات
 * الأصلية (المسار الوحيد المسموح لتنفيذ ملفات على أندرويد 10+) ومكتباته
 * المشتركة بعد إصلاحها. هذا ما يجعل دمج الفيديو والترجمة وتحويل MP3 تعمل.
 *
 * عند تعذّر تجهيز المسارات يعيد null ليستعمل المستدعي مسار المكتبة كاحتياط.
 */
object YtDlp {

    data class Response(
        val exitCode: Int,
        val out: String,
        val err: String,
        val command: List<String>
    ) {
        val errorText: String get() = err.ifBlank { out }
    }

    private class Tools(
        val python: File,
        val script: File,
        val env: Map<String, String>
    )

    private val processes = ConcurrentHashMap<String, Process>()

    private fun tools(context: Context): Tools? {
        val app = context.applicationContext
        val native = File(app.applicationInfo.nativeLibraryDir)
        val base = File(app.noBackupFilesDir, "youtubedl-android")
        val python = File(native, "libpython.so")
        val script = File(base, "yt-dlp/yt-dlp")
        if (!python.isFile || !script.isFile) return null

        val pythonHome = File(base, "packages/python/usr")
        val certFile = File(base, "packages/python/usr/etc/tls/cert.pem")

        // نفس بيئة المكتبة + المكتبات المشتركة لـ ffmpeg (بعد إصلاحها).
        val env = buildMap {
            putAll(FfmpegBin.environment(app))
            put("PYTHONHOME", pythonHome.absolutePath)
            put("HOME", pythonHome.absolutePath)
            if (certFile.isFile) put("SSL_CERT_FILE", certFile.absolutePath)
        }
        return Tools(python, script, env)
    }

    /**
     * ينفّذ yt-dlp. يعيد null إذا تعذّر تشغيل المحرك المباشر (فيستخدم المستدعي المكتبة).
     *
     * @param key مفتاح لإلغاء العملية لاحقًا عبر [kill].
     * @param onLine يُستدعى لكل سطر من stdout (لتقدّم التحميل).
     */
    suspend fun execute(
        context: Context,
        args: List<String>,
        key: String? = null,
        onLine: ((String) -> Unit)? = null
    ): Response? = withContext(Dispatchers.IO) {
        val tools = tools(context) ?: return@withContext null
        val command = buildList {
            add(tools.python.absolutePath)
            add(tools.script.absolutePath)
            addAll(args)
        }
        val builder = ProcessBuilder(command)
            .redirectErrorStream(false)
        // نضيف متغيّرات المحرك فوق بيئة العملية كما تفعل المكتبة (لا نمسحها).
        builder.environment().putAll(tools.env)

        val process = runCatching { builder.start() }.getOrNull() ?: return@withContext null
        key?.let { processes[it] = process }

        try {
            coroutineScope {
                val out = StringBuilder()
                val err = StringBuilder()
                val outJob = async {
                    runCatching {
                        process.inputStream.bufferedReader().useLines { lines ->
                            lines.forEach { line ->
                                out.append(line).append('\n')
                                onLine?.invoke(line)
                            }
                        }
                    }
                }
                val errJob = async {
                    runCatching {
                        process.errorStream.bufferedReader().useLines { lines ->
                            lines.forEach { line -> err.append(line).append('\n') }
                        }
                    }
                }
                outJob.await()
                errJob.await()
                val code = runCatching { process.waitFor() }.getOrDefault(-1)
                Response(code, out.toString(), err.toString(), command)
            }
        } finally {
            key?.let { processes.remove(it) }
        }
    }

    /** يوقف عملية تحميل جارية (إلغاء/إيقاف مؤقت). */
    fun kill(key: String) {
        processes.remove(key)?.let { process -> runCatching { process.destroy() } }
    }
}

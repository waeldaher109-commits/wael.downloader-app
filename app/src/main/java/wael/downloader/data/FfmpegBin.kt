package wael.downloader.data

import android.content.Context
import com.yausername.ffmpeg.FFmpeg
import java.io.File
import java.util.zip.ZipFile

/**
 * كشف ffmpeg الحقيقي وتشغيله — بالمسار الوحيد المسموح على أندرويد.
 *
 * ### لماذا كان كل شيء يفشل؟
 *
 * 1) **النسخة 3.7** كانت تشغّل ffmpeg عبر رابط رمزي داخل مجلد التطبيق.
 *    روابط المكتبات المشتركة (usr/lib) كانت تصل مكتوبة كنص (ملفات 13 بايت)
 *    بدل ملفات ELF حقيقية، فيحاول محمّل أندرويد قراءة ترويسة ELF من ملف نصي
 *    صغير وينهار بالرسالة:
 *    `bionic/linker/linker_phdr.cpp:170: Load CHECK 'did_read_' failed`.
 *
 * 2) **النسخة 3.8** نسخت ffmpeg إلى `filesDir/tools` وشغّلته من هناك.
 *    وهذا ممنوع من أندرويد 10 فما فوق لكل تطبيق `targetSdk >= 29`:
 *    منع التنفيذ (exec) لأي ملف داخل مساحة بيانات التطبيق (EACCES).
 *    لذلك صار الفحص يفشل دائمًا ⇒ «أدوات ffmpeg غير جاهزة».
 *
 * ### الحل الآن
 *
 * - التنفيذ من `nativeLibraryDir/libffmpeg.so` فقط: ملف حقيقي يستخرجه
 *   المثبّت من الـAPK ويتحقق منه النظام، ومساره يُعاد حسابه من
 *   `applicationInfo` في كل مرة (لا يبقى قديمًا بعد تحديث التطبيق).
 * - المكتبات المشتركة تُصلَّح: كل رابط رمزي وصل كنص يُستبدل بنسخة حقيقية،
 *   وإن كانت الحزمة تالفة تُفكّ من جديد من `libffmpeg.zip.so` داخل الـAPK.
 * - التحقق يتم بتشغيل فعلي (`ffmpeg -version`) لا بمجرد وجود ملف.
 */
object FfmpegBin {

    private const val PREFS = "wael_ffmpeg"
    private const val KEY_OK = "available"
    private const val KEY_ERROR = "last_error"
    private const val KEY_VERSION = "last_version"

    private const val FFMPEG_LIB = "libffmpeg.so"
    private const val FFPROBE_LIB = "libffprobe.so"
    private const val QJS_LIB = "libqjs.so"

    data class Exec(val code: Int, val log: String)

    @Volatile
    private var cached: Boolean? = null

    @Volatile
    private var error: String? = null

    @Volatile
    private var version: String? = null

    // ------------------------------------------------------------- locations

    private fun nativeDir(app: Context) = File(app.applicationInfo.nativeLibraryDir)

    private fun nativeFile(app: Context, name: String): File? =
        File(nativeDir(app), name).takeIf { it.isFile && it.length() > 0 }

    /** مسار الملف التنفيذي لـ ffmpeg (داخل مجلد المكتبات الأصلية). */
    fun binaryPath(context: Context): String? {
        val app = context.applicationContext
        return nativeFile(app, FFMPEG_LIB)?.takeIf { it.length() > 100_000 }?.absolutePath
    }

    fun probePath(context: Context): String? {
        val app = context.applicationContext
        return nativeFile(app, FFPROBE_LIB)?.absolutePath
    }

    /** وقت تشغيل JavaScript الذي يطلبه yt-dlp لحل تحديات يوتيوب. */
    fun jsRuntime(context: Context): String? {
        val app = context.applicationContext
        return nativeFile(app, QJS_LIB)?.absolutePath
    }

    /** القيمة المناسبة لـ `--ffmpeg-location` (مسار الملف، كما تفعل المكتبة). */
    fun location(context: Context): String? = binaryPath(context)

    /** متغيّرات البيئة المطلوبة لتشغيل ffmpeg/yt-dlp. */
    fun environment(context: Context): Map<String, String> {
        val app = context.applicationContext
        val pythonLib = File(app.noBackupFilesDir, "youtubedl-android/packages/python/usr/lib")
        val pythonHome = File(app.noBackupFilesDir, "youtubedl-android/packages/python/usr")

        val ld = buildList {
            libsDir(app)?.let { add(it.absolutePath) }
            if (pythonLib.isDirectory) add(pythonLib.absolutePath)
            add(nativeDir(app).absolutePath)
            System.getenv("LD_LIBRARY_PATH")?.let { add(it) }
        }.distinct().joinToString(":")

        val path = buildList {
            add(nativeDir(app).absolutePath)
            System.getenv("PATH")?.let { add(it) }
        }.distinct().joinToString(":")

        val env = mutableMapOf(
            "LD_LIBRARY_PATH" to ld,
            "PATH" to path,
            "TMPDIR" to app.cacheDir.absolutePath
        )
        if (pythonHome.isDirectory) env["HOME"] = pythonHome.absolutePath
        return env
    }

    // ----------------------------------------------------------------- libs

    private fun libraryLibs(app: Context) =
        File(app.noBackupFilesDir, "youtubedl-android/packages/ffmpeg/usr/lib")

    private fun ourLibs(app: Context) = File(app.filesDir, "tools/lib")

    /**
     * مجلد المكتبات المشتركة لـ ffmpeg (LD_LIBRARY_PATH)، مع إصلاح الروابط
     * الرمزية التالفة وإعادة التفكيك عند الحاجة.
     */
    @Synchronized
    fun libsDir(context: Context): File? {
        val app = context.applicationContext

        // 1) استخراجنا الخاص أولًا: نتحكم فيه بالكامل (ملفات حقيقية مكان
        //    الروابط الرمزية)، فيأتي سلوكه نفسه على كل جهاز.
        val ours = ourLibs(app)
        if (healthy(ours)) {
            repairLinks(ours)
            return ours
        }
        ours.deleteRecursively()
        if (extractLibsFromApk(app, ours) && healthy(ours)) {
            repairLinks(ours)
            // لم نعد نستخدم حزمة المكتبة: نحذفها لتوفير ~35MB.
            runCatching {
                File(app.noBackupFilesDir, "youtubedl-android/packages/ffmpeg").deleteRecursively()
            }
            return ours
        }

        // 2) احتياط: تفكيك المكتبة نفسها (يرفض الروابط التالفة عبر repairLinks).
        val library = libraryLibs(app)
        if (!healthy(library)) runCatching { FFmpeg.getInstance().init(app) }
        if (healthy(library)) {
            repairLinks(library)
            return library
        }
        return null
    }

    /** حزمة المكتبات سليمة إذا كان فيها 5 ملفات ELF حقيقية على الأقل. */
    private fun healthy(dir: File): Boolean {
        if (!dir.isDirectory) return false
        val files = dir.listFiles() ?: return false
        var elf = 0
        for (file in files) {
            if (file.isFile && file.length() > 512 && hasElfHeader(file)) elf++
            if (elf >= 5) return true
        }
        return false
    }

    private fun hasElfHeader(file: File): Boolean = runCatching {
        val head = ByteArray(4)
        file.inputStream().use { input ->
            var read = 0
            while (read < 4) {
                val count = input.read(head, read, 4 - read)
                if (count <= 0) break
                read += count
            }
        }
        head[0] == 0x7f.toByte() && head[1] == 'E'.code.toByte() &&
            head[2] == 'L'.code.toByte() && head[3] == 'F'.code.toByte()
    }.getOrDefault(false)

    /**
     * يستبدل كل رابط رمزي وصل كنص (ملف صغير يحوي اسم هدفه) بنسخة حقيقية.
     * هذا بالضبط ما كان يُسقط ffmpeg برسالة `did_read_ failed`.
     */
    private fun repairLinks(dir: File) {
        repeat(3) {
            var changed = false
            val files = dir.listFiles()?.filter { it.isFile } ?: return
            for (file in files) {
                if (file.length() >= 512 || hasElfHeader(file)) continue
                val text = runCatching { file.readText().trim() }.getOrNull() ?: continue
                if (text.isEmpty() || text.length > 200) continue
                if (!text.all { it.isLetterOrDigit() || it in "/._-+" }) continue
                val target = File(dir, text.substringAfterLast('/'))
                if (!target.isFile || target == file || target.length() < 512) continue
                if (!hasElfHeader(target)) continue
                runCatching {
                    val bytes = target.readBytes()
                    file.delete()
                    file.writeBytes(bytes)
                    changed = true
                }
            }
            if (!changed) return
        }
    }

    /** يفكّ libffmpeg.zip.so من داخل الـAPK إلى مجلد المكتبات (ملفات حقيقية). */
    private fun extractLibsFromApk(app: Context, target: File): Boolean {
        // الـABI يُؤخذ من مجلد المكتبات المثبّت فعلًا (أدق من قائمة الأجهزة).
        val abi = nativeDir(app).name.takeIf { it in setOf("arm64-v8a", "armeabi-v7a", "x86", "x86_64") }
            ?: android.os.Build.SUPPORTED_ABIS.firstOrNull()
            ?: return false
        val apks = buildList {
            app.applicationInfo.sourceDir?.let { add(File(it)) }
            app.applicationInfo.splitSourceDirs?.forEach { add(File(it)) }
        }
        val stored = File(app.cacheDir, "libffmpeg-package.zip")
        for (apk in apks) {
            if (!apk.isFile) continue
            // نمرّر الحزمة إلى ملف مؤقت بدل قراءتها كاملة في الذاكرة (~35MB).
            val copied = runCatching {
                stored.delete()
                ZipFile(apk).use { zip ->
                    val entry = zip.getEntry("lib/$abi/libffmpeg.zip.so")
                    if (entry == null) {
                        false
                    } else {
                        zip.getInputStream(entry).use { input ->
                            stored.outputStream().use { sink -> input.copyTo(sink, 128 * 1024) }
                        }
                        true
                    }
                }
            }.getOrDefault(false)
            if (!copied) continue

            val tmp = File(app.filesDir, "tools/lib.tmp")
            tmp.deleteRecursively()
            tmp.mkdirs()
            val ok = runCatching {
                ZipFile(stored).use { zip ->
                    for (entry in zip.entries()) {
                        if (entry.isDirectory || !entry.name.startsWith("usr/lib/")) continue
                        val dest = File(tmp, entry.name.removePrefix("usr/lib/"))
                        dest.parentFile?.mkdirs()
                        zip.getInputStream(entry).use { input ->
                            dest.outputStream().use { sink -> input.copyTo(sink, 64 * 1024) }
                        }
                    }
                }
                true
            }.getOrDefault(false)
            stored.delete()
            if (!ok) {
                tmp.deleteRecursively()
                continue
            }
            // الروابط الرمزية وصلت كنص أهدافها: نستبدلها بنسخ حقيقية.
            repairLinks(tmp)
            target.deleteRecursively()
            if (!tmp.renameTo(target)) {
                tmp.copyRecursively(target, overwrite = true)
                tmp.deleteRecursively()
            }
            return true
        }
        stored.delete()
        return false
    }

    // ------------------------------------------------------------- execution

    /**
     * يشغّل ffmpeg بمسار المكتبات الأصلية. يعيد null إذا تعذّر بدء العملية.
     */
    fun exec(context: Context, args: List<String>): Exec? {
        val app = context.applicationContext
        val binary = binaryPath(app) ?: run {
            error = "binary_missing"
            return null
        }
        val command = buildList {
            add(binary)
            addAll(args)
        }
        val proc = runCatching {
            ProcessBuilder(command).redirectErrorStream(true).apply {
                environment().putAll(environment(app))
            }.start()
        }.getOrElse { t ->
            error = "exec_failed: ${t.javaClass.simpleName}: ${t.message}"
            return null
        }
        val log = runCatching { proc.inputStream.bufferedReader().use { it.readText() } }.getOrDefault("")
        val code = runCatching { proc.waitFor() }.getOrDefault(-1)
        return Exec(code, log)
    }

    /**
     * يشغّل ffprobe بنفس بيئة ffmpeg. يُستخدم للتحقق الفعلي من أن مسار
     * الترجمة دخل الملف فعلًا (لا مجرد نجاح الأمر). يعيد null إن لم يتوفر.
     */
    fun probe(context: Context, args: List<String>): Exec? {
        val app = context.applicationContext
        val binary = probePath(app) ?: return null
        val proc = runCatching {
            ProcessBuilder(listOf(binary) + args).redirectErrorStream(true).apply {
                environment().putAll(environment(app))
            }.start()
        }.getOrNull() ?: return null
        val log = runCatching { proc.inputStream.bufferedReader().use { it.readText() } }.getOrDefault("")
        val code = runCatching { proc.waitFor() }.getOrDefault(-1)
        return Exec(code, log)
    }

    /** يتحقق بتشغيل فعلي ويعيد (نجاح؟, سبب الفشل). */
    @Synchronized
    fun verify(appContext: Context): Pair<Boolean, String?> {
        val app = appContext.applicationContext
        libsDir(app) // إصلاح/تفكيك المكتبات قبل التشغيل
        if (binaryPath(app) == null) return false to "binary_missing"
        val result = exec(app, listOf("-version")) ?: return false to (error ?: "exec_failed")
        val first = result.log.lineSequence().firstOrNull { it.contains("ffmpeg version", true) }
        val ok = result.code == 0 && first != null
        if (ok) {
            version = first?.trim()
            return true to null
        }
        val reason = result.log.trim().takeLast(400).ifBlank { "exit_${result.code}" }
        return false to reason
    }

    // ----------------------------------------------------------------- state

    /** هل ffmpeg يعمل فعلًا؟ (يتحقق مرة ثم يخزّن النتيجة للجلسة). */
    @Synchronized
    fun available(context: Context): Boolean {
        cached?.let { return it }
        val app = context.applicationContext
        val result = runCatching { verify(app) }.getOrElse { it.message?.let { m -> false to m } ?: (false to null) }
        val ok = result.first
        error = result.second
        cached = ok
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_OK, ok)
            .putString(KEY_ERROR, error)
            .putString(KEY_VERSION, version)
            .apply()
        return ok
    }

    /** تجهيز مسبق في الخلفية (يستدعيه المحرك عند بدء التطبيق). */
    fun warmUp(context: Context) {
        reset()
        available(context)
    }

    fun prepare(context: Context) {
        val app = context.applicationContext
        runCatching { libsDir(app) }
    }

    fun lastKnown(context: Context): Boolean =
        cached ?: context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_OK, false)

    /** سبب فشل آخر تحقق (نص ffmpeg/المحمّل) — للتشخيص. */
    fun lastError(context: Context): String? =
        error ?: context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_ERROR, null)

    fun lastVersion(context: Context): String? =
        version ?: context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_VERSION, null)

    fun markBroken() {
        cached = false
    }

    fun reset() {
        cached = null
    }

    /** ترجمة رسالة الخطأ إلى سبب مفهوم (يُعرض في الإعدادات). */
    fun reason(context: Context): String? {
        val raw = lastError(context)?.trim().orEmpty()
        if (raw.isEmpty()) return null
        return when {
            raw.contains("binary_missing") -> "libffmpeg.so غير موجود في مكتبات التطبيق"
            raw.contains("exec_failed") && raw.contains("Permission") ->
                "أندرويد منع تنفيذ ffmpeg من مجلد التطبيق"
            raw.contains("did_read_") -> "ملف ffmpeg أو إحدى مكتباته تالف"
            raw.contains("cannot locate") || raw.contains("library") ->
                "مكتبة مشتركة ناقصة: $raw"
            else -> raw.take(300)
        }
    }
}

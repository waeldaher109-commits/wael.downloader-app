package wael.downloader.data

import com.yausername.youtubedl_android.YoutubeDLRequest
import java.io.File

/**
 * خطة محاولة تحميل واحدة.
 *
 * يوتيوب يرفض (403) بعض العملاء على بعض الفيديوهات، وعميل `tv` يرد
 * «The page needs to be reloaded» فيفشل دائمًا — لذلك أُزيل من السلسلة.
 * كما أن ffmpeg قد يكون غير متاح على الجهاز، وفي هذه الحالة لا نطلب
 * دمجًا ولا تحويلًا إطلاقًا حتى لا يفشل التحميل بعد اكتمال 100%.
 *
 * @param clients عميل يوتيوب المطلوب، أو null لترك الافتراضي.
 * @param allowMissingPot يسمح بصيغ تفتقد PO Token (روابط HLS غالبًا).
 * @param needsFfmpeg هل تحتاج هذه المحاولة ffmpeg (دمج/تحويل)؟
 */
enum class Attempt(
    val clients: String?,
    val allowMissingPot: Boolean,
    val needsFfmpeg: Boolean
) {
    DEFAULT_MERGE(null, false, true),
    HLS_MERGE("web_safari", true, true),
    ANDROID_MERGE("android", true, true),
    MWEB_MERGE("mweb", true, true),
    EMBED_MERGE("web_embedded", true, true),
    DEFAULT_SINGLE(null, false, false),
    HLS_SINGLE("web_safari", true, false),
    ANDROID_SINGLE("android", true, false)
}

/**
 * يبني أوامر yt-dlp حسب نوع الملف والجودة المطلوبة.
 */
object RequestBuilder {

    /** سلسلة محاولات فيديو يوتيوب: الأسرع والأعلى جودة أولًا، ثم الأضمن وصولًا. */
    val YOUTUBE_VIDEO = listOf(
        Attempt.ANDROID_MERGE,
        Attempt.DEFAULT_MERGE,
        Attempt.HLS_MERGE,
        Attempt.MWEB_MERGE,
        Attempt.EMBED_MERGE,
        Attempt.ANDROID_SINGLE,
        Attempt.DEFAULT_SINGLE,
        Attempt.HLS_SINGLE
    )

    /** سلسلة محاولات الصوت: mp3 كامل الوسوم والصورة، ثم m4a جاهز بدون معالجة. */
    val YOUTUBE_AUDIO = listOf(
        Attempt.ANDROID_MERGE,
        Attempt.DEFAULT_MERGE,
        Attempt.HLS_MERGE,
        Attempt.MWEB_MERGE,
        Attempt.ANDROID_SINGLE,
        Attempt.DEFAULT_SINGLE,
        Attempt.HLS_SINGLE
    )

    /** لأي موقع آخر: محاولة عادية ثم نسخة بملف واحد. */
    val GENERIC = listOf(Attempt.DEFAULT_MERGE, Attempt.DEFAULT_SINGLE)

    /**
     * @param ffmpegReady إذا كان false تُستبعد كل محاولة تحتاج ffmpeg.
     */
    fun chain(kind: MediaKind, youtube: Boolean, ffmpegReady: Boolean): List<Attempt> {
        val full = when {
            !youtube -> GENERIC
            kind == MediaKind.AUDIO -> YOUTUBE_AUDIO
            else -> YOUTUBE_VIDEO
        }
        val filtered = if (ffmpegReady) full else full.filter { !it.needsFfmpeg }
        return filtered.ifEmpty { listOf(Attempt.DEFAULT_SINGLE) }
    }

    fun build(
        request: DownloadRequest,
        outDir: File,
        attempt: Attempt = Attempt.DEFAULT_MERGE,
        ffmpegLocation: String? = null,
        jsRuntime: String? = null
    ): YoutubeDLRequest {
        val cmd = YoutubeDLRequest(request.url)

        cmd.addOption("--no-playlist")
        cmd.addOption("--no-cache-dir")
        cmd.addOption("--no-mtime")
        cmd.addOption("--newline")
        cmd.addOption("--socket-timeout", "15")
        cmd.addOption("--retries", "10")
        cmd.addOption("--fragment-retries", "20")
        // أكمل من الملف الجزئي بدل البدء من الصفر (استئناف/إعادة محاولة).
        cmd.addOption("--continue")
        // تنزيل متوازٍ للأجزاء: 8 توازن بين السرعة واستقرار الشبكة على الهواتف الأقدم.
        cmd.addOption("--concurrent-fragments", "8")
        cmd.addOption("--http-chunk-size", "10M")
        cmd.addOption("--buffer-size", "1M")
        cmd.addOption("-o", File(outDir, "%(id)s.%(ext)s").absolutePath)

        attempt.clients?.let { client ->
            val extra = if (attempt.allowMissingPot) ";formats=missing_pot" else ""
            cmd.addOption("--extractor-args", "youtube:player_client=$client$extra")
        }

        // نمرّر مسار ffmpeg ووقت تشغيل JavaScript (qjs) لحل تحديات يوتيوب.
        if (attempt.needsFfmpeg && !ffmpegLocation.isNullOrBlank()) {
            cmd.addOption("--ffmpeg-location", ffmpegLocation)
        }
        if (!jsRuntime.isNullOrBlank()) {
            // اسم المشغّل عند yt-dlp هو "quickjs" (وليس qjs) — الاسم الخاطئ يُفشل الطلب كله.
            cmd.addOption("--js-runtimes", "quickjs:$jsRuntime")
        }

        when (request.kind) {
            MediaKind.AUDIO -> buildAudio(cmd, request, attempt)
            MediaKind.VIDEO -> buildVideo(cmd, request, attempt)
        }

        return cmd
    }

    /**
     * طلب جلب ترجمة فقط (بدون فيديو) — خطوة مستقلة بعد نجاح التحميل.
     *
     * فصل الترجمة عن أمر التحميل هو الضمان الأساسي: أي مشكلة في جلب/تحويل/
     * تضمين الترجمة لم تعد قادرة على إفشال الفيديو أو على جعل التطبيق يظن أن
     * ffmpeg معطوب (كان فشل `--embed-subs` يُصنَّف كفشل معالجة ويسقط الترجمة
     * بصمت أو يُعيد ملفًا ناقصًا).
     */
    fun subtitleRequest(
        url: String,
        outDir: File,
        lang: String,
        client: String? = null,
        ffmpegLocation: String? = null,
        jsRuntime: String? = null
    ): YoutubeDLRequest {
        val cmd = YoutubeDLRequest(url)
        cmd.addOption("--no-playlist")
        cmd.addOption("--no-cache-dir")
        cmd.addOption("--no-mtime")
        cmd.addOption("--newline")
        cmd.addOption("--socket-timeout", "15")
        cmd.addOption("--retries", "5")
        cmd.addOption("--skip-download")
        cmd.addOption("--write-subs")
        cmd.addOption("--write-auto-subs")
        cmd.addOption("--sub-langs", subtitlePattern(lang))
        cmd.addOption("--sub-format", "srt/vtt/best")
        cmd.addOption("--convert-subs", "srt")
        cmd.addOption("-o", File(outDir, "%(id)s.%(ext)s").absolutePath)
        client?.let { cmd.addOption("--extractor-args", "youtube:player_client=$it") }
        if (!ffmpegLocation.isNullOrBlank()) cmd.addOption("--ffmpeg-location", ffmpegLocation)
        if (!jsRuntime.isNullOrBlank()) cmd.addOption("--js-runtimes", "quickjs:$jsRuntime")
        return cmd
    }

    /**
     * نمط لغات الترجمة: اللغة نفسها وكل صيغها المشتقة (`ar`, `ar-orig`,
     * `en-ar`, `zh-Hans` …). القيم تعابير نمطية في yt-dlp.
     */
    fun subtitlePattern(lang: String): String =
        listOf(lang, "${lang}-.*", "${lang}_.*", ".*-${lang}", ".*_${lang}").joinToString(",")

    /** عملاء لجلب الترجمة فقط: الافتراضي ثم العملاء الذين يسمحون بصيغ بلا PO Token. */
    val SUBTITLE_CLIENTS: List<String?> = listOf(
        null,
        "android;formats=missing_pot",
        "web_safari;formats=missing_pot"
    )

    private fun buildAudio(
        cmd: YoutubeDLRequest,
        request: DownloadRequest,
        attempt: Attempt
    ) {
        if (attempt.needsFfmpeg) {
            cmd.addOption("-f", "ba/b")
            cmd.addOption("-x")
            cmd.addOption("--audio-format", "mp3")
            cmd.addOption(
                "--audio-quality",
                if (request.bitrateKbps > 0) "${request.bitrateKbps}K" else "0"
            )
            // اسم الأغنية والفنان داخل الملف + صورة الغلاف (mutagen مرفق بالمحرك).
            cmd.addOption("--embed-metadata")
            cmd.addOption("--add-metadata")
            cmd.addOption("--embed-thumbnail")
            cmd.addOption("--convert-thumbnails", "jpg")
        } else {
            // ملف صوتي جاهز (m4a عادة) بدون أي معالجة إطلاقًا — يعمل حتى لو تعطّل ffmpeg.
            cmd.addOption("-f", "ba[ext=m4a]/ba")
        }
    }

    private fun buildVideo(
        cmd: YoutubeDLRequest,
        request: DownloadRequest,
        attempt: Attempt
    ) {
        val height = request.height

        if (attempt.needsFfmpeg) {
            // الدقة أولًا، ثم تفضيل الترميز المناسب عبر -S.
            //
            // كان الشرط `[vcodec^=avc1]` قبل الدقة داخل أول بديل في السلسلة،
            // وH.264 على يوتيوب لا يتجاوز 1080 — فينجح 1080p دائمًا ويتوقف
            // yt-dlp عند أول بديل ناجح، فلا يُنزَّل 1440/2160 إطلاقًا ويبقى
            // حجم الملف نفسه مهما رفع المستخدم الجودة (مُثبت باختبار محدد
            // الصيغ في yt-dlp 2026.10.26).
            //
            // -S res          : أعلى دقة مسموحة ضمن السقف المطلوب.
            // -S vcodec:h264  : عند تساوي الدقة يُفضَّل H.264 (توافق أوسع).
            // -S vcodec:vp9   : ثم VP9 (أوسع من AV1 على الأجهزة الأقدم).
            val selector = if (height > 0) {
                "bv*[height<=$height]+ba[acodec^=mp4a]/" +
                    "bv*[height<=$height]+ba/b[height<=$height]/b"
            } else {
                "bv*+ba[acodec^=mp4a]/bv*+ba/b"
            }
            cmd.addOption("-f", selector)
            cmd.addOption("-S", "res,vcodec:h264,vcodec:vp9,fps")
            cmd.addOption("--merge-output-format", "mp4")
            // لا نعيد التغليف (remux) بعد الدمج: يوفر تمريرة كاملة على الملف.
            cmd.addOption("--embed-metadata")
        } else {
            // صيغة مدمجة واحدة (صوت+صورة في ملف): لا تحتاج دمجًا ولا ffmpeg.
            val selector = if (height > 0) {
                "b[ext=mp4][height<=$height]/b[height<=$height]/b"
            } else {
                "b[ext=mp4]/b"
            }
            cmd.addOption("-f", selector)
            cmd.addOption("-S", "res,fps")
        }
    }
}

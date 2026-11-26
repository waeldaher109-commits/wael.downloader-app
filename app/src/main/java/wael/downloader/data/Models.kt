package wael.downloader.data

/**
 * نوع الملف المطلوب تحميله: فيديو (mp4) أو صوت (mp3).
 */
enum class MediaKind {
    VIDEO,
    AUDIO;

    val label: String
        get() = if (this == VIDEO) "فيديو" else "صوت"

    val extension: String
        get() = if (this == VIDEO) "mp4" else "mp3"

    val mime: String
        get() = if (this == VIDEO) "video/mp4" else "audio/mpeg"
}

enum class JobStatus {
    QUEUED,
    PREPARING,
    DOWNLOADING,
    PROCESSING,
    PAUSED,
    COMPLETED,
    FAILED,
    CANCELED
}

/** عملية تحميل واحدة، تُعرض في شاشة التحميلات وفي الإشعار. */
data class DownloadJob(
    val id: String,
    val url: String,
    val title: String,
    val thumbnail: String?,
    val kind: MediaKind,
    val qualityLabel: String,
    val height: Int = 0,
    val bitrateKbps: Int = 0,
    val status: JobStatus = JobStatus.QUEUED,
    val progress: Float = 0f,
    val speed: String? = null,
    val etaSeconds: Long = -1L,
    val expectedSize: Long = 0L,
    val downloadedBytes: Long = 0L,
    val fileUri: String? = null,
    val fileName: String? = null,
    val error: String? = null,
    val errorRaw: String? = null,
    val subtitleLang: String? = null
) {
    val isActive: Boolean
        get() = status == JobStatus.QUEUED || status == JobStatus.PREPARING ||
            status == JobStatus.DOWNLOADING || status == JobStatus.PROCESSING

    val isPaused: Boolean
        get() = status == JobStatus.PAUSED

    val isFinished: Boolean
        get() = status == JobStatus.COMPLETED || status == JobStatus.FAILED ||
            status == JobStatus.CANCELED
}

/** طلب تحميل يُرسل إلى الخدمة. */
data class DownloadRequest(
    val id: String,
    val url: String,
    val title: String,
    val thumbnail: String?,
    val kind: MediaKind,
    val height: Int,
    val bitrateKbps: Int,
    val qualityLabel: String,
    val expectedSize: Long = 0L,
    val subtitleLang: String? = null
)

/** عنصر محفوظ في المكتبة. */
data class LibraryItem(
    val id: String,
    val title: String,
    val thumbnail: String?,
    val uri: String,
    val fileName: String,
    val kind: MediaKind,
    val qualityLabel: String,
    val sizeBytes: Long,
    val durationSeconds: Int,
    val addedAt: Long
)

/** نتيجة تحليل الرابط قبل التحميل. */
data class AnalyzedMedia(
    val url: String,
    val title: String,
    val thumbnail: String?,
    val durationSeconds: Int,
    val uploader: String?,
    val site: String?,
    val sizeBytes: Long = 0L
)

/** خيارات الجودة: القيمة 0 تعني "الأفضل المتاح". */
val VideoQualities: List<Pair<Int, String>> = listOf(
    0 to "الأفضل",
    2160 to "2160p · 4K",
    1440 to "1440p · 2K",
    1080 to "1080p · FHD",
    720 to "720p · HD",
    480 to "480p",
    360 to "360p"
)

val AudioQualities: List<Pair<Int, String>> = listOf(
    0 to "الأفضل",
    320 to "320 kbps",
    256 to "256 kbps",
    192 to "192 kbps",
    128 to "128 kbps"
)

fun videoQualityLabel(height: Int): String =
    VideoQualities.firstOrNull { it.first == height }?.second ?: "${height}p"

fun audioQualityLabel(kbps: Int): String =
    AudioQualities.firstOrNull { it.first == kbps }?.second ?: "$kbps kbps"


/** لغات الترجمة/الترجمة التلقائية للترجمة (رمز اللغة، اسم عربي، اسم إنجليزي). */
data class SubtitleLang(val code: String, val ar: String, val en: String)

val SubtitleLanguages: List<SubtitleLang> = listOf(
    SubtitleLang("ar", "العربية", "Arabic"),
    SubtitleLang("en", "الإنجليزية", "English"),
    SubtitleLang("tr", "التركية", "Turkish"),
    SubtitleLang("fr", "الفرنسية", "French"),
    SubtitleLang("es", "الإسبانية", "Spanish"),
    SubtitleLang("de", "الألمانية", "German"),
    SubtitleLang("it", "الإيطالية", "Italian"),
    SubtitleLang("pt", "البرتغالية", "Portuguese"),
    SubtitleLang("ru", "الروسية", "Russian"),
    SubtitleLang("hi", "الهندية", "Hindi"),
    SubtitleLang("ur", "الأردية", "Urdu"),
    SubtitleLang("id", "الإندونيسية", "Indonesian"),
    SubtitleLang("ms", "الملايو", "Malay"),
    SubtitleLang("ja", "اليابانية", "Japanese"),
    SubtitleLang("ko", "الكورية", "Korean"),
    SubtitleLang("zh-Hans", "الصينية (مبسطة)", "Chinese (Simplified)"),
    SubtitleLang("zh-Hant", "الصينية (تقليدية)", "Chinese (Traditional)"),
    SubtitleLang("nl", "الهولندية", "Dutch"),
    SubtitleLang("el", "اليونانية", "Greek"),
    SubtitleLang("pl", "البولندية", "Polish"),
    SubtitleLang("uk", "الأوكرانية", "Ukrainian"),
    SubtitleLang("ro", "الرومانية", "Romanian"),
    SubtitleLang("th", "التايلندية", "Thai"),
    SubtitleLang("vi", "الفيتنامية", "Vietnamese"),
    SubtitleLang("sv", "السويدية", "Swedish"),
    SubtitleLang("he", "العبرية", "Hebrew"),
    SubtitleLang("fa", "الفارسية", "Persian"),
    SubtitleLang("bn", "البنغالية", "Bengali"),
    SubtitleLang("ta", "التاميلية", "Tamil"),
    SubtitleLang("te", "التيلوغوية", "Telugu"),
    SubtitleLang("sw", "السواحيلية", "Swahili"),
    SubtitleLang("fil", "الفلبينية", "Filipino"),
    SubtitleLang("cs", "التشيكية", "Czech"),
    SubtitleLang("hu", "الهنغارية", "Hungarian"),
    SubtitleLang("no", "النرويجية", "Norwegian"),
    SubtitleLang("da", "الدنماركية", "Danish"),
    SubtitleLang("fi", "الفنلندية", "Finnish")
)

fun subtitleLangLabel(code: String?, arabicUi: Boolean): String {
    if (code == null) return ""
    val lang = SubtitleLanguages.firstOrNull { it.code == code } ?: return code
    return if (arabicUi) lang.ar else lang.en
}

package wael.downloader.util

import android.content.Context
import wael.downloader.R
import java.text.DecimalFormat

object Formatters {

    private val URL_REGEX = Regex("""https?://[^\s<>"']+""")

    /** يستخرج أول رابط من نص (قد يكون نص المشاركة من تطبيق آخر). */
    fun extractUrl(text: String?): String? {
        if (text.isNullOrBlank()) return null
        val match = URL_REGEX.find(text)?.value ?: return null
        return match.trim().trimEnd('.', ',', ')', ']', '"', '\'')
    }

    fun hostOf(url: String?): String? {
        if (url.isNullOrBlank()) return null
        return runCatching {
            java.net.URI(url).host?.removePrefix("www.")
        }.getOrNull()
    }

    fun formatDuration(seconds: Int): String {
        if (seconds <= 0) return ""
        val h = seconds / 3600
        val m = (seconds % 3600) / 60
        val s = seconds % 60
        return if (h > 0) {
            String.format("%d:%02d:%02d", h, m, s)
        } else {
            String.format("%d:%02d", m, s)
        }
    }

    fun formatBytes(context: Context, bytes: Long): String {
        if (bytes <= 0) return "—"
        val units = intArrayOf(R.string.unit_b, R.string.unit_kb, R.string.unit_mb, R.string.unit_gb)
        var value = bytes.toDouble()
        var index = 0
        while (value >= 1024 && index < units.lastIndex) {
            value /= 1024
            index++
        }
        val formatted = DecimalFormat("0.#").format(value)
        return "$formatted ${context.getString(units[index])}"
    }

    fun formatEta(context: Context, seconds: Long): String {
        if (seconds <= 0) return ""
        val m = seconds / 60
        val s = seconds % 60
        return if (m > 0) {
            context.getString(R.string.eta_min_sec, m, s)
        } else {
            context.getString(R.string.eta_sec, s)
        }
    }

    fun timeAgo(context: Context, timestamp: Long): String {
        val diff = System.currentTimeMillis() - timestamp
        val minutes = diff / 60_000
        val hours = diff / 3_600_000
        val days = diff / 86_400_000
        return when {
            minutes < 1 -> context.getString(R.string.time_now)
            minutes < 60 -> context.getString(R.string.time_minutes, minutes)
            hours < 24 -> context.getString(R.string.time_hours, hours)
            days == 1L -> context.getString(R.string.time_yesterday)
            days < 30 -> context.getString(R.string.time_days, days)
            else -> context.getString(R.string.time_months, days / 30)
        }
    }

    fun sanitizeFileName(title: String, maxLength: Int = 90): String {
        var name = title
            .replace(Regex("""[\\/:*?"<>|\n\r\t]"""), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (name.length > maxLength) name = name.substring(0, maxLength).trim()
        if (name.isBlank()) name = "wael_${System.currentTimeMillis()}"
        return name
    }

    /** يحوّل رسالة yt-dlp الطويلة إلى رسالة قصيرة مفهومة. */
    fun friendlyError(context: Context, raw: String?): String {
        val text = raw?.trim().orEmpty()
        if (text.isBlank()) return context.getString(R.string.err_generic)
        fun s(id: Int) = context.getString(id)
        val lower = text.lowercase()
        return when {
            lower.contains("unsupported url") -> s(R.string.err_unsupported)
            lower.contains("video unavailable") || lower.contains("not available") && lower.contains("video") ->
                s(R.string.err_unavailable)
            lower.contains("private video") -> s(R.string.err_private)
            lower.contains("sign in to confirm") || lower.contains("confirm you’re not a bot") ||
                lower.contains("confirm you're not a bot") -> s(R.string.err_bot_check)
            lower.contains("http error 429") || lower.contains("too many requests") -> s(R.string.err_403)
            lower.contains("403") || lower.contains("forbidden") -> s(R.string.err_403)
            lower.contains("404") || lower.contains("not found") && lower.contains("http") -> s(R.string.err_404)
            lower.contains("enospc") || lower.contains("no space left") -> s(R.string.err_no_space)
            lower.contains("unable to extract") || lower.contains("failed to extract") ||
                lower.contains("nsig") || lower.contains("signature") && lower.contains("extract") ->
                "${s(R.string.err_generic)} (extractor)"
            lower.contains("requested format is not available") ||
                lower.contains("requested format not available") ||
                lower.contains("no video formats") || lower.contains("no formats") ->
                "${s(R.string.err_generic)} (format)"
            lower.contains("ffmpeg") && !lower.contains("postprocessing:") ->
                s(R.string.convert_no_ffmpeg)
            lower.contains("postprocessing") || lower.contains("post-process") ->
                "${s(R.string.err_generic)} (postprocess)"
            lower.contains("timed out") || lower.contains("timeout") ||
                lower.contains("connection") && (lower.contains("reset") || lower.contains("refused") || lower.contains("failed")) ||
                lower.contains("network is unreachable") || lower.contains("name resolution") ->
                "${s(R.string.err_generic)} (network)"
            else -> text.lineSequence()
                .map { it.removePrefix("ERROR: ").trim() }
                .lastOrNull { it.isNotBlank() }
                ?.take(160)
                ?: s(R.string.err_generic)
        }
    }
}

package wael.downloader.util

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import wael.downloader.data.MediaKind
import java.io.File
import java.io.IOException

data class SavedMedia(
    val uri: Uri,
    val fileName: String,
    val sizeBytes: Long
)

/**
 * ينقل الملف النهائي من مجلد التطبيق المؤقت إلى مكتبة الوسائط،
 * فيظهر في تطبيقات الموسيقى والاستوديو مباشرة.
 */
object MediaSaver {

    /** مجلد الحفظ الظاهر في تطبيق الموسيقى/الاستوديو. */
    const val FOLDER = "Wael Downloader"

    fun save(
        context: Context,
        source: File,
        kind: MediaKind,
        displayName: String,
        mime: String
    ): SavedMedia {
        val resolver = context.contentResolver
        val isAudio = kind == MediaKind.AUDIO
        val modern = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q

        val collection = when {
            isAudio && modern -> MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            isAudio -> MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
            modern -> MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            else -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        }

        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            if (modern) {
                put(
                    MediaStore.MediaColumns.RELATIVE_PATH,
                    if (isAudio) "${Environment.DIRECTORY_MUSIC}/$FOLDER"
                    else "${Environment.DIRECTORY_MOVIES}/$FOLDER"
                )
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            } else {
                @Suppress("DEPRECATION")
                val base = Environment.getExternalStoragePublicDirectory(
                    if (isAudio) Environment.DIRECTORY_MUSIC else Environment.DIRECTORY_MOVIES
                )
                val dir = File(base, FOLDER).apply { mkdirs() }
                @Suppress("DEPRECATION")
                put(MediaStore.MediaColumns.DATA, File(dir, displayName).absolutePath)
            }
        }

        val uri = resolver.insert(collection, values)
            ?: throw IOException("تعذّر إنشاء الملف في مكتبة الجهاز")

        try {
            resolver.openOutputStream(uri)?.use { output ->
                source.inputStream().use { input -> input.copyTo(output, DEFAULT_BUFFER_SIZE) }
            } ?: throw IOException("تعذّر الكتابة في الملف النهائي")

            if (modern) {
                val complete = ContentValues().apply {
                    put(MediaStore.MediaColumns.IS_PENDING, 0)
                }
                resolver.update(uri, complete, null, null)
            }
        } catch (e: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            throw e
        }

        return SavedMedia(uri, displayName, source.length())
    }
}

package wael.downloader.data

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * سجل الملفات التي تم تحميلها، محفوظ في ملف JSON داخل التطبيق.
 */
object LibraryStore {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _items = MutableStateFlow<List<LibraryItem>>(emptyList())
    val items: StateFlow<List<LibraryItem>> = _items.asStateFlow()

    private var file: File? = null

    fun init(context: Context) {
        if (file != null) return
        val f = File(context.applicationContext.filesDir, "nova_library.json")
        file = f
        _items.value = read(f)
    }

    fun add(item: LibraryItem) {
        _items.value = listOf(item) + _items.value.filterNot { it.id == item.id }
        persist()
    }

    fun remove(context: Context, id: String) {
        val item = _items.value.firstOrNull { it.id == id }
        _items.value = _items.value.filterNot { it.id == id }
        persist()
        item?.let { removeFile(context, it) }
    }

    fun clearHistory(context: Context, deleteFiles: Boolean) {
        val old = _items.value
        _items.value = emptyList()
        persist()
        if (deleteFiles) old.forEach { removeFile(context, it) }
    }

    private fun removeFile(context: Context, item: LibraryItem) {
        scope.launch {
            runCatching { context.contentResolver.delete(Uri.parse(item.uri), null, null) }
        }
    }

    private fun read(f: File): List<LibraryItem> {
        if (!f.exists()) return emptyList()
        return runCatching {
            val array = JSONArray(f.readText())
            buildList {
                for (i in 0 until array.length()) {
                    val o = array.getJSONObject(i)
                    add(
                        LibraryItem(
                            id = o.optString("id"),
                            title = o.optString("title"),
                            thumbnail = o.optString("thumbnail").takeIf { it.isNotBlank() },
                            uri = o.optString("uri"),
                            fileName = o.optString("fileName"),
                            kind = if (o.optString("kind") == MediaKind.AUDIO.name) {
                                MediaKind.AUDIO
                            } else {
                                MediaKind.VIDEO
                            },
                            qualityLabel = o.optString("quality"),
                            sizeBytes = o.optLong("size"),
                            durationSeconds = o.optInt("duration"),
                            addedAt = o.optLong("addedAt")
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun persist() {
        val snapshot = _items.value
        scope.launch {
            runCatching {
                val array = JSONArray()
                snapshot.forEach { item ->
                    array.put(
                        JSONObject().apply {
                            put("id", item.id)
                            put("title", item.title)
                            put("thumbnail", item.thumbnail ?: "")
                            put("uri", item.uri)
                            put("fileName", item.fileName)
                            put("kind", item.kind.name)
                            put("quality", item.qualityLabel)
                            put("size", item.sizeBytes)
                            put("duration", item.durationSeconds)
                            put("addedAt", item.addedAt)
                        }
                    )
                }
                file?.writeText(array.toString())
            }
        }
    }
}

package wael.downloader.data

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * قناة بسيطة لإرسال رسائل من خدمة التحميل إلى الواجهة
 * (مثل "تم تحميل الأغنية") بدون الحاجة إلى ربط الخدمة.
 */
object AppEvents {

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val messages = _messages.asSharedFlow()

    fun send(message: String) {
        _messages.tryEmit(message)
    }
}

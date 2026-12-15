package dev.arnv.bluke.screencast

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicLong

data class ImageCastFrame(val bitmap: Bitmap, val id: Long)

class ImageCastFrameBus {
    private val counter = AtomicLong(0)
    private val mutableFrame = MutableStateFlow<ImageCastFrame?>(null)
    val frame = mutableFrame.asStateFlow()

    fun publish(bitmap: Bitmap) {
        mutableFrame.value = ImageCastFrame(bitmap, counter.incrementAndGet())
    }

    fun clear() {
        mutableFrame.value = null
    }
}

/** Browser web casting frames. */
typealias WebCastFrame = ImageCastFrame
val WebCastFrameBus = ImageCastFrameBus()

/** Computer server (pc-server) image frames. */
val PcCastFrameBus = ImageCastFrameBus()

object ImageFrameDecoder {
    private const val TAG = "ImageFrameDecoder"

    fun decode(data: ByteArray): Bitmap? {
        if (data.isEmpty()) return null
        return try {
            val options = BitmapFactory.Options().apply {
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            BitmapFactory.decodeByteArray(data, 0, data.size, options)
        } catch (error: Exception) {
            Log.w(TAG, "Unable to decode image frame", error)
            null
        }
    }
}

package dev.arnv.bluke.screencast

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Binary WebSocket message format for the browser-to-Android web cast link.
 *
 * Every message starts with a 4-byte big-endian body length, then a 1-byte type.
 * Video body: format(1), flags(1), reserved(2), timestampUs(8), dataLength(4), image data.
 * Audio body: sampleRate(4), channels(4), bitDepth(4), timestampUs(8), dataLength(4), PCM data.
 * Image data is JPEG or WebP. Audio data is 16-bit PCM.
 */
object WebCastProtocol {
    const val DEFAULT_HTTPS_PORT = 8092
    const val MAX_MESSAGE_SIZE = 8 * 1024 * 1024

    const val MSG_VIDEO = 1
    const val MSG_AUDIO = 2

    const val VIDEO_FORMAT_JPEG = 1
    const val VIDEO_FORMAT_WEBP = 2

    const val VIDEO_HEADER_SIZE = 16
    const val AUDIO_HEADER_SIZE = 24

    sealed interface ClientMessage

    data class VideoFrame(
        val format: Int,
        val timestampUs: Long,
        val data: ByteArray,
    ) : ClientMessage

    data class AudioFrame(
        val format: ScreenCastAudioFormat,
        val timestampUs: Long,
        val data: ByteArray,
    ) : ClientMessage

    fun parse(data: ByteArray): ClientMessage? {
        if (data.size < 5) return null
        val buffer = ByteBuffer.wrap(data).order(ByteOrder.BIG_ENDIAN)
        val bodyLength = buffer.int
        if (bodyLength < 1 || bodyLength > MAX_MESSAGE_SIZE) return null
        if (bodyLength > data.size - 4) return null
        val type = buffer.get().toInt() and 0xff
        return when (type) {
            MSG_VIDEO -> {
                if (bodyLength < 1 + VIDEO_HEADER_SIZE) return null
                val format = buffer.get().toInt() and 0xff
                buffer.get() // flags
                buffer.short // reserved
                val timestampUs = buffer.long
                val dataLength = buffer.int
                if (dataLength <= 0 || dataLength > MAX_MESSAGE_SIZE - 4 - 1 - VIDEO_HEADER_SIZE) return null
                if (bodyLength < 1 + VIDEO_HEADER_SIZE + dataLength) return null
                if (dataLength > data.size - 4 - 1 - VIDEO_HEADER_SIZE) return null
                val bytes = ByteArray(dataLength)
                buffer.get(bytes)
                VideoFrame(format, timestampUs, bytes)
            }
            MSG_AUDIO -> {
                if (bodyLength < 1 + AUDIO_HEADER_SIZE) return null
                val sampleRate = buffer.int
                val channels = buffer.int
                val bitDepth = buffer.int
                val timestampUs = buffer.long
                val dataLength = buffer.int
                if (sampleRate <= 0 || sampleRate > 192_000) return null
                if (channels <= 0 || channels > 8) return null
                if (bitDepth <= 0 || bitDepth > 64) return null
                if (dataLength <= 0 || dataLength > MAX_MESSAGE_SIZE - 4 - 1 - AUDIO_HEADER_SIZE) return null
                if (bodyLength < 1 + AUDIO_HEADER_SIZE + dataLength) return null
                if (dataLength > data.size - 4 - 1 - AUDIO_HEADER_SIZE) return null
                val bytes = ByteArray(dataLength)
                buffer.get(bytes)
                AudioFrame(
                    format = ScreenCastAudioFormat(sampleRate, channels, bitDepth),
                    timestampUs = timestampUs,
                    data = bytes,
                )
            }
            else -> null
        }
    }

    /** Builds a video message sent from the Android sender to the receiver page. */
    fun buildVideoMessage(data: ByteArray, timestampUs: Long, format: Int = VIDEO_FORMAT_JPEG): ByteArray {
        val bodyLength = 1 + VIDEO_HEADER_SIZE + data.size
        val buffer = ByteBuffer.allocate(4 + bodyLength).order(ByteOrder.BIG_ENDIAN)
        buffer.putInt(bodyLength)
        buffer.put(MSG_VIDEO.toByte())
        buffer.put(format.toByte())
        buffer.put(0)
        buffer.putShort(0)
        buffer.putLong(timestampUs)
        buffer.putInt(data.size)
        buffer.put(data)
        return buffer.array()
    }

    /** Builds an audio message sent from the Android sender to the receiver page. */
    fun buildAudioMessage(format: ScreenCastAudioFormat, timestampUs: Long, data: ByteArray): ByteArray {
        val bodyLength = 1 + AUDIO_HEADER_SIZE + data.size
        val buffer = ByteBuffer.allocate(4 + bodyLength).order(ByteOrder.BIG_ENDIAN)
        buffer.putInt(bodyLength)
        buffer.put(MSG_AUDIO.toByte())
        buffer.putInt(format.sampleRate)
        buffer.putInt(format.channelCount)
        buffer.putInt(format.bitDepth)
        buffer.putLong(timestampUs)
        buffer.putInt(data.size)
        buffer.put(data)
        return buffer.array()
    }
}

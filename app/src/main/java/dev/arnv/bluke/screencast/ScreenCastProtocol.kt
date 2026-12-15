package dev.arnv.bluke.screencast

import java.io.DataInputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Handshake/config packet sent once when a receiver connects. */
data class ScreenCastStreamConfig(
    val width: Int,
    val height: Int,
    val fps: Int,
    val orientation: Int,
    val videoCodec: Int = ScreenCastProtocol.VIDEO_CODEC_H264,
    val audioCodec: Int = ScreenCastProtocol.AUDIO_CODEC_NONE,
    val audioSampleRate: Int = 0,
    val audioChannels: Int = 0,
) {
    val isPortrait: Boolean get() = orientation == ScreenCastProtocol.ORIENTATION_PORTRAIT
}

data class ScreenCastParameterSets(val sps: ByteArray, val pps: ByteArray)

data class ScreenCastPacket(
    val type: Int,
    val flags: Int,
    val timestampUs: Long,
    val data: ByteArray,
)

data class ScreenCastAudioFormat(
    val sampleRate: Int,
    val channelCount: Int,
    val bitDepth: Int,
)

data class ScreenCastAudioFrame(
    val format: ScreenCastAudioFormat,
    val timestampUs: Long,
    val data: ByteArray,
)

/**
 * TCP casting protocol shared by the sender and receiver.
 *
 * Handshake (32 bytes, big-endian):
 * magic "BLK2", version, video codec, orientation, audio codec,
 * width, height, fps, audio sample rate, audio channels, reserved.
 *
 * Packet: 4-byte body length, 1-byte frame type, 1-byte flags,
 * 8-byte timestamp in microseconds, then payload bytes.
 * Video/config payloads are H.264 Annex-B data. Audio and control
 * frame types are reserved and are skipped by this version.
 */
object ScreenCastProtocol {
    const val DEFAULT_PORT = 7890
    const val VERSION = 1
    const val HANDSHAKE_SIZE = 32
    const val PACKET_HEADER_SIZE = 14
    const val MAX_PACKET_SIZE = 8 * 1024 * 1024
    const val MAX_DIMENSION = 8192

    // Video codec identifiers.
    const val VIDEO_CODEC_H264 = 1
    const val VIDEO_CODEC_IMAGE_JPEG = 2
    const val VIDEO_CODEC_IMAGE_WEBP = 3

    fun isImageVideoCodec(codec: Int): Boolean =
        codec == VIDEO_CODEC_IMAGE_JPEG || codec == VIDEO_CODEC_IMAGE_WEBP

    // Orientation identifiers.
    const val ORIENTATION_PORTRAIT = 0
    const val ORIENTATION_LANDSCAPE = 1

    // Audio codec identifiers.
    const val AUDIO_CODEC_NONE = 0
    const val AUDIO_CODEC_AAC = 1
    const val AUDIO_CODEC_PCM = 2

    // Frame types.
    const val FRAME_VIDEO = 1
    const val FRAME_CONFIG = 2
    const val FRAME_AUDIO = 3
    const val FRAME_CONTROL = 4
    const val FRAME_HEARTBEAT = 5

    // Packet flags.
    const val FLAG_KEY_FRAME = 1
    const val FLAG_CODEC_CONFIG = 2
    const val FLAG_END_OF_STREAM = 4

    // Control frame commands.
    const val CONTROL_AUDIO_ON = 1
    const val CONTROL_AUDIO_OFF = 2

    // Audio frame payload header: sample rate, channels, bit depth, timestamp, data length.
    const val AUDIO_FRAME_HEADER_SIZE = 24

    private val MAGIC = byteArrayOf('B'.code.toByte(), 'L'.code.toByte(), 'K'.code.toByte(), '2'.code.toByte())

    fun buildHandshake(config: ScreenCastStreamConfig): ByteArray =
        ByteBuffer.allocate(HANDSHAKE_SIZE).order(ByteOrder.BIG_ENDIAN)
            .put(MAGIC)
            .put(VERSION.toByte())
            .put(config.videoCodec.coerceIn(0, 255).toByte())
            .put(config.orientation.coerceIn(0, 255).toByte())
            .put(config.audioCodec.coerceIn(0, 255).toByte())
            .putInt(config.width)
            .putInt(config.height)
            .putInt(config.fps)
            .putInt(config.audioSampleRate)
            .putInt(config.audioChannels)
            .putInt(0)
            .array()

    @Throws(IOException::class)
    fun readHandshake(input: InputStream): ScreenCastStreamConfig {
        val bytes = ByteArray(HANDSHAKE_SIZE)
        DataInputStream(input).readFully(bytes)
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
        val magic = ByteArray(4)
        buffer.get(magic)
        if (!magic.contentEquals(MAGIC)) throw IOException("Invalid stream magic")
        val version = buffer.get().toInt() and 0xff
        if (version != VERSION) throw IOException("Unsupported protocol version: $version")
        val videoCodec = buffer.get().toInt() and 0xff
        val orientation = buffer.get().toInt() and 0xff
        val audioCodec = buffer.get().toInt() and 0xff
        val width = buffer.int
        val height = buffer.int
        val fps = buffer.int
        val audioSampleRate = buffer.int
        val audioChannels = buffer.int
        buffer.int // reserved
        if (width <= 0 || height <= 0 || width > MAX_DIMENSION || height > MAX_DIMENSION) {
            throw IOException("Invalid stream dimensions: ${width}x$height")
        }
        if (fps <= 0 || fps > 240) throw IOException("Invalid stream frame rate: $fps")
        return ScreenCastStreamConfig(
            width = width,
            height = height,
            fps = fps,
            orientation = orientation,
            videoCodec = videoCodec,
            audioCodec = audioCodec,
            audioSampleRate = audioSampleRate,
            audioChannels = audioChannels,
        )
    }

    @Throws(IOException::class)
    fun writePacket(
        output: OutputStream,
        type: Int,
        flags: Int,
        timestampUs: Long,
        data: ByteArray,
        offset: Int = 0,
        length: Int = data.size - offset,
    ) {
        if (length < 0 || length > MAX_PACKET_SIZE) throw IOException("Packet too large")
        val prefix = ByteBuffer.allocate(PACKET_HEADER_SIZE).order(ByteOrder.BIG_ENDIAN)
            .putInt(10 + length)
            .put(type.toByte())
            .put(flags.toByte())
            .putLong(timestampUs)
            .array()
        output.write(prefix)
        if (length > 0) output.write(data, offset, length)
        output.flush()
    }

    /** Returns null when the stream ends cleanly at a packet boundary. */
    @Throws(IOException::class)
    fun readPacket(input: DataInputStream): ScreenCastPacket? {
        val bodyLength = try {
            input.readInt()
        } catch (_: EOFException) {
            return null
        }
        if (bodyLength < 10 || bodyLength > MAX_PACKET_SIZE + 10) {
            throw IOException("Invalid packet length: $bodyLength")
        }
        val type = input.readUnsignedByte()
        val flags = input.readUnsignedByte()
        val timestampUs = input.readLong()
        val data = ByteArray(bodyLength - 10)
        input.readFully(data)
        return ScreenCastPacket(type, flags, timestampUs, data)
    }

    /**
     * Writes an audio packet. The payload starts with the audio frame header:
     * sample rate (4), channels (4), bit depth (4), timestamp (8), data length (4),
     * then [length] bytes of PCM data.
     */
    @Throws(IOException::class)
    fun writeAudioFrame(
        output: OutputStream,
        format: ScreenCastAudioFormat,
        timestampUs: Long,
        data: ByteArray,
        offset: Int = 0,
        length: Int = data.size - offset,
    ) {
        if (length < 0 || AUDIO_FRAME_HEADER_SIZE + length > MAX_PACKET_SIZE) {
            throw IOException("Audio packet too large")
        }
        val payload = ByteBuffer.allocate(AUDIO_FRAME_HEADER_SIZE + length)
            .order(ByteOrder.BIG_ENDIAN)
            .putInt(format.sampleRate)
            .putInt(format.channelCount)
            .putInt(format.bitDepth)
            .putLong(timestampUs)
            .putInt(length)
            .array()
        System.arraycopy(data, offset, payload, AUDIO_FRAME_HEADER_SIZE, length)
        writePacket(output, FRAME_AUDIO, 0, timestampUs, payload)
    }

    /** Parses an audio frame packet. Returns null when the header or data is invalid. */
    fun parseAudioFrame(packet: ScreenCastPacket): ScreenCastAudioFrame? {
        if (packet.type != FRAME_AUDIO || packet.data.size < AUDIO_FRAME_HEADER_SIZE) return null
        val buffer = ByteBuffer.wrap(packet.data).order(ByteOrder.BIG_ENDIAN)
        val sampleRate = buffer.int
        val channelCount = buffer.int
        val bitDepth = buffer.int
        val timestampUs = buffer.long
        val dataLength = buffer.int
        if (sampleRate <= 0 || sampleRate > 192_000) return null
        if (channelCount <= 0 || channelCount > 8) return null
        if (bitDepth <= 0 || bitDepth > 64) return null
        if (dataLength < 0 || AUDIO_FRAME_HEADER_SIZE + dataLength > packet.data.size) return null
        val data = packet.data.copyOfRange(AUDIO_FRAME_HEADER_SIZE, AUDIO_FRAME_HEADER_SIZE + dataLength)
        return ScreenCastAudioFrame(
            format = ScreenCastAudioFormat(sampleRate, channelCount, bitDepth),
            timestampUs = if (timestampUs > 0) timestampUs else packet.timestampUs,
            data = data,
        )
    }

    fun buildAudioControl(command: Int): ByteArray = byteArrayOf(command.toByte())

    fun parseAudioControl(packet: ScreenCastPacket): Int? {
        if (packet.type != FRAME_CONTROL || packet.data.isEmpty()) return null
        return packet.data[0].toInt() and 0xff
    }

    fun ensureAnnexB(data: ByteArray): ByteArray {
        if (hasStartCode(data, 0)) return data
        val out = ByteArray(data.size + 4)
        out[3] = 1
        System.arraycopy(data, 0, out, 4, data.size)
        return out
    }

    /** Extracts Annex-B SPS and PPS NAL units (including start codes). */
    fun parseParameterSets(data: ByteArray): ScreenCastParameterSets? {
        val sps = findNalUnit(data, NAL_TYPE_SPS) ?: return null
        val pps = findNalUnit(data, NAL_TYPE_PPS) ?: return null
        return ScreenCastParameterSets(sps, pps)
    }

    private fun findNalUnit(data: ByteArray, targetType: Int): ByteArray? {
        var index = 0
        var unitStart = -1
        while (index + 2 < data.size) {
            val startCodeLength = startCodeLengthAt(data, index)
            if (startCodeLength > 0) {
                if (unitStart >= 0) {
                    val nalStart = unitStart
                    if (nalType(data, nalStart) == targetType) {
                        return data.copyOfRange(nalStart, index)
                    }
                }
                unitStart = index
                index += startCodeLength
            } else {
                index++
            }
        }
        if (unitStart >= 0 && nalType(data, unitStart) == targetType) {
            return data.copyOfRange(unitStart, data.size)
        }
        if (unitStart < 0 && data.isNotEmpty()) {
            val type = data[0].toInt() and 0x1f
            if (type == targetType) {
                val out = ByteArray(data.size + 4)
                out[3] = 1
                System.arraycopy(data, 0, out, 4, data.size)
                return out
            }
        }
        return null
    }

    private fun nalType(data: ByteArray, startCodeIndex: Int): Int {
        val headerIndex = startCodeIndex + startCodeLengthAt(data, startCodeIndex)
        if (headerIndex >= data.size) return -1
        return data[headerIndex].toInt() and 0x1f
    }

    private fun startCodeLengthAt(data: ByteArray, index: Int): Int {
        if (index + 3 < data.size &&
            data[index] == 0.toByte() && data[index + 1] == 0.toByte() &&
            data[index + 2] == 0.toByte() && data[index + 3] == 1.toByte()
        ) return 4
        if (index + 2 < data.size &&
            data[index] == 0.toByte() && data[index + 1] == 0.toByte() && data[index + 2] == 1.toByte()
        ) return 3
        return 0
    }

    private fun hasStartCode(data: ByteArray, index: Int): Boolean = startCodeLengthAt(data, index) > 0

    private const val NAL_TYPE_SPS = 7
    private const val NAL_TYPE_PPS = 8
}

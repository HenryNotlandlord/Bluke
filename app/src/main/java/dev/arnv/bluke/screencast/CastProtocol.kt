package dev.arnv.bluke.screencast

import java.io.DataInputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

data class CastStreamHeader(val width: Int, val height: Int, val rotation: Int)

data class CastParameterSets(val sps: ByteArray, val pps: ByteArray)

/**
 * Minimal TCP protocol shared by the phone/tablet sender and receiver.
 *
 * Stream header: 4-byte magic "BLK1", width, height, rotation (big-endian ints).
 * Each packet: 4-byte length (flags byte + payload), 1-byte flags, payload bytes.
 * The payload is H.264 Annex-B data.
 */
object CastProtocol {
    const val DEFAULT_PORT = 7890
    const val HEADER_SIZE = 16
    const val PACKET_HEADER_SIZE = 5
    const val FLAG_CONFIG = 1
    const val FLAG_KEY_FRAME = 2
    const val FLAG_KEEP_ALIVE = 4
    const val MAX_PACKET_SIZE = 8 * 1024 * 1024
    const val MAX_DIMENSION = 8192

    private val MAGIC = byteArrayOf('B'.code.toByte(), 'L'.code.toByte(), 'K'.code.toByte(), '1'.code.toByte())

    fun buildHeader(width: Int, height: Int, rotation: Int = 0): ByteArray =
        ByteBuffer.allocate(HEADER_SIZE).order(ByteOrder.BIG_ENDIAN)
            .put(MAGIC)
            .putInt(width)
            .putInt(height)
            .putInt(rotation)
            .array()

    @Throws(IOException::class)
    fun readHeader(input: InputStream): CastStreamHeader {
        val bytes = ByteArray(HEADER_SIZE)
        DataInputStream(input).readFully(bytes)
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
        val magic = ByteArray(4)
        buffer.get(magic)
        if (!magic.contentEquals(MAGIC)) throw IOException("Invalid stream magic")
        val width = buffer.int
        val height = buffer.int
        val rotation = buffer.int
        if (width <= 0 || height <= 0 || width > MAX_DIMENSION || height > MAX_DIMENSION) {
            throw IOException("Invalid stream dimensions: ${width}x$height")
        }
        return CastStreamHeader(width, height, rotation)
    }

    @Throws(IOException::class)
    fun writePacket(
        output: OutputStream,
        flags: Int,
        data: ByteArray,
        offset: Int = 0,
        length: Int = data.size - offset,
    ) {
        if (length < 0 || length > MAX_PACKET_SIZE - 1) throw IOException("Packet too large")
        val prefix = ByteBuffer.allocate(PACKET_HEADER_SIZE).order(ByteOrder.BIG_ENDIAN)
            .putInt(length + 1)
            .put(flags.toByte())
            .array()
        output.write(prefix)
        output.write(data, offset, length)
        output.flush()
    }

    /** Returns null when the stream ends cleanly at a packet boundary. */
    @Throws(IOException::class)
    fun readPacket(input: DataInputStream): CastPacket? {
        val length = try {
            input.readInt()
        } catch (_: EOFException) {
            return null
        }
        if (length < 1 || length > MAX_PACKET_SIZE) throw IOException("Invalid packet length: $length")
        val flags = input.readUnsignedByte()
        val data = ByteArray(length - 1)
        input.readFully(data)
        return CastPacket(flags, data)
    }

    data class CastPacket(val flags: Int, val data: ByteArray)

    fun ensureAnnexB(data: ByteArray): ByteArray {
        if (hasStartCode(data, 0)) return data
        val out = ByteArray(data.size + 4)
        out[3] = 1
        System.arraycopy(data, 0, out, 4, data.size)
        return out
    }

    /** Extracts Annex-B SPS and PPS NAL units (including start codes). */
    fun parseParameterSets(data: ByteArray): CastParameterSets? {
        val sps = findNalUnit(data, NAL_TYPE_SPS) ?: return null
        val pps = findNalUnit(data, NAL_TYPE_PPS) ?: return null
        return CastParameterSets(sps, pps)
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

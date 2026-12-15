package dev.arnv.bluke.screencast

import android.content.Context
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.projection.MediaProjection
import android.os.Bundle
import android.util.DisplayMetrics
import android.util.Log
import android.view.Surface
import android.view.WindowManager
import dev.arnv.bluke.R
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket

/**
 * Encodes the screen with MediaCodec (H.264) and streams it over TCP to a receiver.
 * The socket listens on [port] and accepts one receiver at a time; a new receiver replaces the old one.
 */
class ScreenCastSender(
    private val context: Context,
    private val projection: MediaProjection,
    private val qualityIndex: Int,
    private val frameRateIndex: Int,
    private val portrait: Boolean,
    private val port: Int,
    private val listener: Listener,
) {
    interface Listener {
        fun onListening()
        fun onClientConnected(connected: Boolean)
        fun onError(message: String)
    }

    @Volatile
    private var running = false
    private val writeLock = Any()
    private var clientSocket: Socket? = null
    private var clientOutput: OutputStream? = null
    private var clientConfigSent = false
    private var waitingForKeyFrame = true

    @Volatile
    private var configBytes: ByteArray? = null
    private var handshakeBytes: ByteArray = ByteArray(0)

    private var serverSocket: ServerSocket? = null
    private var acceptThread: Thread? = null
    private var encodeThread: Thread? = null
    private var keepAliveThread: Thread? = null
    private var encoder: MediaCodec? = null
    private var inputSurface: Surface? = null
    private var virtualDisplay: VirtualDisplay? = null

    fun start() {
        if (running) return
        running = true
        try {
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            val display = context.getSystemService(WindowManager::class.java)?.defaultDisplay
            if (display != null) display.getRealMetrics(metrics) else metrics.setTo(context.resources.displayMetrics)
            val sourceWidth = if (metrics.widthPixels > 0) metrics.widthPixels else 1080
            val sourceHeight = if (metrics.heightPixels > 0) metrics.heightPixels else 1920
            // The phone/tablet switch controls the sent resolution orientation.
            val sourceIsPortrait = sourceWidth <= sourceHeight
            val targetWidth = if (portrait == sourceIsPortrait) sourceWidth else sourceHeight
            val targetHeight = if (portrait == sourceIsPortrait) sourceHeight else sourceWidth
            val config = CastEncoderConfig.build(targetWidth, targetHeight, qualityIndex, frameRateIndex)
            val orientation = if (config.width <= config.height) {
                ScreenCastProtocol.ORIENTATION_PORTRAIT
            } else {
                ScreenCastProtocol.ORIENTATION_LANDSCAPE
            }

            val format = MediaFormat.createVideoFormat(MIME_TYPE, config.width, config.height).apply {
                setInteger(
                    MediaFormat.KEY_COLOR_FORMAT,
                    MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface,
                )
                setInteger(MediaFormat.KEY_BIT_RATE, config.bitrate)
                setInteger(MediaFormat.KEY_FRAME_RATE, config.frameRate)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, CastEncoderConfig.iFrameIntervalSeconds(config))
                setInteger(MediaFormat.KEY_BITRATE_MODE, MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR)
            }

            val codec = MediaCodec.createEncoderByType(MIME_TYPE)
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            val surface = codec.createInputSurface()
            codec.start()
            encoder = codec
            inputSurface = surface
            handshakeBytes = ScreenCastProtocol.buildHandshake(
                ScreenCastStreamConfig(
                    width = config.width,
                    height = config.height,
                    fps = config.frameRate,
                    orientation = orientation,
                ),
            )

            virtualDisplay = projection.createVirtualDisplay(
                "BlukeScreenCast",
                config.width,
                config.height,
                metrics.densityDpi.coerceAtLeast(DisplayMetrics.DENSITY_MEDIUM),
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                surface,
                null,
                null,
            )

            if (!startServer()) {
                stopInternal()
                return
            }

            encodeThread = Thread({ drainEncoder(codec) }, "BlukeCastEncoder").apply { start() }
            keepAliveThread = Thread({ keepAliveLoop() }, "BlukeCastKeepAlive").apply { start() }
        } catch (error: Exception) {
            Log.e(TAG, "Unable to start H.264 screen encoder", error)
            stopInternal()
            listener.onError(context.getString(R.string.screen_cast_encoder_unavailable))
        }
    }

    private fun startServer(): Boolean {
        return try {
            val server = ServerSocket()
            server.reuseAddress = true
            server.bind(InetSocketAddress(port))
            serverSocket = server
            listener.onListening()
            acceptThread = Thread({ acceptLoop(server) }, "BlukeCastServer").apply { start() }
            true
        } catch (error: Exception) {
            Log.e(TAG, "Unable to listen on port $port", error)
            listener.onError(context.getString(R.string.screen_cast_port_unavailable, port))
            false
        }
    }

    private fun acceptLoop(server: ServerSocket) {
        while (running) {
            val socket = try {
                server.accept()
            } catch (error: Exception) {
                if (running) Log.w(TAG, "Cast server accept failed", error)
                break
            }
            val accepted = try {
                socket.tcpNoDelay = true
                try {
                    socket.sendBufferSize = 1024 * 1024
                } catch (_: Exception) {
                }
                val out = BufferedOutputStream(socket.getOutputStream(), 512 * 1024)
                synchronized(writeLock) {
                    closeClientLocked()
                    clientSocket = socket
                    clientOutput = out
                    clientConfigSent = false
                    waitingForKeyFrame = true
                    out.write(handshakeBytes)
                    val config = configBytes
                    if (config != null) {
                        ScreenCastProtocol.writePacket(
                            out,
                            ScreenCastProtocol.FRAME_CONFIG,
                            ScreenCastProtocol.FLAG_CODEC_CONFIG,
                            0L,
                            config,
                        )
                        out.flush()
                        clientConfigSent = true
                    }
                }
                true
            } catch (error: Exception) {
                Log.w(TAG, "Unable to attach cast receiver", error)
                synchronized(writeLock) {
                    if (clientSocket === socket) closeClientLocked()
                }
                try {
                    socket.close()
                } catch (_: Exception) {
                }
                false
            }
            if (accepted) {
                listener.onClientConnected(true)
                requestKeyFrame()
            }
        }
    }

    private fun drainEncoder(codec: MediaCodec) {
        val info = MediaCodec.BufferInfo()
        try {
            while (running) {
                val outputIndex = try {
                    codec.dequeueOutputBuffer(info, DEQUEUE_TIMEOUT_US)
                } catch (error: IllegalStateException) {
                    if (running) Log.w(TAG, "Encoder stopped unexpectedly", error)
                    break
                }
                when {
                    outputIndex == MediaCodec.INFO_TRY_AGAIN_LATER -> Unit
                    outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val config = readCodecConfig(codec.outputFormat)
                        if (config != null && config.isNotEmpty()) updateConfig(config)
                        if (configBytes != null && clientPendingKeyFrame()) requestKeyFrame()
                    }
                    outputIndex >= 0 -> {
                        try {
                            if (info.size > 0) {
                                val buffer = codec.getOutputBuffer(outputIndex)
                                if (buffer != null) {
                                    buffer.position(info.offset)
                                    buffer.limit(info.offset + info.size)
                                    val data = ByteArray(info.size)
                                    buffer.get(data)
                                    if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) {
                                        val existing = configBytes
                                        if (existing == null || !existing.contentEquals(data)) updateConfig(data)
                                    } else {
                                        val flags = if (info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME != 0) {
                                            ScreenCastProtocol.FLAG_KEY_FRAME
                                        } else {
                                            0
                                        }
                                        sendFrame(flags, data, info.presentationTimeUs)
                                    }
                                }
                            }
                            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                        } finally {
                            try {
                                codec.releaseOutputBuffer(outputIndex, false)
                            } catch (_: Exception) {
                            }
                        }
                    }
                }
            }
        } catch (error: Exception) {
            if (running) {
                Log.e(TAG, "Encoder loop failed", error)
                listener.onError(context.getString(R.string.screen_cast_encoder_unavailable))
            }
        }
    }

    private fun readCodecConfig(format: MediaFormat): ByteArray? {
        val csd0 = format.getByteBuffer("csd-0")
        val csd1 = format.getByteBuffer("csd-1")
        if (csd0 == null && csd1 == null) return null
        val out = ByteArrayOutputStream()
        fun append(buffer: java.nio.ByteBuffer?) {
            if (buffer == null) return
            val duplicate = buffer.duplicate()
            val bytes = ByteArray(duplicate.remaining())
            duplicate.get(bytes)
            if (bytes.isNotEmpty()) out.write(ScreenCastProtocol.ensureAnnexB(bytes))
        }
        append(csd0)
        append(csd1)
        return out.toByteArray().takeIf { it.isNotEmpty() }
    }

    private fun updateConfig(config: ByteArray) {
        var lostConnection = false
        synchronized(writeLock) {
            configBytes = config
            clientConfigSent = false
            val out = clientOutput
            if (out != null && clientSocket != null) {
                try {
                    ScreenCastProtocol.writePacket(
                        out,
                        ScreenCastProtocol.FRAME_CONFIG,
                        ScreenCastProtocol.FLAG_CODEC_CONFIG,
                        0L,
                        config,
                    )
                    out.flush()
                    clientConfigSent = true
                } catch (error: IOException) {
                    Log.w(TAG, "Unable to send codec config", error)
                    closeClientLocked()
                    lostConnection = true
                }
            }
        }
        if (lostConnection) listener.onClientConnected(false)
    }

    private fun sendFrame(flags: Int, data: ByteArray, timestampUs: Long) {
        if (data.isEmpty()) return
        var lostConnection = false
        synchronized(writeLock) {
            val out = clientOutput ?: return
            if (!clientConfigSent) {
                val config = configBytes ?: return
                try {
                    ScreenCastProtocol.writePacket(
                        out,
                        ScreenCastProtocol.FRAME_CONFIG,
                        ScreenCastProtocol.FLAG_CODEC_CONFIG,
                        0L,
                        config,
                    )
                    out.flush()
                    clientConfigSent = true
                } catch (error: IOException) {
                    Log.w(TAG, "Unable to send codec config", error)
                    closeClientLocked()
                    lostConnection = true
                }
            }
            if (!lostConnection) {
                if (waitingForKeyFrame && flags and ScreenCastProtocol.FLAG_KEY_FRAME == 0) {
                    return@synchronized
                }
                try {
                    ScreenCastProtocol.writePacket(
                        out,
                        ScreenCastProtocol.FRAME_VIDEO,
                        flags,
                        timestampUs,
                        data,
                    )
                    out.flush()
                    if (flags and ScreenCastProtocol.FLAG_KEY_FRAME != 0) waitingForKeyFrame = false
                } catch (error: IOException) {
                    Log.w(TAG, "Unable to send video frame", error)
                    closeClientLocked()
                    lostConnection = true
                }
            }
        }
        if (lostConnection) listener.onClientConnected(false)
    }

    private fun keepAliveLoop() {
        val empty = ByteArray(0)
        while (running) {
            try {
                Thread.sleep(KEEP_ALIVE_INTERVAL_MS)
            } catch (_: InterruptedException) {
                break
            }
            if (!running) break
            var lostConnection = false
            synchronized(writeLock) {
                val out = clientOutput ?: return@synchronized
                try {
                    ScreenCastProtocol.writePacket(
                        out,
                        ScreenCastProtocol.FRAME_HEARTBEAT,
                        0,
                        System.nanoTime() / 1000,
                        empty,
                    )
                    out.flush()
                } catch (error: IOException) {
                    Log.w(TAG, "Unable to send keep-alive", error)
                    closeClientLocked()
                    lostConnection = true
                }
            }
            if (lostConnection) listener.onClientConnected(false)
        }
    }

    private fun clientPendingKeyFrame(): Boolean = synchronized(writeLock) {
        clientOutput != null && waitingForKeyFrame
    }

    private fun requestKeyFrame() {
        try {
            val params = Bundle().apply {
                putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0)
            }
            encoder?.setParameters(params)
        } catch (error: Exception) {
            Log.w(TAG, "Unable to request key frame", error)
        }
    }

    private fun closeClientLocked() {
        val socket = clientSocket
        clientSocket = null
        clientOutput = null
        clientConfigSent = false
        if (socket != null) {
            try {
                socket.close()
            } catch (_: Exception) {
            }
        }
    }

    fun stop() {
        val wasRunning = running
        stopInternal()
        if (wasRunning) listener.onClientConnected(false)
    }

    private fun stopInternal() {
        running = false
        val server = serverSocket
        serverSocket = null
        if (server != null) {
            try {
                server.close()
            } catch (_: Exception) {
            }
        }
        synchronized(writeLock) {
            closeClientLocked()
        }
        val currentThread = Thread.currentThread()
        if (acceptThread != null && acceptThread !== currentThread) {
            try {
                acceptThread?.join(500)
            } catch (_: InterruptedException) {
            }
        }
        acceptThread = null
        val display = virtualDisplay
        virtualDisplay = null
        if (display != null) {
            try {
                display.release()
            } catch (_: Exception) {
            }
        }
        if (encodeThread != null && encodeThread !== currentThread) {
            try {
                encodeThread?.join(500)
            } catch (_: InterruptedException) {
            }
        }
        encodeThread = null
        val keepAlive = keepAliveThread
        keepAliveThread = null
        if (keepAlive != null && keepAlive !== currentThread) {
            keepAlive.interrupt()
            try {
                keepAlive.join(500)
            } catch (_: InterruptedException) {
            }
        }
        val codec = encoder
        encoder = null
        val surface = inputSurface
        inputSurface = null
        if (codec != null) {
            try {
                codec.stop()
            } catch (_: Exception) {
            }
            try {
                codec.release()
            } catch (_: Exception) {
            }
        }
        if (surface != null) {
            try {
                surface.release()
            } catch (_: Exception) {
            }
        }
        configBytes = null
    }

    companion object {
        private const val MIME_TYPE = MediaFormat.MIMETYPE_VIDEO_AVC
        private const val DEQUEUE_TIMEOUT_US = 10_000L
        private const val KEEP_ALIVE_INTERVAL_MS = 4_000L
        private const val TAG = "ScreenCastSender"
    }
}

package dev.arnv.bluke.screencast

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaCodec
import android.media.MediaFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Surface
import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.IOException
import java.net.ConnectException
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.nio.ByteBuffer
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit

enum class CastReceiverError {
    CONNECT_TIMEOUT,
    CONNECT_FAILED,
    STREAM_TIMEOUT,
    DISCONNECTED,
    DECODER_ERROR,
    INVALID_STREAM,
}

/** Connects to a casting device, decodes H.264 and renders frames to [surface]. */
class ScreenCastReceiver(
    private val host: String,
    private val port: Int,
    private val surface: Surface,
    audioEnabled: Boolean = true,
    private val listener: Listener,
) {
    interface Listener {
        fun onConnecting()
        fun onStreamStarted(width: Int, height: Int, orientation: Int)
        fun onStopped(error: CastReceiverError?)
    }

    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var running = false
    private var thread: Thread? = null
    private var socket: Socket? = null
    private var decoder: MediaCodec? = null

    @Volatile
    private var localAudioEnabled = audioEnabled
    @Volatile
    private var remoteAudioOn = true
    private val audioQueue = ArrayBlockingQueue<ScreenCastAudioFrame>(AUDIO_QUEUE_CAPACITY)
    @Volatile
    private var audioRunning = false
    private var audioThread: Thread? = null
    private var audioTrack: AudioTrack? = null
    private var audioTrackFormat: ScreenCastAudioFormat? = null

    fun start() {
        if (running) return
        running = true
        startAudioPlayer()
        listener.onConnecting()
        thread = Thread({ runLoop() }, "BlukeCastReceiver").apply { start() }
    }

    /** Enables or disables local audio playback without restarting the video connection. */
    fun setAudioEnabled(enabled: Boolean) {
        localAudioEnabled = enabled
        if (!enabled) audioQueue.clear()
    }

    private fun isAudioPlaybackEnabled(): Boolean = localAudioEnabled && remoteAudioOn

    private fun runLoop() {
        var error: CastReceiverError? = null
        var activeSocket: Socket? = null
        var activeDecoder: MediaCodec? = null
        var connected = false
        try {
            val connection = Socket()
            activeSocket = connection
            socket = connection
            connection.tcpNoDelay = true
            connection.connect(InetSocketAddress(host, port), CONNECT_TIMEOUT_MS)
            connected = true
            connection.soTimeout = READ_TIMEOUT_MS

            val input = DataInputStream(BufferedInputStream(connection.getInputStream(), 512 * 1024))
            val streamConfig = ScreenCastProtocol.readHandshake(input)
            if (streamConfig.videoCodec != ScreenCastProtocol.VIDEO_CODEC_H264) {
                error = CastReceiverError.INVALID_STREAM
                return
            }
            val bufferInfo = MediaCodec.BufferInfo()
            var configured = false
            var reportedWidth = streamConfig.width
            var reportedHeight = streamConfig.height
            val orientation = streamConfig.orientation

            while (running) {
                val packet = ScreenCastProtocol.readPacket(input)
                if (packet == null) {
                    error = CastReceiverError.DISCONNECTED
                    break
                }
                when (packet.type) {
                    ScreenCastProtocol.FRAME_HEARTBEAT -> continue
                    ScreenCastProtocol.FRAME_AUDIO -> {
                        if (!isAudioPlaybackEnabled()) continue
                        val audioFrame = ScreenCastProtocol.parseAudioFrame(packet) ?: continue
                        if (audioFrame.data.isEmpty()) continue
                        if (audioQueue.remainingCapacity() == 0) audioQueue.poll()
                        audioQueue.offer(audioFrame)
                        continue
                    }
                    ScreenCastProtocol.FRAME_CONTROL -> {
                        when (ScreenCastProtocol.parseAudioControl(packet)) {
                            ScreenCastProtocol.CONTROL_AUDIO_ON -> {
                                remoteAudioOn = true
                            }
                            ScreenCastProtocol.CONTROL_AUDIO_OFF -> {
                                remoteAudioOn = false
                                audioQueue.clear()
                            }
                        }
                        continue
                    }
                    ScreenCastProtocol.FRAME_CONFIG -> {
                        val parameterSets = ScreenCastProtocol.parseParameterSets(packet.data)
                        if (parameterSets == null) {
                            if (!configured) {
                                error = CastReceiverError.INVALID_STREAM
                                break
                            }
                            continue
                        }
                        if (!configured) {
                            val codec = try {
                                createDecoder(streamConfig.width, streamConfig.height, parameterSets)
                            } catch (decodeError: Exception) {
                                Log.e(TAG, "Unable to create H.264 decoder", decodeError)
                                error = CastReceiverError.DECODER_ERROR
                                break
                            }
                            activeDecoder = codec
                            decoder = codec
                            configured = true
                            post {
                                if (running) listener.onStreamStarted(reportedWidth, reportedHeight, orientation)
                            }
                        }
                    }
                    ScreenCastProtocol.FRAME_VIDEO -> {
                        if (!configured) continue
                        if (packet.data.isEmpty()) continue
                        val codec = activeDecoder ?: break

                        val inputIndex = try {
                            codec.dequeueInputBuffer(INPUT_TIMEOUT_US)
                        } catch (decodeError: IllegalStateException) {
                            Log.w(TAG, "Decoder input failed", decodeError)
                            error = CastReceiverError.DECODER_ERROR
                            break
                        }
                        if (inputIndex >= 0) {
                            val buffer = codec.getInputBuffer(inputIndex)
                            if (buffer == null || packet.data.size > buffer.capacity()) {
                                try {
                                    codec.queueInputBuffer(inputIndex, 0, 0, 0, 0)
                                } catch (_: Exception) {
                                }
                                error = CastReceiverError.INVALID_STREAM
                                break
                            }
                            buffer.clear()
                            buffer.put(packet.data)
                            val flags = if (packet.flags and ScreenCastProtocol.FLAG_KEY_FRAME != 0) {
                                MediaCodec.BUFFER_FLAG_KEY_FRAME
                            } else {
                                0
                            }
                            val timestampUs = if (packet.timestampUs > 0) packet.timestampUs else System.nanoTime() / 1000
                            codec.queueInputBuffer(inputIndex, 0, packet.data.size, timestampUs, flags)
                        }

                        drainOutput(codec, bufferInfo) { width, height ->
                            if (width > 0 && height > 0 && (width != reportedWidth || height != reportedHeight)) {
                                reportedWidth = width
                                reportedHeight = height
                                post { if (running) listener.onStreamStarted(width, height, orientation) }
                            }
                        }
                    }
                    else -> continue
                }
            }
        } catch (_: SocketTimeoutException) {
            error = when {
                !running -> null
                connected -> CastReceiverError.STREAM_TIMEOUT
                else -> CastReceiverError.CONNECT_TIMEOUT
            }
        } catch (_: ConnectException) {
            error = CastReceiverError.CONNECT_FAILED
        } catch (_: UnknownHostException) {
            error = CastReceiverError.CONNECT_FAILED
        } catch (ioError: IOException) {
            if (running) {
                Log.w(TAG, "Cast connection ended", ioError)
                error = CastReceiverError.DISCONNECTED
            }
        } catch (generalError: Exception) {
            Log.e(TAG, "Cast receiver failed", generalError)
            if (running) error = CastReceiverError.DECODER_ERROR
        } finally {
            try {
                activeDecoder?.stop()
            } catch (_: Exception) {
            }
            try {
                activeDecoder?.release()
            } catch (_: Exception) {
            }
            try {
                activeSocket?.close()
            } catch (_: Exception) {
            }
            decoder = null
            socket = null
            val wasRunning = running
            running = false
            val finalError = if (wasRunning) error ?: CastReceiverError.DISCONNECTED else null
            post { listener.onStopped(finalError) }
        }
    }

    private fun startAudioPlayer() {
        if (audioRunning) return
        audioRunning = true
        audioThread = Thread({ audioLoop() }, "BlukeCastAudioPlayer").apply { start() }
    }

    private fun audioLoop() {
        try {
            while (audioRunning) {
                if (!isAudioPlaybackEnabled()) {
                    releaseAudioTrack()
                    audioQueue.clear()
                    try {
                        Thread.sleep(30)
                    } catch (_: InterruptedException) {
                        break
                    }
                    continue
                }
                val frame = try {
                    audioQueue.poll(80, TimeUnit.MILLISECONDS)
                } catch (_: InterruptedException) {
                    break
                }
                if (frame == null) {
                    if (!isAudioPlaybackEnabled()) {
                        releaseAudioTrack()
                        audioQueue.clear()
                    }
                    continue
                }
                if (!isAudioPlaybackEnabled()) {
                    audioQueue.clear()
                    releaseAudioTrack()
                    continue
                }
                if (frame.data.isEmpty()) continue
                val track = try {
                    ensureAudioTrack(frame.format)
                } catch (error: Exception) {
                    Log.w(TAG, "Unable to create AudioTrack", error)
                    null
                }
                if (track == null) continue
                try {
                    if (track.playState != AudioTrack.PLAYSTATE_PLAYING) track.play()
                    var offset = 0
                    while (offset < frame.data.size && audioRunning && isAudioPlaybackEnabled()) {
                        val written = track.write(frame.data, offset, frame.data.size - offset, AudioTrack.WRITE_BLOCKING)
                        if (written <= 0) break
                        offset += written
                    }
                } catch (error: Exception) {
                    Log.w(TAG, "Audio playback failed", error)
                    releaseAudioTrack()
                }
            }
        } finally {
            releaseAudioTrack()
            audioQueue.clear()
        }
    }

    private fun ensureAudioTrack(format: ScreenCastAudioFormat): AudioTrack? {
        val existing = audioTrack
        if (existing != null && audioTrackFormat == format) return existing
        releaseAudioTrack()
        if (format.bitDepth != 16) return null
        val channelMask = if (format.channelCount >= 2) {
            AudioFormat.CHANNEL_OUT_STEREO
        } else {
            AudioFormat.CHANNEL_OUT_MONO
        }
        val minBuffer = AudioTrack.getMinBufferSize(
            format.sampleRate,
            channelMask,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        if (minBuffer <= 0) return null
        val builder = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                    .build(),
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(format.sampleRate)
                    .setChannelMask(channelMask)
                    .build(),
            )
            .setBufferSizeInBytes(maxOf(minBuffer * 2, 8_192))
            .setTransferMode(AudioTrack.MODE_STREAM)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            builder.setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
        }
        val track = try {
            builder.build()
        } catch (error: Exception) {
            Log.w(TAG, "Unable to build AudioTrack", error)
            return null
        }
        if (track.state != AudioTrack.STATE_INITIALIZED) {
            try {
                track.release()
            } catch (_: Exception) {
            }
            return null
        }
        audioTrack = track
        audioTrackFormat = format
        return track
    }

    private fun releaseAudioTrack() {
        val track = audioTrack
        audioTrack = null
        audioTrackFormat = null
        if (track != null) {
            try {
                if (track.playState == AudioTrack.PLAYSTATE_PLAYING) track.stop()
            } catch (_: Exception) {
            }
            try {
                track.release()
            } catch (_: Exception) {
            }
        }
    }

    private fun stopAudioPlayer() {
        audioRunning = false
        audioQueue.clear()
        val player = audioThread
        audioThread = null
        if (player != null && player !== Thread.currentThread()) {
            try {
                player.interrupt()
                player.join(600)
            } catch (_: InterruptedException) {
            }
        }
        releaseAudioTrack()
    }

    private fun createDecoder(
        width: Int,
        height: Int,
        parameterSets: ScreenCastParameterSets,
    ): MediaCodec {
        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
            setByteBuffer("csd-0", ByteBuffer.wrap(ScreenCastProtocol.ensureAnnexB(parameterSets.sps)))
            setByteBuffer("csd-1", ByteBuffer.wrap(ScreenCastProtocol.ensureAnnexB(parameterSets.pps)))
        }
        val codec = MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        codec.configure(format, surface, null, 0)
        codec.start()
        return codec
    }

    private fun drainOutput(
        codec: MediaCodec,
        info: MediaCodec.BufferInfo,
        onSizeChanged: (Int, Int) -> Unit,
    ) {
        while (running) {
            val outputIndex = try {
                codec.dequeueOutputBuffer(info, 0)
            } catch (_: IllegalStateException) {
                return
            }
            when {
                outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    val format = codec.outputFormat
                    val width = format.getInteger(MediaFormat.KEY_WIDTH)
                    val height = format.getInteger(MediaFormat.KEY_HEIGHT)
                    onSizeChanged(width, height)
                }
                outputIndex >= 0 -> {
                    try {
                        codec.releaseOutputBuffer(outputIndex, true)
                    } catch (error: Exception) {
                        Log.w(TAG, "Unable to render decoded frame", error)
                    }
                }
                else -> return
            }
        }
    }

    fun stop() {
        running = false
        val connection = socket
        socket = null
        if (connection != null) {
            try {
                connection.close()
            } catch (_: Exception) {
            }
        }
        val currentThread = Thread.currentThread()
        if (thread != null && thread !== currentThread) {
            try {
                thread?.join(800)
            } catch (_: InterruptedException) {
            }
        }
        thread = null
        stopAudioPlayer()
    }

    private fun post(block: () -> Unit) {
        mainHandler.post(block)
    }

    companion object {
        private const val CONNECT_TIMEOUT_MS = 6_000
        private const val READ_TIMEOUT_MS = 10_000
        private const val INPUT_TIMEOUT_US = 10_000L
        private const val AUDIO_QUEUE_CAPACITY = 12
        private const val TAG = "ScreenCastReceiver"
    }
}

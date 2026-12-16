package dev.arnv.bluke.screencast

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.Image
import android.media.ImageReader
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.util.DisplayMetrics
import android.util.Log
import android.view.WindowManager
import dev.arnv.bluke.R
import java.io.ByteArrayOutputStream

/**
 * Captures this device's screen as JPEG frames and optional PCM audio and publishes them
 * to [WebCastBrowserServer] for a browser receiver such as an iPad.
 */
class WebCastBrowserSender(
    private val context: Context,
    private val projection: MediaProjection,
    config: WebCastSenderConfig,
    useMicrophone: Boolean,
    private val server: WebCastBrowserServer,
    private val listener: Listener,
) {
    interface Listener {
        fun onCastingChanged(casting: Boolean)
        fun onError(message: String)
        fun onAudioError(message: String)
    }

    @Volatile
    private var running = false
    @Volatile
    private var qualityIndex: Int = config.qualityIndex.coerceIn(0, 3)
    @Volatile
    private var frameRateIndex: Int = config.frameRateIndex.coerceIn(0, 2)
    @Volatile
    private var audioEnabled: Boolean = config.audioEnabled
    @Volatile
    private var preferMicrophone: Boolean = useMicrophone

    @Volatile
    private var lastCasting = false
    @Volatile
    private var lastFrameNs = 0L
    private var handlerThread: HandlerThread? = null
    private var captureHandler: Handler? = null
    private var imageReader: ImageReader? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var displayManager: DisplayManager? = null
    private var displayListener: DisplayManager.DisplayListener? = null
    private var currentWidth = 0
    private var currentHeight = 0
    private var currentDensity = 0

    private val audioLock = Any()
    private var audioThread: Thread? = null
    private var audioRecord: AudioRecord? = null

    fun start() {
        if (running) return
        running = true
        try {
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            val display = context.getSystemService(WindowManager::class.java)?.defaultDisplay
            if (display != null) display.getRealMetrics(metrics) else metrics.setTo(context.resources.displayMetrics)
            val width = if (metrics.widthPixels > 0) metrics.widthPixels else 1080
            val height = if (metrics.heightPixels > 0) metrics.heightPixels else 1920
            val density = metrics.densityDpi.coerceAtLeast(DisplayMetrics.DENSITY_MEDIUM)

            val thread = HandlerThread("BlukeWebSender").apply { start() }
            handlerThread = thread
            val handler = Handler(thread.looper)
            captureHandler = handler
            currentWidth = width
            currentHeight = height
            currentDensity = density
            val reader = createReader(width, height, handler)
            imageReader = reader
            virtualDisplay = projection.createVirtualDisplay(
                "BlukeWebCast",
                width,
                height,
                density,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                reader.surface,
                null,
                handler,
            )
            // Follow device rotation so the receiver browser receives a landscape frame automatically.
            val manager = context.getSystemService(DisplayManager::class.java)
            displayManager = manager
            val listener = object : DisplayManager.DisplayListener {
                override fun onDisplayAdded(displayId: Int) = Unit
                override fun onDisplayRemoved(displayId: Int) = Unit
                override fun onDisplayChanged(displayId: Int) {
                    if (displayId != 0 || !running) return
                    val metrics = DisplayMetrics()
                    @Suppress("DEPRECATION")
                    val display = context.getSystemService(WindowManager::class.java)?.defaultDisplay
                    if (display != null) display.getRealMetrics(metrics) else metrics.setTo(context.resources.displayMetrics)
                    val newWidth = if (metrics.widthPixels > 0) metrics.widthPixels else currentWidth
                    val newHeight = if (metrics.heightPixels > 0) metrics.heightPixels else currentHeight
                    val newDensity = metrics.densityDpi.coerceAtLeast(DisplayMetrics.DENSITY_MEDIUM)
                    if (newWidth > 0 && newHeight > 0 && (newWidth != currentWidth || newHeight != currentHeight)) {
                        resizeCapture(newWidth, newHeight, newDensity, handler)
                    }
                }
            }
            displayListener = listener
            manager?.registerDisplayListener(listener, handler)
            if (audioEnabled) startAudioCapture()
        } catch (error: Exception) {
            Log.e(TAG, "Unable to start web cast screen capture", error)
            stopInternal()
            listener.onError(context.getString(R.string.screen_cast_encoder_unavailable))
        }
    }

    fun updateConfig(newConfig: WebCastSenderConfig, useMicrophone: Boolean = preferMicrophone) {
        val audioChanged = newConfig.audioEnabled != audioEnabled || useMicrophone != preferMicrophone
        qualityIndex = newConfig.qualityIndex.coerceIn(0, 3)
        frameRateIndex = newConfig.frameRateIndex.coerceIn(0, 2)
        audioEnabled = newConfig.audioEnabled
        preferMicrophone = useMicrophone
        if (audioChanged) {
            stopAudioCapture()
            if (audioEnabled && running) startAudioCapture()
        }
    }

    private fun createReader(width: Int, height: Int, handler: Handler): ImageReader {
        val reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
        reader.setOnImageAvailableListener({ available ->
            val image = try {
                available.acquireLatestImage()
            } catch (_: Exception) {
                null
            } ?: return@setOnImageAvailableListener
            try {
                if (running) handleImage(image)
            } catch (error: Exception) {
                Log.w(TAG, "Unable to process web cast frame", error)
            } finally {
                try {
                    image.close()
                } catch (_: Exception) {
                }
            }
        }, handler)
        return reader
    }

    private fun resizeCapture(width: Int, height: Int, density: Int, handler: Handler) {
        if (!running) return
        val display = virtualDisplay ?: return
        val oldReader = imageReader
        val newReader = try {
            createReader(width, height, handler)
        } catch (error: Exception) {
            Log.w(TAG, "Unable to resize web cast capture", error)
            return
        }
        imageReader = newReader
        currentWidth = width
        currentHeight = height
        currentDensity = density
        try {
            display.resize(width, height, density)
            display.surface = newReader.surface
        } catch (error: Exception) {
            Log.w(TAG, "Unable to apply new web cast size", error)
        }
        oldReader?.setOnImageAvailableListener(null, null)
        try {
            oldReader?.close()
        } catch (_: Exception) {
        }
    }

    private fun handleImage(image: Image) {
        if (!running) return
        if (!server.hasClient()) {
            setCasting(false)
            return
        }
        val fps = CastEncoderConfig.frameRateForIndex(frameRateIndex).coerceAtLeast(1)
        val now = System.nanoTime()
        if (lastFrameNs != 0L && now - lastFrameNs < 1_000_000_000L / fps * 85 / 100) return
        lastFrameNs = now

        val width = image.width
        val height = image.height
        if (width <= 0 || height <= 0) return
        val plane = image.planes[0]
        val buffer = plane.buffer
        val pixelStride = plane.pixelStride
        val rowStride = plane.rowStride
        if (pixelStride <= 0 || rowStride <= 0) return
        val rowPadding = rowStride - pixelStride * width
        val paddedWidth = width + rowPadding / pixelStride
        buffer.rewind()
        val raw = Bitmap.createBitmap(paddedWidth, height, Bitmap.Config.ARGB_8888)
        raw.copyPixelsFromBuffer(buffer)
        val source = if (rowPadding == 0) {
            raw
        } else {
            Bitmap.createBitmap(raw, 0, 0, width, height).also { raw.recycle() }
        }
        val quality = qualityIndex.coerceIn(0, 3)
        val target = CastEncoderConfig.build(width, height, quality, frameRateIndex)
        val scaled = if (target.width != source.width || target.height != source.height) {
            Bitmap.createScaledBitmap(source, target.width, target.height, true).also { source.recycle() }
        } else {
            source
        }
        val output = ByteArrayOutputStream(48 * 1024)
        val ok = try {
            scaled.compress(Bitmap.CompressFormat.JPEG, (JPEG_QUALITY[quality] * 100).toInt(), output)
        } finally {
            scaled.recycle()
        }
        if (!ok) return
        server.publishVideo(output.toByteArray(), System.nanoTime() / 1000)
        setCasting(true)
    }

    private fun setCasting(casting: Boolean) {
        if (lastCasting == casting) return
        lastCasting = casting
        listener.onCastingChanged(casting)
    }

    private fun startAudioCapture() {
        synchronized(audioLock) {
            if (!running || !audioEnabled || audioThread != null) return
            val thread = Thread({ audioLoop() }, "BlukeWebCastAudio")
            audioThread = thread
            thread.start()
        }
    }

    private fun stopAudioCapture() {
        val thread: Thread?
        synchronized(audioLock) {
            thread = audioThread
            audioThread = null
        }
        val record = audioRecord
        if (record != null) {
            try {
                record.stop()
            } catch (_: Exception) {
            }
        }
        if (thread != null && thread !== Thread.currentThread()) {
            try {
                thread.interrupt()
                thread.join(600)
            } catch (_: InterruptedException) {
            }
        }
        if (record != null) {
            try {
                record.release()
            } catch (_: Exception) {
            }
        }
        if (audioRecord === record) audioRecord = null
    }

    private fun audioLoop() {
        val current = Thread.currentThread()
        var record: AudioRecord? = null
        try {
            if (!preferMicrophone && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                record = try {
                    createAudioRecord(usePlaybackCapture = true)
                } catch (error: Exception) {
                    Log.w(TAG, "System audio capture is unavailable, falling back to microphone", error)
                    null
                }
            }
            if (record == null) {
                record = try {
                    createAudioRecord(usePlaybackCapture = false)
                } catch (error: Exception) {
                    Log.e(TAG, "Unable to create audio record", error)
                    null
                }
            }
            if (record == null) {
                if (running && audioEnabled) listener.onAudioError(context.getString(R.string.screen_cast_audio_unavailable))
                return
            }
            audioRecord = record
            try {
                record.startRecording()
            } catch (error: Exception) {
                Log.e(TAG, "Unable to start audio recording", error)
                if (running && audioEnabled) listener.onAudioError(context.getString(R.string.screen_cast_audio_unavailable))
                return
            }
            if (record.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                if (running && audioEnabled) listener.onAudioError(context.getString(R.string.screen_cast_audio_unavailable))
                return
            }
            val buffer = ByteArray(AUDIO_CHUNK_BYTES)
            val format = ScreenCastAudioFormat(AUDIO_SAMPLE_RATE, AUDIO_CHANNELS, AUDIO_BIT_DEPTH)
            while (running && audioEnabled && audioThread === current) {
                val read = record.read(buffer, 0, buffer.size)
                if (read > 0) {
                    if (server.hasClient()) {
                        server.publishAudio(format, System.nanoTime() / 1000, buffer.copyOf(read))
                    }
                } else if (read < 0) {
                    Log.w(TAG, "Audio record read failed: $read")
                    if (running && audioEnabled) listener.onAudioError(context.getString(R.string.screen_cast_audio_unavailable))
                    break
                }
            }
        } catch (error: Exception) {
            if (running && audioEnabled) {
                Log.e(TAG, "Audio capture loop failed", error)
                listener.onAudioError(context.getString(R.string.screen_cast_audio_unavailable))
            }
        } finally {
            if (record != null) {
                try {
                    record.stop()
                } catch (_: Exception) {
                }
                try {
                    record.release()
                } catch (_: Exception) {
                }
            }
            if (audioRecord === record) audioRecord = null
            synchronized(audioLock) {
                if (audioThread === current) audioThread = null
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun createAudioRecord(usePlaybackCapture: Boolean): AudioRecord? {
        val minBuffer = AudioRecord.getMinBufferSize(
            AUDIO_SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        val bufferBytes = maxOf(minBuffer, AUDIO_CHUNK_BYTES * 4)
        val format = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(AUDIO_SAMPLE_RATE)
            .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
            .build()
        val builder = AudioRecord.Builder()
            .setAudioFormat(format)
            .setBufferSizeInBytes(bufferBytes)
        if (usePlaybackCapture && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val captureConfig = AudioPlaybackCaptureConfiguration.Builder(projection)
                .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                .addMatchingUsage(AudioAttributes.USAGE_GAME)
                .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                .build()
            builder.setAudioPlaybackCaptureConfig(captureConfig)
        } else {
            builder.setAudioSource(MediaRecorder.AudioSource.MIC)
        }
        val record = builder.build()
        if (record.state != AudioRecord.STATE_INITIALIZED) {
            record.release()
            return null
        }
        return record
    }

    fun stop() {
        stopInternal()
    }

    private fun stopInternal() {
        running = false
        stopAudioCapture()
        val listener = displayListener
        displayListener = null
        if (listener != null) {
            try {
                displayManager?.unregisterDisplayListener(listener)
            } catch (_: Exception) {
            }
        }
        displayManager = null
        captureHandler = null
        val reader = imageReader
        imageReader = null
        if (reader != null) {
            try {
                reader.setOnImageAvailableListener(null, null)
            } catch (_: Exception) {
            }
            try {
                reader.close()
            } catch (_: Exception) {
            }
        }
        val display = virtualDisplay
        virtualDisplay = null
        if (display != null) {
            try {
                display.release()
            } catch (_: Exception) {
            }
        }
        val thread = handlerThread
        handlerThread = null
        if (thread != null) {
            try {
                thread.quitSafely()
            } catch (_: Exception) {
            }
            if (thread !== Thread.currentThread()) {
                try {
                    thread.join(500)
                } catch (_: InterruptedException) {
                }
            }
        }
        lastCasting = false
        lastFrameNs = 0L
    }

    companion object {
        private const val TAG = "WebCastBrowserSender"
        private const val AUDIO_SAMPLE_RATE = 48_000
        private const val AUDIO_CHANNELS = 1
        private const val AUDIO_BIT_DEPTH = 16
        // 20 ms of 48 kHz mono 16-bit PCM.
        private const val AUDIO_CHUNK_BYTES = (AUDIO_SAMPLE_RATE / 50) * 2 * AUDIO_CHANNELS
        private val JPEG_QUALITY = doubleArrayOf(0.55, 0.68, 0.78, 0.88)
    }
}

package dev.arnv.bluke.screencast

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.util.Log
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit

/** Shared low-latency PCM 16-bit AudioTrack player for web, PC and phone cast audio. */
class PcmAudioPlayer(private val tag: String = "PcmAudioPlayer") {
    private val queue = ArrayBlockingQueue<ScreenCastAudioFrame>(QUEUE_CAPACITY)
    @Volatile
    private var active = false
    @Volatile
    private var enabled = false
    private var thread: Thread? = null
    private var track: AudioTrack? = null
    private var trackFormat: ScreenCastAudioFormat? = null

    fun start() {
        if (active) return
        active = true
        thread = Thread({ loop() }, "$tag-Thread").apply { start() }
    }

    fun setEnabled(enabled: Boolean) {
        this.enabled = enabled
        if (!enabled) queue.clear()
    }

    fun clearQueue() {
        queue.clear()
    }

    fun offer(frame: ScreenCastAudioFrame) {
        if (!enabled || frame.data.isEmpty()) return
        if (queue.remainingCapacity() == 0) queue.poll()
        queue.offer(frame)
    }

    fun stop() {
        active = false
        enabled = false
        queue.clear()
        val worker = thread
        thread = null
        if (worker != null && worker !== Thread.currentThread()) {
            try {
                worker.interrupt()
                worker.join(500)
            } catch (_: InterruptedException) {
            }
        }
        releaseTrack()
    }

    private fun loop() {
        try {
            while (active) {
                if (!enabled) {
                    releaseTrack()
                    queue.clear()
                    try {
                        Thread.sleep(30)
                    } catch (_: InterruptedException) {
                        break
                    }
                    continue
                }
                val frame = try {
                    queue.poll(80, TimeUnit.MILLISECONDS)
                } catch (_: InterruptedException) {
                    break
                }
                if (frame == null) {
                    if (!enabled) {
                        releaseTrack()
                        queue.clear()
                    }
                    continue
                }
                if (!enabled) {
                    queue.clear()
                    releaseTrack()
                    continue
                }
                if (frame.data.isEmpty()) continue
                val audioTrack = ensureTrack(frame.format) ?: continue
                try {
                    if (audioTrack.playState != AudioTrack.PLAYSTATE_PLAYING) audioTrack.play()
                    var offset = 0
                    while (offset < frame.data.size && active && enabled) {
                        val written = audioTrack.write(
                            frame.data,
                            offset,
                            frame.data.size - offset,
                            AudioTrack.WRITE_BLOCKING,
                        )
                        if (written <= 0) break
                        offset += written
                    }
                } catch (error: Exception) {
                    Log.w(tag, "Audio playback failed", error)
                    releaseTrack()
                }
            }
        } finally {
            releaseTrack()
            queue.clear()
        }
    }

    private fun ensureTrack(format: ScreenCastAudioFormat): AudioTrack? {
        val existing = track
        if (existing != null && trackFormat == format) return existing
        releaseTrack()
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
        val created = try {
            builder.build()
        } catch (error: Exception) {
            Log.w(tag, "Unable to build AudioTrack", error)
            return null
        }
        if (created.state != AudioTrack.STATE_INITIALIZED) {
            try {
                created.release()
            } catch (_: Exception) {
            }
            return null
        }
        track = created
        trackFormat = format
        return created
    }

    private fun releaseTrack() {
        val current = track
        track = null
        trackFormat = null
        if (current != null) {
            try {
                if (current.playState == AudioTrack.PLAYSTATE_PLAYING) current.stop()
            } catch (_: Exception) {
            }
            try {
                current.release()
            } catch (_: Exception) {
            }
        }
    }

    companion object {
        private const val QUEUE_CAPACITY = 12
    }
}

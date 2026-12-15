package dev.arnv.bluke.sound

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.util.Log
import java.io.File
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Plays the selected imported mouse sound pack on clicks and scroll-wheel steps.
 * It uses its own SoundPool so keyboard profile changes never unload mouse samples.
 */
class MouseSoundPlayer(context: Context) {
    private data class Bank(
        val packId: String,
        val cueIds: Map<MouseSoundCue, List<Int>>,
        val defaultPressIds: List<Int>,
        val defaultReleaseIds: List<Int>,
    ) {
        fun allSampleIds(): List<Int> =
            (cueIds.values.flatten() + defaultPressIds + defaultReleaseIds).distinct()
    }

    private val repository = MouseSoundPackRepository(context)
    private val loader = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "BlukeMouseSoundLoader")
    }
    @Volatile private var soundPool: SoundPool? = null
    @Volatile private var bank: Bank? = null
    @Volatile private var loadedPackId: String? = null
    private val completedLoadStatuses = ConcurrentHashMap<Int, Int>()
    private val loadWaiters = ConcurrentHashMap<Int, CompletableFuture<Boolean>>()
    @Volatile private var trackLoadStatuses = false

    init {
        createSoundPool()
        reloadSelectedPack()
    }

    @Suppress("DEPRECATION")
    private fun createSoundPool() {
        soundPool?.release()
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .setFlags(AudioAttributes.FLAG_LOW_LATENCY)
            .build()
        val pool = SoundPool.Builder()
            .setMaxStreams(8)
            .setAudioAttributes(attrs)
            .build()
        pool.setOnLoadCompleteListener { _, sampleId, status ->
            if (trackLoadStatuses) {
                completedLoadStatuses[sampleId] = status
                loadWaiters.remove(sampleId)?.complete(status == 0)
            }
        }
        soundPool = pool
    }

    /** Loads the selected pack, or unloads it when mouse sounds are off or no pack is selected. */
    fun reloadSelectedPack() {
        loader.execute {
            val pool = soundPool ?: return@execute
            val enabled = repository.isEnabled()
            val pack = if (enabled) repository.selectedPack() else null
            if (pack == null) {
                bank?.allSampleIds()?.forEach(pool::unload)
                bank = null
                loadedPackId = null
                return@execute
            }
            if (pack.id == loadedPackId && bank != null) return@execute

            try {
                val fileIds = mutableMapOf<String, Int>()
                fun load(files: List<File>): List<Int> = files.mapNotNull { file ->
                    val id = fileIds.getOrPut(file.absolutePath) { pool.load(file.absolutePath, 1) }
                    id.takeIf { it > 0 }
                }
                trackLoadStatuses = true
                val cueIds = pack.cueFiles.mapValues { (_, files) -> load(files) }
                val defaultPressIds = load(pack.defaultPressFiles)
                val defaultReleaseIds = load(pack.defaultReleaseFiles)
                val successfulIds = awaitSuccessfulSamples(fileIds.values.toSet())
                trackLoadStatuses = false

                val previousIds = bank?.allSampleIds().orEmpty()
                val nextBank = Bank(
                    packId = pack.id,
                    cueIds = cueIds.mapValues { (_, ids) -> ids.filter(successfulIds::contains) }
                        .filterValues { it.isNotEmpty() },
                    defaultPressIds = defaultPressIds.filter(successfulIds::contains),
                    defaultReleaseIds = defaultReleaseIds.filter(successfulIds::contains),
                )
                if (nextBank.allSampleIds().isEmpty()) {
                    bank = null
                    loadedPackId = null
                    fileIds.values.forEach(pool::unload)
                    Log.w("MouseSoundPlayer", "No decodable audio in mouse pack ${pack.name}")
                    return@execute
                }
                bank = nextBank
                loadedPackId = pack.id
                previousIds.forEach(pool::unload)
                Log.d("MouseSoundPlayer", "Loaded mouse sound pack: ${pack.name}")
            } catch (error: Exception) {
                trackLoadStatuses = false
                completedLoadStatuses.clear()
                loadWaiters.clear()
                Log.e("MouseSoundPlayer", "Failed to load mouse sound pack", error)
            }
        }
    }

    private fun awaitSuccessfulSamples(sampleIds: Set<Int>): Set<Int> {
        val deadlineNanos = System.nanoTime() + TimeUnit.SECONDS.toNanos(6)
        return sampleIds.filterTo(mutableSetOf()) { id ->
            completedLoadStatuses[id]?.let { status ->
                completedLoadStatuses.remove(id)
                return@filterTo status == 0
            }
            val candidate = CompletableFuture<Boolean>()
            val waiter = loadWaiters.putIfAbsent(id, candidate) ?: candidate
            completedLoadStatuses[id]?.let { status ->
                if (loadWaiters.remove(id, waiter)) waiter.complete(status == 0)
            }
            try {
                val remainingNanos = deadlineNanos - System.nanoTime()
                remainingNanos > 0 && waiter.get(remainingNanos, TimeUnit.NANOSECONDS)
            } catch (_: Exception) {
                false
            } finally {
                loadWaiters.remove(id, waiter)
                completedLoadStatuses.remove(id)
            }
        }
    }

    fun playButton(button: MouseSoundButton, pressed: Boolean) {
        val current = bank ?: return
        val (pressCue, releaseCue) = when (button) {
            MouseSoundButton.LEFT -> MouseSoundCue.LEFT_PRESS to MouseSoundCue.LEFT_RELEASE
            MouseSoundButton.RIGHT -> MouseSoundCue.RIGHT_PRESS to MouseSoundCue.RIGHT_RELEASE
            MouseSoundButton.MIDDLE -> MouseSoundCue.MIDDLE_PRESS to MouseSoundCue.MIDDLE_RELEASE
            MouseSoundButton.BACK -> MouseSoundCue.BACK_PRESS to MouseSoundCue.BACK_RELEASE
            MouseSoundButton.FORWARD -> MouseSoundCue.FORWARD_PRESS to MouseSoundCue.FORWARD_RELEASE
        }
        val cue = if (pressed) pressCue else releaseCue
        val ids = current.cueIds[cue]?.takeIf { it.isNotEmpty() }
            ?: if (pressed) current.defaultPressIds else current.defaultReleaseIds
        playIds(ids)
    }

    fun playWheel(up: Boolean) {
        val current = bank ?: return
        val cue = if (up) MouseSoundCue.WHEEL_UP else MouseSoundCue.WHEEL_DOWN
        val ids = current.cueIds[cue]?.takeIf { it.isNotEmpty() } ?: current.defaultPressIds
        playIds(ids)
    }

    private fun playIds(ids: List<Int>) {
        val id = ids.randomOrNull() ?: return
        val pool = soundPool ?: return
        pool.play(id, 0.85f, 0.85f, 1, 0, 1.0f)
    }

    fun release() {
        loader.shutdownNow()
        soundPool?.release()
        soundPool = null
        bank = null
        loadedPackId = null
    }
}

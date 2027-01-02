package dev.arnv.bluke.screencast

import android.content.Context
import android.content.SharedPreferences
import android.media.AudioManager
import android.provider.Settings
import android.util.Log
import kotlin.math.min

/** Where cast audio should be played. The receiver still has its own local playback switch. */
enum class CastAudioOutput(val key: String) {
    RECEIVER("receiver"),
    SENDER_ONLY("sender"),
    BOTH("both");

    /** Whether the sender should capture and stream audio. */
    val capturesAudio: Boolean get() = this != SENDER_ONLY

    /** Whether the receiver is allowed to play the incoming audio. */
    val receiverPlays: Boolean get() = this != SENDER_ONLY

    /** Only receiver-only mode lowers the local media stream, and microphone capture is left alone. */
    fun mutesLocalMedia(sourceIsMicrophone: Boolean): Boolean =
        this == RECEIVER && !sourceIsMicrophone

    companion object {
        fun fromKey(raw: String?): CastAudioOutput =
            entries.firstOrNull { it.key == raw } ?: RECEIVER
    }
}

object CastPreferenceKeys {
    const val PREFS_NAME = "app_prefs"
    const val AUDIO_OUTPUT = "cast_audio_output"
    const val RECEIVER_AUDIO_ENABLED = "cast_receiver_audio_enabled"
    const val DIM_PENDING = "cast_dim_pending"
    const val DIM_ORIG_BRIGHTNESS = "cast_dim_orig_brightness"
    const val DIM_ORIG_MODE = "cast_dim_orig_mode"
    const val DIM_WRITTEN_BRIGHTNESS = "cast_dim_written_brightness"
    const val DIM_LEVEL = "cast_dim_level"
    const val DIM_CAPSULE_X = "cast_dim_capsule_x"
    const val DIM_CAPSULE_Y = "cast_dim_capsule_y"
    const val MUSIC_MUTE_PENDING = "cast_music_mute_pending"
    const val MUSIC_SAVED_VOLUME = "cast_music_saved_volume"
}

/** Safe preference readers so missing or malformed values never crash the cast UI. */
object CastPrefs {
    fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(CastPreferenceKeys.PREFS_NAME, Context.MODE_PRIVATE)

    fun getBoolean(prefs: SharedPreferences, key: String, fallback: Boolean): Boolean =
        try {
            prefs.getBoolean(key, fallback)
        } catch (_: Exception) {
            fallback
        }

    fun getInt(prefs: SharedPreferences, key: String, fallback: Int): Int =
        try {
            prefs.getInt(key, fallback)
        } catch (_: Exception) {
            fallback
        }

    fun getString(prefs: SharedPreferences, key: String, fallback: String?): String? =
        try {
            prefs.getString(key, fallback)
        } catch (_: Exception) {
            fallback
        }

    fun getAudioOutput(prefs: SharedPreferences): CastAudioOutput =
        CastAudioOutput.fromKey(getString(prefs, CastPreferenceKeys.AUDIO_OUTPUT, null))
}

/** Dim policy kept pure so the save/restore state machine can be unit tested. */
object CastDimPolicy {
    const val MIN_BRIGHTNESS = 3
    const val MAX_BRIGHTNESS = 10
    const val DEFAULT_BRIGHTNESS = 5
    const val MODE_MANUAL = 0
    const val MODE_AUTOMATIC = 1

    fun normalizeBrightness(level: Int): Int =
        level.coerceIn(MIN_BRIGHTNESS, MAX_BRIGHTNESS)

    data class Session(
        val enabled: Boolean,
        val originalBrightness: Int,
        val originalMode: Int,
        val writtenBrightness: Int,
    )

    data class EnablePlan(
        val session: Session,
        val saveOriginal: Boolean,
        val writeBrightness: Int,
        val writeMode: Int,
    )

    data class RestorePlan(
        val brightness: Int?,
        val mode: Int?,
    )

    /**
     * First OFF->ON saves the original brightness and mode. Repeated ON keeps the saved original
     * values and only re-applies the dim level.
     */
    fun planEnable(
        existing: Session?,
        currentBrightness: Int,
        currentMode: Int,
        requestedLevel: Int,
        pendingMarker: Boolean,
    ): EnablePlan {
        val target = normalizeBrightness(requestedLevel)
        if (existing != null && existing.enabled) {
            return EnablePlan(
                session = existing.copy(writtenBrightness = target),
                saveOriginal = false,
                writeBrightness = target,
                writeMode = MODE_MANUAL,
            )
        }
        val session = Session(
            enabled = true,
            originalBrightness = currentBrightness,
            originalMode = currentMode,
            writtenBrightness = target,
        )
        return EnablePlan(
            session = session,
            saveOriginal = !pendingMarker,
            writeBrightness = target,
            writeMode = MODE_MANUAL,
        )
    }

    /**
     * Restore brightness only when the current value is still the value we wrote. Restore the
     * automatic-brightness mode only when we are still the ones holding it in manual mode.
     */
    fun planRestore(
        session: Session?,
        currentBrightness: Int,
        currentMode: Int,
        pendingMarker: Boolean,
    ): RestorePlan {
        val active = session ?: if (pendingMarker) null else return RestorePlan(null, null)
        val written = active?.writtenBrightness
        val originalB = active?.originalBrightness
        val originalM = active?.originalMode
        val restoreBrightness = if (
            written != null &&
            originalB != null &&
            currentBrightness == written &&
            originalB in 0..255
        ) {
            originalB
        } else {
            null
        }
        val restoreMode = if (
            currentMode == MODE_MANUAL &&
            originalM != null &&
            (originalM == MODE_MANUAL || originalM == MODE_AUTOMATIC)
        ) {
            originalM
        } else {
            null
        }
        return RestorePlan(restoreBrightness, restoreMode)
    }
}

/** Recovery helpers for global settings left behind by a killed process. */
object CastRecovery {
    private const val TAG = "CastRecovery"

    fun restoreDimIfPending(context: Context) {
        val prefs = CastPrefs.prefs(context)
        if (!CastPrefs.getBoolean(prefs, CastPreferenceKeys.DIM_PENDING, false)) return
        val written = CastPrefs.getInt(prefs, CastPreferenceKeys.DIM_WRITTEN_BRIGHTNESS, -1)
        val originalBrightness = CastPrefs.getInt(prefs, CastPreferenceKeys.DIM_ORIG_BRIGHTNESS, -1)
        val originalMode = CastPrefs.getInt(prefs, CastPreferenceKeys.DIM_ORIG_MODE, -1)
        val resolver = context.contentResolver
        try {
            val currentBrightness = settingsInt(resolver, Settings.System.SCREEN_BRIGHTNESS, -1)
            val currentMode = settingsInt(resolver, Settings.System.SCREEN_BRIGHTNESS_MODE, -1)
            val brightness = if (
                originalBrightness in 0..255 &&
                written in 1..255 &&
                currentBrightness == written
            ) {
                originalBrightness
            } else {
                null
            }
            val mode = if (
                currentMode == CastDimPolicy.MODE_MANUAL &&
                (originalMode == CastDimPolicy.MODE_MANUAL || originalMode == CastDimPolicy.MODE_AUTOMATIC)
            ) {
                originalMode
            } else {
                null
            }
            // The original values only live in preferences after a process kill, so compare
            // against them directly using the same rules as CastDimPolicy.planRestore.
            if (brightness != null) {
                Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS, brightness)
            }
            if (mode != null) {
                Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS_MODE, mode)
            }
            clearDimMarker(prefs)
        } catch (error: Exception) {
            Log.w(TAG, "Unable to restore dim brightness after restart", error)
        }
    }

    fun restoreMusicMuteIfPending(context: Context) {
        val prefs = CastPrefs.prefs(context)
        if (!CastPrefs.getBoolean(prefs, CastPreferenceKeys.MUSIC_MUTE_PENDING, false)) return
        val saved = CastPrefs.getInt(prefs, CastPreferenceKeys.MUSIC_SAVED_VOLUME, -1)
        try {
            val audioManager = context.getSystemService(AudioManager::class.java)
            if (audioManager != null && saved >= 0) {
                val current = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                if (current == 0) {
                    val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, saved.coerceIn(0, max), 0)
                }
            }
        } catch (error: Exception) {
            Log.w(TAG, "Unable to restore media volume after restart", error)
        } finally {
            prefs.edit()
                .remove(CastPreferenceKeys.MUSIC_MUTE_PENDING)
                .remove(CastPreferenceKeys.MUSIC_SAVED_VOLUME)
                .apply()
        }
    }

    fun clearDimMarker(prefs: SharedPreferences) {
        prefs.edit()
            .remove(CastPreferenceKeys.DIM_PENDING)
            .remove(CastPreferenceKeys.DIM_ORIG_BRIGHTNESS)
            .remove(CastPreferenceKeys.DIM_ORIG_MODE)
            .remove(CastPreferenceKeys.DIM_WRITTEN_BRIGHTNESS)
            .apply()
    }

    private fun settingsInt(
        resolver: android.content.ContentResolver,
        key: String,
        fallback: Int,
    ): Int = try {
        Settings.System.getInt(resolver, key, fallback)
    } catch (_: Exception) {
        fallback
    }
}

/** 2D affine matrix [a c e; b d f; 0 0 1], matching CSS matrix(a,b,c,d,e,f). */
data class CastMatrix(
    val a: Float,
    val b: Float,
    val c: Float,
    val d: Float,
    val e: Float,
    val f: Float,
) {
    fun map(x: Float, y: Float): FloatArray = floatArrayOf(a * x + c * y + e, b * x + d * y + f)

    fun multiply(other: CastMatrix): CastMatrix = CastMatrix(
        a = a * other.a + c * other.b,
        b = b * other.a + d * other.b,
        c = a * other.c + c * other.d,
        d = b * other.c + d * other.d,
        e = a * other.e + c * other.f + e,
        f = b * other.e + d * other.f + f,
    )

    fun invert(): CastMatrix? {
        val det = a * d - b * c
        if (det == 0f || !det.isFinite()) return null
        val inv = 1f / det
        return CastMatrix(
            a = d * inv,
            b = -b * inv,
            c = -c * inv,
            d = a * inv,
            e = (c * f - d * e) * inv,
            f = (b * e - a * f) * inv,
        )
    }

    fun toAndroidMatrixValues(): FloatArray =
        floatArrayOf(a, c, e, b, d, f, 0f, 0f, 1f)

    companion object {
        val IDENTITY = CastMatrix(1f, 0f, 0f, 1f, 0f, 0f)

        fun translate(tx: Float, ty: Float): CastMatrix =
            CastMatrix(1f, 0f, 0f, 1f, tx, ty)

        fun scale(sx: Float, sy: Float = sx): CastMatrix =
            CastMatrix(sx, 0f, 0f, sy, 0f, 0f)

        fun rotateDegrees(degrees: Float): CastMatrix {
            val radians = Math.toRadians(degrees.toDouble())
            val cos = kotlin.math.cos(radians).toFloat()
            val sin = kotlin.math.sin(radians).toFloat()
            return CastMatrix(cos, sin, -sin, cos, 0f, 0f)
        }
    }
}

data class CastViewState(
    val rotationQuarterTurns: Int = 0,
    val scale: Float = 1f,
    val panX: Float = 0f,
    val panY: Float = 0f,
) {
    fun normalized(): CastViewState {
        val quarter = ((rotationQuarterTurns % 4) + 4) % 4
        val safeScale = if (scale.isFinite()) scale.coerceIn(CastViewport.MIN_SCALE, CastViewport.MAX_SCALE) else 1f
        val safePanX = if (panX.isFinite()) panX else 0f
        val safePanY = if (panY.isFinite()) panY else 0f
        return copy(rotationQuarterTurns = quarter, scale = safeScale, panX = safePanX, panY = safePanY)
    }

    fun rotatedClockwise(): CastViewState =
        copy(rotationQuarterTurns = (rotationQuarterTurns + 1) % 4).normalized()

    companion object {
        val RESET = CastViewState()
    }
}

object CastViewport {
    const val MIN_SCALE = 1f
    const val MAX_SCALE = 4f

    fun rotatedDimensions(contentW: Float, contentH: Float, quarterTurns: Int): Pair<Float, Float> {
        val q = ((quarterTurns % 4) + 4) % 4
        return if (q % 2 == 1) contentH to contentW else contentW to contentH
    }

    fun baseFitScale(
        viewW: Float,
        viewH: Float,
        contentW: Float,
        contentH: Float,
        quarterTurns: Int,
    ): Float {
        if (!(viewW > 0f && viewH > 0f && contentW > 0f && contentH > 0f)) return 1f
        val (rotatedW, rotatedH) = rotatedDimensions(contentW, contentH, quarterTurns)
        if (!(rotatedW > 0f && rotatedH > 0f)) return 1f
        val fit = min(viewW / rotatedW, viewH / rotatedH)
        return if (fit.isFinite() && fit > 0f) fit else 1f
    }

    fun displayedBounds(
        viewW: Float,
        viewH: Float,
        contentW: Float,
        contentH: Float,
        state: CastViewState,
    ): FloatArray {
        val normalized = state.normalized()
        val (rotatedW, rotatedH) = rotatedDimensions(contentW, contentH, normalized.rotationQuarterTurns)
        val fit = baseFitScale(viewW, viewH, contentW, contentH, normalized.rotationQuarterTurns)
        // Bounding box after rotation and scale, in view pixels.
        val w = rotatedW * fit * normalized.scale
        val h = rotatedH * fit * normalized.scale
        return floatArrayOf(w, h)
    }

    fun clamp(
        state: CastViewState,
        viewW: Float,
        viewH: Float,
        contentW: Float,
        contentH: Float,
    ): CastViewState {
        var normalized = state.normalized()
        if (!(viewW > 0f && viewH > 0f && contentW > 0f && contentH > 0f)) {
            return if (normalized.scale <= 1f) normalized.copy(panX = 0f, panY = 0f) else normalized
        }
        if (normalized.scale <= MIN_SCALE) normalized = normalized.copy(panX = 0f, panY = 0f)
        val bounds = displayedBounds(viewW, viewH, contentW, contentH, normalized)
        val maxPanX = ((bounds[0] - viewW).coerceAtLeast(0f) / 2f) / viewW
        val maxPanY = ((bounds[1] - viewH).coerceAtLeast(0f) / 2f) / viewH
        return normalized.copy(
            panX = normalized.panX.coerceIn(-maxPanX, maxPanX),
            panY = normalized.panY.coerceIn(-maxPanY, maxPanY),
        )
    }

    /**
     * Matrix for TextureView.setTransform(): TextureView stretches the decoded buffer to the view
     * bounds by default, so the base fit removes that stretch, rotates, scales and pans in view
     * pixels. Composition order: baseFit -> rotate -> scale -> translate(pan).
     */
    fun textureMatrix(
        state: CastViewState,
        viewW: Float,
        viewH: Float,
        contentW: Float,
        contentH: Float,
    ): CastMatrix {
        if (!(viewW > 0f && viewH > 0f && contentW > 0f && contentH > 0f)) return CastMatrix.IDENTITY
        val clamped = clamp(state, viewW, viewH, contentW, contentH)
        val fit = baseFitScale(viewW, viewH, contentW, contentH, clamped.rotationQuarterTurns)
        val combinedScale = fit * clamped.scale
        val unStretch = CastMatrix.scale(contentW / viewW, contentH / viewH)
        val recenter = CastMatrix.translate(-contentW / 2f, -contentH / 2f)
        val scale = CastMatrix.scale(combinedScale)
        val rotate = CastMatrix.rotateDegrees(clamped.rotationQuarterTurns * 90f)
        val translate = CastMatrix.translate(
            viewW / 2f + clamped.panX * viewW,
            viewH / 2f + clamped.panY * viewH,
        )
        return translate.multiply(rotate).multiply(scale).multiply(recenter).multiply(unStretch)
    }

    /** Matrix for ImageView/ImageView Matrix: maps bitmap pixel coordinates to view pixels. */
    fun imageMatrix(
        state: CastViewState,
        viewW: Float,
        viewH: Float,
        contentW: Float,
        contentH: Float,
    ): CastMatrix {
        if (!(viewW > 0f && viewH > 0f && contentW > 0f && contentH > 0f)) return CastMatrix.IDENTITY
        val clamped = clamp(state, viewW, viewH, contentW, contentH)
        val fit = baseFitScale(viewW, viewH, contentW, contentH, clamped.rotationQuarterTurns)
        val combinedScale = fit * clamped.scale
        val scale = CastMatrix.scale(combinedScale)
        val rotate = CastMatrix.rotateDegrees(clamped.rotationQuarterTurns * 90f)
        val recenter = CastMatrix.translate(-contentW / 2f, -contentH / 2f)
        val translate = CastMatrix.translate(
            viewW / 2f + clamped.panX * viewW,
            viewH / 2f + clamped.panY * viewH,
        )
        return translate.multiply(rotate).multiply(scale).multiply(recenter)
    }
}

object CastGestureMath {
    fun applyGesture(
        state: CastViewState,
        zoomFactor: Float,
        panDxPx: Float,
        panDyPx: Float,
        viewW: Float,
        viewH: Float,
        contentW: Float,
        contentH: Float,
    ): CastViewState {
        val current = state.normalized()
        val factor = if (zoomFactor.isFinite() && zoomFactor > 0f) zoomFactor else 1f
        val newScale = (current.scale * factor).coerceIn(CastViewport.MIN_SCALE, CastViewport.MAX_SCALE)
        val dx = if (current.scale > CastViewport.MIN_SCALE || newScale > CastViewport.MIN_SCALE) {
            if (viewW > 0f) panDxPx / viewW else 0f
        } else {
            0f
        }
        val dy = if (current.scale > CastViewport.MIN_SCALE || newScale > CastViewport.MIN_SCALE) {
            if (viewH > 0f) panDyPx / viewH else 0f
        } else {
            0f
        }
        return CastViewport.clamp(
            current.copy(scale = newScale, panX = current.panX + dx, panY = current.panY + dy),
            viewW,
            viewH,
            contentW,
            contentH,
        )
    }
}

package dev.arnv.bluke.sound

import android.content.SharedPreferences

const val KEY_SOUND_FALLBACK_PREFERENCE = "key_sound_fallback_enabled"

/** Missing-key fallback is on by default. */
fun isKeySoundFallbackEnabled(preferences: SharedPreferences): Boolean =
    preferences.getBoolean(KEY_SOUND_FALLBACK_PREFERENCE, true)

/**
 * Maps a numpad HID usage to the main-block HID usage whose sound should be reused.
 * Returns null for keys that have no specific fallback; those use the pack's generic click.
 */
internal fun fallbackSoundKeyForHid(hidCode: Int): Int? = when (hidCode) {
    0x54 -> 0x38 // Numpad / -> main /
    0x55 -> 0x25 // Numpad * -> main 8 (*)
    0x56 -> 0x2D // Numpad - -> main -
    0x57 -> 0x2E // Numpad + -> main =
    0x58 -> 0x28 // Numpad Enter -> main Enter
    0x59 -> 0x1E // Numpad 1 -> main 1
    0x5A -> 0x1F // Numpad 2 -> main 2
    0x5B -> 0x20 // Numpad 3 -> main 3
    0x5C -> 0x21 // Numpad 4 -> main 4
    0x5D -> 0x22 // Numpad 5 -> main 5
    0x5E -> 0x23 // Numpad 6 -> main 6
    0x5F -> 0x24 // Numpad 7 -> main 7
    0x60 -> 0x25 // Numpad 8 -> main 8
    0x61 -> 0x26 // Numpad 9 -> main 9
    0x62 -> 0x27 // Numpad 0 -> main 0
    0x63 -> 0x37 // Numpad . -> main .
    else -> null
}

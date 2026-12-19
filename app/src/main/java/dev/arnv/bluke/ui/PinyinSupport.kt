package dev.arnv.bluke.ui

import android.os.Build
import androidx.annotation.RequiresApi

/**
 * Local Han-to-pinyin conversion for the pure-HID fallback used when a phone IME commits Chinese
 * without exposing its pinyin composing text, and for voice results. Uses Android's ICU
 * transliterator on API 29+; older devices return an empty string and the caller shows its
 * one-time non-blocking hint instead.
 */
object PinyinSupport {
    fun toPinyin(text: String): String {
        if (text.isEmpty()) return ""
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) IcuPinyin.toPinyin(text) else ""
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private object IcuPinyin {
        fun toPinyin(text: String): String = try {
            val hanLatin = android.icu.text.Transliterator.getInstance("Han-Latin")
            val latinAscii = android.icu.text.Transliterator.getInstance("Latin-ASCII")
            val latin = latinAscii.transliterate(hanLatin.transliterate(text))
            latin.filter { it in 'a'..'z' || it in 'A'..'Z' }.lowercase()
        } catch (_: Exception) {
            ""
        }
    }
}

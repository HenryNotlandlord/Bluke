package dev.arnv.bluke.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/** Palette for "The Letter of the Owl" (Hogwarts illustration keycaps). */
internal object OwlPalette {
    val PARCHMENT = Color(0xFFEFE6D5)
    val PARCHMENT_LIGHT = Color(0xFFF3EBDD)
    val INK = Color(0xFF4A3328)
    val TERRACOTTA = Color(0xFF8A5236)
    val BRICK = Color(0xFF8C2D2B)
    val BRICK_DARK = Color(0xFF6E1F20)
    val CARAMEL = Color(0xFFC9783A)
    val OCHRE = Color(0xFFB8642C)
    val FOG = Color(0xFF5C7285)
    val FOG_LIGHT = Color(0xFF8FA3B3)
    val NAVY = Color(0xFF1F2A44)
    val NIGHT = Color(0xFF2B3B57)
    val SAGE = Color(0xFF5E7A6B)
    val CHECK_GREEN = Color(0xFFA8B9AE)
    val GOLD = Color(0xFFD4A24C)
    val SIDEWALL = Color(0xFF3A2E28)
    val LED_BLUE = Color(0xFF39A9DB)
    val SUBTITLE = Color(0xFF8A6F5A)
    val PINK_BRICK = Color(0xFFB47C7C)
    val TEAL = Color(0xFF4E7F78)
    val SILVER = Color(0xFFDCE1E4)
    val CREAM = Color(0xFFF7F1E4)
    val PLATE = Color(0xFF241A15)
    val CASE = Color(0xFF1C1411)
}

internal enum class OwlHouse { GRYFFINDOR, HUFFLEPUFF, RAVENCLAW, SLYTHERIN }

internal enum class OwlTexture { NONE, PARCHMENT, BRICK, CHECKER_GREEN, CHECKER_BW, PATCHWORK, STARS }

internal enum class OwlMotif {
    NONE, COMPASS, OWL_BOOK, OWL_BADGER, OWL_ENVELOPE, WIZARD, SNITCH, KEY_SHIELD,
    POTION_WAND, PATCH, CROSSED, CHESS, HALL, CART, SPACE_WIZARDS, CASTLE, CASTLE_REFLECT,
    SNOWY_OWL, RAVEN, STAR_MOON, SWORD, PICKAXE,
}

internal enum class OwlLayout { LETTER, ART_TOP, ART_LEFT, ART_BOTTOM, ART_FULL, ART_FULL_LABEL, DIGIT_ART }

internal data class OwlLetterVisual(
    val background: Color,
    val legend: Color,
    val layout: OwlLayout = OwlLayout.LETTER,
    val texture: OwlTexture = OwlTexture.NONE,
    val motif: OwlMotif = OwlMotif.NONE,
    val house: OwlHouse? = null,
    val subtitle: String = "",
    val accent: Color = OwlPalette.GOLD,
    val bottomBar: Boolean = false,
    val cornerShifted: Boolean = true,
    val artFraction: Float = 0.56f,
)

internal data class OwlRect(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float,
) {
    val right: Float get() = left + width
    val bottom: Float get() = top + height
    val cx: Float get() = left + width / 2f
    val cy: Float get() = top + height / 2f
}

internal data class OwlKeyGeometry(
    val face: OwlRect,
    val art: OwlRect?,
    val text: OwlRect,
    val subtitle: OwlRect?,
    val shield: OwlRect?,
    val digit: OwlRect?,
)

/** Splits a key face into non-overlapping art, text, subtitle, shield and digit regions. */
internal fun owlKeyGeometry(
    w: Float,
    h: Float,
    widthRatio: Float,
    heightRatio: Float,
    visual: OwlLetterVisual,
): OwlKeyGeometry {
    val face = OwlRect(w * 0.05f, h * 0.045f, w * 0.90f, h * 0.83f)
    val pad = min(face.width, face.height) * 0.055f
    val wide = widthRatio >= 1.4f && heightRatio < 1.5f
    fun fullText() = OwlRect(
        face.left + pad * 0.7f,
        face.top + pad * 0.5f,
        (face.width - pad * 1.4f).coerceAtLeast(1f),
        (face.height - pad * 1.0f).coerceAtLeast(1f),
    )
    return when (visual.layout) {
        OwlLayout.LETTER -> {
            val shieldSide = min(w, h) * 0.185f
            val shield = if (visual.house != null) {
                OwlRect(face.right - shieldSide - pad * 0.8f, face.top + pad * 0.6f, shieldSide, shieldSide)
            } else {
                null
            }
            val hasSub = visual.subtitle.isNotEmpty()
            val subH = if (hasSub) (h * 0.15f).coerceAtLeast(3f) else 0f
            val subW = if (hasSub) face.width * 0.72f else 0f
            val sub = if (hasSub) {
                OwlRect(face.left + (face.width - subW) / 2f, face.bottom - pad * 0.55f - subH, subW, subH)
            } else {
                null
            }
            val textBottom = (sub?.top ?: (face.bottom - pad * 0.4f)) - pad * 0.15f
            val textLeft = face.left + pad * 0.7f
            val textRight = if (shield != null) shield.left - pad * 0.3f else face.right - pad * 0.7f
            val text = OwlRect(
                textLeft,
                face.top + pad * 0.55f,
                (textRight - textLeft).coerceAtLeast(face.width * 0.45f),
                (textBottom - face.top - pad * 0.55f).coerceAtLeast(face.height * 0.3f),
            )
            OwlKeyGeometry(face, null, text, sub, shield, null)
        }
        OwlLayout.ART_TOP -> {
            val artH = face.height * visual.artFraction.coerceIn(0.3f, 0.72f)
            val art = OwlRect(face.left + pad, face.top + pad * 0.5f, (face.width - pad * 2f).coerceAtLeast(1f), artH)
            val textTop = art.bottom + pad * 0.15f
            val text = OwlRect(
                face.left + pad * 0.6f,
                textTop,
                (face.width - pad * 1.2f).coerceAtLeast(1f),
                (face.bottom - pad * 0.5f - textTop).coerceAtLeast(face.height * 0.25f),
            )
            OwlKeyGeometry(face, art, text, null, null, null)
        }
        OwlLayout.ART_LEFT -> {
            val artW = face.width * if (visual.motif == OwlMotif.CART && widthRatio >= 1.8f) 0.36f else 0.44f
            val art = OwlRect(face.left + pad * 0.7f, face.top + pad * 0.7f, (artW - pad * 0.7f).coerceAtLeast(1f), (face.height - pad * 1.4f).coerceAtLeast(1f))
            val tx = art.right + pad * 0.4f
            val text = OwlRect(
                tx,
                face.top + pad * 0.6f,
                (face.right - pad * 0.8f - tx).coerceAtLeast(face.width * 0.3f),
                (face.height - pad * 1.2f).coerceAtLeast(1f),
            )
            OwlKeyGeometry(face, art, text, null, null, null)
        }
        OwlLayout.ART_BOTTOM -> {
            val artH = face.height * visual.artFraction.coerceIn(0.35f, 0.72f)
            val art = OwlRect(face.left + pad * 0.6f, face.bottom - pad * 0.5f - artH, (face.width - pad * 1.2f).coerceAtLeast(1f), artH)
            val text = OwlRect(
                face.left + pad * 0.8f,
                face.top + pad * 0.4f,
                (face.width - pad * 1.6f).coerceAtLeast(1f),
                (art.top - face.top - pad * 0.7f).coerceAtLeast(face.height * 0.25f),
            )
            OwlKeyGeometry(face, art, text, null, null, null)
        }
        OwlLayout.ART_FULL -> OwlKeyGeometry(face, face, OwlRect(face.left, face.top, 0f, 0f), null, null, null)
        OwlLayout.ART_FULL_LABEL -> {
            val labelH = (face.height * 0.28f).coerceAtLeast(4f)
            val labelW = (face.width * 0.44f).coerceAtLeast(4f)
            val text = OwlRect(face.left + pad * 0.7f, face.top + pad * 0.35f, labelW, labelH)
            OwlKeyGeometry(face, face, text, null, null, null)
        }
        OwlLayout.DIGIT_ART -> {
            val digitH = face.height * 0.34f
            val digitW = min(face.width * 0.55f, face.height * 0.62f)
            val digit = OwlRect(face.right - pad * 0.6f - digitW, face.bottom - pad * 0.4f - digitH, digitW, digitH)
            val artBottom = min(face.bottom - pad * 0.4f, digit.top - pad * 0.1f)
            val art = OwlRect(
                face.left + pad * 0.6f,
                face.top + pad * 0.4f,
                (face.width - pad * 1.2f).coerceAtLeast(1f),
                (artBottom - face.top - pad * 0.4f).coerceAtLeast(face.height * 0.45f),
            )
            OwlKeyGeometry(face, art, digit, null, null, digit)
        }
    }
}

private fun owlVisual(
    background: Color,
    legend: Color,
    layout: OwlLayout = OwlLayout.LETTER,
    texture: OwlTexture = OwlTexture.NONE,
    motif: OwlMotif = OwlMotif.NONE,
    house: OwlHouse? = null,
    subtitle: String = "",
    accent: Color = OwlPalette.GOLD,
    bottomBar: Boolean = false,
    cornerShifted: Boolean = true,
    artFraction: Float = 0.56f,
) = OwlLetterVisual(
    background = background,
    legend = legend,
    layout = layout,
    texture = texture,
    motif = motif,
    house = house,
    subtitle = subtitle,
    accent = accent,
    bottomBar = bottomBar,
    cornerShifted = cornerShifted,
    artFraction = artFraction,
)

/**
 * Maps every key (by keyCode, independent of layout) to its illustration, palette and house shield.
 * Unknown keys rotate house colours + parchment + shield so no key is a blank solid colour.
 */
internal object OwlLetterSkin {
    val PLATE = OwlPalette.PLATE
    val CASE = OwlPalette.CASE
    val ALPHA_BG = OwlPalette.PARCHMENT
    val ALPHA_LEGEND = OwlPalette.INK
    val MOD_BG = OwlPalette.FOG
    val MOD_LEGEND = OwlPalette.CREAM
    val ACCENT_BG = OwlPalette.BRICK
    val ACCENT_LEGEND = OwlPalette.CREAM

    fun visualFor(
        key: KeyLayoutInfo?,
        legend: String,
        fallbackBg: Color,
        fallbackLegend: Color,
        fullSize: Boolean = false,
    ): OwlLetterVisual {
        val code = key?.keyCode ?: 0
        val widthRatio = key?.widthRatio ?: (if (legend.length > 4) 1.5f else 1f)
        val L = KeyboardLayouts
        val P = OwlPalette
        return when (code) {
            L.KEY_ESC -> owlVisual(P.NAVY, P.GOLD, layout = OwlLayout.ART_TOP, texture = OwlTexture.STARS, motif = OwlMotif.COMPASS, artFraction = 0.64f)
            L.KEY_F1 -> owlVisual(P.BRICK, P.GOLD, layout = OwlLayout.ART_TOP, house = OwlHouse.GRYFFINDOR)
            L.KEY_F2 -> owlVisual(P.FOG, P.SILVER, layout = OwlLayout.ART_TOP, motif = OwlMotif.KEY_SHIELD, house = OwlHouse.RAVENCLAW, accent = P.SILVER)
            L.KEY_F3 -> owlVisual(P.CARAMEL, P.CREAM, layout = OwlLayout.ART_TOP, motif = OwlMotif.OWL_BADGER)
            L.KEY_F4 -> owlVisual(P.SAGE, P.CREAM, layout = OwlLayout.ART_TOP, texture = OwlTexture.CHECKER_GREEN, house = OwlHouse.SLYTHERIN)
            L.KEY_F5 -> owlVisual(P.BRICK, P.GOLD, layout = OwlLayout.ART_TOP, motif = OwlMotif.SWORD, house = OwlHouse.GRYFFINDOR)
            L.KEY_F6 -> owlVisual(P.NAVY, P.GOLD, layout = OwlLayout.ART_TOP, texture = OwlTexture.STARS, motif = OwlMotif.COMPASS)
            L.KEY_F7 -> owlVisual(P.CARAMEL, P.CREAM, layout = OwlLayout.ART_TOP, motif = OwlMotif.SNITCH)
            L.KEY_F8 -> owlVisual(P.FOG, P.CREAM, layout = OwlLayout.ART_TOP, house = OwlHouse.RAVENCLAW)
            L.KEY_F9 -> owlVisual(P.BRICK, P.GOLD, layout = OwlLayout.ART_TOP, house = OwlHouse.GRYFFINDOR)
            L.KEY_F10 -> owlVisual(P.FOG, P.CREAM, layout = OwlLayout.ART_TOP, motif = OwlMotif.RAVEN)
            L.KEY_F11 -> owlVisual(P.SAGE, P.CREAM, layout = OwlLayout.ART_TOP, texture = OwlTexture.CHECKER_GREEN, house = OwlHouse.SLYTHERIN)
            L.KEY_F12 -> owlVisual(P.OCHRE, P.CREAM, layout = OwlLayout.ART_TOP, motif = OwlMotif.OWL_BADGER)
            L.KEY_PRINTSCREEN -> owlVisual(P.CARAMEL, P.CREAM, layout = OwlLayout.ART_TOP, motif = OwlMotif.OWL_BOOK)
            L.KEY_SCROLLLOCK -> owlVisual(P.SAGE, P.CREAM, layout = OwlLayout.ART_TOP, texture = OwlTexture.CHECKER_GREEN, house = OwlHouse.SLYTHERIN, artFraction = 0.42f)
            L.KEY_PAUSE -> owlVisual(P.BRICK, P.GOLD, layout = OwlLayout.ART_TOP, house = OwlHouse.GRYFFINDOR, artFraction = 0.42f)

            L.KEY_GRAVE -> owlVisual(P.PARCHMENT, P.INK, texture = OwlTexture.PARCHMENT, motif = OwlMotif.STAR_MOON, house = OwlHouse.RAVENCLAW, subtitle = "LUMOS", cornerShifted = false)
            L.KEY_1, L.KEY_2, L.KEY_3 ->
                owlVisual(P.BRICK, P.CREAM, layout = OwlLayout.DIGIT_ART, texture = OwlTexture.BRICK, motif = OwlMotif.WIZARD, accent = P.GOLD)
            L.KEY_4, L.KEY_5, L.KEY_6 ->
                owlVisual(P.FOG, P.CREAM, layout = OwlLayout.DIGIT_ART, motif = OwlMotif.WIZARD, accent = P.SILVER)
            L.KEY_7, L.KEY_8, L.KEY_9 ->
                owlVisual(P.OCHRE, P.CREAM, layout = OwlLayout.DIGIT_ART, motif = OwlMotif.WIZARD, accent = P.CREAM)
            L.KEY_0 -> owlVisual(P.TEAL, P.CREAM, layout = OwlLayout.DIGIT_ART, motif = OwlMotif.WIZARD, accent = P.GOLD)
            L.KEY_MINUS -> owlVisual(P.FOG, P.CREAM, layout = OwlLayout.DIGIT_ART, motif = OwlMotif.WIZARD, accent = P.SILVER)
            L.KEY_EQUAL -> owlVisual(P.BRICK, P.CREAM, layout = OwlLayout.DIGIT_ART, texture = OwlTexture.BRICK, motif = OwlMotif.CART)
            L.KEY_BACKSPACE -> if (fullSize) {
                owlVisual(P.NAVY, P.CREAM, layout = OwlLayout.ART_FULL_LABEL, texture = OwlTexture.STARS, motif = OwlMotif.CASTLE_REFLECT)
            } else {
                owlVisual(P.BRICK, P.CREAM, layout = OwlLayout.ART_FULL_LABEL, texture = OwlTexture.BRICK, motif = OwlMotif.CART)
            }

            L.KEY_TAB -> owlVisual(P.FOG, P.CREAM, layout = OwlLayout.ART_LEFT, motif = OwlMotif.KEY_SHIELD, house = OwlHouse.RAVENCLAW, accent = P.SILVER)
            L.KEY_Q, L.KEY_W, L.KEY_E, L.KEY_R, L.KEY_T, L.KEY_Y, L.KEY_U, L.KEY_I, L.KEY_O, L.KEY_P,
            L.KEY_LBRACKET, L.KEY_RBRACKET -> letterVisual(code)
            L.KEY_BACKSLASH -> owlVisual(P.FOG, P.CREAM, layout = OwlLayout.ART_FULL_LABEL, texture = OwlTexture.STARS, motif = OwlMotif.SNOWY_OWL, artFraction = 0.9f)

            L.KEY_CAPSLOCK -> owlVisual(P.OCHRE, P.CREAM, layout = OwlLayout.ART_LEFT, motif = OwlMotif.OWL_BADGER)
            L.KEY_A, L.KEY_S, L.KEY_D, L.KEY_F, L.KEY_G, L.KEY_H, L.KEY_J, L.KEY_K, L.KEY_L,
            L.KEY_SEMICOLON, L.KEY_APOSTROPHE -> letterVisual(code)
            L.KEY_ENTER -> owlVisual(P.BRICK, P.CREAM, layout = OwlLayout.ART_FULL_LABEL, texture = OwlTexture.BRICK, motif = OwlMotif.CART)

            L.MOD_LSHIFT -> owlVisual(P.PINK_BRICK, P.CREAM, layout = OwlLayout.ART_BOTTOM, motif = OwlMotif.HALL, artFraction = 0.62f)
            L.KEY_Z, L.KEY_X, L.KEY_C, L.KEY_V, L.KEY_B, L.KEY_N, L.KEY_M,
            L.KEY_COMMA, L.KEY_PERIOD, L.KEY_SLASH -> letterVisual(code)
            L.MOD_RSHIFT -> if (widthRatio >= 2.5f) {
                owlVisual(P.PARCHMENT, P.INK, layout = OwlLayout.ART_BOTTOM, texture = OwlTexture.NONE, motif = OwlMotif.CHESS, artFraction = 0.64f)
            } else {
                owlVisual(P.FOG, P.CREAM, layout = OwlLayout.ART_FULL_LABEL, texture = OwlTexture.STARS, motif = OwlMotif.SNOWY_OWL, artFraction = 0.9f)
            }

            L.MOD_LCTRL -> owlVisual(P.BRICK, P.GOLD, layout = OwlLayout.ART_TOP, motif = OwlMotif.SWORD, house = OwlHouse.GRYFFINDOR, artFraction = 0.56f)
            L.MOD_LWIN, L.MOD_RWIN -> owlVisual(P.FOG, P.CREAM, layout = OwlLayout.ART_TOP, motif = OwlMotif.KEY_SHIELD, house = OwlHouse.RAVENCLAW, accent = P.SILVER, artFraction = 0.56f)
            L.MOD_LALT -> owlVisual(P.SAGE, P.CREAM, layout = OwlLayout.ART_TOP, motif = OwlMotif.POTION_WAND, house = OwlHouse.SLYTHERIN, artFraction = 0.56f)
            L.KEY_SPACE -> owlVisual(P.PARCHMENT_LIGHT, P.INK, layout = OwlLayout.ART_FULL, texture = OwlTexture.PARCHMENT, motif = OwlMotif.SPACE_WIZARDS, bottomBar = true)
            L.MOD_RALT -> owlVisual(P.SAGE, P.CREAM, layout = OwlLayout.ART_TOP, motif = OwlMotif.POTION_WAND, house = OwlHouse.SLYTHERIN, artFraction = 0.56f)
            L.KEY_FN -> owlVisual(P.OCHRE, P.CREAM, layout = OwlLayout.ART_TOP, motif = OwlMotif.PICKAXE, house = OwlHouse.HUFFLEPUFF, artFraction = 0.56f)
            FullSizeKeyboardLayout.KEY_MENU -> owlVisual(P.SAGE, P.CREAM, layout = OwlLayout.ART_TOP, motif = OwlMotif.PATCH, house = OwlHouse.SLYTHERIN, artFraction = 0.56f)
            L.MOD_RCTRL -> owlVisual(P.BRICK, P.GOLD, layout = OwlLayout.ART_TOP, motif = OwlMotif.SWORD, house = OwlHouse.GRYFFINDOR, artFraction = 0.56f)

            L.KEY_LEFT, L.KEY_DOWN, L.KEY_RIGHT ->
                owlVisual(P.PARCHMENT, P.INK, layout = OwlLayout.DIGIT_ART, texture = OwlTexture.PARCHMENT, motif = OwlMotif.CROSSED)
            L.KEY_UP -> owlVisual(P.PARCHMENT_LIGHT, P.INK, layout = OwlLayout.DIGIT_ART, texture = OwlTexture.PATCHWORK, motif = OwlMotif.NONE)

            L.KEY_INSERT -> owlVisual(P.BRICK, P.GOLD, layout = OwlLayout.ART_TOP, house = OwlHouse.GRYFFINDOR, artFraction = 0.58f)
            L.KEY_HOME -> owlVisual(P.PARCHMENT, P.INK, layout = OwlLayout.ART_TOP, texture = OwlTexture.PARCHMENT, house = OwlHouse.HUFFLEPUFF, artFraction = 0.58f)
            L.KEY_PAGEUP -> owlVisual(P.OCHRE, P.CREAM, layout = OwlLayout.ART_TOP, motif = OwlMotif.OWL_BADGER, artFraction = 0.58f)
            L.KEY_DELETE -> owlVisual(P.FOG, P.CREAM, layout = OwlLayout.ART_TOP, motif = OwlMotif.RAVEN, artFraction = 0.58f)
            L.KEY_END -> owlVisual(P.PARCHMENT, P.INK, layout = OwlLayout.ART_TOP, texture = OwlTexture.PARCHMENT, house = OwlHouse.RAVENCLAW, artFraction = 0.58f)
            L.KEY_PAGEDOWN -> owlVisual(P.SAGE, P.CREAM, layout = OwlLayout.ART_TOP, texture = OwlTexture.CHECKER_GREEN, house = OwlHouse.SLYTHERIN, artFraction = 0.58f)
            L.KEY_NUMLOCK -> owlVisual(P.SAGE, P.CREAM, layout = OwlLayout.ART_TOP, texture = OwlTexture.CHECKER_GREEN, house = OwlHouse.SLYTHERIN, artFraction = 0.50f)

            FullSizeKeyboardLayout.KEY_NUMPAD_DIVIDE -> owlVisual(P.BRICK, P.GOLD, layout = OwlLayout.ART_TOP, house = OwlHouse.GRYFFINDOR, artFraction = 0.48f)
            FullSizeKeyboardLayout.KEY_NUMPAD_MULTIPLY -> owlVisual(P.FOG, P.CREAM, layout = OwlLayout.ART_TOP, house = OwlHouse.RAVENCLAW, artFraction = 0.48f)
            FullSizeKeyboardLayout.KEY_NUMPAD_SUBTRACT -> owlVisual(P.CARAMEL, P.CREAM, layout = OwlLayout.ART_TOP, house = OwlHouse.HUFFLEPUFF, artFraction = 0.48f)
            FullSizeKeyboardLayout.KEY_NUMPAD_ADD -> owlVisual(P.BRICK, P.CREAM, layout = OwlLayout.ART_TOP, texture = OwlTexture.BRICK, motif = OwlMotif.CART, artFraction = 0.52f)
            FullSizeKeyboardLayout.KEY_NUMPAD_ENTER -> owlVisual(P.NIGHT, P.CREAM, layout = OwlLayout.ART_TOP, texture = OwlTexture.STARS, motif = OwlMotif.CASTLE, artFraction = 0.58f)
            in FullSizeKeyboardLayout.KEY_NUMPAD_1..FullSizeKeyboardLayout.KEY_NUMPAD_DECIMAL -> numpadDigitVisual(code)

            FullSizeKeyboardLayout.KEY_MEDIA_MUTE -> owlVisual(P.FOG, P.CREAM, layout = OwlLayout.ART_TOP, artFraction = 0.30f)
            FullSizeKeyboardLayout.KEY_MEDIA_VOLUME_DOWN -> owlVisual(P.SAGE, P.CREAM, layout = OwlLayout.ART_TOP, artFraction = 0.30f)
            FullSizeKeyboardLayout.KEY_MEDIA_VOLUME_UP -> owlVisual(P.BRICK, P.CREAM, layout = OwlLayout.ART_TOP, artFraction = 0.30f)
            FullSizeKeyboardLayout.KEY_MEDIA_PLAY_PAUSE -> owlVisual(P.CARAMEL, P.CREAM, layout = OwlLayout.ART_TOP, motif = OwlMotif.SNITCH, artFraction = 0.52f)

            else -> fallbackVisual(key, legend, fallbackBg, fallbackLegend)
        }
    }

    private fun letterVisual(code: Int): OwlLetterVisual {
        val P = OwlPalette
        return owlVisual(
            background = P.PARCHMENT,
            legend = P.INK,
            layout = OwlLayout.LETTER,
            texture = OwlTexture.PARCHMENT,
            house = houseForLetter(code),
            subtitle = subtitleFor(code),
        )
    }

    private fun numpadDigitVisual(code: Int): OwlLetterVisual {
        val houses = listOf(OwlHouse.GRYFFINDOR, OwlHouse.RAVENCLAW, OwlHouse.HUFFLEPUFF, OwlHouse.SLYTHERIN)
        val idx = ((code - FullSizeKeyboardLayout.KEY_NUMPAD_1) % houses.size + houses.size) % houses.size
        return owlVisual(
            background = OwlPalette.PARCHMENT,
            legend = OwlPalette.INK,
            layout = OwlLayout.LETTER,
            texture = OwlTexture.PARCHMENT,
            house = houses[idx],
        )
    }

    private fun fallbackVisual(
        key: KeyLayoutInfo?,
        legend: String,
        fallbackBg: Color,
        fallbackLegend: Color,
    ): OwlLetterVisual {
        val salt = key?.keyCode?.takeIf { it != 0 } ?: legend.hashCode()
        val P = OwlPalette
        return when (((salt % 4) + 4) % 4) {
            0 -> owlVisual(P.BRICK, P.GOLD, house = OwlHouse.GRYFFINDOR, texture = OwlTexture.NONE)
            1 -> owlVisual(P.FOG, P.CREAM, motif = OwlMotif.RAVEN, house = OwlHouse.RAVENCLAW)
            2 -> owlVisual(P.PARCHMENT, P.INK, texture = OwlTexture.PARCHMENT, house = OwlHouse.HUFFLEPUFF, subtitle = "HOGWARTS")
            else -> owlVisual(P.SAGE, P.CREAM, texture = OwlTexture.CHECKER_GREEN, house = OwlHouse.SLYTHERIN)
        }
    }

    private fun houseForLetter(code: Int): OwlHouse {
        val L = KeyboardLayouts
        return when (code) {
            L.KEY_A, L.KEY_G, L.KEY_Q, L.KEY_U, L.KEY_Y -> OwlHouse.GRYFFINDOR
            L.KEY_C, L.KEY_F, L.KEY_H, L.KEY_R, L.KEY_W -> OwlHouse.RAVENCLAW
            L.KEY_B, L.KEY_D, L.KEY_J, L.KEY_N, L.KEY_S -> OwlHouse.HUFFLEPUFF
            L.KEY_E, L.KEY_I, L.KEY_K, L.KEY_L, L.KEY_M, L.KEY_O, L.KEY_P, L.KEY_T, L.KEY_V, L.KEY_X, L.KEY_Z ->
                OwlHouse.SLYTHERIN
            else -> {
                val houses = listOf(OwlHouse.GRYFFINDOR, OwlHouse.SLYTHERIN, OwlHouse.RAVENCLAW, OwlHouse.HUFFLEPUFF)
                houses[((code * 7) % 4 + 4) % 4]
            }
        }
    }

    private fun subtitleFor(code: Int): String {
        val L = KeyboardLayouts
        return when (code) {
            L.KEY_Q -> "The Seeker"
            L.KEY_W -> "A Wizard"
            L.KEY_E -> "Enchanted"
            L.KEY_R -> "Revelio"
            L.KEY_T -> "Triwizard"
            L.KEY_Y -> "Yule Ball"
            L.KEY_U -> "Unicorn"
            L.KEY_I -> "Incendio"
            L.KEY_O -> "Owl Post"
            L.KEY_P -> "Potion"
            L.KEY_A -> "Always"
            L.KEY_S -> "Sorting"
            L.KEY_D -> "Diagon"
            L.KEY_F -> "Felix"
            L.KEY_G -> "Galleon"
            L.KEY_H -> "Hogwarts"
            L.KEY_J -> "Jinx"
            L.KEY_K -> "Knight"
            L.KEY_L -> "Leviosa"
            L.KEY_Z -> "Zonko's"
            L.KEY_X -> "Xenophilius"
            L.KEY_C -> "Castle"
            L.KEY_V -> "Veritas"
            L.KEY_B -> "Bezoar"
            L.KEY_N -> "Nimbus"
            L.KEY_M -> "Muggle"
            L.KEY_LBRACKET, L.KEY_RBRACKET -> "Library"
            L.KEY_SEMICOLON -> "Fortune"
            L.KEY_APOSTROPHE -> "Secret"
            L.KEY_COMMA -> "Common"
            L.KEY_PERIOD -> "Spark"
            L.KEY_SLASH -> "Platform"
            L.KEY_BACKSLASH -> "Owl Post"
            L.KEY_GRAVE -> "Lumos"
            else -> ""
        }
    }
}

@Composable
internal fun OwlLetterKeyFace(
    visual: OwlLetterVisual,
    isPressed: Boolean,
    seed: Int,
    widthRatio: Float,
    heightRatio: Float,
    modifier: Modifier = Modifier,
) {
    val speckles = remember(seed, visual.background, visual.texture) {
        val rng = Random(seed * 31 + 17)
        List(18) { Triple(rng.nextInt(100), rng.nextInt(100), rng.nextInt(4)) }
    }
    Canvas(modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas
        val geo = owlKeyGeometry(w, h, widthRatio, heightRatio, visual)
        val cut = min(w, h)
        val P = OwlPalette

        // Layer 0: ground shadow + dark side wall (rounded, slightly stepped keycap).
        drawRoundRect(
            color = Color.Black.copy(alpha = 0.40f),
            topLeft = Offset(w * 0.035f, h * 0.055f),
            size = Size(w * 0.95f, h * 0.92f),
            cornerRadius = CornerRadius(cut * 0.16f, cut * 0.16f),
        )
        val wall = lerp(visual.background, P.SIDEWALL, 0.76f)
        drawRoundRect(
            color = wall,
            topLeft = Offset(w * 0.012f, h * 0.018f),
            size = Size(w * 0.976f, h * 0.945f),
            cornerRadius = CornerRadius(cut * 0.14f, cut * 0.14f),
        )
        // Side wall highlight (top-left) and deep bottom lip.
        drawRoundRect(
            color = lerp(wall, Color.White, 0.22f).copy(alpha = 0.55f),
            topLeft = Offset(w * 0.035f, h * 0.026f),
            size = Size(w * 0.93f, h * 0.032f),
            cornerRadius = CornerRadius(cut * 0.016f, cut * 0.016f),
        )
        drawRoundRect(
            color = lerp(wall, Color.Black, 0.45f),
            topLeft = Offset(w * 0.03f, h * 0.855f),
            size = Size(w * 0.94f, h * 0.095f),
            cornerRadius = CornerRadius(cut * 0.05f, cut * 0.05f),
        )

        // Top face, slightly inset with rounded corners; pressed keys sink a little.
        val press = if (isPressed) h * 0.026f else 0f
        val face = OwlRect(geo.face.left, geo.face.top + press, geo.face.width, (geo.face.height - press * 0.4f).coerceAtLeast(1f))
        val faceRadius = CornerRadius(min(face.width, face.height) * 0.11f, min(face.width, face.height) * 0.11f)
        val facePath = Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(face.left, face.top, face.right, face.bottom, faceRadius, faceRadius, faceRadius, faceRadius)) }
        val base = if (isPressed) lerp(visual.background, Color.Black, 0.12f) else visual.background
        drawPath(facePath, base)

        clipPath(facePath) {
            // Layer 1: paper grain / brick wall / checker / patchwork / stars.
            drawOwlTexture(visual, face, seed, speckles, base)
            // Layer 2: illustrations, silhouettes, shields and buildings.
            if (visual.bottomBar) drawSpaceBaseBar(face)
            geo.art?.let { art -> drawOwlMotif(visual, art, face) }
            if (visual.layout == OwlLayout.ART_FULL_LABEL) drawLabelPlate(geo.text, face)
            if (visual.layout == OwlLayout.DIGIT_ART && visual.texture == OwlTexture.PATCHWORK) drawDigitPlate(geo.digit ?: geo.text)
            if (visual.layout == OwlLayout.LETTER && visual.motif == OwlMotif.STAR_MOON) {
                val side = min(face.width, face.height) * 0.24f
                drawStarMoon(OwlRect(face.left + face.width * 0.07f, face.top + face.height * 0.08f, side, side))
            }
            geo.shield?.let { shield -> drawShield(shield, visual.house ?: OwlHouse.GRYFFINDOR) }
            // Layer 3: hard highlight top-left and dark edge bottom-right.
            val bw = min(face.width, face.height) * 0.032f
            drawRect(Color.White.copy(alpha = 0.20f), Offset(face.left, face.top), Size(face.width, bw))
            drawRect(Color.Black.copy(alpha = 0.22f), Offset(face.left, face.bottom - bw * 1.5f), Size(face.width, bw * 1.5f))
            drawRect(Color.Black.copy(alpha = 0.10f), Offset(face.right - bw, face.top), Size(bw, face.height))
        }
        drawPath(facePath, Color.Black.copy(alpha = 0.35f), style = Stroke(width = (cut * 0.014f).coerceAtLeast(0.8f)))
        // Bright rim on the top edge of the keycap.
        drawLine(
            color = lerp(base, Color.White, 0.55f).copy(alpha = 0.50f),
            start = Offset(face.left + face.width * 0.12f, face.top + cut * 0.010f),
            end = Offset(face.right - face.width * 0.16f, face.top + cut * 0.010f),
            strokeWidth = (cut * 0.018f).coerceAtLeast(0.8f),
            cap = StrokeCap.Round,
        )
    }
}

private fun DrawScope.drawLabelPlate(rect: OwlRect, face: OwlRect) {
    val pad = min(face.width, face.height) * 0.03f
    val r = OwlRect(rect.left - pad, rect.top - pad * 0.6f, rect.width + pad * 2f, rect.height + pad * 1.2f)
    drawRoundRect(
        color = Color(0xFF1A1210).copy(alpha = 0.40f),
        topLeft = Offset(r.left, r.top),
        size = Size(r.width, r.height),
        cornerRadius = CornerRadius(r.height * 0.30f, r.height * 0.30f),
    )
}

private fun DrawScope.drawDigitPlate(rect: OwlRect) {
    val padX = rect.height * 0.10f
    val padY = rect.height * 0.06f
    val r = OwlRect(rect.left - padX, rect.top - padY, rect.width + padX * 2f, rect.height + padY * 2f)
    drawRoundRect(
        color = OwlPalette.CREAM.copy(alpha = 0.88f),
        topLeft = Offset(r.left, r.top),
        size = Size(r.width, r.height),
        cornerRadius = CornerRadius(r.height * 0.24f, r.height * 0.24f),
    )
    drawRoundRect(
        color = Color(0xFF3A2E28).copy(alpha = 0.55f),
        topLeft = Offset(r.left, r.top),
        size = Size(r.width, r.height),
        cornerRadius = CornerRadius(r.height * 0.24f, r.height * 0.24f),
        style = Stroke(width = (rect.height * 0.035f).coerceAtLeast(0.6f)),
    )
}

private fun DrawScope.box(rect: OwlRect, color: Color) {
    if (rect.width > 0f && rect.height > 0f) drawRect(color, Offset(rect.left, rect.top), Size(rect.width, rect.height))
}

private fun DrawScope.squareIn(rect: OwlRect, frac: Float = 0.95f): OwlRect {
    val side = min(rect.width, rect.height) * frac
    return OwlRect(rect.cx - side / 2f, rect.cy - side / 2f, side, side)
}

private fun DrawScope.drawOwlTexture(
    visual: OwlLetterVisual,
    face: OwlRect,
    seed: Int,
    speckles: List<Triple<Int, Int, Int>>,
    base: Color,
) {
    val P = OwlPalette
    when (visual.texture) {
        OwlTexture.BRICK -> drawBrickWall(face)
        OwlTexture.CHECKER_GREEN -> drawChecker(face, P.SAGE, P.CHECK_GREEN)
        OwlTexture.CHECKER_BW -> drawChecker(face, P.PARCHMENT_LIGHT, Color(0xFF3A2E28))
        OwlTexture.PATCHWORK -> drawPatchwork(face)
        OwlTexture.STARS -> drawStars(face, seed)
        OwlTexture.PARCHMENT, OwlTexture.NONE -> {
            if (base.luminance() > 0.55f) {
                speckles.forEach { (px, py, kind) ->
                    val x = face.left + face.width * (px / 100f)
                    val y = face.top + face.height * (py / 100f)
                    val size = min(face.width, face.height) * if (kind == 0) 0.035f else 0.022f
                    val color = when (kind) {
                        0 -> Color(0xFFB99C78).copy(alpha = 0.30f)
                        1 -> Color(0xFF7A6048).copy(alpha = 0.16f)
                        else -> Color.White.copy(alpha = 0.35f)
                    }
                    drawRect(color, Offset(x, y), Size(size, size))
                }
            } else {
                speckles.take(10).forEach { (px, py, _) ->
                    val x = face.left + face.width * (px / 100f)
                    val y = face.top + face.height * (py / 100f)
                    drawRect(Color.White.copy(alpha = 0.07f), Offset(x, y), Size(min(face.width, face.height) * 0.025f, min(face.width, face.height) * 0.025f))
                }
            }
        }
    }
}

private fun DrawScope.drawBrickWall(face: OwlRect) {
    drawRect(Color(0xFF3B1D18), Offset(face.left, face.top), Size(face.width, face.height))
    val rowH = (face.height / 7f).coerceAtLeast(1f)
    val brickW = rowH * 2.2f
    val gap = (rowH * 0.13f).coerceAtLeast(0.6f)
    val rows = ceil(face.height / rowH).toInt() + 1
    val cols = ceil(face.width / brickW).toInt() + 2
    for (r in 0 until rows) {
        val y = face.top + r * rowH
        val off = if (r % 2 == 0) 0f else -brickW * 0.5f
        for (c in -1 until cols) {
            val x = face.left + off + c * brickW
            val shade = ((r * 7 + c * 13) and 3)
            val col = when (shade) {
                0 -> Color(0xFF9A3632)
                1 -> Color(0xFF8C2D2B)
                2 -> Color(0xFF7A2524)
                else -> Color(0xFF953933)
            }
            val brick = OwlRect(x + gap, y + gap, (brickW - gap * 2f).coerceAtLeast(1f), (rowH - gap * 2f).coerceAtLeast(1f))
            box(brick, col)
            drawRect(col.copy(alpha = 0.55f).let { lerp(col, Color.White, 0.22f) }, Offset(brick.left, brick.top), Size(brick.width, (rowH * 0.09f).coerceAtLeast(0.5f)))
            drawRect(lerp(col, Color.Black, 0.28f), Offset(brick.left, brick.bottom - (rowH * 0.10f).coerceAtLeast(0.5f)), Size(brick.width, (rowH * 0.10f).coerceAtLeast(0.5f)))
        }
    }
}

private fun DrawScope.drawChecker(face: OwlRect, c1: Color, c2: Color) {
    val cell = (face.height / 8f).coerceAtLeast(1f)
    val cols = ceil(face.width / cell).toInt() + 1
    val rows = ceil(face.height / cell).toInt() + 1
    for (r in 0 until rows) {
        for (c in 0 until cols) {
            val color = if ((r + c) % 2 == 0) c1 else c2
            drawRect(color, Offset(face.left + c * cell, face.top + r * cell), Size(cell + 0.4f, cell + 0.4f))
        }
    }
}

private fun DrawScope.drawPatchwork(face: OwlRect) {
    // Harlequin diamond quilt: each diamond is split into four coloured facets.
    val quilt = listOf(
        Color(0xFF8C2D2B), Color(0xFFC9783A), Color(0xFF5C7285), Color(0xFF5E7A6B),
        Color(0xFFD4A24C), Color(0xFF1F2A44), Color(0xFFEFE6D5), Color(0xFFB47C7C),
    )
    drawRect(Color(0xFF241A15), Offset(face.left, face.top), Size(face.width, face.height))
    val cell = (face.height / 3.6f).coerceAtLeast(2f)
    val rows = ceil(face.height / cell).toInt() + 2
    val colsN = ceil(face.width / cell).toInt() + 2
    for (r in 0 until rows) {
        val cy = face.top - cell + r * cell
        val off = if (r % 2 == 0) 0f else cell * 0.5f
        for (c in 0 until colsN) {
            val cx = face.left - cell + c * cell + off
            val i = ((r * 5 + c * 3) % quilt.size + quilt.size) % quilt.size
            val hw = cell * 0.5f
            val hh = cell * 0.5f
            fun facet(ax: Float, ay: Float, bx: Float, by: Float, color: Color) {
                drawPath(Path().apply { moveTo(cx, cy); lineTo(ax, ay); lineTo(bx, by); close() }, color)
            }
            facet(cx, cy - hh, cx + hw, cy, quilt[i])
            facet(cx + hw, cy, cx, cy + hh, quilt[(i + 2) % quilt.size])
            facet(cx, cy + hh, cx - hw, cy, quilt[(i + 4) % quilt.size])
            facet(cx - hw, cy, cx, cy - hh, quilt[(i + 6) % quilt.size])
            val diamond = Path().apply {
                moveTo(cx, cy - hh)
                lineTo(cx + hw, cy)
                lineTo(cx, cy + hh)
                lineTo(cx - hw, cy)
                close()
            }
            drawPath(diamond, Color(0xFF241A15).copy(alpha = 0.70f), style = Stroke(width = (cell * 0.045f).coerceAtLeast(0.6f)))
        }
    }
}

private fun DrawScope.drawStars(face: OwlRect, seed: Int) {
    val rng = Random(seed * 13 + 7)
    repeat(14) {
        val x = face.left + face.width * rng.nextFloat()
        val y = face.top + face.height * rng.nextFloat()
        val s = min(face.width, face.height) * (0.015f + rng.nextFloat() * 0.02f)
        val color = if (it % 3 == 0) OwlPalette.GOLD else Color.White
        drawRect(color.copy(alpha = 0.85f), Offset(x, y), Size(s, s))
        if (it % 4 == 0) {
            drawRect(color.copy(alpha = 0.65f), Offset(x - s * 0.7f, y + s * 0.4f), Size(s * 2.4f, s * 0.35f))
            drawRect(color.copy(alpha = 0.65f), Offset(x + s * 0.15f, y - s * 0.7f), Size(s * 0.35f, s * 2.4f))
        }
    }
}

private fun DrawScope.drawFaceBevelOverlay(face: OwlRect) {
    val bw = min(face.width, face.height) * 0.03f
    drawRect(Color.White.copy(alpha = 0.16f), Offset(face.left, face.top), Size(face.width, bw))
    drawRect(Color.Black.copy(alpha = 0.18f), Offset(face.left, face.bottom - bw * 1.3f), Size(face.width, bw * 1.3f))
}

private fun shieldPath(r: OwlRect): Path = Path().apply {
    moveTo(r.left + r.width * 0.08f, r.top)
    lineTo(r.left + r.width * 0.92f, r.top)
    lineTo(r.right, r.top + r.height * 0.08f)
    lineTo(r.right, r.top + r.height * 0.48f)
    cubicTo(r.right, r.top + r.height * 0.76f, r.left + r.width * 0.66f, r.bottom - r.height * 0.06f, r.cx, r.bottom)
    cubicTo(r.left + r.width * 0.34f, r.bottom - r.height * 0.06f, r.left, r.top + r.height * 0.76f, r.left, r.top + r.height * 0.48f)
    close()
}

private fun DrawScope.drawShield(rect: OwlRect, house: OwlHouse, outline: Color = Color(0xFF261913)) {
    val side = min(rect.width, rect.height)
    if (side <= 1f) return
    val r = OwlRect(rect.cx - side * 0.47f, rect.cy - side * 0.47f, side * 0.94f, side * 0.94f)
    val P = OwlPalette
    // hard print shadow
    drawPath(shieldPath(OwlRect(r.left + side * 0.045f, r.top + side * 0.055f, r.width, r.height)), Color.Black.copy(alpha = 0.38f))
    val bg = when (house) {
        OwlHouse.GRYFFINDOR -> P.BRICK
        OwlHouse.SLYTHERIN -> Color(0xFF2F5D46)
        OwlHouse.RAVENCLAW -> P.FOG
        OwlHouse.HUFFLEPUFF -> Color(0xFFC9973E)
    }
    val innerBg = when (house) {
        OwlHouse.GRYFFINDOR -> P.BRICK_DARK
        OwlHouse.SLYTHERIN -> Color(0xFF234534)
        OwlHouse.RAVENCLAW -> P.NIGHT
        OwlHouse.HUFFLEPUFF -> Color(0xFF8A5236)
    }
    drawPath(shieldPath(r), bg)
    val inner = OwlRect(r.left + r.width * 0.10f, r.top + r.height * 0.09f, r.width * 0.80f, r.height * 0.78f)
    drawPath(shieldPath(inner), innerBg)
    val cx = inner.cx
    val cy = inner.top + inner.height * 0.44f
    val e = inner.width * 0.62f
    when (house) {
        OwlHouse.GRYFFINDOR -> {
            // Lion: gold mane + face + red tongue.
            drawCircle(P.GOLD, e * 0.42f, Offset(cx, cy))
            for (i in 0 until 8) {
                val ang = Math.toRadians((i * 45).toDouble())
                val px = cx + cos(ang).toFloat() * e * 0.40f
                val py = cy + sin(ang).toFloat() * e * 0.40f
                drawCircle(P.GOLD, e * 0.12f, Offset(px, py))
            }
            drawCircle(Color(0xFFE0B45E), e * 0.25f, Offset(cx, cy + e * 0.02f))
            drawCircle(Color(0xFF2A1A12), e * 0.055f, Offset(cx - e * 0.11f, cy - e * 0.05f))
            drawCircle(Color(0xFF2A1A12), e * 0.055f, Offset(cx + e * 0.11f, cy - e * 0.05f))
            drawRect(Color(0xFF2A1A12), Offset(cx - e * 0.05f, cy + e * 0.10f), Size(e * 0.10f, e * 0.07f))
            drawRect(P.BRICK, Offset(cx - e * 0.04f, cy + e * 0.18f), Size(e * 0.08f, e * 0.09f))
        }
        OwlHouse.RAVENCLAW -> {
            // Eagle / raven: silver spread wings + body.
            val wing = Path().apply {
                moveTo(cx, cy)
                lineTo(cx - e * 0.66f, cy - e * 0.38f)
                lineTo(cx - e * 0.46f, cy + e * 0.02f)
                lineTo(cx - e * 0.58f, cy + e * 0.28f)
                lineTo(cx - e * 0.16f, cy + e * 0.18f)
                close()
            }
            drawPath(wing, P.SILVER)
            val wingR = Path().apply {
                moveTo(cx, cy)
                lineTo(cx + e * 0.66f, cy - e * 0.38f)
                lineTo(cx + e * 0.46f, cy + e * 0.02f)
                lineTo(cx + e * 0.58f, cy + e * 0.28f)
                lineTo(cx + e * 0.16f, cy + e * 0.18f)
                close()
            }
            drawPath(wingR, P.SILVER)
            drawCircle(P.SILVER, e * 0.20f, Offset(cx, cy + e * 0.04f))
            drawCircle(Color(0xFF2A1A12), e * 0.07f, Offset(cx, cy - e * 0.06f))
            drawRect(P.GOLD, Offset(cx - e * 0.04f, cy + e * 0.02f), Size(e * 0.08f, e * 0.10f))
        }
        OwlHouse.HUFFLEPUFF -> {
            // Badger: brown/cream striped face.
            drawOvalHard(OwlRect(cx - e * 0.36f, cy - e * 0.30f, e * 0.72f, e * 0.64f), P.PARCHMENT_LIGHT)
            drawRect(Color(0xFF4A3328), Offset(cx - e * 0.34f, cy - e * 0.26f), Size(e * 0.14f, e * 0.46f))
            drawRect(Color(0xFF4A3328), Offset(cx + e * 0.20f, cy - e * 0.26f), Size(e * 0.14f, e * 0.46f))
            drawCircle(Color(0xFF2A1A12), e * 0.055f, Offset(cx - e * 0.16f, cy - e * 0.06f))
            drawCircle(Color(0xFF2A1A12), e * 0.055f, Offset(cx + e * 0.16f, cy - e * 0.06f))
            drawOvalHard(OwlRect(cx - e * 0.13f, cy + e * 0.02f, e * 0.26f, e * 0.20f), Color(0xFF3A2E28))
        }
        OwlHouse.SLYTHERIN -> {
            // Snake: silver S-curve with head.
            val s = Path().apply {
                moveTo(cx + e * 0.30f, cy - e * 0.34f)
                cubicTo(cx - e * 0.30f, cy - e * 0.44f, cx - e * 0.34f, cy - e * 0.06f, cx, cy - e * 0.04f)
                cubicTo(cx + e * 0.34f, cy - e * 0.02f, cx + e * 0.32f, cy + e * 0.38f, cx - e * 0.28f, cy + e * 0.34f)
            }
            drawPath(s, P.SILVER, style = Stroke(width = (e * 0.15f).coerceAtLeast(1f), cap = StrokeCap.Round))
            drawCircle(P.SILVER, e * 0.13f, Offset(cx + e * 0.28f, cy - e * 0.34f))
            drawCircle(P.BRICK, e * 0.04f, Offset(cx + e * 0.32f, cy - e * 0.37f))
        }
    }
    // Outline + top-left shine.
    drawPath(shieldPath(r), outline, style = Stroke(width = (side * 0.075f).coerceAtLeast(1f)))
    drawPath(shieldPath(inner), Color.White.copy(alpha = 0.20f), style = Stroke(width = (side * 0.025f).coerceAtLeast(0.5f)))
    drawLine(
        color = Color.White.copy(alpha = 0.35f),
        start = Offset(r.left + r.width * 0.18f, r.top + r.height * 0.10f),
        end = Offset(r.left + r.width * 0.42f, r.top + r.height * 0.10f),
        strokeWidth = (side * 0.04f).coerceAtLeast(0.6f),
        cap = StrokeCap.Round,
    )
}

private fun DrawScope.drawOvalHard(rect: OwlRect, color: Color) {
    // Hard-edged oval built from stacked rects so it keeps the retro print feel.
    val steps = 9
    for (i in 0 until steps) {
        val t = (i + 0.5f) / steps
        val half = kotlin.math.sqrt((1f - (2f * t - 1f) * (2f * t - 1f)).coerceAtLeast(0f)) * rect.width * 0.5f
        drawRect(
            color = color,
            topLeft = Offset(rect.cx - half, rect.top + rect.height * i / steps),
            size = Size(half * 2f, rect.height / steps + 0.4f),
        )
    }
}

private fun DrawScope.drawCompass(rect: OwlRect) {
    val P = OwlPalette
    val r = squareIn(rect, 0.96f)
    val side = r.width
    val c = Offset(r.cx, r.cy)
    drawCircle(Color(0xFF142036), side * 0.47f, c)
    drawCircle(P.BRICK, side * 0.44f, c, style = Stroke(width = (side * 0.07f).coerceAtLeast(1f)))
    drawCircle(P.GOLD, side * 0.40f, c, style = Stroke(width = (side * 0.035f).coerceAtLeast(0.8f)))
    // 8-point compass / sun burst: long cardinal rays + short diagonal rays.
    for (i in 0 until 8) {
        val long = i % 2 == 0
        val len = if (long) side * 0.44f else side * 0.28f
        val halfW = if (long) side * 0.075f else side * 0.050f
        val ang = Math.toRadians((i * 45 - 90).toDouble())
        val dir = Offset(cos(ang).toFloat(), sin(ang).toFloat())
        val perp = Offset(-dir.y, dir.x)
        val tip = Offset(c.x + dir.x * len, c.y + dir.y * len)
        val b1 = Offset(c.x + perp.x * halfW, c.y + perp.y * halfW)
        val b2 = Offset(c.x - perp.x * halfW, c.y - perp.y * halfW)
        drawPath(Path().apply { moveTo(tip.x, tip.y); lineTo(b1.x, b1.y); lineTo(b2.x, b2.y); close() }, P.GOLD)
        val mid = Offset(c.x + dir.x * len * 0.55f, c.y + dir.y * len * 0.55f)
        drawPath(Path().apply { moveTo(mid.x, mid.y); lineTo(b1.x, b1.y); lineTo(b2.x, b2.y); close() }, Color(0xFFE9C16F))
    }
    drawCircle(P.CREAM, side * 0.125f, c)
    drawCircle(P.GOLD, side * 0.10f, c, style = Stroke(width = (side * 0.025f).coerceAtLeast(0.6f)))
    drawCircle(P.BRICK, side * 0.062f, c)
    drawCircle(Color(0xFFFF8A7A), side * 0.020f, Offset(c.x - side * 0.02f, c.y - side * 0.02f))
}

private fun DrawScope.drawOwlMotif(visual: OwlLetterVisual, art: OwlRect, face: OwlRect) {
    val house = visual.house
    when (visual.motif) {
        OwlMotif.NONE -> if (house != null) drawShield(art, house)
        OwlMotif.COMPASS -> drawCompass(art)
        OwlMotif.OWL_BOOK -> drawOwlBook(art)
        OwlMotif.OWL_BADGER -> {
            drawOwlBook(art)
            val side = art.height * 0.46f
            drawShield(OwlRect(art.right - side * 0.95f, art.bottom - side * 0.95f, side, side), OwlHouse.HUFFLEPUFF)
        }
        OwlMotif.OWL_ENVELOPE -> drawSnowyOwl(art, envelope = true)
        OwlMotif.SNOWY_OWL -> drawSnowyOwl(art, envelope = true)
        OwlMotif.WIZARD -> drawWizard(art, visual.accent)
        OwlMotif.SNITCH -> drawSnitch(art)
        OwlMotif.KEY_SHIELD -> drawKeyShield(art)
        OwlMotif.POTION_WAND -> drawPotionWand(art)
        OwlMotif.PATCH -> drawPatchBadge(art)
        OwlMotif.CROSSED -> drawCrossed(art)
        OwlMotif.CHESS -> drawChess(art)
        OwlMotif.HALL -> drawHall(art, visual.background)
        OwlMotif.CART -> drawCart(art, face)
        OwlMotif.SPACE_WIZARDS -> drawSpaceWizards(art)
        OwlMotif.CASTLE -> drawCastle(art, face, reflect = false)
        OwlMotif.CASTLE_REFLECT -> drawCastle(art, face, reflect = true)
        OwlMotif.RAVEN -> drawRaven(art)
        OwlMotif.STAR_MOON -> drawStarMoon(art)
        OwlMotif.SWORD -> drawSword(art)
        OwlMotif.PICKAXE -> drawPickaxe(art)
    }
}

private fun DrawScope.drawSword(rect: OwlRect) {
    val r = squareIn(rect, 0.92f)
    val s = r.width
    val P = OwlPalette
    val cx = r.cx
    val bladeTop = r.top + s * 0.05f
    val guardY = r.top + s * 0.66f
    val gripBottom = r.top + s * 0.95f
    // Blade: tapered silver with a centre fuller and pale edge.
    val blade = Path().apply {
        moveTo(cx, bladeTop)
        lineTo(cx + s * 0.115f, guardY - s * 0.16f)
        lineTo(cx + s * 0.075f, guardY)
        lineTo(cx - s * 0.075f, guardY)
        lineTo(cx - s * 0.115f, guardY - s * 0.16f)
        close()
    }
    drawPath(Path().apply { addPath(blade, Offset(s * 0.035f, s * 0.035f)) }, Color.Black.copy(alpha = 0.32f))
    drawPath(blade, P.SILVER)
    drawLine(Color(0xFF3E4E5E), Offset(cx, bladeTop + s * 0.05f), Offset(cx, guardY), (s * 0.032f).coerceAtLeast(0.6f))
    drawLine(Color.White.copy(alpha = 0.72f), Offset(cx - s * 0.048f, bladeTop + s * 0.17f), Offset(cx - s * 0.048f, guardY - s * 0.08f), (s * 0.022f).coerceAtLeast(0.5f))
    drawPath(blade, Color(0xFF3E4E5E), style = Stroke(width = (s * 0.03f).coerceAtLeast(0.6f)))
    // Gold crossguard with a red stone.
    drawRoundRect(P.GOLD, Offset(cx - s * 0.28f, guardY - s * 0.045f), Size(s * 0.56f, s * 0.105f), CornerRadius(s * 0.045f, s * 0.045f))
    drawCircle(P.BRICK, s * 0.05f, Offset(cx, guardY + s * 0.008f))
    // Grip with gold wrap, gold pommel.
    drawRect(Color(0xFF5E3D28), Offset(cx - s * 0.048f, guardY + s * 0.06f), Size(s * 0.096f, s * 0.19f))
    for (i in 0 until 3) {
        drawRect(P.GOLD.copy(alpha = 0.72f), Offset(cx - s * 0.048f, guardY + s * (0.085f + i * 0.06f)), Size(s * 0.096f, s * 0.02f))
    }
    drawCircle(P.GOLD, s * 0.075f, Offset(cx, gripBottom - s * 0.03f))
    drawCircle(P.CARAMEL, s * 0.032f, Offset(cx - s * 0.018f, gripBottom - s * 0.05f))
}

private fun DrawScope.drawPickaxe(rect: OwlRect) {
    val r = squareIn(rect, 0.94f)
    val s = r.width
    val P = OwlPalette
    // Diagonal wooden handle, bottom-left to top-right.
    val h1 = Offset(r.left + s * 0.16f, r.top + s * 0.90f)
    val h2 = Offset(r.right - s * 0.22f, r.top + s * 0.20f)
    drawLine(Color.Black.copy(alpha = 0.30f), Offset(h1.x + s * 0.035f, h1.y + s * 0.03f), Offset(h2.x + s * 0.035f, h2.y + s * 0.03f), (s * 0.13f).coerceAtLeast(1f), StrokeCap.Round)
    drawLine(Color(0xFF8A5236), h1, h2, (s * 0.10f).coerceAtLeast(1f), StrokeCap.Round)
    drawLine(Color(0xFFB98A5E), Offset(h1.x + s * 0.01f, h1.y - s * 0.02f), Offset(h2.x - s * 0.01f, h2.y + s * 0.02f), (s * 0.03f).coerceAtLeast(0.6f), StrokeCap.Round)
    // Curved silver pick head at the top end.
    val head = Path().apply {
        moveTo(r.right - s * 0.52f, r.top + s * 0.08f)
        cubicTo(r.right - s * 0.34f, r.top + s * 0.24f, r.right - s * 0.12f, r.top + s * 0.32f, r.right - s * 0.02f, r.top + s * 0.64f)
        cubicTo(r.right - s * 0.22f, r.top + s * 0.46f, r.right - s * 0.44f, r.top + s * 0.42f, r.right - s * 0.64f, r.top + s * 0.34f)
        close()
    }
    drawPath(head, P.SILVER)
    drawPath(head, Color(0xFF3E4E5E), style = Stroke(width = (s * 0.035f).coerceAtLeast(0.6f)))
    drawLine(P.GOLD, Offset(r.right - s * 0.38f, r.top + s * 0.28f), Offset(r.right - s * 0.22f, r.top + s * 0.46f), (s * 0.075f).coerceAtLeast(0.8f), StrokeCap.Round)
    drawCircle(P.GOLD, s * 0.055f, Offset(r.right - s * 0.30f, r.top + s * 0.37f))
    drawCircle(Color.White.copy(alpha = 0.5f), s * 0.022f, Offset(r.right - s * 0.315f, r.top + s * 0.355f))
}

private fun DrawScope.drawOwlBook(rect: OwlRect) {
    val P = OwlPalette
    val r = rect
    val h = r.height
    // Open book at the bottom.
    val bookTop = r.top + h * 0.62f
    val bookH = h * 0.30f
    val book = OwlRect(r.cx - h * 0.34f, bookTop, h * 0.68f, bookH)
    box(OwlRect(book.left - h * 0.03f, book.top - h * 0.02f, book.width + h * 0.06f, book.height + h * 0.04f), Color(0xFF3A2418))
    val pageL = Path().apply {
        moveTo(book.cx, book.top + book.height * 0.10f)
        lineTo(book.left + book.width * 0.06f, book.top)
        lineTo(book.left + book.width * 0.06f, book.bottom - book.height * 0.10f)
        lineTo(book.cx, book.bottom)
        close()
    }
    val pageR = Path().apply {
        moveTo(book.cx, book.top + book.height * 0.10f)
        lineTo(book.right - book.width * 0.06f, book.top)
        lineTo(book.right - book.width * 0.06f, book.bottom - book.height * 0.10f)
        lineTo(book.cx, book.bottom)
        close()
    }
    drawPath(pageL, P.CREAM)
    drawPath(pageR, P.PARCHMENT_LIGHT)
    drawLine(P.TERRACOTTA, Offset(book.cx, book.top + book.height * 0.10f), Offset(book.cx, book.bottom), (h * 0.025f).coerceAtLeast(0.6f))
    // Tiny text lines on pages.
    for (i in 0 until 3) {
        val y = book.top + book.height * (0.26f + i * 0.20f)
        drawRect(P.SUBTITLE.copy(alpha = 0.7f), Offset(book.left + book.width * 0.13f, y), Size(book.width * 0.28f, book.height * 0.05f))
        drawRect(P.SUBTITLE.copy(alpha = 0.7f), Offset(book.cx + book.width * 0.09f, y), Size(book.width * 0.28f, book.height * 0.05f))
    }
    // Owl perched on the book.
    val owlW = h * 0.46f
    val owlH = h * 0.46f
    val owl = OwlRect(r.cx - owlW / 2f, bookTop - owlH * 0.92f, owlW, owlH)
    drawOvalHard(OwlRect(owl.left, owl.top + owl.height * 0.18f, owl.width, owl.height * 0.82f), Color(0xFF7A5236))
    drawOvalHard(OwlRect(owl.left + owl.width * 0.14f, owl.top + owl.height * 0.36f, owl.width * 0.72f, owl.height * 0.56f), Color(0xFFC99B6B))
    // Ear tufts.
    drawPath(Path().apply { moveTo(owl.left + owl.width * 0.12f, owl.top + owl.height * 0.24f); lineTo(owl.left + owl.width * 0.08f, owl.top); lineTo(owl.left + owl.width * 0.30f, owl.top + owl.height * 0.14f); close() }, Color(0xFF5E3D28))
    drawPath(Path().apply { moveTo(owl.right - owl.width * 0.12f, owl.top + owl.height * 0.24f); lineTo(owl.right - owl.width * 0.08f, owl.top); lineTo(owl.right - owl.width * 0.30f, owl.top + owl.height * 0.14f); close() }, Color(0xFF5E3D28))
    // Eyes: big cream discs with dark pupils + gold ring.
    val eyeY = owl.top + owl.height * 0.46f
    drawCircle(P.CREAM, owl.width * 0.17f, Offset(owl.cx - owl.width * 0.19f, eyeY))
    drawCircle(P.CREAM, owl.width * 0.17f, Offset(owl.cx + owl.width * 0.19f, eyeY))
    drawCircle(P.GOLD, owl.width * 0.115f, Offset(owl.cx - owl.width * 0.19f, eyeY))
    drawCircle(P.GOLD, owl.width * 0.115f, Offset(owl.cx + owl.width * 0.19f, eyeY))
    drawCircle(Color(0xFF1E1512), owl.width * 0.065f, Offset(owl.cx - owl.width * 0.19f, eyeY))
    drawCircle(Color(0xFF1E1512), owl.width * 0.065f, Offset(owl.cx + owl.width * 0.19f, eyeY))
    // Beak.
    drawPath(Path().apply { moveTo(owl.cx, eyeY + owl.height * 0.10f); lineTo(owl.cx - owl.width * 0.07f, eyeY + owl.height * 0.20f); lineTo(owl.cx + owl.width * 0.07f, eyeY + owl.height * 0.20f); close() }, P.CARAMEL)
    // Wing feathers.
    drawRect(Color(0xFF5E3D28), Offset(owl.left + owl.width * 0.06f, owl.top + owl.height * 0.52f), Size(owl.width * 0.16f, owl.height * 0.34f))
    drawRect(Color(0xFF5E3D28), Offset(owl.right - owl.width * 0.22f, owl.top + owl.height * 0.52f), Size(owl.width * 0.16f, owl.height * 0.34f))
}

private fun DrawScope.drawSnowyOwl(rect: OwlRect, envelope: Boolean) {
    val P = OwlPalette
    val h = rect.height
    // Fixed-aspect scene centred on the key: long snowy-owl bars extend the fog sky, never the owl.
    val sceneW = min(rect.width, h * 1.72f)
    val r = OwlRect(rect.cx - sceneW / 2f, rect.top, sceneW, h)
    val cx = r.cx
    val cy = r.top + h * 0.54f
    // Spread wings (white, layered feather notches).
    val wingL = Path().apply {
        moveTo(cx - h * 0.04f, cy - h * 0.06f)
        lineTo(r.left + h * 0.02f, cy - h * 0.34f)
        lineTo(r.left + h * 0.10f, cy - h * 0.04f)
        lineTo(r.left + h * 0.04f, cy + h * 0.14f)
        lineTo(r.left + h * 0.20f, cy + h * 0.10f)
        lineTo(cx - h * 0.08f, cy + h * 0.16f)
        close()
    }
    val wingR = Path().apply {
        moveTo(cx + h * 0.04f, cy - h * 0.06f)
        lineTo(r.right - h * 0.02f, cy - h * 0.34f)
        lineTo(r.right - h * 0.10f, cy - h * 0.04f)
        lineTo(r.right - h * 0.04f, cy + h * 0.14f)
        lineTo(r.right - h * 0.20f, cy + h * 0.10f)
        lineTo(cx + h * 0.08f, cy + h * 0.16f)
        close()
    }
    drawPath(wingL, P.CREAM)
    drawPath(wingR, P.CREAM)
    drawPath(wingL, Color(0xFF3E4E5E), style = Stroke(width = (h * 0.022f).coerceAtLeast(0.6f)))
    drawPath(wingR, Color(0xFF3E4E5E), style = Stroke(width = (h * 0.022f).coerceAtLeast(0.6f)))
    // Feather bars.
    for (i in 0 until 3) {
        val dy = cy - h * 0.20f + i * h * 0.09f
        drawLine(Color(0xFF7C8FA0), Offset(r.left + h * 0.14f, dy), Offset(cx - h * 0.12f, dy + h * 0.04f), (h * 0.022f).coerceAtLeast(0.6f))
        drawLine(Color(0xFF7C8FA0), Offset(r.right - h * 0.14f, dy), Offset(cx + h * 0.12f, dy + h * 0.04f), (h * 0.022f).coerceAtLeast(0.6f))
    }
    // Body + head.
    drawOvalHard(OwlRect(cx - h * 0.16f, cy - h * 0.02f, h * 0.32f, h * 0.40f), P.CREAM)
    drawCircle(P.CREAM, h * 0.17f, Offset(cx, cy - h * 0.12f))
    // Ear tufts.
    drawPath(Path().apply { moveTo(cx - h * 0.15f, cy - h * 0.20f); lineTo(cx - h * 0.14f, cy - h * 0.34f); lineTo(cx - h * 0.04f, cy - h * 0.24f); close() }, P.CREAM)
    drawPath(Path().apply { moveTo(cx + h * 0.15f, cy - h * 0.20f); lineTo(cx + h * 0.14f, cy - h * 0.34f); lineTo(cx + h * 0.04f, cy - h * 0.24f); close() }, P.CREAM)
    // Round face disc, eyes and beak.
    drawCircle(P.PARCHMENT_LIGHT, h * 0.125f, Offset(cx, cy - h * 0.12f))
    drawCircle(Color(0xFF1E1512), h * 0.034f, Offset(cx - h * 0.055f, cy - h * 0.13f))
    drawCircle(Color(0xFF1E1512), h * 0.034f, Offset(cx + h * 0.055f, cy - h * 0.13f))
    drawPath(Path().apply { moveTo(cx, cy - h * 0.09f); lineTo(cx - h * 0.035f, cy - h * 0.045f); lineTo(cx + h * 0.035f, cy - h * 0.045f); close() }, P.GOLD)
    // Envelope held in talons.
    if (envelope) {
        val env = OwlRect(cx - h * 0.14f, cy + h * 0.16f, h * 0.28f, h * 0.18f)
        box(env, P.PARCHMENT_LIGHT)
        drawRect(Color(0xFF4A3328), Offset(env.left, env.top), Size(env.width, (h * 0.025f).coerceAtLeast(0.6f)))
        drawRect(Color(0xFF4A3328), Offset(env.left, env.bottom - (h * 0.025f).coerceAtLeast(0.6f)), Size(env.width, (h * 0.025f).coerceAtLeast(0.6f)))
        drawLine(Color(0xFF4A3328), Offset(env.left, env.top), Offset(env.cx, env.cy), (h * 0.022f).coerceAtLeast(0.6f))
        drawLine(Color(0xFF4A3328), Offset(env.right, env.top), Offset(env.cx, env.cy), (h * 0.022f).coerceAtLeast(0.6f))
        drawCircle(P.BRICK, h * 0.03f, Offset(env.cx, env.cy + h * 0.01f))
    }
    // Crescent moon + tiny stars (kept near the owl, extra stars fill long bars).
    drawCrescent(OwlRect(r.left + h * 0.04f, r.top + h * 0.04f, h * 0.20f, h * 0.20f), P.GOLD, P.FOG)
    drawStar4(Offset(r.right - h * 0.14f, r.top + h * 0.14f), h * 0.08f, P.GOLD)
    drawStar4(Offset(r.left + h * 0.22f, r.top + h * 0.32f), h * 0.055f, P.CREAM)
    if (rect.width > sceneW * 1.12f) {
        for (i in 0 until 4) {
            val sx = if (i % 2 == 0) rect.left + (rect.width - sceneW) * (0.35f + i * 0.15f) else rect.right - (rect.width - sceneW) * (0.35f + i * 0.15f)
            drawStar4(Offset(sx, r.top + h * (0.22f + (i % 3) * 0.18f)), h * 0.055f, if (i % 2 == 0) P.GOLD else P.CREAM)
        }
    }
}

private fun DrawScope.drawRaven(rect: OwlRect) {
    val r = squareIn(rect, 0.92f)
    val side = r.width
    val P = OwlPalette
    val cx = r.cx
    val cy = r.cy
    // Moon disc behind.
    drawCircle(Color(0xFF7E96A8).copy(alpha = 0.55f), side * 0.36f, Offset(cx, cy - side * 0.04f))
    val wing = Path().apply {
        moveTo(cx, cy)
        lineTo(r.left + side * 0.03f, cy - side * 0.30f)
        lineTo(r.left + side * 0.14f, cy - side * 0.02f)
        lineTo(r.left + side * 0.08f, cy + side * 0.22f)
        lineTo(r.left + side * 0.28f, cy + side * 0.12f)
        lineTo(cx, cy + side * 0.18f)
        close()
    }
    val wingR = Path().apply {
        moveTo(cx, cy)
        lineTo(r.right - side * 0.03f, cy - side * 0.30f)
        lineTo(r.right - side * 0.14f, cy - side * 0.02f)
        lineTo(r.right - side * 0.08f, cy + side * 0.22f)
        lineTo(r.right - side * 0.28f, cy + side * 0.12f)
        lineTo(cx, cy + side * 0.18f)
        close()
    }
    drawPath(wing, P.CREAM)
    drawPath(wingR, P.CREAM)
    drawOvalHard(OwlRect(cx - side * 0.13f, cy - side * 0.06f, side * 0.26f, side * 0.36f), P.CREAM)
    drawCircle(P.CREAM, side * 0.115f, Offset(cx + side * 0.02f, cy - side * 0.16f))
    // Beak + eye.
    drawPath(Path().apply { moveTo(cx + side * 0.12f, cy - side * 0.17f); lineTo(cx + side * 0.24f, cy - side * 0.13f); lineTo(cx + side * 0.12f, cy - side * 0.09f); close() }, P.GOLD)
    drawCircle(Color(0xFF1E1512), side * 0.03f, Offset(cx + side * 0.06f, cy - side * 0.17f))
    drawRect(Color(0xFF7C8FA0), Offset(cx - side * 0.10f, cy + side * 0.04f), Size(side * 0.20f, side * 0.025f))
    drawRect(Color(0xFF7C8FA0), Offset(cx - side * 0.07f, cy + side * 0.10f), Size(side * 0.14f, side * 0.025f))
}

private fun DrawScope.drawStarMoon(rect: OwlRect) {
    val r = squareIn(rect, 0.94f)
    val P = OwlPalette
    drawCrescent(OwlRect(r.left + r.width * 0.06f, r.top + r.height * 0.08f, r.width * 0.62f, r.height * 0.62f), P.GOLD, P.PARCHMENT)
    drawStar4(Offset(r.left + r.width * 0.78f, r.top + r.height * 0.28f), r.width * 0.24f, P.GOLD)
    drawStar4(Offset(r.left + r.width * 0.70f, r.top + r.height * 0.76f), r.width * 0.14f, Color(0xFF8A5236))
}

private fun DrawScope.drawCrescent(rect: OwlRect, color: Color, cutColor: Color) {
    drawCircle(color, rect.width * 0.46f, Offset(rect.cx, rect.cy))
    drawCircle(cutColor, rect.width * 0.40f, Offset(rect.cx + rect.width * 0.20f, rect.cy - rect.height * 0.06f))
}

private fun DrawScope.drawStar4(center: Offset, radius: Float, color: Color) {
    if (radius <= 0f) return
    val path = Path().apply {
        moveTo(center.x, center.y - radius)
        lineTo(center.x + radius * 0.28f, center.y - radius * 0.28f)
        lineTo(center.x + radius, center.y)
        lineTo(center.x + radius * 0.28f, center.y + radius * 0.28f)
        lineTo(center.x, center.y + radius)
        lineTo(center.x - radius * 0.28f, center.y + radius * 0.28f)
        lineTo(center.x - radius, center.y)
        lineTo(center.x - radius * 0.28f, center.y - radius * 0.28f)
        close()
    }
    drawPath(path, color)
}

private fun DrawScope.drawWizard(rect: OwlRect, scarf: Color) {
    val figureH = rect.height * 0.94f
    val figureW = min(rect.width, figureH * 0.58f)
    val cx = rect.cx
    val bottom = rect.bottom - rect.height * 0.03f
    val top = bottom - figureH
    val dark = Color(0xFF2A1D18)
    // Legs (walking stance).
    box(OwlRect(cx - figureW * 0.20f, bottom - figureH * 0.24f, figureW * 0.15f, figureH * 0.24f), dark)
    box(OwlRect(cx + figureW * 0.06f, bottom - figureH * 0.24f, figureW * 0.15f, figureH * 0.24f), dark)
    // Robe trapezoid.
    val robe = Path().apply {
        moveTo(cx - figureW * 0.22f, top + figureH * 0.26f)
        lineTo(cx + figureW * 0.22f, top + figureH * 0.26f)
        lineTo(cx + figureW * 0.36f, bottom - figureH * 0.16f)
        lineTo(cx - figureW * 0.36f, bottom - figureH * 0.16f)
        close()
    }
    drawPath(robe, dark)
    drawPath(robe, Color.White.copy(alpha = 0.16f), style = Stroke(width = (rect.height * 0.018f).coerceAtLeast(0.6f)))
    // Arms.
    drawLine(dark, Offset(cx - figureW * 0.20f, top + figureH * 0.34f), Offset(cx - figureW * 0.36f, top + figureH * 0.56f), (figureW * 0.13f).coerceAtLeast(1f), StrokeCap.Round)
    drawLine(dark, Offset(cx + figureW * 0.20f, top + figureH * 0.34f), Offset(cx + figureW * 0.36f, top + figureH * 0.54f), (figureW * 0.13f).coerceAtLeast(1f), StrokeCap.Round)
    // Scarf stripe.
    drawRect(scarf, Offset(cx - figureW * 0.21f, top + figureH * 0.25f), Size(figureW * 0.42f, figureH * 0.075f))
    drawRect(scarf, Offset(cx + figureW * 0.04f, top + figureH * 0.30f), Size(figureW * 0.10f, figureH * 0.17f))
    // Head + pointed hat.
    drawCircle(Color(0xFFE3C3A0), figureW * 0.16f, Offset(cx, top + figureH * 0.19f))
    val hat = Path().apply {
        moveTo(cx + figureW * 0.06f, top + figureH * 0.03f)
        lineTo(cx - figureW * 0.20f, top + figureH * 0.15f)
        lineTo(cx + figureW * 0.20f, top + figureH * 0.15f)
        close()
    }
    drawPath(hat, dark)
    drawRect(dark, Offset(cx - figureW * 0.24f, top + figureH * 0.135f), Size(figureW * 0.48f, figureH * 0.035f))
    // Tiny wand.
    drawLine(Color(0xFFB98A5E), Offset(cx + figureW * 0.34f, top + figureH * 0.52f), Offset(cx + figureW * 0.44f, top + figureH * 0.34f), (figureW * 0.045f).coerceAtLeast(0.7f), StrokeCap.Round)
}

private fun DrawScope.drawSnitch(rect: OwlRect) {
    val r = squareIn(rect, 0.96f)
    val side = r.width
    val P = OwlPalette
    val cx = r.cx
    val cy = r.cy
    // Wings.
    val wingL = Path().apply {
        moveTo(cx - side * 0.06f, cy)
        lineTo(r.left, cy - side * 0.30f)
        lineTo(r.left + side * 0.10f, cy - side * 0.10f)
        lineTo(r.left + side * 0.04f, cy + side * 0.12f)
        lineTo(cx - side * 0.08f, cy + side * 0.10f)
        close()
    }
    val wingR = Path().apply {
        moveTo(cx + side * 0.06f, cy)
        lineTo(r.right, cy - side * 0.30f)
        lineTo(r.right - side * 0.10f, cy - side * 0.10f)
        lineTo(r.right - side * 0.04f, cy + side * 0.12f)
        lineTo(cx + side * 0.08f, cy + side * 0.10f)
        close()
    }
    drawPath(wingL, P.CREAM)
    drawPath(wingR, P.CREAM)
    drawPath(wingL, Color(0xFF5A3A20), style = Stroke(width = (side * 0.03f).coerceAtLeast(0.6f)))
    drawPath(wingR, Color(0xFF5A3A20), style = Stroke(width = (side * 0.03f).coerceAtLeast(0.6f)))
    // Gold ball.
    drawCircle(P.CARAMEL, side * 0.14f, Offset(cx + side * 0.03f, cy + side * 0.16f))
    drawCircle(P.GOLD, side * 0.13f, Offset(cx, cy + side * 0.12f))
    drawCircle(Color(0xFFFFE6A0), side * 0.045f, Offset(cx - side * 0.04f, cy + side * 0.07f))
    drawRect(P.GOLD.copy(alpha = 0.7f), Offset(cx - side * 0.20f, cy + side * 0.12f), Size(side * 0.36f, side * 0.025f))
}

private fun DrawScope.drawKeyShield(rect: OwlRect) {
    val r = squareIn(rect, 0.92f)
    val s = r.width
    val P = OwlPalette
    // Small shield backdrop.
    val shieldRect = OwlRect(r.left + s * 0.26f, r.top + s * 0.20f, s * 0.66f, s * 0.66f)
    drawShield(shieldRect, OwlHouse.RAVENCLAW)
    // Silver key across it.
    val key = Offset(r.left + s * 0.10f, r.top + s * 0.22f)
    val tip = Offset(r.left + s * 0.88f, r.top + s * 0.80f)
    drawLine(P.SILVER, key, tip, (s * 0.10f).coerceAtLeast(1f), StrokeCap.Round)
    drawLine(Color(0xFF3E4E5E), key, tip, (s * 0.035f).coerceAtLeast(0.6f))
    drawCircle(P.SILVER, s * 0.15f, key, style = Stroke(width = (s * 0.075f).coerceAtLeast(1f)))
    // Key teeth.
    drawLine(P.SILVER, Offset(r.left + s * 0.72f, r.top + s * 0.64f), Offset(r.left + s * 0.78f, r.top + s * 0.50f), (s * 0.075f).coerceAtLeast(1f), StrokeCap.Round)
    drawLine(P.SILVER, Offset(r.left + s * 0.80f, r.top + s * 0.72f), Offset(r.left + s * 0.88f, r.top + s * 0.60f), (s * 0.075f).coerceAtLeast(1f), StrokeCap.Round)
}

private fun DrawScope.drawPotionWand(rect: OwlRect) {
    val r = squareIn(rect, 0.96f)
    val s = r.width
    val P = OwlPalette
    // Potion bottle.
    val bottle = OwlRect(r.left + s * 0.18f, r.top + s * 0.26f, s * 0.42f, s * 0.58f)
    box(OwlRect(r.left + s * 0.30f, r.top + s * 0.12f, s * 0.18f, s * 0.18f), P.PARCHMENT_LIGHT)
    drawRect(Color(0xFF3A2E28), Offset(r.left + s * 0.27f, r.top + s * 0.08f), Size(s * 0.24f, s * 0.07f))
    drawOvalHard(bottle, Color(0xFFD8E4E2))
    drawOvalHard(OwlRect(bottle.left + bottle.width * 0.10f, bottle.top + bottle.height * 0.34f, bottle.width * 0.80f, bottle.height * 0.60f), P.BRICK)
    drawOvalHard(OwlRect(bottle.left + bottle.width * 0.28f, bottle.top + bottle.height * 0.46f, bottle.width * 0.20f, bottle.height * 0.13f), Color(0xFFFF8A7A))
    drawCircle(P.PARCHMENT_LIGHT, s * 0.035f, Offset(bottle.cx + bottle.width * 0.16f, bottle.top + bottle.height * 0.76f))
    drawCircle(P.PARCHMENT_LIGHT, s * 0.025f, Offset(bottle.cx - bottle.width * 0.10f, bottle.top + bottle.height * 0.62f))
    // Wand.
    drawLine(Color(0xFF5E3D28), Offset(r.left + s * 0.46f, r.top + s * 0.86f), Offset(r.right - s * 0.08f, r.top + s * 0.22f), (s * 0.075f).coerceAtLeast(1f), StrokeCap.Round)
    drawLine(P.CREAM, Offset(r.right - s * 0.08f, r.top + s * 0.22f), Offset(r.right - s * 0.16f, r.top + s * 0.10f), (s * 0.045f).coerceAtLeast(0.7f), StrokeCap.Round)
    drawStar4(Offset(r.right - s * 0.20f, r.top + s * 0.14f), s * 0.12f, P.GOLD)
    drawStar4(Offset(r.right - s * 0.10f, r.top + s * 0.34f), s * 0.06f, P.CREAM)
}

private fun DrawScope.drawPatchBadge(rect: OwlRect) {
    val r = squareIn(rect, 0.90f)
    val s = r.width
    val P = OwlPalette
    val diamond = Path().apply {
        moveTo(r.cx, r.top)
        lineTo(r.right, r.cy)
        lineTo(r.cx, r.bottom)
        lineTo(r.left, r.cy)
        close()
    }
    drawPath(diamond, P.NAVY)
    val colors = listOf(P.BRICK, P.CARAMEL, P.FOG, P.SAGE)
    val pts = listOf(Offset(r.cx, r.top), Offset(r.right, r.cy), Offset(r.cx, r.bottom), Offset(r.left, r.cy))
    for (i in 0 until 4) {
        val a = pts[i]
        val b = pts[(i + 1) % 4]
        val tri = Path().apply {
            moveTo(r.cx, r.cy)
            lineTo(a.x, a.y)
            lineTo(b.x, b.y)
            close()
        }
        drawPath(tri, colors[i])
        drawLine(Color(0xFF2A1D18), a, b, (s * 0.04f).coerceAtLeast(0.7f))
        drawLine(Color(0xFF2A1D18), Offset(r.cx, r.cy), a, (s * 0.03f).coerceAtLeast(0.6f))
    }
    drawPath(diamond, Color(0xFF2A1D18), style = Stroke(width = (s * 0.055f).coerceAtLeast(0.8f)))
    // Stitch marks.
    for (i in 0 until 6) {
        val x = r.left + s * (0.20f + i * 0.12f)
        drawRect(P.CREAM, Offset(x, r.bottom - s * 0.08f), Size(s * 0.05f, s * 0.04f))
    }
}

private fun DrawScope.drawCrossed(rect: OwlRect) {
    val P = OwlPalette
    val r = rect
    val h = r.height
    val cx = r.cx
    val top = r.top + h * 0.06f
    val bottom = r.bottom - h * 0.04f
    // Wand: bottom-left to top-right.
    drawLine(Color(0xFF5E3D28), Offset(r.left + r.width * 0.16f, bottom), Offset(r.right - r.width * 0.14f, top), (h * 0.075f).coerceAtLeast(1f), StrokeCap.Round)
    drawLine(P.CREAM, Offset(r.right - r.width * 0.14f, top), Offset(r.right - r.width * 0.06f, top + h * 0.10f), (h * 0.05f).coerceAtLeast(0.7f), StrokeCap.Round)
    drawStar4(Offset(r.right - r.width * 0.16f, top + h * 0.02f), h * 0.11f, P.GOLD)
    // Broom: top-left to bottom-right (brown handle + straw bristles).
    drawLine(Color(0xFF6B4426), Offset(r.left + r.width * 0.20f, top + h * 0.02f), Offset(r.right - r.width * 0.26f, bottom - h * 0.18f), (h * 0.065f).coerceAtLeast(1f), StrokeCap.Round)
    val bristle = Path().apply {
        moveTo(r.right - r.width * 0.32f, bottom - h * 0.26f)
        lineTo(r.right - r.width * 0.06f, bottom - h * 0.24f)
        lineTo(r.right - r.width * 0.04f, bottom)
        lineTo(r.right - r.width * 0.14f, bottom - h * 0.04f)
        lineTo(r.right - r.width * 0.20f, bottom + h * 0.01f)
        lineTo(r.right - r.width * 0.28f, bottom - h * 0.06f)
        close()
    }
    drawPath(bristle, P.GOLD)
    drawPath(bristle, Color(0xFF5E3D28), style = Stroke(width = (h * 0.025f).coerceAtLeast(0.6f)))
    drawLine(Color(0xFF5E3D28), Offset(r.right - r.width * 0.28f, bottom - h * 0.20f), Offset(r.right - r.width * 0.10f, bottom - h * 0.04f), (h * 0.025f).coerceAtLeast(0.6f))
    drawLine(Color(0xFF5E3D28), Offset(r.right - r.width * 0.24f, bottom - h * 0.18f), Offset(r.right - r.width * 0.22f, bottom - h * 0.02f), (h * 0.025f).coerceAtLeast(0.6f))
    drawLine(Color(0xFFB98A5E), Offset(r.left + r.width * 0.10f, bottom - h * 0.20f), Offset(r.left + r.width * 0.22f, bottom - h * 0.02f), (h * 0.03f).coerceAtLeast(0.6f), StrokeCap.Round)
}

private fun DrawScope.drawChess(rect: OwlRect) {
    val P = OwlPalette
    val r = rect
    val h = r.height
    // Checkerboard only inside the art band so the top stays parchment for the "Shift" label.
    drawRect(Color(0xFF3A2E28), Offset(r.left, r.top), Size(r.width, r.height))
    clipRect(r.left, r.top, r.right, r.bottom) {
        drawChecker(r, P.PARCHMENT_LIGHT, Color(0xFF3A2E28))
    }
    val base = r.bottom - h * 0.02f
    val dark = Color(0xFF2E211B)
    val light = P.CREAM
    fun piece(cx: Float, heightFrac: Float, color: Color, kind: Int) {
        val ph = h * heightFrac
        val top = base - ph
        val pw = ph * 0.55f
        // Base pedestal.
        drawRect(color, Offset(cx - pw * 0.55f, base - ph * 0.10f), Size(pw * 1.10f, ph * 0.10f))
        val body = Path().apply {
            moveTo(cx - pw * 0.16f, top + ph * 0.16f)
            lineTo(cx + pw * 0.16f, top + ph * 0.16f)
            lineTo(cx + pw * 0.42f, base - ph * 0.10f)
            lineTo(cx - pw * 0.42f, base - ph * 0.10f)
            close()
        }
        drawPath(body, color)
        when (kind) {
            0 -> {
                // Rook: crenellated top.
                drawRect(color, Offset(cx - pw * 0.42f, top), Size(pw * 0.84f, ph * 0.18f))
                drawRect(Color(0xFF000000).copy(alpha = 0.0f), Offset(cx, top), Size(1f, 1f))
                drawRect(if (color == dark) light else dark, Offset(cx - pw * 0.24f, top), Size(pw * 0.16f, ph * 0.09f))
                drawRect(if (color == dark) light else dark, Offset(cx + pw * 0.08f, top), Size(pw * 0.16f, ph * 0.09f))
            }
            1 -> {
                // Knight: horse head polygon.
                val head = Path().apply {
                    moveTo(cx - pw * 0.30f, top + ph * 0.16f)
                    lineTo(cx - pw * 0.20f, top + ph * 0.02f)
                    lineTo(cx + pw * 0.20f, top - ph * 0.02f)
                    lineTo(cx + pw * 0.40f, top + ph * 0.10f)
                    lineTo(cx + pw * 0.16f, top + ph * 0.16f)
                    lineTo(cx + pw * 0.30f, top + ph * 0.34f)
                    lineTo(cx - pw * 0.10f, top + ph * 0.30f)
                    close()
                }
                drawPath(head, color)
                drawCircle(Color(0xFF000000), ph * 0.022f, Offset(cx - pw * 0.06f, top + ph * 0.08f))
            }
            else -> {
                // King/queen: crown + orb.
                drawRect(color, Offset(cx - pw * 0.34f, top + ph * 0.06f), Size(pw * 0.68f, ph * 0.10f))
                drawPath(Path().apply { moveTo(cx - pw * 0.34f, top + ph * 0.06f); lineTo(cx - pw * 0.22f, top - ph * 0.10f); lineTo(cx, top + ph * 0.00f); lineTo(cx + pw * 0.22f, top - ph * 0.10f); lineTo(cx + pw * 0.34f, top + ph * 0.06f); close() }, color)
                drawCircle(color, ph * 0.05f, Offset(cx, top - ph * 0.12f))
            }
        }
        drawPath(body, if (color == dark) P.CREAM.copy(alpha = 0.20f) else dark.copy(alpha = 0.35f), style = Stroke(width = (h * 0.02f).coerceAtLeast(0.6f)))
    }
    val xs = floatArrayOf(r.left + r.width * 0.20f, r.left + r.width * 0.50f, r.left + r.width * 0.80f)
    piece(xs[0], 0.72f, dark, 0)
    piece(xs[1], 0.82f, light, 1)
    piece(xs[2], 0.86f, dark, 2)
    // ground line
    drawLine(dark, Offset(r.left + r.width * 0.08f, base + h * 0.02f), Offset(r.right - r.width * 0.08f, base + h * 0.02f), (h * 0.03f).coerceAtLeast(0.7f))
}

private fun DrawScope.drawHall(rect: OwlRect, skyColor: Color) {
    val r = rect
    val h = r.height
    val P = OwlPalette
    val sil = Color(0xFF3A2A23)
    val silLight = Color(0xFF55403A)
    val baseY = r.bottom
    val module = (h * 0.62f).coerceAtLeast(6f)
    val count = ceil(r.width / module).toInt().coerceAtLeast(3)
    val step = r.width / count
    // Bridge / viaduct deck along the whole key.
    drawRect(sil, Offset(r.left, baseY - h * 0.20f), Size(r.width, h * 0.20f))
    drawRect(silLight, Offset(r.left, baseY - h * 0.20f), Size(r.width, h * 0.035f))
    for (i in 0 until count) {
        val x = r.left + i * step
        val towerH = h * (0.56f + (i % 3) * 0.09f)
        val towerW = step * 0.46f
        val tx = x + (step - towerW) / 2f
        // Tower body.
        drawRect(sil, Offset(tx, baseY - towerH), Size(towerW, towerH))
        // Pointed spire.
        val spire = Path().apply {
            moveTo(tx - towerW * 0.06f, baseY - towerH)
            lineTo(tx + towerW * 0.5f, baseY - towerH - h * 0.20f)
            lineTo(tx + towerW * 1.06f, baseY - towerH)
            close()
        }
        drawPath(spire, sil)
        // Lit windows.
        val winW = towerW * 0.28f
        for (w in 0 until 2) {
            val wy = baseY - towerH + h * (0.16f + w * 0.22f)
            drawRect(P.GOLD, Offset(tx + towerW * (0.22f + w * 0.36f), wy), Size(winW, h * 0.11f))
            drawRect(P.GOLD.copy(alpha = 0.7f), Offset(tx + towerW * (0.22f + w * 0.36f), wy), Size(winW, h * 0.03f))
        }
        // Arch cut-out between towers (shows sky through the bridge).
        val archW = step * 0.42f
        val archX = x + (step - archW) / 2f
        val archH = h * 0.32f
        val arch = Path().apply {
            moveTo(archX, baseY)
            lineTo(archX, baseY - archH * 0.55f)
            cubicTo(archX, baseY - archH, archX + archW, baseY - archH, archX + archW, baseY - archH * 0.55f)
            lineTo(archX + archW, baseY)
            close()
        }
        drawPath(arch, skyColor)
    }
    // Leftmost small annex building silhouette.
    drawRect(sil, Offset(r.left, baseY - h * 0.34f), Size(step * 0.30f, h * 0.34f))
    drawRect(sil, Offset(r.right - step * 0.30f, baseY - h * 0.38f), Size(step * 0.30f, h * 0.38f))
}

private fun DrawScope.drawCart(outer: OwlRect, face: OwlRect) {
    // Brick wall is the face texture; here we add the 9¾ platform cart + two figures + sign.
    // Keep one fixed-aspect scene centred on wide keys so the trolley and figures never stretch.
    val h = outer.height
    val sceneW = min(outer.width, outer.height * 1.45f)
    val r = OwlRect(outer.cx - sceneW / 2f, outer.top, sceneW, outer.height)
    val P = OwlPalette
    val sil = Color(0xFF2A1B16)
    val cx = r.cx
    // Sign board "9¾" above.
    val signW = min(r.width * 0.62f, h * 0.80f)
    val signH = h * 0.24f
    val sign = OwlRect(cx - signW / 2f, r.top, signW, signH)
    box(OwlRect(sign.left - h * 0.025f, sign.top - h * 0.025f, sign.width + h * 0.05f, sign.height + h * 0.05f), Color(0xFF2A1B16))
    box(sign, P.CREAM)
    drawSign973(sign, Color(0xFF2A1B16))
    // Two small wizard silhouettes standing behind the cart.
    val figH = h * 0.42f
    val baseY = r.bottom - h * 0.02f
    val fStyle = listOf(Color(0xFF2E211D), Color(0xFF1F2A44))
    for (i in 0 until 2) {
        val fx = cx + (i * 2 - 1) * r.width * 0.22f
        val ftop = baseY - figH - h * 0.08f
        val fw = figH * 0.42f
        // legs, robe, head, hat
        drawRect(sil, Offset(fx - fw * 0.22f, baseY - figH * 0.26f), Size(fw * 0.16f, figH * 0.26f))
        drawRect(sil, Offset(fx + fw * 0.06f, baseY - figH * 0.26f), Size(fw * 0.16f, figH * 0.26f))
        val robe = Path().apply {
            moveTo(fx - fw * 0.24f, ftop + figH * 0.28f)
            lineTo(fx + fw * 0.24f, ftop + figH * 0.28f)
            lineTo(fx + fw * 0.40f, baseY - figH * 0.20f)
            lineTo(fx - fw * 0.40f, baseY - figH * 0.20f)
            close()
        }
        drawPath(robe, fStyle[i])
        drawRect(if (i == 0) P.BRICK else P.GOLD, Offset(fx - fw * 0.22f, ftop + figH * 0.27f), Size(fw * 0.44f, figH * 0.07f))
        drawCircle(Color(0xFFE3C3A0), fw * 0.16f, Offset(fx, ftop + figH * 0.20f))
        val hat = Path().apply {
            moveTo(fx + fw * 0.06f, ftop + figH * 0.03f)
            lineTo(fx - fw * 0.22f, ftop + figH * 0.16f)
            lineTo(fx + fw * 0.22f, ftop + figH * 0.16f)
            close()
        }
        drawPath(hat, sil)
    }
    // Luggage trolley in front.
    val cartTop = baseY - h * 0.30f
    val cartW = r.width * 0.58f
    val cartLeft = cx - cartW / 2f
    // Suitcases.
    box(OwlRect(cartLeft + cartW * 0.06f, cartTop - h * 0.26f, cartW * 0.38f, h * 0.26f), Color(0xFF6B4426))
    box(OwlRect(cartLeft + cartW * 0.48f, cartTop - h * 0.18f, cartW * 0.30f, h * 0.18f), Color(0xFF8A5236))
    drawRect(P.GOLD, Offset(cartLeft + cartW * 0.06f, cartTop - h * 0.26f), Size(cartW * 0.38f, h * 0.035f))
    drawRect(sil, Offset(cartLeft + cartW * 0.20f, cartTop - h * 0.31f), Size(cartW * 0.10f, h * 0.05f))
    // Trolley deck + handle.
    drawRect(sil, Offset(cartLeft, cartTop), Size(cartW, h * 0.07f))
    drawLine(sil, Offset(cartLeft + cartW * 0.04f, cartTop), Offset(cartLeft - cartW * 0.04f, cartTop - h * 0.26f), (h * 0.045f).coerceAtLeast(0.8f), StrokeCap.Round)
    drawLine(sil, Offset(cartLeft - cartW * 0.04f, cartTop - h * 0.26f), Offset(cartLeft + cartW * 0.02f, cartTop - h * 0.26f), (h * 0.045f).coerceAtLeast(0.8f), StrokeCap.Round)
    // Wheels.
    drawCircle(sil, h * 0.075f, Offset(cartLeft + cartW * 0.16f, cartTop + h * 0.11f))
    drawCircle(sil, h * 0.075f, Offset(cartLeft + cartW * 0.80f, cartTop + h * 0.11f))
    drawCircle(P.CREAM, h * 0.025f, Offset(cartLeft + cartW * 0.16f, cartTop + h * 0.11f))
    drawCircle(P.CREAM, h * 0.025f, Offset(cartLeft + cartW * 0.80f, cartTop + h * 0.11f))
}

private fun DrawScope.drawSign973(rect: OwlRect, color: Color) {
    // "9" on the left, stacked "3/4" fraction on the right, drawn with 3x5 hard pixels.
    val h = rect.height * 0.70f
    val cell = h / 5f
    val digitW = cell * 3f
    val totalW = digitW * 2f + cell * 1.6f
    var x = rect.cx - totalW / 2f
    val y = rect.cy - h / 2f
    fun glyph(ch: Char, gx: Float, gy: Float, scale: Float, col: Color) {
        val rows = TINY_GLYPHS[ch] ?: return
        rows.forEachIndexed { ry, row ->
            row.forEachIndexed { rx, c ->
                if (c == '#') {
                    drawRect(col, Offset(gx + rx * cell * scale, gy + ry * cell * scale), Size(cell * scale + 0.35f, cell * scale + 0.35f))
                }
            }
        }
    }
    glyph('9', x, y, 1f, color)
    x += digitW + cell * 0.9f
    val fScale = 0.46f
    val fH = 5f * cell * fScale
    glyph('3', x, y, fScale, color)
    drawRect(color, Offset(x, y + fH + cell * 0.10f), Size(digitW * fScale, cell * fScale * 0.8f))
    glyph('4', x, y + fH + cell * 0.30f, fScale, color)
}

private val TINY_GLYPHS: Map<Char, List<String>> = mapOf(
    '0' to listOf("###", "#.#", "#.#", "#.#", "###"),
    '1' to listOf(".#.", "##.", ".#.", ".#.", "###"),
    '2' to listOf("###", "..#", "###", "#..", "###"),
    '3' to listOf("###", "..#", "###", "..#", "###"),
    '4' to listOf("#.#", "#.#", "###", "..#", "..#"),
    '5' to listOf("###", "#..", "###", "..#", "###"),
    '6' to listOf("###", "#..", "###", "#.#", "###"),
    '7' to listOf("###", "..#", "..#", "..#", "..#"),
    '8' to listOf("###", "#.#", "###", "#.#", "###"),
    '9' to listOf("###", "#.#", "###", "..#", "###"),
)

private fun DrawScope.drawSpaceBaseBar(face: OwlRect) {
    val barH = face.height * 0.14f
    val barTop = face.bottom - barH
    drawRect(Color(0xFF43303A), Offset(face.left, barTop), Size(face.width, barH))
    drawRect(Color(0xFF5C4450), Offset(face.left, barTop), Size(face.width, (barH * 0.22f).coerceAtLeast(0.7f)))
    drawRect(Color(0xFF2C1D26), Offset(face.left, face.bottom - (barH * 0.26f).coerceAtLeast(0.7f)), Size(face.width, (barH * 0.26f).coerceAtLeast(0.7f)))
    // Small carved studs along the base strip.
    val cell = face.height * 0.09f
    val count = ceil(face.width / (cell * 1.6f)).toInt()
    for (i in 0 until count) {
        val x = face.left + (i + 0.5f) * face.width / count
        drawRect(Color(0xFF7A5C6A), Offset(x - cell * 0.22f, barTop + barH * 0.42f), Size(cell * 0.44f, barH * 0.28f))
    }
}

private fun DrawScope.drawSpaceWizards(face: OwlRect) {
    val P = OwlPalette
    val barTop = face.bottom - face.height * 0.14f
    val robes = listOf(
        Color(0xFF3A2E28), Color(0xFF1F1A1A), P.BRICK, Color(0xFF2B3B57), P.SAGE, P.FOG,
    )
    val scarves = listOf(P.GOLD, P.BRICK, P.CREAM, P.GOLD, P.SILVER, P.GOLD)
    val count = if (face.width / face.height >= 5.2f) 6 else 5
    val totalW = face.width * 0.86f
    val left = face.cx - totalW / 2f
    val step = totalW / count
    for (i in 0 until count) {
        val figH = face.height * (0.54f + (i % 2) * 0.05f)
        val figureW = min(step * 0.62f, figH * 0.60f)
        val cx = left + (i + 0.5f) * step
        val bottom = barTop + face.height * 0.015f
        val top = bottom - figH
        val robeColor = robes[i % robes.size]
        val scarf = scarves[i % scarves.size]
        // Walking legs (two angled strips).
        drawLine(Color(0xFF2A1D18), Offset(cx - figureW * 0.10f, bottom - figH * 0.24f), Offset(cx - figureW * 0.26f, bottom), (figureW * 0.16f).coerceAtLeast(1f), StrokeCap.Round)
        drawLine(Color(0xFF2A1D18), Offset(cx + figureW * 0.10f, bottom - figH * 0.24f), Offset(cx + figureW * 0.22f, bottom), (figureW * 0.16f).coerceAtLeast(1f), StrokeCap.Round)
        // Robe.
        val robe = Path().apply {
            moveTo(cx - figureW * 0.22f, top + figH * 0.24f)
            lineTo(cx + figureW * 0.22f, top + figH * 0.24f)
            lineTo(cx + figureW * 0.36f, bottom - figH * 0.16f)
            lineTo(cx - figureW * 0.36f, bottom - figH * 0.16f)
            close()
        }
        drawPath(robe, robeColor)
        drawPath(robe, Color.White.copy(alpha = 0.18f), style = Stroke(width = (face.height * 0.012f).coerceAtLeast(0.6f)))
        // Arms.
        drawLine(robeColor, Offset(cx - figureW * 0.20f, top + figH * 0.32f), Offset(cx - figureW * 0.36f, top + figH * 0.54f), (figureW * 0.13f).coerceAtLeast(1f), StrokeCap.Round)
        drawLine(robeColor, Offset(cx + figureW * 0.20f, top + figH * 0.32f), Offset(cx + figureW * 0.36f, top + figH * 0.52f), (figureW * 0.13f).coerceAtLeast(1f), StrokeCap.Round)
        // Scarf.
        drawRect(scarf, Offset(cx - figureW * 0.21f, top + figH * 0.23f), Size(figureW * 0.42f, figH * 0.075f))
        drawRect(scarf, Offset(cx + (if (i % 2 == 0) figureW * 0.05f else -figureW * 0.15f), top + figH * 0.28f), Size(figureW * 0.11f, figH * 0.18f))
        // Head + hat.
        drawCircle(Color(0xFFE3C3A0), figureW * 0.16f, Offset(cx, top + figH * 0.18f))
        val hat = Path().apply {
            moveTo(cx + figureW * 0.07f, top + figH * 0.02f)
            lineTo(cx - figureW * 0.20f, top + figH * 0.15f)
            lineTo(cx + figureW * 0.20f, top + figH * 0.15f)
            close()
        }
        drawPath(hat, robeColor)
        drawRect(robeColor, Offset(cx - figureW * 0.24f, top + figH * 0.135f), Size(figureW * 0.48f, figH * 0.035f))
        if (i % 3 == 0) {
            drawLine(Color(0xFFB98A5E), Offset(cx + figureW * 0.34f, top + figH * 0.50f), Offset(cx + figureW * 0.44f, top + figH * 0.32f), (figureW * 0.045f).coerceAtLeast(0.7f), StrokeCap.Round)
        }
    }
}

private fun DrawScope.drawCastle(rect: OwlRect, face: OwlRect, reflect: Boolean) {
    // Deep blue night sky is already the face base; add stars, castle silhouette and water reflection.
    // Long bars keep a fixed-aspect castle cluster in the centre and continue the skyline, water and glints sideways.
    val P = OwlPalette
    val h = rect.height
    val cx = rect.cx
    val waterY = rect.top + h * (if (reflect) 0.58f else 0.84f)
    val white = Color(0xFFE9E6DF)
    val shade = Color(0xFFB9C4D2)
    if (reflect) {
        val rng = Random(97)
        val starCount = (10 + (rect.width / h) * 6f).toInt().coerceIn(10, 46)
        repeat(starCount) {
            val x = rect.left + rect.width * rng.nextFloat()
            val y = rect.top + h * 0.42f * rng.nextFloat() + h * 0.03f
            val s = h * (0.016f + rng.nextFloat() * 0.012f)
            drawRect(P.GOLD.copy(alpha = 0.85f), Offset(x, y), Size(s, s))
            if (it % 5 == 0) {
                drawRect(Color.White.copy(alpha = 0.65f), Offset(x - s * 0.6f, y + s * 0.35f), Size(s * 2.2f, s * 0.32f))
                drawRect(Color.White.copy(alpha = 0.65f), Offset(x + s * 0.15f, y - s * 0.6f), Size(s * 0.32f, s * 2.2f))
            }
        }
        drawCrescent(OwlRect(rect.left + rect.width * 0.05f, rect.top + h * 0.10f, h * 0.20f, h * 0.20f), P.GOLD, OwlPalette.NAVY)
        // A few sparkles on the right edge so very long bars feel balanced.
        drawStar4(Offset(rect.right - rect.width * 0.06f, rect.top + h * 0.20f), h * 0.09f, P.GOLD)
    }
    val clusterW = min(rect.width, h * 2.25f)
    val clusterH = (waterY - rect.top) * 0.92f
    val unitW = (clusterW * 0.46f * 0.20f).coerceAtLeast(h * 0.07f)
    fun tower(x: Float, w: Float, towerH: Float, tint: Color = white) {
        val top = waterY - towerH
        drawRect(tint, Offset(x, top), Size(w, towerH))
        // Battlements.
        val merlonW = w / 5f
        for (i in 0 until 3) {
            drawRect(tint, Offset(x + i * merlonW * 2f, top - merlonW * 0.9f), Size(merlonW, merlonW * 0.9f))
        }
        // Pointed roof + flag.
        val roof = Path().apply {
            moveTo(x - w * 0.10f, top)
            lineTo(x + w * 0.5f, top - towerH * 0.34f)
            lineTo(x + w * 1.10f, top)
            close()
        }
        drawPath(roof, if (tint == white) shade else tint.copy(alpha = 0.85f))
        drawLine(tint, Offset(x + w * 0.5f, top - towerH * 0.34f), Offset(x + w * 0.5f, top - towerH * 0.50f), (w * 0.06f).coerceAtLeast(0.6f))
        drawRect(P.GOLD, Offset(x + w * 0.5f, top - towerH * 0.50f), Size(w * 0.28f, towerH * 0.08f))
        // Lit windows.
        val winW = w * 0.18f
        for (i in 0 until 2) {
            drawRect(P.GOLD, Offset(x + w * (0.28f + i * 0.30f), top + towerH * 0.30f), Size(winW, towerH * 0.12f))
        }
    }
    // Distant low skyline that tiles across the full width of long keys.
    if (rect.width > clusterW * 1.10f) {
        val count = ceil(rect.width / (h * 0.66f)).toInt().coerceAtLeast(3)
        val bw = rect.width / count
        val far = Color(0xFF8FA0B8).copy(alpha = 0.72f)
        for (i in 0 until count) {
            val bx = rect.left + i * bw
            val bh = h * (0.15f + ((i * 7) % 3) * 0.045f)
            drawRect(far, Offset(bx + bw * 0.18f, waterY - bh), Size(bw * 0.30f, bh))
            drawPath(Path().apply {
                moveTo(bx + bw * 0.12f, waterY - bh)
                lineTo(bx + bw * 0.33f, waterY - bh - h * 0.11f)
                lineTo(bx + bw * 0.54f, waterY - bh)
                close()
            }, far)
            drawRect(far, Offset(bx + bw * 0.56f, waterY - bh * 0.72f), Size(bw * 0.22f, bh * 0.72f))
            if (i % 2 == 0) {
                drawRect(P.GOLD.copy(alpha = 0.72f), Offset(bx + bw * 0.30f, waterY - bh * 0.66f), Size(bw * 0.06f, h * 0.045f))
            }
        }
    }
    // Main keep + flanking towers (proportions tied to the fixed cluster, not the full bar).
    val baseW = clusterW * 0.46f
    drawRect(white, Offset(cx - baseW / 2f, waterY - clusterH * 0.48f), Size(baseW, clusterH * 0.48f))
    drawRect(shade.copy(alpha = 0.55f), Offset(cx - baseW / 2f, waterY - clusterH * 0.10f), Size(baseW, clusterH * 0.10f))
    tower(cx - baseW * 0.56f, unitW, clusterH * 0.72f)
    tower(cx - baseW * 0.24f, unitW * 1.05f, clusterH * 0.96f)
    tower(cx + baseW * 0.18f, unitW * 0.95f, clusterH * 0.84f)
    tower(cx + baseW * 0.44f, unitW * 0.85f, clusterH * 0.66f)
    // Gate arch.
    val gateW = baseW * 0.18f
    val gateH = clusterH * 0.28f
    val gate = Path().apply {
        moveTo(cx - gateW / 2f, waterY)
        lineTo(cx - gateW / 2f, waterY - gateH * 0.55f)
        cubicTo(cx - gateW / 2f, waterY - gateH, cx + gateW / 2f, waterY - gateH, cx + gateW / 2f, waterY - gateH * 0.55f)
        lineTo(cx + gateW / 2f, waterY)
        close()
    }
    drawPath(gate, Color(0xFF1F2A44))
    if (reflect) {
        // Water band across the whole key + reflected (faded) castle under the cluster.
        val waterH = (face.bottom - waterY).coerceAtLeast(1f)
        drawRect(Color(0xFF16223A), Offset(face.left, waterY), Size(face.width, waterH))
        drawRect(Color(0xFF8FA3B3).copy(alpha = 0.55f), Offset(face.left, waterY), Size(face.width, (h * 0.022f).coerceAtLeast(0.6f)))
        val refTop = waterY + h * 0.04f
        val refH = waterH * 0.84f
        val rw = baseW * 0.86f
        drawRect(Color(0xFFE9E6DF).copy(alpha = 0.26f), Offset(cx - rw / 2f, refTop), Size(rw, refH * 0.55f))
        for (i in 0 until 3) {
            val tw = unitW * (0.85f - i * 0.1f)
            val tx = cx + (i - 1) * rw * 0.34f - tw / 2f
            val th = refH * (0.7f - i * 0.12f)
            drawRect(Color(0xFFE9E6DF).copy(alpha = 0.22f), Offset(tx, refTop), Size(tw, th))
            val reflRoof = Path().apply {
                moveTo(tx - tw * 0.08f, refTop + th)
                lineTo(tx + tw * 0.5f, refTop + th + tw * 0.5f)
                lineTo(tx + tw * 1.08f, refTop + th)
                close()
            }
            drawPath(reflRoof, Color(0xFFE9E6DF).copy(alpha = 0.16f))
        }
        // Reflection glints spread across the full width.
        val glintCount = (7 + (face.width / face.height) * 3f).toInt().coerceIn(7, 30)
        for (i in 0 until glintCount) {
            val gy = waterY + waterH * (0.12f + (i % 7) * 0.125f)
            val gw = face.width * (0.07f + (i % 4) * 0.03f)
            val gx = face.left + face.width * ((i * 0.37f + 0.06f) % 1f).coerceAtMost(0.88f)
            drawRect(Color(0xFFE9E6DF).copy(alpha = 0.20f), Offset(gx, gy), Size(gw, (face.height * 0.016f).coerceAtLeast(0.5f)))
        }
        // Star dots on the water.
        val waterStars = (4 + (face.width / face.height) * 2f).toInt().coerceIn(4, 20)
        for (i in 0 until waterStars) {
            val sx = face.left + face.width * ((i * 0.23f + 0.06f) % 1f)
            drawRect(P.GOLD.copy(alpha = 0.55f), Offset(sx, waterY + face.height * 0.06f + (i % 2) * face.height * 0.08f), Size(face.height * 0.02f, face.height * 0.02f))
        }
    }
}

@Composable
internal fun OwlLetterKeyOverlay(
    visual: OwlLetterVisual,
    widthRatio: Float,
    heightRatio: Float,
    innerW: Float,
    innerH: Float,
    legend: String,
    shiftedLegend: String,
    hintText: String?,
    mediaIcon: PixelMediaIcon?,
    legendColor: Color,
    legendScale: Float,
    unitDp: Float,
    modifier: Modifier = Modifier,
) {
    val geo = remember(innerW, innerH, widthRatio, heightRatio, visual) {
        owlKeyGeometry(innerW, innerH, widthRatio, heightRatio, visual)
    }
    Box(modifier.fillMaxSize()) {
        if (mediaIcon != null) {
            val side = min(innerW * 0.62f, innerH * 0.56f).coerceAtLeast(10f)
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                PixelMediaKeyIcon(icon = mediaIcon, tint = legendColor, modifier = Modifier.size(side.dp))
            }
        } else if (hintText != null) {
            OwlHintContent(visual, innerW, innerH, legend, hintText, legendColor, legendScale)
        } else {
            when (visual.layout) {
                OwlLayout.LETTER -> {
                    val lines = remember(legend) { splitOwlLabel(legend) }
                    val pref = (innerH * 0.45f) * legendScale
                    val font = fitOwlFont(lines, geo.text, pref)
                    OwlTextBlock(geo.text, lines.joinToString("\n"), font, legendColor)
                    geo.subtitle?.let { sub ->
                        val subFont = minOf(
                            font * 0.20f,
                            sub.width * 0.95f / serifEm(visual.subtitle),
                            sub.height * 0.95f,
                        ).coerceAtLeast(3f)
                        val subColor = if (visual.background.luminance() > 0.55f) OwlPalette.SUBTITLE else Color(0xFFE6CFAF)
                        OwlTextBlock(sub, visual.subtitle, subFont, subColor, fontWeight = FontWeight.Medium, shadow = false)
                    }
                    if (visual.cornerShifted && shiftedLegend.isNotEmpty() && shiftedLegend != legend) {
                        val side = min(geo.face.width, geo.face.height) * 0.30f
                        val rect = OwlRect(geo.face.left + geo.face.width * 0.06f, geo.face.top + geo.face.height * 0.05f, side, side * 0.82f)
                        val cf = fitOwlFont(listOf(shiftedLegend), rect, side * 0.86f)
                        OwlTextBlock(rect, shiftedLegend, cf, legendColor, alpha = 0.75f, shadow = false)
                    }
                }
                OwlLayout.DIGIT_ART -> {
                    val digitRect = geo.digit ?: geo.text
                    val pref = (innerH * 0.30f) * legendScale
                    val lines = remember(legend) { splitOwlLabel(legend) }
                    val font = fitOwlFont(lines, digitRect, pref)
                    OwlTextBlock(digitRect, lines.joinToString("\n"), font, legendColor)
                    if (visual.cornerShifted && shiftedLegend.isNotEmpty() && shiftedLegend != legend) {
                        val side = min(geo.face.width, geo.face.height) * 0.28f
                        val rect = OwlRect(geo.face.left + geo.face.width * 0.06f, geo.face.top + geo.face.height * 0.05f, side, side * 0.82f)
                        val cf = fitOwlFont(listOf(shiftedLegend), rect, side * 0.86f)
                        OwlTextBlock(rect, shiftedLegend, cf, legendColor, alpha = 0.75f, shadow = false)
                    }
                }
                OwlLayout.ART_FULL -> Unit
                OwlLayout.ART_FULL_LABEL -> {
                    val lines = remember(legend) { splitOwlLabel(legend) }
                    if (lines.isNotEmpty()) {
                        val pref = (innerH * 0.22f) * legendScale
                        val font = fitOwlFont(lines, geo.text, pref)
                        OwlTextBlock(geo.text, lines.joinToString("\n"), font, legendColor)
                    }
                }
                else -> {
                    val lines = remember(legend) { splitOwlLabel(legend) }
                    if (lines.isNotEmpty()) {
                        val pref = (innerH * 0.27f) * legendScale
                        val font = fitOwlFont(lines, geo.text, pref)
                        OwlTextBlock(geo.text, lines.joinToString("\n"), font, legendColor)
                    }
                }
            }
        }
    }
}

@Composable
private fun OwlHintContent(
    visual: OwlLetterVisual,
    innerW: Float,
    innerH: Float,
    legend: String,
    hintText: String,
    legendColor: Color,
    legendScale: Float,
) {
    val fontScale = LocalDensity.current.fontScale.coerceAtLeast(0.5f)
    val lines = remember(legend) { splitOwlLabel(legend) }
    val area = OwlRect(innerW * 0.08f, innerH * 0.10f, innerW * 0.84f, innerH * 0.80f)
    val mainCap = innerH * 0.32f * legendScale
    val mainFont = fitOwlFont(lines, OwlRect(area.left, area.top, area.width, area.height * 0.52f), mainCap)
    val hintFont = minOf(
        8.5f,
        area.height * 0.22f,
        area.width * 0.92f / (hintText.length.coerceAtLeast(1) * 0.56f),
    ).coerceAtLeast(3f)
    val hintColor = if (visual.background.luminance() < 0.5f) Color(0xFFFFD89A) else Color(0xFF6B3A16)
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (lines.isNotEmpty()) {
            Text(
                text = lines.joinToString("\n"),
                fontSize = (mainFont / fontScale).sp,
                lineHeight = (mainFont / fontScale * 1.02f).sp,
                color = legendColor,
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                maxLines = 2,
                softWrap = false,
                overflow = TextOverflow.Clip,
                style = TextStyle(
                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                    letterSpacing = 0.sp,
                ),
            )
            Spacer(Modifier.height((innerH * 0.03f).coerceIn(0.3f, 2f).dp))
        }
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(2.dp))
                .background(hintColor.copy(alpha = 0.22f))
                .padding(horizontal = 2.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = hintText,
                fontSize = (hintFont / fontScale).sp,
                lineHeight = (hintFont / fontScale * 1.05f).sp,
                color = hintColor,
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Clip,
                style = TextStyle(
                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                    letterSpacing = 0.sp,
                ),
            )
        }
    }
}

@Composable
private fun OwlTextBlock(
    rect: OwlRect,
    text: String,
    fontSize: Float,
    color: Color,
    fontFamily: FontFamily = FontFamily.Serif,
    fontWeight: FontWeight = FontWeight.Bold,
    alpha: Float = 1f,
    shadow: Boolean = true,
) {
    if (text.isEmpty() || rect.width <= 0f || rect.height <= 0f) return
    val fontScale = LocalDensity.current.fontScale.coerceAtLeast(0.5f)
    Box(
        modifier = Modifier
            .offset(rect.left.dp, rect.top.dp)
            .size(rect.width.coerceAtLeast(1f).dp, rect.height.coerceAtLeast(1f).dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            fontSize = (fontSize / fontScale).sp,
            lineHeight = (fontSize / fontScale * 1.04f).sp,
            color = color.copy(alpha = alpha),
            fontFamily = fontFamily,
            fontWeight = fontWeight,
            textAlign = TextAlign.Center,
            maxLines = 4,
            softWrap = false,
            overflow = TextOverflow.Clip,
            style = TextStyle(
                platformStyle = PlatformTextStyle(includeFontPadding = false),
                letterSpacing = 0.sp,
                shadow = if (shadow) Shadow(Color.Black.copy(alpha = 0.35f), Offset(0.7f, 0.9f), 1.4f) else null,
            ),
        )
    }
}

private fun splitOwlLabel(legend: String): List<String> {
    val trimmed = legend.trim()
    return if (trimmed.isEmpty()) {
        emptyList()
    } else {
        trimmed.split(Regex("[\\s\\n]+")).filter { it.isNotEmpty() }
    }
}

private fun fitOwlFont(lines: List<String>, rect: OwlRect, cap: Float): Float {
    if (lines.isEmpty() || rect.width <= 0f || rect.height <= 0f) return 4f
    val em = lines.maxOf { serifEm(it) }.coerceAtLeast(0.5f)
    val byWidth = rect.width * 0.95f / em
    val byHeight = rect.height * 0.94f / (lines.size * 1.08f)
    return minOf(cap, byWidth, byHeight).coerceAtLeast(3.2f)
}

private fun serifEm(text: String): Float {
    val sum = text.sumOf { ch ->
        val w = when (ch) {
            'W', 'M' -> 0.95
            'm', 'w' -> 0.86
            'I', 'i', 'l', 'j', 't', 'f', 'r', '1', '!', '.', ',', ':', ';', '\'', '|', '(', ')', '[', ']' -> 0.40
            in 'A'..'Z' -> 0.74
            in 'a'..'z' -> 0.58
            in '0'..'9' -> 0.60
            ' ' -> 0.32
            '-', '_', '~', '`', '=', '+' -> 0.62
            else -> 0.72
        }
        w.toDouble()
    }
    return sum.toFloat().coerceAtLeast(0.5f)
}


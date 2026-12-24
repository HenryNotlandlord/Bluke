package dev.arnv.bluke.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.random.Random

/** Vector-style media glyphs used instead of text on the 108-key media keys. */
internal enum class PixelMediaIcon { MUTE, VOLUME_DOWN, VOLUME_UP }

internal enum class PixelBlocksMotif {
    NONE, CREEPER, SUN, POTION, SWORD, PICKAXE, HEART, SPARKLE,
    TNT, LAVA, BEDROCK, VILLAGER, PIG, SHEEP, BLOCK,
}

internal enum class PixelBlocksTexture {
    NONE, SPECKLE, GRASS, SKY, GRASS_DIRT, BANNER,
}

internal data class PixelBlocksVisual(
    val background: Color,
    val legend: Color,
    val motif: PixelBlocksMotif = PixelBlocksMotif.NONE,
    val texture: PixelBlocksTexture = PixelBlocksTexture.NONE,
    val enterBanner: Boolean = false,
)

internal data class PixelRect(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float,
) {
    val right: Float get() = left + width
    val bottom: Float get() = top + height
}

internal data class PixelKeyGeometry(
    val face: PixelRect,
    val icon: PixelRect?,
    val banner: PixelRect?,
    val text: PixelRect,
    val horizontalIcon: Boolean,
)

/**
 * Maps a key to its pixel-block palette/motif and splits the face into non-overlapping
 * face, motif, banner and text regions. Shared by every keyboard layout.
 */
internal fun pixelKeyGeometry(
    w: Float,
    h: Float,
    widthRatio: Float,
    heightRatio: Float,
    visual: PixelBlocksVisual,
): PixelKeyGeometry {
    val face = PixelRect(w * 0.05f, h * 0.04f, w * 0.90f, h * 0.84f)
    val pad = min(face.width, face.height) * 0.055f
    val sideBySide = widthRatio >= 1.55f && heightRatio < 1.5f

    if (visual.enterBanner) {
        val stacked = widthRatio < 1.8f
        val bannerHeight = face.height * if (stacked) 0.38f else 0.42f
        val banner = PixelRect(
            face.left + face.width * 0.04f,
            face.top + face.height * 0.05f,
            face.width * 0.92f,
            bannerHeight,
        )
        val textTop = banner.top + banner.height + face.height * 0.025f
        val text = PixelRect(
            face.left + pad * 0.75f,
            textTop,
            face.width - pad * 1.5f,
            (face.bottom - pad * 0.6f - textTop).coerceAtLeast(face.height * 0.2f),
        )
        return PixelKeyGeometry(face, null, banner, text, false)
    }

    if (visual.motif != PixelBlocksMotif.NONE) {
        if (sideBySide) {
            val iconWidth = face.width * 0.40f
            val icon = PixelRect(
                face.left + pad * 0.55f,
                face.top + pad * 0.55f,
                iconWidth - pad * 0.55f,
                face.height - pad * 1.1f,
            )
            val textLeft = icon.right + pad * 0.45f
            val text = PixelRect(
                textLeft,
                face.top + pad * 0.55f,
                (face.right - pad * 0.85f - textLeft).coerceAtLeast(face.width * 0.3f),
                face.height - pad * 1.1f,
            )
            return PixelKeyGeometry(face, icon, null, text, true)
        }
        val iconHeight = face.height * 0.54f
        val icon = PixelRect(
            face.left + pad * 0.75f,
            face.top + pad * 0.55f,
            face.width - pad * 1.5f,
            iconHeight,
        )
        val textTop = icon.bottom + face.height * 0.01f
        val text = PixelRect(
            face.left + pad * 0.75f,
            textTop,
            face.width - pad * 1.5f,
            (face.bottom - pad * 0.55f - textTop).coerceAtLeast(face.height * 0.2f),
        )
        return PixelKeyGeometry(face, icon, null, text, false)
    }

    val text = PixelRect(
        face.left + pad * 0.75f,
        face.top + pad * 0.55f,
        face.width - pad * 1.5f,
        face.height - pad * 1.1f,
    )
    return PixelKeyGeometry(face, null, null, text, false)
}

/**
 * Code-drawn pixel-block skin. It maps each key by keyCode/category, independent of the layout,
 * and only changes colours and decorations. Missing/unknown keys fall back to the theme palette.
 */
internal object PixelBlocksSkin {
    val CASE = Color(0xFF1A1A1E)
    val PLATE = Color(0xFF29262E)

    val ALPHA_BG = Color(0xFFEDEBE3)
    val ALPHA_LEGEND = Color(0xFF2A2A2C)
    val MOD_BG = Color(0xFF3A2F2A)
    val MOD_LEGEND = Color(0xFFF4EBDD)
    val ACCENT_BG = Color(0xFF3E7EE2)
    val ACCENT_LEGEND = Color(0xFFFBFCFF)

    private val GREEN = Color(0xFF58AE3C)
    private val GREEN_LEGEND = Color(0xFFF8FAF0)
    private val SKY = Color(0xFF6CC7F4)
    private val WHITE = Color(0xFFFFFFFF)
    private val CORAL = Color(0xFFF28C6B)
    private val YELLOW = Color(0xFFEAC64A)
    private val BLUE = Color(0xFF3E7EE2)
    private val DIRT = Color(0xFF7A5331)
    private val DARK = Color(0xFF2B2B2D)

    fun visualFor(key: KeyLayoutInfo?, legend: String, fallbackBg: Color, fallbackLegend: Color): PixelBlocksVisual {
        val code = key?.keyCode ?: 0
        val L = KeyboardLayouts
        return when (code) {
            L.KEY_SPACE -> PixelBlocksVisual(DIRT, WHITE, texture = PixelBlocksTexture.GRASS_DIRT)
            L.KEY_ESC -> PixelBlocksVisual(GREEN, WHITE, PixelBlocksMotif.CREEPER)
            L.KEY_ENTER, FullSizeKeyboardLayout.KEY_NUMPAD_ENTER ->
                PixelBlocksVisual(BLUE, WHITE, enterBanner = true)
            L.MOD_LSHIFT, L.MOD_RSHIFT -> PixelBlocksVisual(CORAL, WHITE, PixelBlocksMotif.HEART)
            L.KEY_TAB -> PixelBlocksVisual(MOD_BG, MOD_LEGEND, PixelBlocksMotif.SUN)
            L.KEY_CAPSLOCK -> PixelBlocksVisual(MOD_BG, MOD_LEGEND, PixelBlocksMotif.POTION)
            L.MOD_LWIN, L.MOD_RWIN -> PixelBlocksVisual(MOD_BG, MOD_LEGEND, PixelBlocksMotif.SWORD)
            L.KEY_FN -> PixelBlocksVisual(MOD_BG, MOD_LEGEND, PixelBlocksMotif.PICKAXE)
            in L.KEY_F1..L.KEY_F12 ->
                PixelBlocksVisual(SKY, WHITE, PixelBlocksMotif.SPARKLE, texture = PixelBlocksTexture.SKY)
            L.KEY_U, L.KEY_I, L.KEY_O, L.KEY_P,
            L.KEY_J, L.KEY_K, L.KEY_L, L.KEY_M,
            L.KEY_LBRACKET, L.KEY_RBRACKET, L.KEY_SEMICOLON, L.KEY_APOSTROPHE,
            L.KEY_COMMA, L.KEY_PERIOD, L.KEY_SLASH, L.KEY_BACKSLASH ->
                PixelBlocksVisual(GREEN, GREEN_LEGEND, texture = PixelBlocksTexture.GRASS)
            L.KEY_BACKSPACE, L.MOD_LCTRL, L.MOD_RCTRL, L.MOD_LALT, L.MOD_RALT,
            FullSizeKeyboardLayout.KEY_MENU ->
                PixelBlocksVisual(MOD_BG, MOD_LEGEND)
            L.KEY_INSERT -> PixelBlocksVisual(ALPHA_BG, DARK, PixelBlocksMotif.BLOCK, texture = PixelBlocksTexture.SPECKLE)
            L.KEY_DELETE -> PixelBlocksVisual(ALPHA_BG, DARK, PixelBlocksMotif.TNT, texture = PixelBlocksTexture.SPECKLE)
            L.KEY_HOME -> PixelBlocksVisual(ALPHA_BG, DARK, PixelBlocksMotif.SUN, texture = PixelBlocksTexture.SPECKLE)
            L.KEY_END -> PixelBlocksVisual(ALPHA_BG, DARK, PixelBlocksMotif.HEART, texture = PixelBlocksTexture.SPECKLE)
            L.KEY_PAGEUP -> PixelBlocksVisual(ALPHA_BG, DARK, PixelBlocksMotif.POTION, texture = PixelBlocksTexture.SPECKLE)
            L.KEY_PAGEDOWN -> PixelBlocksVisual(ALPHA_BG, DARK, PixelBlocksMotif.BEDROCK, texture = PixelBlocksTexture.SPECKLE)
            L.KEY_PRINTSCREEN -> PixelBlocksVisual(ALPHA_BG, DARK, PixelBlocksMotif.SUN, texture = PixelBlocksTexture.SPECKLE)
            L.KEY_SCROLLLOCK -> PixelBlocksVisual(ALPHA_BG, DARK, PixelBlocksMotif.BEDROCK, texture = PixelBlocksTexture.SPECKLE)
            L.KEY_PAUSE -> PixelBlocksVisual(ALPHA_BG, DARK, PixelBlocksMotif.POTION, texture = PixelBlocksTexture.SPECKLE)
            L.KEY_NUMLOCK -> PixelBlocksVisual(ALPHA_BG, DARK, PixelBlocksMotif.BLOCK, texture = PixelBlocksTexture.SPECKLE)
            L.KEY_UP -> PixelBlocksVisual(GREEN, WHITE, texture = PixelBlocksTexture.GRASS)
            L.KEY_DOWN -> PixelBlocksVisual(YELLOW, DARK)
            L.KEY_LEFT -> PixelBlocksVisual(CORAL, WHITE)
            L.KEY_RIGHT -> PixelBlocksVisual(GREEN, WHITE, texture = PixelBlocksTexture.GRASS)
            in FullSizeKeyboardLayout.KEY_NUMPAD_DIVIDE..FullSizeKeyboardLayout.KEY_NUMPAD_DECIMAL ->
                numpadVisual(code)
            else -> when (key?.category) {
                KeyColorCategory.MOD -> PixelBlocksVisual(MOD_BG, MOD_LEGEND)
                KeyColorCategory.ACCENT -> PixelBlocksVisual(CORAL, WHITE)
                else -> PixelBlocksVisual(ALPHA_BG, DARK, texture = PixelBlocksTexture.SPECKLE)
            }
        }
    }

    private fun numpadVisual(code: Int): PixelBlocksVisual {
        val speckle = PixelBlocksTexture.SPECKLE
        val grass = PixelBlocksTexture.GRASS
        return when (code) {
            FullSizeKeyboardLayout.KEY_NUMPAD_DIVIDE ->
                PixelBlocksVisual(GREEN, WHITE, PixelBlocksMotif.BLOCK, texture = grass)
            FullSizeKeyboardLayout.KEY_NUMPAD_MULTIPLY ->
                PixelBlocksVisual(ALPHA_BG, DARK, texture = speckle)
            FullSizeKeyboardLayout.KEY_NUMPAD_SUBTRACT ->
                PixelBlocksVisual(GREEN, WHITE, PixelBlocksMotif.BLOCK, texture = grass)
            FullSizeKeyboardLayout.KEY_NUMPAD_ADD ->
                PixelBlocksVisual(ALPHA_BG, DARK, texture = speckle)
            FullSizeKeyboardLayout.KEY_NUMPAD_7 ->
                PixelBlocksVisual(ALPHA_BG, DARK, PixelBlocksMotif.TNT, texture = speckle)
            FullSizeKeyboardLayout.KEY_NUMPAD_8 ->
                PixelBlocksVisual(GREEN, WHITE, PixelBlocksMotif.LAVA, texture = grass)
            FullSizeKeyboardLayout.KEY_NUMPAD_9 ->
                PixelBlocksVisual(ALPHA_BG, DARK, PixelBlocksMotif.BEDROCK, texture = speckle)
            FullSizeKeyboardLayout.KEY_NUMPAD_4 ->
                PixelBlocksVisual(GREEN, WHITE, PixelBlocksMotif.VILLAGER, texture = grass)
            FullSizeKeyboardLayout.KEY_NUMPAD_5 ->
                PixelBlocksVisual(ALPHA_BG, DARK, PixelBlocksMotif.PIG, texture = speckle)
            FullSizeKeyboardLayout.KEY_NUMPAD_6 ->
                PixelBlocksVisual(GREEN, WHITE, PixelBlocksMotif.SHEEP, texture = grass)
            FullSizeKeyboardLayout.KEY_NUMPAD_1 ->
                PixelBlocksVisual(ALPHA_BG, DARK, PixelBlocksMotif.HEART, texture = speckle)
            FullSizeKeyboardLayout.KEY_NUMPAD_2 ->
                PixelBlocksVisual(GREEN, WHITE, PixelBlocksMotif.CREEPER, texture = grass)
            FullSizeKeyboardLayout.KEY_NUMPAD_3 ->
                PixelBlocksVisual(ALPHA_BG, DARK, PixelBlocksMotif.POTION, texture = speckle)
            FullSizeKeyboardLayout.KEY_NUMPAD_0 ->
                PixelBlocksVisual(ALPHA_BG, DARK, PixelBlocksMotif.BLOCK, texture = speckle)
            FullSizeKeyboardLayout.KEY_NUMPAD_DECIMAL ->
                PixelBlocksVisual(GREEN, WHITE, PixelBlocksMotif.BLOCK, texture = grass)
            else -> PixelBlocksVisual(GREEN, WHITE, PixelBlocksMotif.BLOCK, texture = grass)
        }
    }

    fun mediaIconFor(keyCode: Int?): PixelMediaIcon? = when (keyCode) {
        FullSizeKeyboardLayout.KEY_MEDIA_MUTE -> PixelMediaIcon.MUTE
        FullSizeKeyboardLayout.KEY_MEDIA_VOLUME_DOWN -> PixelMediaIcon.VOLUME_DOWN
        FullSizeKeyboardLayout.KEY_MEDIA_VOLUME_UP -> PixelMediaIcon.VOLUME_UP
        else -> null
    }
}

/** Subtle hard-edged pixel tiles for the pixel theme plate. */
@Composable
internal fun PixelBlocksPlatePattern(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val cell = 12.dp.toPx()
        if (cell <= 0f) return@Canvas
        val cols = (size.width / cell).toInt()
        val rows = (size.height / cell).toInt()
        for (r in 0..rows) {
            for (c in 0..cols) {
                val hash = (c * 73856093) xor (r * 19349663)
                if ((hash and 7) == 0) {
                    drawRect(
                        color = Color.White.copy(alpha = 0.035f),
                        topLeft = Offset(c * cell, r * cell),
                        size = Size(cell * 0.5f, cell * 0.5f),
                    )
                } else if ((hash and 15) == 3) {
                    drawRect(
                        color = Color.Black.copy(alpha = 0.12f),
                        topLeft = Offset(c * cell + cell * 0.25f, r * cell + cell * 0.25f),
                        size = Size(cell * 0.75f, cell * 0.75f),
                    )
                }
            }
        }
    }
}

private fun DrawScope.drawSteppedRect(rect: PixelRect, cut: Float, color: Color) {
    if (rect.width <= 0f || rect.height <= 0f) return
    val c = cut.coerceIn(0f, min(rect.width, rect.height) * 0.5f)
    drawRect(
        color = color,
        topLeft = Offset(rect.left + c, rect.top),
        size = Size(rect.width - c * 2f, rect.height),
    )
    drawRect(
        color = color,
        topLeft = Offset(rect.left, rect.top + c),
        size = Size(c, rect.height - c * 2f),
    )
    drawRect(
        color = color,
        topLeft = Offset(rect.right - c, rect.top + c),
        size = Size(c, rect.height - c * 2f),
    )
}

@Composable
internal fun PixelBlocksKeyFace(
    visual: PixelBlocksVisual,
    isPressed: Boolean,
    seed: Int,
    widthRatio: Float,
    heightRatio: Float,
    modifier: Modifier = Modifier,
) {
    val speckles = remember(seed, visual.background, visual.texture) {
        val rng = Random(seed * 31 + 17)
        List(20) { Triple(rng.nextInt(16), rng.nextInt(16), rng.nextInt(3)) }
    }
    val grassProfile = remember(seed) {
        val rng = Random(seed * 17 + 5)
        IntArray(64) { rng.nextInt(1, 5) }
    }
    Canvas(modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas
        val geo = pixelKeyGeometry(w, h, widthRatio, heightRatio, visual)
        val cut = min(w, h) * 0.055f
        val face = geo.face

        // Key shadow + hard dark outline.
        drawSteppedRect(
            rect = PixelRect(w * 0.015f, h * 0.035f, w * 0.97f, h * 0.94f),
            cut = cut,
            color = Color.Black.copy(alpha = 0.55f),
        )
        drawSteppedRect(
            rect = PixelRect(0f, 0f, w, h),
            cut = cut,
            color = Color(0xFF120F0D),
        )

        val lipColor = when (visual.texture) {
            PixelBlocksTexture.GRASS_DIRT -> Color(0xFF3B2715)
            else -> lerp(visual.background, Color.Black, 0.50f)
        }
        // Thick 3D front lip / base block.
        drawSteppedRect(
            rect = PixelRect(w * 0.022f, h * 0.022f, w * 0.956f, h * 0.946f),
            cut = cut * 0.72f,
            color = lipColor,
        )

        val pressShift = if (isPressed) h * 0.028f else 0f
        val faceRect = if (pressShift > 0f) {
            PixelRect(face.left, face.top + pressShift, face.width, face.height - pressShift)
        } else {
            face
        }
        val faceCut = min(faceRect.width, faceRect.height) * 0.075f

        if (visual.texture == PixelBlocksTexture.GRASS_DIRT) {
            drawGrassDirtFace(faceRect, faceCut, grassProfile, isPressed)
        } else {
            drawPlainPixelFace(visual, faceRect, faceCut, speckles, isPressed)
        }

        // Dark bottom edge of the 3D block below the face.
        val lipTop = faceRect.bottom
        val lipBottom = h * 0.945f
        val lipH = lipBottom - lipTop
        if (lipH > 0f) {
            val lipLeft = faceRect.left + faceCut * 0.55f
            val lipWidth = faceRect.width - faceCut * 1.1f
            drawRect(
                color = lipColor.darker(),
                topLeft = Offset(lipLeft, lipTop),
                size = Size(lipWidth, lipH * 0.62f),
            )
            drawRect(
                color = lerp(lipColor, Color.Black, 0.45f),
                topLeft = Offset(lipLeft, lipTop + lipH * 0.62f),
                size = Size(lipWidth, lipH * 0.38f),
            )
        }

        if (visual.enterBanner) {
            drawEnterBanner(geo.banner ?: faceRect, widthRatio)
        }

        geo.icon?.let { iconRect ->
            drawMotifIcon(visual.motif, iconRect)
        }
    }
}

private fun DrawScope.drawPlainPixelFace(
    visual: PixelBlocksVisual,
    face: PixelRect,
    faceCut: Float,
    speckles: List<Triple<Int, Int, Int>>,
    isPressed: Boolean,
) {
    val base = if (isPressed) lerp(visual.background, Color.White, 0.10f) else visual.background
    drawSteppedRect(face, faceCut, base)

    val bevel = min(face.width, face.height) * 0.075f
    val highlight = lerp(base, Color.White, if (base.luminance() > 0.6f) 0.55f else 0.34f)
    val shade = lerp(base, Color.Black, 0.24f)

    // Hard pixel bevels: bright top/left edge, dark bottom/right edge.
    drawRect(
        color = highlight,
        topLeft = Offset(face.left + faceCut, face.top + bevel * 0.10f),
        size = Size(face.width - faceCut * 2f, bevel * 0.55f),
    )
    drawRect(
        color = highlight.copy(alpha = 0.72f),
        topLeft = Offset(face.left + faceCut * 0.25f, face.top + faceCut + bevel * 0.3f),
        size = Size(bevel * 0.5f, (face.height - faceCut * 1.4f).coerceAtLeast(0f)),
    )
    drawRect(
        color = shade,
        topLeft = Offset(face.left + faceCut, face.bottom - bevel * 0.95f),
        size = Size(face.width - faceCut * 2f, bevel * 0.62f),
    )
    drawRect(
        color = shade.copy(alpha = 0.72f),
        topLeft = Offset(face.right - faceCut * 0.25f - bevel * 0.5f, face.top + faceCut + bevel * 0.3f),
        size = Size(bevel * 0.5f, (face.height - faceCut * 1.4f).coerceAtLeast(0f)),
    )

    clipRect(face.left + bevel, face.top + bevel, face.right - bevel, face.bottom - bevel) {
        val cellW = face.width / 16f
        val cellH = face.height / 16f
        when (visual.texture) {
            PixelBlocksTexture.SPECKLE -> {
                speckles.forEach { (col, row, kind) ->
                    val px = face.left + col * cellW
                    val py = face.top + row * cellH
                    val color = when (kind) {
                        0 -> Color.White.copy(alpha = 0.42f)
                        1 -> Color.Black.copy(alpha = 0.055f)
                        else -> lerp(base, Color.Black, 0.14f).copy(alpha = 0.35f)
                    }
                    drawRect(color, Offset(px, py), Size(cellW * 0.85f, cellH * 0.85f))
                }
            }
            PixelBlocksTexture.GRASS -> {
                speckles.forEach { (col, row, kind) ->
                    val px = face.left + col * cellW
                    val py = face.top + (row + 2) * cellH
                    val color = when (kind) {
                        0 -> Color(0xFF86D962)
                        1 -> Color(0xFF3C842A)
                        else -> Color(0xFFA9E887)
                    }
                    val alpha = when (kind) {
                        0 -> 0.52f
                        1 -> 0.36f
                        else -> 0.30f
                    }
                    drawRect(color.copy(alpha = alpha), Offset(px, py), Size(cellW, cellH))
                }
            }
            PixelBlocksTexture.SKY -> {
                speckles.forEach { (col, row, kind) ->
                    if (kind != 1) {
                        val px = face.left + col * cellW
                        val py = face.top + (row + 1) * cellH
                        val color = Color.White.copy(alpha = if (kind == 0) 0.62f else 0.38f)
                        drawRect(color, Offset(px, py + cellH * 0.40f), Size(cellW, cellH * 0.2f))
                        drawRect(color, Offset(px + cellW * 0.40f, py), Size(cellW * 0.2f, cellH))
                    }
                }
            }
            else -> Unit
        }
    }
}

private fun DrawScope.drawGrassDirtFace(
    face: PixelRect,
    faceCut: Float,
    grassProfile: IntArray,
    isPressed: Boolean,
) {
    val dirtBase = if (isPressed) Color(0xFF8A5E38) else Color(0xFF7A5331)
    val dirtDark = Color(0xFF4E331C)
    val dirtLight = Color(0xFF9C6E43)
    val grassLight = Color(0xFF92E06B)
    val grassMid = Color(0xFF58AE3C)
    val grassDark = Color(0xFF3D8229)

    drawSteppedRect(face, faceCut, dirtDark)
    val inner = PixelRect(
        face.left + faceCut * 0.6f,
        face.top + faceCut * 0.4f,
        face.width - faceCut * 1.2f,
        face.height - faceCut * 1.0f,
    )
    drawSteppedRect(inner, faceCut * 0.4f, dirtBase)

    // Square dirt pixels across the whole space bar (not stretched along its length).
    val dirtCell = face.height / 16f
    clipRect(inner.left, inner.top, inner.right, inner.bottom) {
        val cols = (inner.width / dirtCell).toInt() + 1
        val rows = (inner.height / dirtCell).toInt() + 1
        for (r in 4 until rows) {
            for (c in 0 until cols) {
                val hash = (c * 73856093) xor (r * 19349663)
                val color = when (hash and 15) {
                    0, 1 -> dirtLight
                    2, 3 -> dirtDark
                    4 -> Color(0xFF684426)
                    else -> null
                }
                if (color != null) {
                    drawRect(
                        color = color,
                        topLeft = Offset(inner.left + c * dirtCell, inner.top + r * dirtCell),
                        size = Size(dirtCell, dirtCell),
                    )
                }
            }
        }
    }

    // Stepped pixel grass top edge: individual columns with shallow/deep drips.
    val cellH = face.height / 16f
    val grassLeft = face.left + faceCut * 0.85f
    val grassWidth = face.width - faceCut * 1.7f
    val columns = (grassWidth / cellH).roundToInt().coerceIn(12, 64)
    val cellW = grassWidth / columns
    clipRect(face.left, face.top, face.right, face.top + face.height * 0.48f) {
        for (i in 0 until columns) {
            val depth = grassProfile[i % grassProfile.size]
            val x = grassLeft + i * cellW
            drawRect(grassLight, Offset(x, face.top), Size(cellW, cellH))
            val bodyH = cellH * (1f + depth * 0.9f)
            drawRect(grassMid, Offset(x, face.top + cellH), Size(cellW, bodyH))
            drawRect(
                grassDark,
                Offset(x, face.top + cellH + bodyH - cellH * 0.5f),
                Size(cellW, cellH * 0.5f),
            )
            if (i % 3 == 1) {
                drawRect(grassDark.copy(alpha = 0.8f), Offset(x, face.top + cellH * 1.6f), Size(cellW, cellH * 0.7f))
            }
        }
    }
}

private fun DrawScope.drawEnterBanner(banner: PixelRect, widthRatio: Float) {
    val bannerCut = min(banner.width, banner.height) * 0.10f
    drawSteppedRect(banner, bannerCut, Color(0xFF143A85))
    val inner = PixelRect(
        banner.left + banner.width * 0.025f,
        banner.top + banner.height * 0.06f,
        banner.width * 0.95f,
        banner.height * 0.82f,
    )
    drawSteppedRect(inner, bannerCut * 0.5f, Color(0xFF3E7EE2))
    drawRect(
        color = Color(0xFF66A4F7),
        topLeft = Offset(inner.left + bannerCut * 0.4f, inner.top + inner.height * 0.04f),
        size = Size(inner.width - bannerCut * 0.8f, inner.height * 0.12f),
    )
    drawRect(
        color = Color(0xFF2B61C2),
        topLeft = Offset(inner.left + bannerCut * 0.4f, inner.bottom - inner.height * 0.20f),
        size = Size(inner.width - bannerCut * 0.8f, inner.height * 0.14f),
    )
    val stacked = widthRatio < 1.8f
    val lines = if (stacked) listOf("MINE", "CRAFT") else listOf("MINECRAFT")
    val textRect = PixelRect(
        inner.left + inner.width * 0.04f,
        inner.top + inner.height * 0.12f,
        inner.width * 0.92f,
        inner.height * 0.76f,
    )
    drawPixelLines(
        lines = lines,
        rect = textRect,
        color = Color.White,
        maxCell = Float.MAX_VALUE,
        gapRows = if (stacked) 0.6f else 0f,
    )
}

private fun DrawScope.drawMotifIcon(motif: PixelBlocksMotif, rect: PixelRect) {
    val glyph = glyphFor(motif) ?: return
    val rows = glyph.rows.size
    val cols = glyph.rows.maxOf { it.length }.coerceAtLeast(1)
    val side = min(rect.width / cols, rect.height / rows) * 0.96f
    if (side <= 0f) return
    val glyphW = cols * side
    val glyphH = rows * side
    val left = rect.left + (rect.width - glyphW) / 2f
    val top = rect.top + (rect.height - glyphH) / 2f
    drawGlyph(glyph, left, top, side, alpha = 1f)
}

@Composable
internal fun PixelBlocksLabel(
    visual: PixelBlocksVisual,
    widthRatio: Float,
    heightRatio: Float,
    legend: String,
    shiftedLegend: String,
    color: Color,
    maxCellDp: Float,
    modifier: Modifier = Modifier,
    textHeightFraction: Float = 1f,
) {
    val lines = remember(legend) {
        val trimmed = legend.trim()
        if (trimmed.isEmpty()) {
            emptyList()
        } else {
            trimmed.split(Regex("[\\s\\n]+")).filter { it.isNotEmpty() }
        }
    }
    Canvas(modifier = modifier.fillMaxSize()) {
        if (size.width <= 0f || size.height <= 0f) return@Canvas
        val geo = pixelKeyGeometry(size.width, size.height, widthRatio, heightRatio, visual)
        val base = geo.text
        val rect = PixelRect(
            base.left,
            base.top,
            base.width,
            (base.height * textHeightFraction).coerceAtLeast(1f),
        )
        val maxCell = maxCellDp.dp.toPx()
        if (shiftedLegend.isNotEmpty()) {
            drawPixelShifted(shiftedLegend, legend, rect, color, maxCell)
        } else if (lines.isNotEmpty()) {
            drawPixelLines(lines, rect, color, maxCell, gapRows = 0.8f)
        }
    }
}

@Composable
internal fun PixelMediaKeyIcon(
    icon: PixelMediaIcon,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.fillMaxSize()) {
        val side = min(size.width, size.height) * 0.78f
        val cx = size.width / 2f
        val cy = size.height / 2f
        val left = cx - side / 2f
        val top = cy - side / 2f
        val speaker = Path().apply {
            moveTo(left + side * 0.06f, top + side * 0.34f)
            lineTo(left + side * 0.28f, top + side * 0.34f)
            lineTo(left + side * 0.52f, top + side * 0.12f)
            lineTo(left + side * 0.52f, top + side * 0.88f)
            lineTo(left + side * 0.28f, top + side * 0.66f)
            lineTo(left + side * 0.06f, top + side * 0.66f)
            close()
        }
        drawPath(speaker, color = tint)
        val stroke = Stroke(width = side * 0.12f, cap = StrokeCap.Round)
        val x0 = left + side * 0.68f
        val x1 = left + side * 0.96f
        val midY = top + side * 0.50f
        when (icon) {
            PixelMediaIcon.MUTE -> {
                drawLine(tint, Offset(x0, midY - side * 0.16f), Offset(x1, midY + side * 0.16f), stroke.width, StrokeCap.Round)
                drawLine(tint, Offset(x1, midY - side * 0.16f), Offset(x0, midY + side * 0.16f), stroke.width, StrokeCap.Round)
            }
            PixelMediaIcon.VOLUME_DOWN -> {
                drawLine(tint, Offset(x0, midY), Offset(x1, midY), stroke.width, StrokeCap.Round)
            }
            PixelMediaIcon.VOLUME_UP -> {
                drawLine(tint, Offset(x0, midY), Offset(x1, midY), stroke.width, StrokeCap.Round)
                drawLine(
                    tint,
                    Offset((x0 + x1) / 2f, midY - side * 0.17f),
                    Offset((x0 + x1) / 2f, midY + side * 0.17f),
                    stroke.width,
                    StrokeCap.Round,
                )
            }
        }
    }
}

private data class PixelGlyph(
    val rows: List<String>,
    val palette: Map<Char, Color>,
)

private fun glyphFor(motif: PixelBlocksMotif): PixelGlyph? = when (motif) {
    PixelBlocksMotif.CREEPER -> glyph(
        listOf(
            "GGGGGGGG",
            "GgGGGGgG",
            "GKKGGKKG",
            "GKKGGKKG",
            "GGGKKGGG",
            "GGKKKKGG",
            "GGKKKKGG",
            "GGKGGKGG",
        ),
        mapOf(
            'G' to Color(0xFF7BC95A),
            'g' to Color(0xFF58AE3C),
            'K' to Color(0xFF0E1D0E),
        ),
    )
    PixelBlocksMotif.SUN -> glyph(
        listOf(
            "Y..YY..Y",
            ".YYYYYY.",
            ".YOOOOY.",
            "YYOYOYYY",
            "YYOYOYYY",
            ".YOOOOY.",
            ".YYYYYY.",
            "Y..YY..Y",
        ),
        mapOf('Y' to Color(0xFFFFD24A), 'O' to Color(0xFFF5A623)),
    )
    PixelBlocksMotif.POTION -> glyph(
        listOf(
            "...CC...",
            "...CC...",
            "..RRRR..",
            ".RrRRRR.",
            ".RrRRRR.",
            ".RRRRRR.",
            "..RRRR..",
            "........",
        ),
        mapOf(
            'C' to Color(0xFFC9A36A),
            'R' to Color(0xFFD9414B),
            'r' to Color(0xFFFFA3AA),
        ),
    )
    PixelBlocksMotif.SWORD -> glyph(
        listOf(
            "......CC",
            ".....CCW",
            "....CCW.",
            "...CCW..",
            "..CCW...",
            ".BBC....",
            "BB......",
            "B.......",
        ),
        mapOf(
            'C' to Color(0xFF6FE2F5),
            'W' to Color(0xFFE9FFFF),
            'B' to Color(0xFF7A4E2A),
        ),
    )
    PixelBlocksMotif.PICKAXE -> glyph(
        listOf(
            ".CC..CC.",
            "CCCCCCCC",
            "C..CC..C",
            "...BB...",
            "...BB...",
            "...BB...",
            "...BB...",
            "...BB...",
        ),
        mapOf(
            'C' to Color(0xFF7FE8F8),
            'B' to Color(0xFF8B5E3C),
        ),
    )
    PixelBlocksMotif.HEART -> glyph(
        listOf(
            "........",
            ".RR..RR.",
            "RRRrrRRR",
            "RRrRrrRR",
            "RRRRRRRR",
            ".RRRRRR.",
            "..RRRR..",
            "...RR...",
        ),
        mapOf('R' to Color(0xFFE8414F), 'r' to Color(0xFFFF9AA3)),
    )
    PixelBlocksMotif.SPARKLE -> glyph(
        listOf(
            "...WW...",
            "...WW...",
            "..WWWW..",
            "WWWWWWWW",
            "WWWWWWWW",
            "..WWWW..",
            "...WW...",
            "...WW...",
        ),
        mapOf('W' to Color(0xFFFFF7D2)),
    )
    PixelBlocksMotif.TNT -> glyph(
        listOf(
            "RRRRRRRR",
            "RrrRRrrR",
            "RRRRRRRR",
            "WWWWWWWW",
            "WKWWWKWW",
            "WWWWWWWW",
            "RRRRRRRR",
            "RrrRRrrR",
        ),
        mapOf(
            'R' to Color(0xFFD93B3B),
            'r' to Color(0xFFF06A5A),
            'W' to Color(0xFFF8F5EE),
            'K' to Color(0xFF2B2B2B),
        ),
    )
    PixelBlocksMotif.LAVA -> glyph(
        listOf(
            "KKOOOOKK",
            "KOOooOOK",
            "OOOKKOOO",
            "OOOKKOOK",
            "KOOOOOKO",
            "KKOOOKOO",
            "KOKKOOKK",
            "KKOOOOOK",
        ),
        mapOf(
            'O' to Color(0xFFF57C20),
            'o' to Color(0xFFFFC04D),
            'K' to Color(0xFF2A1F1A),
        ),
    )
    PixelBlocksMotif.BEDROCK -> glyph(
        listOf(
            "DKDKKDKD",
            "KWKKDKDK",
            "KKDKDKKD",
            "DKDKKWKD",
            "KDKKDKDK",
            "KKDKDKKD",
            "DKDWKDKD",
            "KDKKDKDK",
        ),
        mapOf(
            'K' to Color(0xFF1E2124),
            'D' to Color(0xFF6B7176),
            'W' to Color(0xFFD8DEE3),
        ),
    )
    PixelBlocksMotif.VILLAGER -> glyph(
        listOf(
            "BBBBBBBB",
            "BTTTTTTB",
            "BTWTTWTB",
            "BTTGGTTB",
            "BTTTTTTB",
            "BTTNNTTB",
            "BTTNNTTB",
            "BBTTTTBB",
        ),
        mapOf(
            'B' to Color(0xFF6B4A2F),
            'T' to Color(0xFFD6A276),
            'W' to Color(0xFFF2F2F2),
            'G' to Color(0xFF3E8E3E),
            'N' to Color(0xFFB07A52),
        ),
    )
    PixelBlocksMotif.PIG -> glyph(
        listOf(
            "PPPPPPPP",
            "PKPPPPKP",
            "PPPPPPPP",
            "PPPPPPPP",
            "PNNNNNNP",
            "PNKNNKNP",
            "PNNNNNNP",
            "PPPPPPPP",
        ),
        mapOf(
            'P' to Color(0xFFF2A0B4),
            'N' to Color(0xFFE07C98),
            'K' to Color(0xFF5A2B33),
        ),
    )
    PixelBlocksMotif.SHEEP -> glyph(
        listOf(
            "WWWWWWWW",
            "WwWWWWwW",
            "WWFFFFWW",
            "WFKFFKFW",
            "WFFFFFFW",
            "WFNFFNFW",
            "WWFFFFWW",
            "WWWWWWWW",
        ),
        mapOf(
            'W' to Color(0xFFF3F1EA),
            'w' to Color(0xFFDDD9CE),
            'F' to Color(0xFFE8D2B5),
            'K' to Color(0xFF2E2A28),
            'N' to Color(0xFFD99A9A),
        ),
    )
    PixelBlocksMotif.BLOCK -> glyph(
        listOf(
            "GLGGGLGG",
            "GGGLGGGL",
            "DDDDDDDD",
            "DdDDDdDD",
            "DDDdDDDD",
            "DDDDDDdD",
            "DdDDDDDD",
            "DDDDdDDD",
        ),
        mapOf(
            'G' to Color(0xFF67C24A),
            'L' to Color(0xFF95E274),
            'D' to Color(0xFF8A5A32),
            'd' to Color(0xFF5F3D22),
        ),
    )
    PixelBlocksMotif.NONE -> null
}

private fun glyph(rows: List<String>, palette: Map<Char, Color>) = PixelGlyph(rows, palette)

private fun DrawScope.drawGlyph(glyph: PixelGlyph, left: Float, top: Float, cell: Float, alpha: Float) {
    val shadow = cell * 0.22f
    glyph.rows.forEachIndexed { y, row ->
        row.forEachIndexed { x, ch ->
            val color = glyph.palette[ch] ?: return@forEachIndexed
            drawRect(
                color = Color.Black.copy(alpha = 0.40f * alpha),
                topLeft = Offset(left + x * cell + shadow, top + y * cell + shadow),
                size = Size(cell + 0.35f, cell + 0.35f),
            )
        }
    }
    glyph.rows.forEachIndexed { y, row ->
        row.forEachIndexed { x, ch ->
            val color = glyph.palette[ch] ?: return@forEachIndexed
            drawRect(
                color = color.copy(alpha = alpha),
                topLeft = Offset(left + x * cell, top + y * cell),
                size = Size(cell + 0.35f, cell + 0.35f),
            )
        }
    }
}

private const val GLYPH_ROWS = 7
private const val CHAR_ADVANCE = 6

private val PIXEL_FONT: Map<Char, List<String>> = mapOf(
    'A' to listOf(".###.", "#...#", "#...#", "#####", "#...#", "#...#", "#...#"),
    'B' to listOf("####.", "#...#", "#...#", "####.", "#...#", "#...#", "####."),
    'C' to listOf(".####", "#....", "#....", "#....", "#....", "#....", ".####"),
    'D' to listOf("####.", "#...#", "#...#", "#...#", "#...#", "#...#", "####."),
    'E' to listOf("#####", "#....", "#....", "####.", "#....", "#....", "#####"),
    'F' to listOf("#####", "#....", "#....", "####.", "#....", "#....", "#...."),
    'G' to listOf(".####", "#....", "#....", "#.###", "#...#", "#...#", ".####"),
    'H' to listOf("#...#", "#...#", "#...#", "#####", "#...#", "#...#", "#...#"),
    'I' to listOf("#####", "..#..", "..#..", "..#..", "..#..", "..#..", "#####"),
    'J' to listOf("..###", "....#", "....#", "....#", "....#", "#...#", ".###."),
    'K' to listOf("#...#", "#..#.", "#.#..", "##...", "#.#..", "#..#.", "#...#"),
    'L' to listOf("#....", "#....", "#....", "#....", "#....", "#....", "#####"),
    'M' to listOf("#...#", "##.##", "#.#.#", "#.#.#", "#...#", "#...#", "#...#"),
    'N' to listOf("#...#", "##..#", "#.#.#", "#.#.#", "#..##", "#...#", "#...#"),
    'O' to listOf(".###.", "#...#", "#...#", "#...#", "#...#", "#...#", ".###."),
    'P' to listOf("####.", "#...#", "#...#", "####.", "#....", "#....", "#...."),
    'Q' to listOf(".###.", "#...#", "#...#", "#...#", "#.#.#", "#..#.", ".##.#"),
    'R' to listOf("####.", "#...#", "#...#", "####.", "#.#..", "#..#.", "#...#"),
    'S' to listOf(".####", "#....", "#....", ".###.", "....#", "....#", "####."),
    'T' to listOf("#####", "..#..", "..#..", "..#..", "..#..", "..#..", "..#.."),
    'U' to listOf("#...#", "#...#", "#...#", "#...#", "#...#", "#...#", ".###."),
    'V' to listOf("#...#", "#...#", "#...#", "#...#", "#...#", ".#.#.", "..#.."),
    'W' to listOf("#...#", "#...#", "#...#", "#.#.#", "#.#.#", "##.##", "#...#"),
    'X' to listOf("#...#", "#...#", ".#.#.", "..#..", ".#.#.", "#...#", "#...#"),
    'Y' to listOf("#...#", "#...#", ".#.#.", "..#..", "..#..", "..#..", "..#.."),
    'Z' to listOf("#####", "....#", "...#.", "..#..", ".#...", "#....", "#####"),
    '0' to listOf(".###.", "#...#", "#..##", "#.#.#", "##..#", "#...#", ".###."),
    '1' to listOf("..#..", ".##..", "..#..", "..#..", "..#..", "..#..", ".###."),
    '2' to listOf(".###.", "#...#", "....#", "...#.", "..#..", ".#...", "#####"),
    '3' to listOf("####.", "....#", "....#", ".###.", "....#", "....#", "####."),
    '4' to listOf("...#.", "..##.", ".#.#.", "#..#.", "#####", "...#.", "...#."),
    '5' to listOf("#####", "#....", "####.", "....#", "....#", "#...#", ".###."),
    '6' to listOf("..##.", ".#...", "#....", "####.", "#...#", "#...#", ".###."),
    '7' to listOf("#####", "....#", "...#.", "..#..", ".#...", ".#...", ".#..."),
    '8' to listOf(".###.", "#...#", "#...#", ".###.", "#...#", "#...#", ".###."),
    '9' to listOf(".###.", "#...#", "#...#", ".####", "....#", "...#.", ".##.."),
    '`' to listOf(".#...", "..#..", ".....", ".....", ".....", ".....", "....."),
    '~' to listOf(".....", ".....", ".#...", "#.#.#", "...#.", ".....", "....."),
    '!' to listOf("..#..", "..#..", "..#..", "..#..", "..#..", ".....", "..#.."),
    '@' to listOf(".###.", "#...#", "#.###", "#.#.#", "#.###", "#....", ".###."),
    '#' to listOf(".#.#.", ".#.#.", "#####", ".#.#.", "#####", ".#.#.", ".#.#."),
    '$' to listOf("..#..", ".####", "#.#..", ".###.", "..#.#", "####.", "..#.."),
    '%' to listOf("##..#", "##..#", "...#.", "..#..", ".#...", "#..##", "#..##"),
    '^' to listOf("..#..", ".#.#.", "#...#", ".....", ".....", ".....", "....."),
    '&' to listOf(".##..", "#..#.", "#.#..", ".#...", "#.#.#", "#..#.", ".##.#"),
    '*' to listOf(".....", ".#.#.", "..#..", "#####", "..#..", ".#.#.", "....."),
    '(' to listOf("...#.", "..#..", ".#...", ".#...", ".#...", "..#..", "...#."),
    ')' to listOf(".#...", "..#..", "...#.", "...#.", "...#.", "..#..", ".#..."),
    '_' to listOf(".....", ".....", ".....", ".....", ".....", ".....", "#####"),
    '-' to listOf(".....", ".....", ".....", "#####", ".....", ".....", "....."),
    '+' to listOf(".....", "..#..", "..#..", "#####", "..#..", "..#..", "....."),
    '=' to listOf(".....", ".....", "#####", ".....", "#####", ".....", "....."),
    '[' to listOf(".###.", ".#...", ".#...", ".#...", ".#...", ".#...", ".###."),
    ']' to listOf(".###.", "...#.", "...#.", "...#.", "...#.", "...#.", ".###."),
    '{' to listOf("..##.", ".#...", ".#...", "#....", ".#...", ".#...", "..##."),
    '}' to listOf(".##..", "...#.", "...#.", "....#", "...#.", "...#.", ".##.."),
    '\\' to listOf("#....", "#....", ".#...", "..#..", "...#.", "....#", "....#"),
    '|' to listOf("..#..", "..#..", "..#..", "..#..", "..#..", "..#..", "..#.."),
    ';' to listOf(".....", "..#..", "..#..", ".....", "..#..", "..#..", ".#..."),
    ':' to listOf(".....", "..#..", "..#..", ".....", "..#..", "..#..", "....."),
    '\'' to listOf("..#..", "..#..", ".#...", ".....", ".....", ".....", "....."),
    '"' to listOf(".#.#.", ".#.#.", ".#.#.", ".....", ".....", ".....", "....."),
    ',' to listOf(".....", ".....", ".....", ".....", "..#..", "..#..", ".#..."),
    '.' to listOf(".....", ".....", ".....", ".....", ".....", "..#..", "..#.."),
    '<' to listOf("...#.", "..#..", ".#...", "#....", ".#...", "..#..", "...#."),
    '>' to listOf(".#...", "..#..", "...#.", "....#", "...#.", "..#..", ".#..."),
    '/' to listOf("....#", "....#", "...#.", "..#..", ".#...", "#....", "#...."),
    '?' to listOf(".###.", "#...#", "....#", "...#.", "..#..", ".....", "..#.."),
    '↑' to listOf("..#..", ".###.", "#.#.#", "..#..", "..#..", "..#..", "..#.."),
    '↓' to listOf("..#..", "..#..", "..#..", "..#..", "#.#.#", ".###.", "..#.."),
    '←' to listOf(".....", "..#..", ".#...", "#####", ".#...", "..#..", "....."),
    '→' to listOf(".....", "..#..", "...#.", "#####", "...#.", "..#..", "....."),
    // Cyrillic glyphs for the Russian character layout, drawn in the same 5x7 pixel grid.
    'А' to listOf(".###.", "#...#", "#...#", "#####", "#...#", "#...#", "#...#"),
    'Б' to listOf("#####", "#....", "#....", "####.", "#...#", "#...#", "####."),
    'В' to listOf("####.", "#...#", "#...#", "####.", "#...#", "#...#", "####."),
    'Г' to listOf("#####", "#....", "#....", "#....", "#....", "#....", "#...."),
    'Д' to listOf("..###", ".#..#", ".#..#", ".#..#", ".#..#", "#####", "#...#"),
    'Е' to listOf("#####", "#....", "#....", "####.", "#....", "#....", "#####"),
    'Ё' to listOf(".#.#.", "#####", "#....", "####.", "#....", "#....", "#####"),
    'Ж' to listOf("#.#.#", "#.#.#", ".#.#.", "..#..", ".#.#.", "#.#.#", "#.#.#"),
    'З' to listOf("####.", "....#", "....#", ".###.", "....#", "....#", "####."),
    'И' to listOf("#...#", "#..##", "#.#.#", "#.#.#", "##..#", "#...#", "#...#"),
    'Й' to listOf(".#.#.", "#...#", "#..##", "#.#.#", "##..#", "#...#", "#...#"),
    'К' to listOf("#...#", "#..#.", "#.#..", "##...", "#.#..", "#..#.", "#...#"),
    'Л' to listOf("..###", ".#..#", ".#..#", ".#..#", ".#..#", ".#..#", "#...#"),
    'М' to listOf("#...#", "##.##", "#.#.#", "#.#.#", "#...#", "#...#", "#...#"),
    'Н' to listOf("#...#", "#...#", "#...#", "#####", "#...#", "#...#", "#...#"),
    'О' to listOf(".###.", "#...#", "#...#", "#...#", "#...#", "#...#", ".###."),
    'П' to listOf("#####", "#...#", "#...#", "#...#", "#...#", "#...#", "#...#"),
    'Р' to listOf("####.", "#...#", "#...#", "####.", "#....", "#....", "#...."),
    'С' to listOf(".####", "#....", "#....", "#....", "#....", "#....", ".####"),
    'Т' to listOf("#####", "..#..", "..#..", "..#..", "..#..", "..#..", "..#.."),
    'У' to listOf("#...#", "#...#", "#...#", ".####", "....#", "...#.", "..#.."),
    'Ф' to listOf("..#..", ".###.", "#.#.#", "#.#.#", "#.#.#", ".###.", "..#.."),
    'Х' to listOf("#...#", "#...#", ".#.#.", "..#..", ".#.#.", "#...#", "#...#"),
    'Ц' to listOf("#...#", "#...#", "#...#", "#...#", "#...#", "#####", "....#"),
    'Ч' to listOf("#...#", "#...#", "#...#", ".####", "....#", "....#", "....#"),
    'Ш' to listOf("#.#.#", "#.#.#", "#.#.#", "#.#.#", "#.#.#", "#.#.#", "#####"),
    'Щ' to listOf("#.#.#", "#.#.#", "#.#.#", "#.#.#", "#.#.#", "#####", "....#"),
    'Ъ' to listOf("##...", ".#...", ".#...", ".####", ".#..#", ".#..#", ".####"),
    'Ы' to listOf("#...#", "#...#", "#...#", "####.", "#...#", "#...#", "####."),
    'Ь' to listOf("#....", "#....", "#....", "####.", "#...#", "#...#", "####."),
    'Э' to listOf("####.", "....#", "....#", ".####", "....#", "....#", "####."),
    'Ю' to listOf("#.###", "#.#.#", "#.#.#", "###.#", "#.#.#", "#.#.#", "#.###"),
    'Я' to listOf(".####", "#...#", "#...#", ".####", "..#.#", ".#..#", "#...#"),
    '№' to listOf("##.##", "#.#.#", "##.##", "...#.", "..#..", ".#.##", "#..##"),
)

// Lowercase glyphs: x-height sits in rows 2..6 so they line up with the 7-row uppercase grid.
// Descender glyphs (g, j, p, q, y, ...) add one extra row below the baseline.
private val PIXEL_LOWER_FONT: Map<Char, List<String>> = mapOf(
    'a' to listOf(".....", ".....", ".###.", "....#", ".####", "#...#", ".####"),
    'b' to listOf("#....", "#....", "####.", "#...#", "#...#", "#...#", "####."),
    'c' to listOf(".....", ".....", ".###.", "#...#", "#....", "#...#", ".###."),
    'd' to listOf("....#", "....#", ".####", "#...#", "#...#", "#...#", ".####"),
    'e' to listOf(".....", ".....", ".###.", "#...#", "#####", "#....", ".###."),
    'f' to listOf("..##.", ".#...", "###..", ".#...", ".#...", ".#...", ".#..."),
    'g' to listOf(".....", ".....", ".####", "#...#", "#...#", ".####", "....#", ".###."),
    'h' to listOf("#....", "#....", "####.", "#...#", "#...#", "#...#", "#...#"),
    'i' to listOf("..#..", ".....", "..#..", "..#..", "..#..", "..#..", ".###."),
    'j' to listOf("...#.", ".....", "...#.", "...#.", "...#.", "...#.", "#..#.", ".###."),
    'k' to listOf("#....", "#....", "#..#.", "#.#..", "##...", "#.#..", "#..#."),
    'l' to listOf(".#...", ".#...", ".#...", ".#...", ".#...", ".#...", "..##."),
    'm' to listOf(".....", ".....", "#####", "#.#.#", "#.#.#", "#.#.#", "#.#.#"),
    'n' to listOf(".....", ".....", "####.", "#...#", "#...#", "#...#", "#...#"),
    'o' to listOf(".....", ".....", ".###.", "#...#", "#...#", "#...#", ".###."),
    'p' to listOf(".....", ".....", "####.", "#...#", "#...#", "####.", "#....", "#...."),
    'q' to listOf(".....", ".....", ".####", "#...#", "#...#", ".####", "....#", "....#"),
    'r' to listOf(".....", ".....", "#.##.", "##...", "#....", "#....", "#...."),
    's' to listOf(".....", ".....", ".###.", "#....", ".###.", "....#", "####."),
    't' to listOf(".....", ".#...", "###..", ".#...", ".#...", ".#...", "..##."),
    'u' to listOf(".....", ".....", "#...#", "#...#", "#...#", "#...#", ".####"),
    'v' to listOf(".....", ".....", "#...#", "#...#", "#...#", ".#.#.", "..#.."),
    'w' to listOf(".....", ".....", "#...#", "#...#", "#.#.#", "#.#.#", ".#.#."),
    'x' to listOf(".....", ".....", "#...#", ".#.#.", "..#..", ".#.#.", "#...#"),
    'y' to listOf(".....", ".....", "#...#", "#...#", "#...#", ".####", "....#", ".###."),
    'z' to listOf(".....", ".....", "#####", "...#.", "..#..", ".#...", "#####"),
    // Cyrillic lowercase glyphs for the Russian character layout.
    'а' to listOf(".....", ".....", ".###.", "....#", ".####", "#...#", ".####"),
    'б' to listOf(".....", ".....", "..##.", ".#...", "####.", "#...#", "####."),
    'в' to listOf(".....", ".....", "####.", "#...#", "####.", "#...#", "####."),
    'г' to listOf(".....", ".....", "#####", "#....", "#....", "#....", "#...."),
    'д' to listOf(".....", ".....", "..##.", ".#..#", ".#..#", "#####", "#...#"),
    'е' to listOf(".....", ".....", ".###.", "#...#", "#####", "#....", ".###."),
    'ё' to listOf(".#.#.", ".....", ".###.", "#...#", "#####", "#....", ".###."),
    'ж' to listOf(".....", ".....", "#.#.#", ".#.#.", "..#..", ".#.#.", "#.#.#"),
    'з' to listOf(".....", ".....", "####.", "....#", ".###.", "....#", "####."),
    'и' to listOf(".....", ".....", "#...#", "#..##", "#.#.#", "##..#", "#...#"),
    'й' to listOf(".#.#.", ".....", "#...#", "#..##", "#.#.#", "##..#", "#...#"),
    'к' to listOf(".....", ".....", "#..#.", "#.#..", "##...", "#.#..", "#..#."),
    'л' to listOf(".....", ".....", ".####", ".#..#", ".#..#", ".#..#", "#...#"),
    'м' to listOf(".....", ".....", "#...#", "##.##", "#.#.#", "#...#", "#...#"),
    'н' to listOf(".....", ".....", "#...#", "#...#", "#####", "#...#", "#...#"),
    'о' to listOf(".....", ".....", ".###.", "#...#", "#...#", "#...#", ".###."),
    'п' to listOf(".....", ".....", "#####", "#...#", "#...#", "#...#", "#...#"),
    'р' to listOf(".....", ".....", "####.", "#...#", "#...#", "####.", "#....", "#...."),
    'с' to listOf(".....", ".....", ".###.", "#...#", "#....", "#...#", ".###."),
    'т' to listOf(".....", ".....", "#####", "..#..", "..#..", "..#..", "..#.."),
    'у' to listOf(".....", ".....", "#...#", "#...#", "#...#", ".####", "....#", ".###."),
    'ф' to listOf("..#..", "..#..", ".###.", "#.#.#", "#.#.#", ".###.", "..#..", "..#.."),
    'х' to listOf(".....", ".....", "#...#", ".#.#.", "..#..", ".#.#.", "#...#"),
    'ц' to listOf(".....", ".....", "#...#", "#...#", "#...#", "#...#", "#####", "....#"),
    'ч' to listOf(".....", ".....", "#...#", "#...#", ".####", "....#", "....#"),
    'ш' to listOf(".....", ".....", "#.#.#", "#.#.#", "#.#.#", "#.#.#", "#####"),
    'щ' to listOf(".....", ".....", "#.#.#", "#.#.#", "#.#.#", "#.#.#", "#####", "....#"),
    'ъ' to listOf(".....", ".....", "##...", ".#...", ".####", ".#..#", ".####"),
    'ы' to listOf(".....", ".....", "#...#", "#...#", "####.", "#...#", "####."),
    'ь' to listOf(".....", ".....", "#....", "#....", "####.", "#...#", "####."),
    'э' to listOf(".....", ".....", "####.", "....#", ".####", "....#", "####."),
    'ю' to listOf(".....", ".....", "#.###", "#.#.#", "###.#", "#.#.#", "#.###"),
    'я' to listOf(".....", ".....", ".####", "#...#", ".####", ".#..#", "#...#"),
)

private fun pixelFontRows(ch: Char): List<String>? {
    val key = when (ch) {
        '−', '–', '—' -> '-'
        else -> ch
    }
    PIXEL_FONT[key]?.let { return it }
    PIXEL_LOWER_FONT[key]?.let { return it }
    // Fall back to the uppercase form for any lowercase glyph that is not defined.
    val upper = key.uppercaseChar()
    return PIXEL_FONT[upper] ?: PIXEL_LOWER_FONT[upper]
}

private fun pixelLineRows(line: String): Int =
    line.maxOfOrNull { ch -> pixelFontRows(ch)?.size ?: GLYPH_ROWS }
        ?.coerceAtLeast(GLYPH_ROWS)
        ?: GLYPH_ROWS

private fun DrawScope.drawPixelLines(
    lines: List<String>,
    rect: PixelRect,
    color: Color,
    maxCell: Float,
    gapRows: Float,
) {
    val visible = lines.filter { it.isNotEmpty() }
    if (visible.isEmpty() || rect.width <= 0f || rect.height <= 0f) return
    // Reserve a small margin for the pixel drop shadow so it stays inside the text area.
    val cols = visible.maxOf { it.length * CHAR_ADVANCE - 1 }.coerceAtLeast(1) + 0.4f
    val lineHeights = visible.map { pixelLineRows(it) }
    val rows = lineHeights.sum() + (visible.size - 1) * gapRows + 0.4f
    val cell = minOf(rect.width / cols, rect.height / rows, maxCell).coerceAtLeast(0.35f)
    val textHeight = rows * cell
    var lineTop = rect.top + (rect.height - textHeight) / 2f

    visible.forEachIndexed { index, line ->
        val lineCols = (line.length * CHAR_ADVANCE - 1).coerceAtLeast(1)
        val lineWidth = lineCols * cell
        var x = rect.left + (rect.width - lineWidth) / 2f
        line.forEach { ch ->
            val glyph = pixelFontRows(ch)
            if (glyph != null) {
                glyph.forEachIndexed { gy, row ->
                    row.forEachIndexed { gx, c ->
                        if (c == '#') {
                            val px = x + gx * cell
                            val py = lineTop + gy * cell
                            drawRect(
                                color = Color.Black.copy(alpha = 0.48f),
                                topLeft = Offset(px + cell * 0.22f, py + cell * 0.22f),
                                size = Size(cell + 0.35f, cell + 0.35f),
                            )
                        }
                    }
                }
                glyph.forEachIndexed { gy, row ->
                    row.forEachIndexed { gx, c ->
                        if (c == '#') {
                            val px = x + gx * cell
                            val py = lineTop + gy * cell
                            drawRect(
                                color = color,
                                topLeft = Offset(px, py),
                                size = Size(cell + 0.35f, cell + 0.35f),
                            )
                        }
                    }
                }
            }
            x += CHAR_ADVANCE * cell
        }
        lineTop += (lineHeights[index] + gapRows) * cell
    }
}

private fun DrawScope.drawPixelShifted(
    shifted: String,
    main: String,
    rect: PixelRect,
    color: Color,
    maxCell: Float,
) {
    if (rect.width <= 0f || rect.height <= 0f) return
    val shiftScale = 0.66f
    val colsMain = (main.length * CHAR_ADVANCE - 1).coerceAtLeast(1).toFloat()
    val colsShift = (shifted.length * CHAR_ADVANCE - 1) * shiftScale
    val combinedCols = maxOf(colsMain, colsShift).coerceAtLeast(1f) + 0.4f
    val gapRows = 1.2f
    val shiftRows = pixelLineRows(shifted)
    val mainRows = pixelLineRows(main)
    val totalRows = shiftRows * shiftScale + gapRows + mainRows + 0.4f
    val cell = minOf(rect.width / combinedCols, rect.height / totalRows, maxCell).coerceAtLeast(0.35f)
    val totalHeight = totalRows * cell
    val top = rect.top + (rect.height - totalHeight) / 2f
    val shiftRect = PixelRect(
        rect.left,
        top,
        rect.width,
        shiftRows * cell * shiftScale,
    )
    drawPixelLines(listOf(shifted), shiftRect, color.copy(alpha = 0.82f), cell * shiftScale, gapRows = 0f)
    val mainTop = top + (shiftRows * shiftScale + gapRows) * cell
    val mainRect = PixelRect(rect.left, mainTop, rect.width, mainRows * cell)
    drawPixelLines(listOf(main), mainRect, color, cell, gapRows = 0f)
}

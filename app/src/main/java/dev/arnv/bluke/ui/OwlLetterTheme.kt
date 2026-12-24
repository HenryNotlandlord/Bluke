package dev.arnv.bluke.ui

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.arnv.bluke.R
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Palette for "The Letter of the Owl" (Hogwarts illustration keycaps). */
internal object OwlPalette {
    val CREAM = Color(0xFFF3EBDD)
    val PARCHMENT = Color(0xFFEFE3CF)
    val PARCHMENT_LIGHT = Color(0xFFF5EEE2)
    val TERRACOTTA = Color(0xFFB25B3F)
    val SUBTITLE = Color(0xFF9C4F3E)
    val NUM_GOLD = Color(0xFFB7893F)
    val BRICK = Color(0xFF8A3834)
    val FOG = Color(0xFF5C7285)
    val GOLD = Color(0xFFD4A24C)
    val INK = Color(0xFF2A1A14)
    val PLATE_DARK = Color(0xFF1F130F)
    val PLATE_MID = Color(0xFF2E1E17)
    val PLATE_LIGHT = Color(0xFF3A2820)
    val SIDEWALL = Color(0xFF241710)
}

/** Static colours for the Owl Letter theme entry in the theme catalog. */
internal object OwlLetterSkin {
    val PLATE = OwlPalette.PLATE_MID
    val CASE = Color(0xFF1B110D)
    val ALPHA_BG = OwlPalette.PARCHMENT
    val ALPHA_LEGEND = OwlPalette.TERRACOTTA
    val MOD_BG = OwlPalette.FOG
    val MOD_LEGEND = OwlPalette.CREAM
    val ACCENT_BG = OwlPalette.BRICK
    val ACCENT_LEGEND = OwlPalette.CREAM
}

/** Rounded serif used only for the generated fallback keys (Fn, media keys). */
internal val OwlSerif: FontFamily = FontFamily(
    Font(R.font.owl_serif, FontWeight.Normal),
    Font(R.font.owl_serif, FontWeight.SemiBold),
    Font(R.font.owl_serif, FontWeight.Medium),
)

/** Fixed per-layout art grouping so the same keyCode always shows the same variant on a layout. */
internal enum class OwlArtVariant { A, B, C1, C2, C3, FULL }

internal val LocalOwlArtVariant = compositionLocalOf { OwlArtVariant.C1 }

/**
 * Maps a keyboard key to the high-resolution keycap photo tile that belongs on it.
 * Tiles are sliced from the full-set flat layout photo (see docs/owl_letter_manifest.json).
 * Returns null only for keys the set does not contain (Fn and the four media keys);
 * those are drawn by the fallback renderer in the same cream / academy style.
 */
internal object OwlLetterArt {
    fun variantFor(geometry: KeyboardGeometry): OwlArtVariant = when (geometry) {
        KeyboardGeometry.HHKB_60, KeyboardGeometry.STANDARD_65 -> OwlArtVariant.A
        KeyboardGeometry.BALANCED_65, KeyboardGeometry.EXTENDED_65 -> OwlArtVariant.B
        KeyboardGeometry.CLASSIC_75 -> OwlArtVariant.C1
        KeyboardGeometry.INLINE_75 -> OwlArtVariant.C2
        KeyboardGeometry.COMPACT_75 -> OwlArtVariant.C3
        KeyboardGeometry.FULL_108 -> OwlArtVariant.FULL
    }

    fun tileFor(key: KeyLayoutInfo?, variant: OwlArtVariant, widthRatio: Float, heightRatio: Float): String? {
        key ?: return null
        val code = key.keyCode
        val K = KeyboardLayouts
        val F = FullSizeKeyboardLayout
        val rightSide = key.x > 7.5f
        val wide = widthRatio >= 1.4f

        // Variant overrides (fixed per layout group, never random).
        when (variant) {
            OwlArtVariant.B -> when (code) {
                K.KEY_ESC -> return "s_934_badge"
                K.KEY_GRAVE -> return "s_tilde"
                K.KEY_0 -> return "s_zero_alt"
                K.KEY_BACKSPACE -> return "s_express_2u"
                K.KEY_ENTER -> return "s_banner_225"
                K.KEY_DELETE -> return "s_del"
                K.KEY_PAGEUP -> return "s_pgup"
                K.KEY_PAGEDOWN -> return "s_pgdn"
                K.KEY_HOME -> return "s_snitch_crest"
                K.MOD_LCTRL -> { if (wide) return "s_ctrl_book" }
                K.KEY_SPACE -> return if (widthRatio >= 6.9f) "s_space7" else "s_space625_alt"
            }
            OwlArtVariant.C1 -> when (code) {
                K.KEY_DELETE -> return "s_del"
                K.KEY_HOME -> return "s_snitch_crest"
                K.KEY_PAGEUP -> return "s_pgup"
                K.KEY_PAGEDOWN -> return "s_pgdn"
                K.MOD_LCTRL -> { if (wide) return "s_ctrl_car" }
                K.KEY_SPACE -> { if (widthRatio >= 6.9f) return "s_space7" }
            }
            OwlArtVariant.C2 -> when (code) {
                K.KEY_ENTER -> return "s_banner_225"
            }
            OwlArtVariant.C3 -> when (code) {
                K.KEY_ENTER -> return "s_wands_225"
                K.KEY_SPACE -> return "s_space625_alt"
            }
            OwlArtVariant.FULL -> when (code) {
                K.KEY_UP -> return "broom_up"
                F.KEY_NUMPAD_ADD -> return "np_add"
            }
            OwlArtVariant.A -> Unit
        }

        return when (code) {
            K.KEY_ESC -> "esc"
            K.KEY_F1 -> "f1"
            K.KEY_F2 -> "f2"
            K.KEY_F3 -> "f3"
            K.KEY_F4 -> "f4"
            K.KEY_F5 -> "f5"
            K.KEY_F6 -> "f6"
            K.KEY_F7 -> "f7"
            K.KEY_F8 -> "f8"
            K.KEY_F9 -> "f9"
            K.KEY_F10 -> "f10"
            K.KEY_F11 -> "f11"
            K.KEY_F12 -> "f12"
            K.KEY_PRINTSCREEN -> "prtsc"
            K.KEY_SCROLLLOCK -> "scrolllock"
            K.KEY_PAUSE -> "pause"
            K.KEY_GRAVE -> "grave"
            K.KEY_1 -> "n1"
            K.KEY_2 -> "n2"
            K.KEY_3 -> "n3"
            K.KEY_4 -> "n4"
            K.KEY_5 -> "n5"
            K.KEY_6 -> "n6"
            K.KEY_7 -> "n7"
            K.KEY_8 -> "n8"
            K.KEY_9 -> "n9"
            K.KEY_0 -> "n0"
            K.KEY_MINUS -> "minus"
            K.KEY_EQUAL -> "equal"
            K.KEY_BACKSPACE -> "backspace"
            K.KEY_TAB -> "tab"
            K.KEY_Q -> "q"
            K.KEY_W -> "w"
            K.KEY_E -> "e"
            K.KEY_R -> "r"
            K.KEY_T -> "t"
            K.KEY_Y -> "y"
            K.KEY_U -> "u"
            K.KEY_I -> "i"
            K.KEY_O -> "o"
            K.KEY_P -> "p"
            K.KEY_LBRACKET -> "lbracket"
            K.KEY_RBRACKET -> "rbracket"
            K.KEY_BACKSLASH -> "backslash"
            K.KEY_CAPSLOCK -> "caps"
            K.KEY_A -> "a"
            K.KEY_S -> "s"
            K.KEY_D -> "d"
            K.KEY_F -> "f"
            K.KEY_G -> "g"
            K.KEY_H -> "h"
            K.KEY_J -> "j"
            K.KEY_K -> "k"
            K.KEY_L -> "l"
            K.KEY_SEMICOLON -> "semicolon"
            K.KEY_APOSTROPHE -> "apostrophe"
            K.KEY_ENTER -> "enter"
            K.MOD_LSHIFT -> "lshift"
            K.KEY_Z -> "z"
            K.KEY_X -> "x"
            K.KEY_C -> "c"
            K.KEY_V -> "v"
            K.KEY_B -> "b"
            K.KEY_N -> "n"
            K.KEY_M -> "m"
            K.KEY_COMMA -> "comma"
            K.KEY_PERIOD -> "period"
            K.KEY_SLASH -> "slash"
            K.MOD_RSHIFT -> "rshift"
            K.KEY_UP -> "up_75"
            K.KEY_DOWN -> "patchwork_down"
            K.KEY_LEFT -> "broom_left"
            K.KEY_RIGHT -> "broom_right"
            K.KEY_INSERT -> "insert"
            K.KEY_HOME -> "home"
            K.KEY_PAGEUP -> "pageup"
            K.KEY_DELETE -> "delete"
            K.KEY_END -> "end"
            K.KEY_PAGEDOWN -> "pagedown"
            K.MOD_LCTRL -> if (rightSide) "shield_slytherin" else "lctrl"
            K.MOD_LWIN -> if (rightSide) "win2" else "lwin"
            K.MOD_LALT -> if (rightSide) "alt2" else "lalt"
            K.MOD_RCTRL -> "shield_slytherin"
            K.MOD_RWIN -> "win2"
            K.MOD_RALT -> "alt2"
            F.KEY_MENU -> "shield_lion"
            K.KEY_SPACE -> if (widthRatio >= 6.9f) "s_space7" else "space"
            K.KEY_NUMLOCK -> "numlock"
            F.KEY_NUMPAD_DIVIDE -> "np_divide"
            F.KEY_NUMPAD_MULTIPLY -> "np_multiply"
            F.KEY_NUMPAD_SUBTRACT -> "np_subtract"
            F.KEY_NUMPAD_ADD -> "np_add"
            F.KEY_NUMPAD_ENTER -> "np_enter"
            F.KEY_NUMPAD_7 -> "np7"
            F.KEY_NUMPAD_8 -> "np8"
            F.KEY_NUMPAD_9 -> "np9"
            F.KEY_NUMPAD_4 -> "np4"
            F.KEY_NUMPAD_5 -> "np5"
            F.KEY_NUMPAD_6 -> "np6"
            F.KEY_NUMPAD_1 -> "np1"
            F.KEY_NUMPAD_2 -> "np2"
            F.KEY_NUMPAD_3 -> "np3"
            F.KEY_NUMPAD_0 -> "np0"
            F.KEY_NUMPAD_DECIMAL -> "np_decimal"
            // Fn and the four media keys have no tile in the set; fallback renderer draws them.
            K.KEY_FN -> null
            F.KEY_MEDIA_MUTE -> null
            F.KEY_MEDIA_VOLUME_DOWN -> null
            F.KEY_MEDIA_VOLUME_UP -> null
            F.KEY_MEDIA_PLAY_PAUSE -> null
            else -> null
        }
    }
}

/** Decodes the high resolution keycap tiles from assets/owl_tiles_hd once and caches them. */
internal object OwlLetterTiles {
    private val cache = mutableMapOf<String, ImageBitmap?>()

    fun load(context: Context, id: String?): ImageBitmap? {
        if (id == null) return null
        return cache.getOrPut(id) {
            runCatching {
                context.assets.open("owl_tiles_hd/$id.webp").use { stream ->
                    BitmapFactory.decodeStream(stream)?.asImageBitmap()
                }
            }.getOrNull()
        }
    }
}

/** Warm dark wood plate pattern behind the Owl Letter keys. */
@Composable
internal fun OwlLetterPlatePattern(modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(Color(0xFF33231B), Color(0xFF231510), Color(0xFF180E0A)),
                startY = 0f,
                endY = h,
            ),
            size = Size(w, h),
        )
        val rng = kotlin.random.Random(20240117)
        repeat(30) {
            val y = rng.nextFloat() * h
            val x0 = rng.nextFloat() * w * 0.25f
            val x1 = w - rng.nextFloat() * w * 0.25f
            val dark = rng.nextBoolean()
            val c = if (dark) Color(0xFF0E0806) else Color(0xFF5A3E2E)
            drawLine(
                color = c.copy(alpha = 0.08f + rng.nextFloat() * 0.06f),
                start = Offset(x0, y),
                end = Offset(x1, y + (rng.nextFloat() - 0.5f) * h * 0.03f),
                strokeWidth = 1f + rng.nextFloat() * 2.4f,
            )
        }
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.42f)),
                center = Offset(w * 0.5f, h * 0.5f),
                radius = max(w, h) * 0.72f,
            ),
            size = Size(w, h),
        )
    }
}

/**
 * One Owl Letter keycap: a real photo tile on a sculpted 3D keycap body.
 * All geometry scales with the smaller key side so 1u, long and supplement keys share
 * the same bevel, highlight, shadow and press animation parameters.
 */
@Composable
internal fun OwlLetterKeyCap(
    tileId: String?,
    widthRatio: Float,
    heightRatio: Float,
    isPressed: Boolean,
    legend: String,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val tile = remember(tileId) { OwlLetterTiles.load(context, tileId) }
    BoxWithConstraints(modifier = modifier) {
        val unitDp = min(maxWidth.value, maxHeight.value).coerceAtLeast(1f)
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawOwlKeycap3D(tile = tile, isPressed = isPressed)
        }
        if (tile == null) {
            val label = legend.trim().ifEmpty { "Fn" }
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = (unitDp * 0.09f).dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Canvas(modifier = Modifier.size((unitDp * 0.30f).dp)) {
                    drawOwlShield(
                        cx = size.width * 0.5f,
                        top = size.height * 0.04f,
                        s = min(size.width, size.height) * 0.92f,
                        color = OwlPalette.BRICK.copy(alpha = 0.92f),
                    )
                }
                Spacer(modifier = Modifier.height((unitDp * 0.045f).dp))
                Text(
                    text = label,
                    fontSize = (unitDp * 0.19f).coerceIn(7f, 13f).sp,
                    lineHeight = (unitDp * 0.21f).coerceIn(8f, 14f).sp,
                    color = OwlPalette.TERRACOTTA,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = OwlSerif,
                    maxLines = 2,
                    textAlign = TextAlign.Center,
                    style = TextStyle(
                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                        letterSpacing = 0.sp,
                    ),
                )
            }
        }
    }
}

private fun DrawScope.drawOwlKeycap3D(tile: ImageBitmap?, isPressed: Boolean) {
    val w = size.width
    val h = size.height
    if (w <= 0f || h <= 0f) return
    val cut = min(w, h)

    // Every dimension below is a ratio of min(w, h). 1u, long and supplement keys
    // therefore share the same wall thickness, bevel, highlight and press travel.
    val press = if (isPressed) 1f else 0f
    val sink = cut * 0.050f * press

    // 1. Plate groove + ground shadow: a dark well around the base makes the cap float.
    val groove = cut * 0.036f
    val baseLeft = cut * 0.060f
    val baseTop = cut * 0.042f + sink * 0.25f
    val baseRight = w - cut * 0.060f
    val baseBottom = h - cut * 0.076f + sink * 0.25f
    val baseW = baseRight - baseLeft
    val baseH = baseBottom - baseTop
    val baseR = cut * 0.175f
    val baseCorner = CornerRadius(baseR, baseR)

    // Dark recess in the wood plate around the base (inner shadow of the groove).
    drawRoundRect(
        color = Color(0xFF070403).copy(alpha = 0.50f),
        topLeft = Offset(baseLeft - groove, baseTop - groove * 0.8f),
        size = Size(baseW + groove * 2f, baseH + groove * 1.8f + cut * 0.020f),
        cornerRadius = CornerRadius(baseR + groove, baseR + groove),
    )
    drawRoundRect(
        color = Color(0xFF070403).copy(alpha = 0.30f),
        topLeft = Offset(baseLeft - groove * 1.7f, baseTop - groove * 1.25f),
        size = Size(baseW + groove * 3.4f, baseH + groove * 2.9f + cut * 0.030f),
        cornerRadius = CornerRadius(baseR + groove * 1.7f, baseR + groove * 1.7f),
    )
    // Soft drop shadow: larger and stronger when the key is up, smaller when pressed.
    val shadowDrop = cut * 0.040f * (1f - 0.60f * press)
    val shadowAlpha = 0.44f * (1f - 0.60f * press)
    drawRoundRect(
        color = Color(0xFF050302).copy(alpha = shadowAlpha * 0.52f),
        topLeft = Offset(baseLeft + cut * 0.006f, baseTop + shadowDrop),
        size = Size(baseW - cut * 0.012f, baseH),
        cornerRadius = CornerRadius(baseR * 0.97f, baseR * 0.97f),
    )
    drawRoundRect(
        color = Color(0xFF050302).copy(alpha = shadowAlpha * 0.82f),
        topLeft = Offset(baseLeft + cut * 0.020f, baseTop + shadowDrop * 0.55f),
        size = Size(baseW - cut * 0.040f, baseH - cut * 0.010f),
        cornerRadius = CornerRadius(baseR * 0.92f, baseR * 0.92f),
    )

    // 2. Keycap base / thick side wall under the top face (dark warm brown).
    drawRoundRect(
        brush = Brush.verticalGradient(
            colors = listOf(Color(0xFF5A4338), Color(0xFF3A281F), Color(0xFF241710), Color(0xFF140C08)),
            startY = baseTop,
            endY = baseBottom,
        ),
        topLeft = Offset(baseLeft, baseTop),
        size = Size(baseW, baseH),
        cornerRadius = baseCorner,
    )
    // Cylinder shading: left rim catches light, right rim falls into shade.
    drawRoundRect(
        brush = Brush.horizontalGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.13f),
                Color.Transparent,
                Color.Transparent,
                Color.Black.copy(alpha = 0.34f),
            ),
            startX = baseLeft,
            endX = baseRight,
        ),
        topLeft = Offset(baseLeft, baseTop),
        size = Size(baseW, baseH),
        cornerRadius = baseCorner,
    )
    // Darker bottom lip band for visible thickness.
    drawRoundRect(
        brush = Brush.verticalGradient(
            colors = listOf(Color.Transparent, Color(0xFF080403).copy(alpha = 0.64f)),
            startY = baseTop + baseH * 0.60f,
            endY = baseBottom,
        ),
        topLeft = Offset(baseLeft, baseTop),
        size = Size(baseW, baseH),
        cornerRadius = baseCorner,
    )
    drawRoundRect(
        color = Color(0xFF080403).copy(alpha = 0.85f),
        topLeft = Offset(baseLeft, baseTop),
        size = Size(baseW, baseH),
        cornerRadius = baseCorner,
        style = Stroke(width = (cut * 0.016f).coerceAtLeast(0.8f)),
    )

    // 3. Top face inset from the base: thin side/top walls, thicker front wall.
    val wallSide = cut * 0.050f
    val wallTop = cut * 0.045f
    val wallBottom = cut * 0.115f - sink * 0.75f
    val fl = baseLeft + wallSide
    val ft = baseTop + wallTop
    val fr = baseRight - wallSide
    val fb = baseBottom - wallBottom
    val faceW = fr - fl
    val faceH = fb - ft
    val faceR = cut * 0.140f
    val faceCorner = CornerRadius(faceR, faceR)
    val facePath = Path().apply {
        addRoundRect(RoundRect(fl, ft, fr, fb, faceCorner, faceCorner, faceCorner, faceCorner))
    }
    // Shadow the raised face casts onto its side wall.
    val castDy = cut * 0.030f * (1f - 0.35f * press)
    val castPath = Path().apply {
        addRoundRect(
            RoundRect(
                fl + cut * 0.006f,
                ft + castDy,
                fr + cut * 0.012f,
                fb + castDy,
                faceCorner, faceCorner, faceCorner, faceCorner,
            )
        )
    }
    drawPath(castPath, Color(0xFF080403).copy(alpha = 0.55f))

    drawPath(facePath, OwlPalette.PARCHMENT)
    clipPath(facePath) {
        if (tile != null) {
            drawOwlTilePhoto(tile, fl, ft, faceW, faceH)
        } else {
            drawOwlFallbackFace(fl, ft, faceW, faceH)
        }

        // 4. Sculpted keycap lighting, kept light so artwork stays readable.
        val hi = 0.21f - 0.13f * press
        val lo = 0.19f + 0.07f * press

        // Large soft warm-white sheen from the top-left corner (stretched along long keys).
        drawRect(
            brush = Brush.linearGradient(
                colorStops = arrayOf(
                    0.00f to Color(0xFFFFF7EA).copy(alpha = hi),
                    0.42f to Color(0xFFFFF7EA).copy(alpha = hi * 0.32f),
                    1.00f to Color.Transparent,
                ),
                start = Offset(fl, ft),
                end = Offset(fl + faceW * 0.58f, ft + faceH * 0.96f),
            ),
            topLeft = Offset(fl, ft),
            size = Size(faceW, faceH),
        )
        // Thin bright band along the raised top edge.
        val topBand = faceH * 0.20f
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(Color(0xFFFFF7EA).copy(alpha = hi * 0.55f), Color.Transparent),
                startY = ft,
                endY = ft + topBand,
            ),
            topLeft = Offset(fl, ft),
            size = Size(faceW, topBand),
        )
        // Small reflection in the top-right corner, elongated along X.
        val sheenC = Offset(fr - min(faceW * 0.17f, cut * 1.1f), ft + faceH * 0.20f)
        val sheenR = cut * 0.36f
        withTransform({ scale(scaleX = 1.9f, scaleY = 1f, pivot = sheenC) }) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFFFFF9EF).copy(alpha = 0.16f - 0.08f * press), Color.Transparent),
                    center = sheenC,
                    radius = sheenR,
                ),
                radius = sheenR,
                center = sheenC,
            )
        }
        // Bottom shade and right edge shade.
        val bottomBand = faceH * 0.44f
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(Color.Transparent, Color(0xFF120A07).copy(alpha = lo)),
                startY = fb - bottomBand,
                endY = fb,
            ),
            topLeft = Offset(fl, fb - bottomBand),
            size = Size(faceW, bottomBand),
        )
        val rightBand = min(faceW * 0.12f, cut * 0.55f)
        drawRect(
            brush = Brush.horizontalGradient(
                colors = listOf(Color.Transparent, Color(0xFF120A07).copy(alpha = lo * 0.48f)),
                startX = fr - rightBand,
                endX = fr,
            ),
            topLeft = Offset(fr - rightBand, ft),
            size = Size(rightBand, faceH),
        )
        // Specular strip along the top edge (weaker while pressed).
        val stripH = (cut * 0.026f).coerceAtLeast(1f)
        val stripInsetX = faceR * 0.95f
        drawRoundRect(
            color = Color.White.copy(alpha = 0.30f - 0.18f * press),
            topLeft = Offset(fl + stripInsetX, ft + cut * 0.020f),
            size = Size((faceW - stripInsetX * 2f).coerceAtLeast(1f), stripH),
            cornerRadius = CornerRadius(stripH, stripH),
        )
        if (press > 0f) {
            drawRect(
                color = Color(0xFF120A07).copy(alpha = 0.10f * press),
                topLeft = Offset(fl, ft),
                size = Size(faceW, faceH),
            )
        }
    }

    // 5. Face rim: top-left light bevel, bottom-right dark bevel.
    drawPath(
        path = facePath,
        brush = Brush.linearGradient(
            colorStops = arrayOf(
                0.00f to Color(0xFFFFFBF3).copy(alpha = 0.52f - 0.22f * press),
                0.30f to Color.White.copy(alpha = 0.06f),
                0.55f to Color(0xFF0A0504).copy(alpha = 0.20f),
                1.00f to Color(0xFF070302).copy(alpha = 0.62f),
            ),
            start = Offset(fl, ft),
            end = Offset(fr, fb),
        ),
        style = Stroke(width = (cut * 0.026f).coerceAtLeast(1f)),
    )
}

/** Draws the photo tile over the face: exact aspect, or cover-crop / mirrored extension when widths differ. */
private fun DrawScope.drawOwlTilePhoto(tile: ImageBitmap, left: Float, top: Float, width: Float, height: Float) {
    val tileAspect = tile.width.toFloat() / tile.height.toFloat().coerceAtLeast(1f)
    val faceAspect = width / height.coerceAtLeast(1f)
    if (faceAspect > tileAspect * 1.48f) {
        // No exact-length tile: keep the central tile at native aspect and continue the pattern
        // on both sides with mirrored copies (never stretch the artwork).
        val dh = height
        val dw = height * tileAspect
        val cx = left + (width - dw) * 0.5f
        val di = IntOffset(cx.roundToInt(), top.roundToInt())
        val ds = IntSize(dw.roundToInt().coerceAtLeast(1), dh.roundToInt().coerceAtLeast(1))
        drawImage(tile, dstOffset = di, dstSize = ds, filterQuality = FilterQuality.High)
        var x = cx + dw
        var flip = true
        var guard = 0
        while (x < left + width - 0.5f && guard < 12) {
            val pivot = Offset(x + dw * 0.5f, top + dh * 0.5f)
            val sx = if (flip) -1f else 1f
            withTransform({ scale(scaleX = sx, scaleY = 1f, pivot = pivot) }) {
                drawImage(tile, dstOffset = IntOffset(x.roundToInt(), top.roundToInt()), dstSize = ds, filterQuality = FilterQuality.High)
            }
            x += dw
            flip = !flip
            guard++
        }
        x = cx
        flip = true
        guard = 0
        while (x > left + 0.5f && guard < 12) {
            x -= dw
            val pivot = Offset(x + dw * 0.5f, top + dh * 0.5f)
            val sx = if (flip) -1f else 1f
            withTransform({ scale(scaleX = sx, scaleY = 1f, pivot = pivot) }) {
                drawImage(tile, dstOffset = IntOffset(x.roundToInt(), top.roundToInt()), dstSize = ds, filterQuality = FilterQuality.High)
            }
            flip = !flip
            guard++
        }
    } else {
        // Cover fit: fill the face, centre the overflow and let the rounded clip trim the edges.
        val s = max(width / tile.width, height / tile.height)
        val dw = tile.width * s
        val dh = tile.height * s
        drawImage(
            image = tile,
            dstOffset = IntOffset((left + (width - dw) * 0.5f).roundToInt(), (top + (height - dh) * 0.5f).roundToInt()),
            dstSize = IntSize(dw.roundToInt().coerceAtLeast(1), dh.roundToInt().coerceAtLeast(1)),
            filterQuality = FilterQuality.High,
        )
    }
}

/** Cream face used only when the set has no photo tile (Fn, Mute, Vol-, Vol+, Play). */
private fun DrawScope.drawOwlFallbackFace(left: Float, top: Float, width: Float, height: Float) {
    drawRect(
        brush = Brush.verticalGradient(
            colors = listOf(OwlPalette.PARCHMENT_LIGHT, OwlPalette.PARCHMENT, OwlPalette.CREAM),
            startY = top,
            endY = top + height,
        ),
        topLeft = Offset(left, top),
        size = Size(width, height),
    )
    drawRect(
        color = OwlPalette.TERRACOTTA.copy(alpha = 0.28f),
        topLeft = Offset(left, top),
        size = Size(width, height),
        style = Stroke(width = max(1.5f, min(width, height) * 0.018f)),
    )
}

private fun DrawScope.drawOwlShield(cx: Float, top: Float, s: Float, color: Color) {
    val p = Path()
    p.moveTo(cx - s * 0.50f, top)
    p.lineTo(cx + s * 0.50f, top)
    p.lineTo(cx + s * 0.50f, top + s * 0.52f)
    p.quadraticBezierTo(cx + s * 0.46f, top + s * 0.90f, cx, top + s * 1.06f)
    p.quadraticBezierTo(cx - s * 0.46f, top + s * 0.90f, cx - s * 0.50f, top + s * 0.52f)
    p.close()
    drawPath(p, color)
    drawPath(p, OwlPalette.CREAM.copy(alpha = 0.85f), style = Stroke(width = s * 0.075f))
}

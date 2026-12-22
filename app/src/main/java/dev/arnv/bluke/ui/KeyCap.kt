package dev.arnv.bluke.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.min

@Composable
fun KeyCap(
    legend: String,
    shiftedLegend: String,
    width: androidx.compose.ui.unit.Dp,
    height: androidx.compose.ui.unit.Dp,
    isPressed: Boolean,
    keyBgColor: Color,
    legendColor: Color,
    legendScale: Float = 1f,
    isSelected: Boolean = false,
    baseUnitWidth: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier,
    glowColor: Color? = null,
    shortcutHint: String? = null,
    pixelBlocks: Boolean = false,
    owlLetter: Boolean = false,
    owlFullSize: Boolean = false,
    keyInfo: KeyLayoutInfo? = null,
) {
    val pixelVisual = if (pixelBlocks) {
        remember(keyInfo?.keyCode, keyInfo?.legend, keyInfo?.category, keyBgColor, legendColor) {
            PixelBlocksSkin.visualFor(keyInfo, legend, keyBgColor, legendColor)
        }
    } else {
        null
    }
    val owlVisual = if (owlLetter) {
        remember(keyInfo?.keyCode, keyInfo?.legend, keyInfo?.category, keyBgColor, legendColor) {
            OwlLetterSkin.visualFor(keyInfo, legend, keyBgColor, legendColor, fullSize = owlFullSize)
        }
    } else {
        null
    }
    val effectiveBgColor = owlVisual?.background ?: pixelVisual?.background ?: keyBgColor
    val effectiveLegendColor = owlVisual?.legend ?: pixelVisual?.legend ?: legendColor
    val keyBorderColor = effectiveBgColor.darker()
    val mediaIcon = PixelBlocksSkin.mediaIconFor(keyInfo?.keyCode)

    val widthDp = width.value
    val heightDp = height.value
    val unitDp = baseUnitWidth.value
    val keyWidthRatio = keyInfo?.widthRatio ?: (widthDp / unitDp.coerceAtLeast(1f)).coerceAtLeast(1f)
    val keyHeightRatio = keyInfo?.heightRatio ?: (heightDp / unitDp.coerceAtLeast(1f)).coerceAtLeast(1f)

    // Proportional radii mapped directly from KBSim's 5px/3px on a 54px keysize
    val outerRadius = baseUnitWidth * 0.092f
    val innerRadius = baseUnitWidth * 0.055f

    // Classic keytop inset geometry (unchanged look, only text fitting inside it).
    val insetX = baseUnitWidth / 9f
    val insetTop = baseUnitWidth / 18f
    val insetBottom = baseUnitWidth / 6f
    val textPadX = minOf(unitDp * 0.02f, 1.2f)

    // Available text box inside the classic keytop, so fitted fonts can never clip.
    val classicTextW = (widthDp - insetX.value * 2f - textPadX * 2f).coerceAtLeast(4f)
    val classicTextH = (heightDp - insetTop.value - insetBottom.value - 1f).coerceAtLeast(4f)
    val baseMainFont = (unitDp * 0.31f).coerceIn(7f, 16f) * legendScale
    val baseShiftFont = (unitDp * 0.19f).coerceIn(3.5f, 10.5f) * legendScale

    fun fittedFontSize(lines: List<String>, cap: Float): Float {
        val maxEm = lines.maxOfOrNull { estimatedBoldWidthEm(it) } ?: 0.5f
        val byWidth = (classicTextW * 0.96f) / maxEm.coerceAtLeast(0.5f)
        val byHeight = (classicTextH * 0.97f) / (lines.size.coerceAtLeast(1) * 1.06f)
        return minOf(cap, byWidth, byHeight).coerceAtLeast(4f)
    }

    fun fittedHintFont(hint: String, mainFont: Float): Float {
        val maxHintHeight = (classicTextH - mainFont * 1.05f - unitDp * 0.03f).coerceAtLeast(3f)
        val byWidth = (classicTextW - 4f).coerceAtLeast(4f) / estimatedBoldWidthEm(hint)
        return minOf(8.5f, byWidth, maxHintHeight).coerceAtLeast(3.2f)
    }

    // Shared label splitting: two-word labels become two compressed lines on every layout.
    val splitLines: List<String> = remember(legend) {
        val trimmed = legend.trim()
        if (trimmed.isEmpty()) {
            emptyList()
        } else if (trimmed.contains(' ') || trimmed.contains('\n')) {
            trimmed.split(Regex("[\\s\\n]+")).filter { it.isNotEmpty() }
        } else {
            listOf(trimmed)
        }
    }
    val displayText = splitLines.joinToString("\n")
    // A faint shadow on pixel-theme Compose text (hint mode) keeps it legible on block colours.
    val pixelShadow = if (pixelVisual != null) {
        Shadow(
            color = Color.Black.copy(alpha = 0.55f),
            offset = Offset(1.2f, 1.2f),
            blurRadius = 1.2f,
        )
    } else {
        null
    }

    Box(
        modifier = modifier
            .width(width)
            .height(height)
            .testTag("key_$legend")
            .padding(1.dp)
            .then(
                if (isSelected) Modifier.border(2.dp, Color(0xFF00BCD4), RoundedCornerShape(outerRadius))
                else Modifier
            )
    ) {
        // Underglow if active
        if (glowColor != null && glowColor != Color.Transparent) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(2.dp)
                    .background(glowColor.copy(alpha = glowColor.alpha * 0.45f), RoundedCornerShape(outerRadius))
                    .shadow(elevation = 3.dp, shape = RoundedCornerShape(outerRadius), spotColor = glowColor)
            )
        }

        if (owlVisual != null) {
            val innerW = (widthDp - 2f).coerceAtLeast(1f)
            val innerH = (heightDp - 2f).coerceAtLeast(1f)
            val seed = keyInfo?.styleId?.takeIf { it.isNotBlank() }?.hashCode()
                ?: keyInfo?.keyCode
                ?: legend.hashCode()
            OwlLetterKeyFace(
                visual = owlVisual,
                isPressed = isPressed,
                seed = seed,
                widthRatio = keyWidthRatio,
                heightRatio = keyHeightRatio,
                modifier = Modifier.fillMaxSize(),
            )
            OwlLetterKeyOverlay(
                visual = owlVisual,
                widthRatio = keyWidthRatio,
                heightRatio = keyHeightRatio,
                innerW = innerW,
                innerH = innerH,
                legend = legend,
                shiftedLegend = shiftedLegend,
                hintText = shortcutHint,
                mediaIcon = mediaIcon,
                legendColor = effectiveLegendColor,
                legendScale = legendScale,
                unitDp = unitDp,
                modifier = Modifier.fillMaxSize(),
            )
        } else if (pixelVisual != null) {
            val innerW = (widthDp - 2f).coerceAtLeast(1f)
            val innerH = (heightDp - 2f).coerceAtLeast(1f)
            val pixelGeo = pixelKeyGeometry(innerW, innerH, keyWidthRatio, keyHeightRatio, pixelVisual)
            val seed = keyInfo?.styleId?.takeIf { it.isNotBlank() }?.hashCode()
                ?: keyInfo?.keyCode
                ?: legend.hashCode()
            val labelMaxCell = unitDp * 0.06f * legendScale

            PixelBlocksKeyFace(
                visual = pixelVisual,
                isPressed = isPressed,
                seed = seed,
                widthRatio = keyWidthRatio,
                heightRatio = keyHeightRatio,
                modifier = Modifier.fillMaxSize(),
            )

            val hintText = shortcutHint
            when {
                mediaIcon != null -> {
                    val iconSide = minOf(innerW * 0.74f, innerH * 0.68f).coerceAtLeast(8f)
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        PixelMediaKeyIcon(
                            icon = mediaIcon,
                            tint = effectiveLegendColor,
                            modifier = Modifier.size(iconSide.dp),
                        )
                    }
                }
                hintText != null -> {
                    if (legend.isNotEmpty() || shiftedLegend.isNotEmpty()) {
                        PixelBlocksLabel(
                            visual = pixelVisual,
                            widthRatio = keyWidthRatio,
                            heightRatio = keyHeightRatio,
                            legend = legend,
                            shiftedLegend = "",
                            color = effectiveLegendColor,
                            maxCellDp = labelMaxCell,
                            textHeightFraction = 0.56f,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    val hintColor = if (effectiveBgColor.luminance() < 0.5f) Color(0xFFFFD28A) else Color(0xFF8A3A08)
                    val hintFont = minOf(
                        8.5f,
                        (pixelGeo.text.width - 4f).coerceAtLeast(4f) / (hintText.length.coerceAtLeast(1) * 0.58f),
                        pixelGeo.text.height * 0.34f,
                    ).coerceAtLeast(3.2f)
                    val hintTop = pixelGeo.text.top + pixelGeo.text.height * 0.60f
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(
                                start = pixelGeo.text.left.coerceAtLeast(0f).dp,
                                end = (innerW - pixelGeo.text.right).coerceAtLeast(0f).dp,
                                top = hintTop.coerceIn(0f, innerH).dp,
                                bottom = (innerH - pixelGeo.text.bottom).coerceAtLeast(0f).dp,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(2.dp))
                                .background(hintColor.copy(alpha = 0.20f))
                                .padding(horizontal = 1.5.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = hintText,
                                fontSize = hintFont.sp,
                                lineHeight = (hintFont * 1.05f).sp,
                                color = hintColor,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Clip,
                                style = TextStyle(
                                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                                    letterSpacing = 0.sp,
                                    shadow = pixelShadow,
                                ),
                            )
                        }
                    }
                }
                legend.isNotEmpty() || shiftedLegend.isNotEmpty() -> {
                    PixelBlocksLabel(
                        visual = pixelVisual,
                        widthRatio = keyWidthRatio,
                        heightRatio = keyHeightRatio,
                        legend = legend,
                        shiftedLegend = shiftedLegend,
                        color = effectiveLegendColor,
                        maxCellDp = labelMaxCell,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        } else {
            val keyContent: @Composable BoxScope.() -> Unit = {
                val hintText = shortcutHint
                when {
                    mediaIcon != null -> {
                        val side = min(widthDp, heightDp).coerceAtMost(unitDp * 0.70f)
                        PixelMediaKeyIcon(
                            icon = mediaIcon,
                            tint = legendColor,
                            modifier = Modifier.size(side.dp),
                        )
                    }
                    hintText != null -> {
                        // Hint mode: compact legend plus a small function label, both fitted to the key.
                        val mainCap = if (legend.isNotEmpty()) {
                            fittedFontSize(listOf(legend), baseMainFont)
                        } else {
                            baseMainFont
                        }
                        val hintFontSize = fittedHintFont(hintText, mainCap)
                        val hintColor = if (effectiveBgColor.luminance() < 0.5f) Color(0xFFFFD28A) else Color(0xFF8A3A08)
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            if (legend.isNotEmpty()) {
                                Text(
                                    text = legend,
                                    fontSize = mainCap.sp,
                                    lineHeight = (mainCap * 1.03f).sp,
                                    color = effectiveLegendColor,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.SansSerif,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Clip,
                                    style = TextStyle(
                                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                                        letterSpacing = 0.sp,
                                    ),
                                )
                                Spacer(Modifier.height((unitDp * 0.02f).coerceIn(0.3f, 1f).dp))
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(hintColor.copy(alpha = 0.18f))
                                    .padding(horizontal = 1.5.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = hintText,
                                    fontSize = hintFontSize.sp,
                                    lineHeight = (hintFontSize * 1.06f).sp,
                                    color = hintColor,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.SansSerif,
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
                    shiftedLegend.isNotEmpty() -> {
                        val mainCapBase = minOf(
                            baseMainFont,
                            (classicTextW * 0.96f) / estimatedBoldWidthEm(legend),
                        )
                        val shiftCapBase = minOf(
                            baseShiftFont,
                            (classicTextW * 0.96f) / estimatedBoldWidthEm(shiftedLegend),
                        )
                        val gapDp = (unitDp * 0.012f).coerceIn(0.2f, 1f)
                        val combinedHeight = mainCapBase * 1.03f + shiftCapBase * 1.03f + gapDp
                        val heightScale = if (combinedHeight > classicTextH) {
                            (classicTextH / combinedHeight).coerceAtLeast(0.1f)
                        } else {
                            1f
                        }
                        val mainFontSize = (mainCapBase * heightScale).coerceAtLeast(4f)
                        val shiftFontSize = (shiftCapBase * heightScale).coerceAtLeast(3.5f)
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = textPadX.dp),
                            verticalArrangement = Arrangement.spacedBy(gapDp.dp, Alignment.CenterVertically),
                            horizontalAlignment = Alignment.Start,
                        ) {
                            Text(
                                text = shiftedLegend,
                                fontSize = shiftFontSize.sp,
                                lineHeight = (shiftFontSize * 1.02f).sp,
                                color = effectiveLegendColor.copy(alpha = 0.82f),
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.SansSerif,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Clip,
                                style = TextStyle(
                                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                                    letterSpacing = 0.sp,
                                ),
                            )
                            Text(
                                text = legend,
                                fontSize = mainFontSize.sp,
                                lineHeight = (mainFontSize * 1.02f).sp,
                                color = effectiveLegendColor,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.SansSerif,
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
                    splitLines.isNotEmpty() -> {
                        val mainFontSize = fittedFontSize(splitLines, baseMainFont)
                        val lineHeight = if (splitLines.size == 1) mainFontSize * 1.04f else mainFontSize * 1.02f
                        Text(
                            text = displayText,
                            fontSize = mainFontSize.sp,
                            lineHeight = lineHeight.sp,
                            color = effectiveLegendColor,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.SansSerif,
                            letterSpacing = 0.sp,
                            textAlign = TextAlign.Center,
                            maxLines = splitLines.size,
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

            // 1. Key Border Base Bezel (KBSim .keyborder)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(keyBorderColor, RoundedCornerShape(outerRadius))
                    .border(1.dp, Color.Black.copy(alpha = 0.85f), RoundedCornerShape(outerRadius))
            )

            // 2. Key Top Bevel (KBSim .keytop, inset and styled)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        start = insetX,
                        end = insetX,
                        top = insetTop,
                        bottom = insetBottom
                    )
                    .background(
                        color = if (isPressed) keyBorderColor else effectiveBgColor,
                        shape = RoundedCornerShape(innerRadius)
                    )
                    .border(1.dp, Color.Black.copy(alpha = 0.15f), RoundedCornerShape(innerRadius)),
                contentAlignment = Alignment.Center,
                content = keyContent,
            )
        }
    }
}



// Conservative per-glyph advance widths (em) for bold sans-serif text, used to fit legends
// without clipping on every layout and every character set.
private fun estimatedCharWidthEm(ch: Char): Float = when (ch) {
    'W' -> 0.98f
    'M' -> 0.90f
    'm' -> 0.92f
    'w' -> 0.80f
    'A' -> 0.68f
    'B' -> 0.66f
    'C' -> 0.66f
    'D' -> 0.70f
    'E' -> 0.62f
    'F' -> 0.60f
    'G' -> 0.72f
    'H' -> 0.72f
    'I' -> 0.32f
    'J' -> 0.56f
    'K' -> 0.66f
    'L' -> 0.57f
    'N' -> 0.72f
    'O' -> 0.72f
    'P' -> 0.65f
    'Q' -> 0.72f
    'R' -> 0.67f
    'S' -> 0.64f
    'T' -> 0.62f
    'U' -> 0.72f
    'V' -> 0.67f
    'X' -> 0.67f
    'Y' -> 0.64f
    'Z' -> 0.63f
    'a' -> 0.57f
    'b' -> 0.60f
    'c' -> 0.54f
    'd' -> 0.60f
    'e' -> 0.58f
    'f' -> 0.36f
    'g' -> 0.60f
    'h' -> 0.58f
    'i' -> 0.29f
    'j' -> 0.29f
    'k' -> 0.56f
    'l' -> 0.29f
    'n' -> 0.58f
    'o' -> 0.60f
    'p' -> 0.60f
    'q' -> 0.60f
    'r' -> 0.40f
    's' -> 0.54f
    't' -> 0.38f
    'u' -> 0.58f
    'v' -> 0.54f
    'x' -> 0.54f
    'y' -> 0.54f
    'z' -> 0.52f
    in '0'..'9' -> 0.60f
    ' ' -> 0.30f
    '~' -> 0.64f
    '@' -> 0.92f
    '#' -> 0.66f
    '$' -> 0.58f
    '%' -> 0.88f
    '^' -> 0.60f
    '&' -> 0.78f
    '*' -> 0.50f
    '(', ')' -> 0.40f
    '_' -> 0.58f
    '+', '=' -> 0.62f
    '[', ']' -> 0.40f
    '{', '}' -> 0.44f
    '\\' -> 0.52f
    '|' -> 0.32f
    ';', ':' -> 0.38f
    '\'' -> 0.28f
    '"' -> 0.46f
    ',', '.' -> 0.32f
    '<', '>' -> 0.60f
    '/' -> 0.52f
    '?' -> 0.55f
    '`' -> 0.42f
    '!' -> 0.35f
    '-' -> 0.42f
    '−' -> 0.62f
    else -> 0.95f
}

private fun estimatedBoldWidthEm(text: String): Float =
    text.sumOf { estimatedCharWidthEm(it).toDouble() }.toFloat().coerceAtLeast(0.5f)

// Extension function to darken mechanical key highlights on pressing

fun Color.darker(): Color {
    return Color(
        red = (this.red * 0.82f).coerceIn(0f, 1f),
        green = (this.green * 0.82f).coerceIn(0f, 1f),
        blue = (this.blue * 0.82f).coerceIn(0f, 1f),
        alpha = this.alpha
    )
}

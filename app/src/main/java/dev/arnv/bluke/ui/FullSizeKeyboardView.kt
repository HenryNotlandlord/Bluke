package dev.arnv.bluke.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.arnv.bluke.keyboard.TargetHostOs
import dev.arnv.bluke.keyboard.modifierLegendForKey
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

private const val KEY_ACTIVATION_DELAY_MILLIS = 70L
private const val EDGE_SHADOW_WIDTH_DP = 14f

/**
 * Runtime view for the full-size 108-key layout.
 * It reuses [KeyCap] and the active theme, keeps key size close to the original
 * keyboards (height-based scale), and places the wider plate in a horizontal
 * inertial scroll container. Horizontal drags scroll; taps and two-finger
 * chords send key presses through [onKeyPressChange].
 */
@Suppress("UnusedBoxWithConstraintsScope")
@Composable
fun FullSizeKeyboardView(
    theme: KeyboardThemeDefinition,
    characterLayout: KeyboardCharacterLayout = KeyboardCharacterLayout.US_QWERTY,
    activePressedKeys: List<Int>,
    isConnected: Boolean = false,
    isCapsLockActive: Boolean,
    isNumLockActive: Boolean,
    isScrollLockActive: Boolean,
    isFnActive: Boolean = false,
    keySensitivity: Float = 6f,
    hostOs: TargetHostOs? = null,
    shortcutHints: Map<Int, String> = emptyMap(),
    modifier: Modifier = Modifier,
    onKeyPressChange: (Int, Boolean) -> Unit,
) {
    val keyboardRows = remember(characterLayout) {
        FullSizeKeyboardLayout.keys(characterLayout)
    }
    val allKeys = remember(keyboardRows) { keyboardRows.flatten() }
    val currentOnKeyPressChange by rememberUpdatedState(onKeyPressChange)
    val scrollState = rememberScrollState()

    androidx.compose.runtime.CompositionLocalProvider(
        LocalLayoutDirection provides LayoutDirection.Ltr,
        LocalOwlArtVariant provides OwlArtVariant.FULL,
    ) {
        BoxWithConstraints(
            modifier = modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            val platePadding = 6.dp
            val outerPadding = 6.dp
            val usableHeightDp = (maxHeight - outerPadding * 2 - platePadding * 2).coerceAtLeast(24.dp)
            // Height based scale matches the original keyboards instead of shrinking all 108 keys to fit width.
            val baseUnitWidth = (usableHeightDp / FullSizeKeyboardLayout.HEIGHT_UNITS).coerceAtMost(54.dp).coerceAtLeast(1.dp)
            val plateWidth = baseUnitWidth * FullSizeKeyboardLayout.WIDTH_UNITS
            val plateHeight = baseUnitWidth * FullSizeKeyboardLayout.HEIGHT_UNITS
            val totalWidth = plateWidth + platePadding * 2
            val totalHeight = plateHeight + platePadding * 2
            // Equal breathing room at both scroll ends so first/last keys are never cut in half.
            val sidePadding = ((maxWidth - totalWidth) / 2).coerceAtLeast(4.dp)

            Box(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("full_size_keyboard_scroll")
                        .horizontalScroll(scrollState),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Spacer(Modifier.width(sidePadding))
                    Box(
                        modifier = Modifier
                            .width(totalWidth)
                            .height(totalHeight)
                            .shadow(
                                elevation = 4.dp,
                                shape = RoundedCornerShape(10.dp),
                                spotColor = Color.Black.copy(alpha = 0.5f),
                                ambientColor = Color.Black,
                            )
                            .background(Color(theme.plateArgb), RoundedCornerShape(10.dp))
                            .border(1.5.dp, Color.White.copy(alpha = 0.15f), RoundedCornerShape(10.dp))
                            .padding(platePadding)
                            .pointerInput(baseUnitWidth, allKeys, keySensitivity) {
                                val baseUnitPx = baseUnitWidth.toPx()
                                val touchRadiusPx = keySensitivity.dp.toPx()
                                val touchSlop = viewConfiguration.touchSlop

                                fun keysAt(position: Offset): List<Int> {
                                    var nearestKey: Int? = null
                                    var nearestDistance = Float.MAX_VALUE
                                    allKeys.forEach { key ->
                                        val left = baseUnitPx * key.x
                                        val right = left + baseUnitPx * key.widthRatio
                                        val top = baseUnitPx * key.y
                                        val bottom = top + baseUnitPx * key.heightRatio
                                        val closestX = position.x.coerceIn(left, right)
                                        val closestY = position.y.coerceIn(top, bottom)
                                        val dx = position.x - closestX
                                        val dy = position.y - closestY
                                        val distanceSq = dx * dx + dy * dy
                                        if (distanceSq <= touchRadiusPx * touchRadiusPx && distanceSq < nearestDistance) {
                                            nearestDistance = distanceSq
                                            nearestKey = key.keyCode
                                        }
                                    }
                                    return nearestKey?.let { listOf(it) }.orEmpty()
                                }

                                coroutineScope {
                                    data class PointerState(
                                        val keys: List<Int>,
                                        val downPosition: Offset,
                                        var activated: Boolean = false,
                                        var cancelledOrScrolling: Boolean = false,
                                    )

                                    val pointerStates = mutableMapOf<Long, PointerState>()
                                    val holdJobs = mutableMapOf<Long, Job>()

                                    fun activate(pointerId: Long) {
                                        val state = pointerStates[pointerId] ?: return
                                        if (state.activated || state.cancelledOrScrolling || state.keys.isEmpty()) return
                                        state.activated = true
                                        state.keys.forEach { currentOnKeyPressChange(it, true) }
                                    }

                                    fun releaseActivated(pointerId: Long) {
                                        val state = pointerStates[pointerId] ?: return
                                        if (!state.activated) return
                                        state.activated = false
                                        state.keys.forEach { currentOnKeyPressChange(it, false) }
                                    }

                                    fun handleChange(change: PointerInputChange, eventChanges: List<PointerInputChange>) {
                                        val id = change.id.value
                                        val state = pointerStates[id]
                                        when {
                                            change.pressed && state == null -> {
                                                val keys = keysAt(change.position)
                                                val newState = PointerState(keys = keys, downPosition = change.position)
                                                pointerStates[id] = newState
                                                // A second finger makes a chord: activate every held key together,
                                                // even if the first finger has not reached the hold delay yet.
                                                val otherHeldIds = eventChanges.map { it.id.value }.filter { otherId ->
                                                    otherId != id && pointerStates[otherId]?.let { !it.cancelledOrScrolling } == true
                                                }
                                                if (otherHeldIds.isNotEmpty()) {
                                                    (otherHeldIds + id).forEach { heldId ->
                                                        holdJobs.remove(heldId)?.cancel()
                                                        activate(heldId)
                                                    }
                                                } else if (keys.isNotEmpty()) {
                                                    holdJobs[id] = launch {
                                                        delay(KEY_ACTIVATION_DELAY_MILLIS)
                                                        if (pointerStates[id]?.let { !it.activated && !it.cancelledOrScrolling } == true) {
                                                            activate(id)
                                                        }
                                                    }
                                                }
                                            }
                                            change.pressed && state != null -> {
                                                if (!state.cancelledOrScrolling) {
                                                    val dx = change.position.x - state.downPosition.x
                                                    val dy = change.position.y - state.downPosition.y
                                                    if (abs(dx) > touchSlop || abs(dy) > touchSlop) {
                                                        if (abs(dx) > abs(dy)) {
                                                            // Horizontal drag belongs to the scroll container.
                                                            state.cancelledOrScrolling = true
                                                            holdJobs.remove(id)?.cancel()
                                                            releaseActivated(id)
                                                        } else if (!state.activated) {
                                                            // Moving vertically off a key before activation cancels the tap.
                                                            state.cancelledOrScrolling = true
                                                            holdJobs.remove(id)?.cancel()
                                                        }
                                                    }
                                                }
                                            }
                                            !change.pressed && state != null -> {
                                                holdJobs.remove(id)?.cancel()
                                                if (state.activated) {
                                                    releaseActivated(id)
                                                } else if (!state.cancelledOrScrolling && change.changedToUp() && state.keys.isNotEmpty()) {
                                                    // Quick tap: press and release together so the scroll container stays free.
                                                    state.keys.forEach { currentOnKeyPressChange(it, true) }
                                                    state.keys.reversed().forEach { currentOnKeyPressChange(it, false) }
                                                }
                                                pointerStates.remove(id)
                                            }
                                        }
                                    }

                                    try {
                                        awaitPointerEventScope {
                                            while (true) {
                                                val event = awaitPointerEvent()
                                                event.changes.forEach { change -> handleChange(change, event.changes) }
                                            }
                                        }
                                    } finally {
                                        holdJobs.values.forEach { it.cancel() }
                                        holdJobs.clear()
                                        pointerStates.values.forEach { state ->
                                            if (state.activated) {
                                                state.keys.forEach { currentOnKeyPressChange(it, false) }
                                            }
                                        }
                                        pointerStates.clear()
                                    }
                                }
                            },
                    ) {
                        if (theme.pixelBlocks) {
                            PixelBlocksPlatePattern(modifier = Modifier.matchParentSize())
                        }
                        if (theme.owlLetter) {
                            OwlLetterPlatePattern(modifier = Modifier.matchParentSize())
                        }
                        allKeys.forEach { key ->
                            val keyStyle = theme.styleFor(key)
                            val keyColor = Color(keyStyle.backgroundArgb)
                            val legendColor = Color(keyStyle.legendArgb)
                            val isPressed = activePressedKeys.contains(key.keyCode)

                            val isShiftActive = activePressedKeys.contains(KeyboardLayouts.MOD_LSHIFT) ||
                                activePressedKeys.contains(KeyboardLayouts.MOD_RSHIFT)
                            val isUppercase = isCapsLockActive xor isShiftActive
                            val modifierLegend = modifierLegendForKey(key.keyCode, hostOs)
                            val isAlphabetic = key.legend.length == 1 && key.legend[0].isLetter()
                            val baseDisplayLegend = when {
                                modifierLegend != null -> modifierLegend
                                isAlphabetic -> if (isUppercase) key.legend.uppercase() else key.legend.lowercase()
                                else -> key.legend
                            }
                            val fnLegend = if (isFnActive) fnLegendForKey(key.keyCode) else null
                            val displayLegend = fnLegend ?: baseDisplayLegend
                            val displayShiftedLegend = if (fnLegend == null) key.shiftedLegend else ""

                            val isIndicatorActive = when (key.keyCode) {
                                KeyboardLayouts.KEY_CAPSLOCK -> isCapsLockActive
                                KeyboardLayouts.KEY_NUMLOCK -> isNumLockActive
                                KeyboardLayouts.KEY_SCROLLLOCK -> isScrollLockActive
                                else -> false
                            }
                            val glowColor = if (isIndicatorActive) {
                                Color(theme.accentStyle.backgroundArgb).copy(alpha = 0.25f)
                            } else {
                                null
                            }

                            KeyCap(
                                legend = displayLegend,
                                shiftedLegend = displayShiftedLegend,
                                width = baseUnitWidth * key.widthRatio,
                                height = baseUnitWidth * key.heightRatio,
                                isPressed = isPressed,
                                keyBgColor = keyColor,
                                legendColor = legendColor,
                                legendScale = keyStyle.legendScale,
                                baseUnitWidth = baseUnitWidth,
                                modifier = Modifier.offset(
                                    x = baseUnitWidth * key.x,
                                    y = baseUnitWidth * key.y,
                                ),
                                glowColor = glowColor,
                                shortcutHint = shortcutHints[key.keyCode],
                                pixelBlocks = theme.pixelBlocks,
                                owlLetter = theme.owlLetter,
                                owlFullSize = theme.owlLetter,
                                keyInfo = key,
                            )
                        }
                    }
                    Spacer(Modifier.width(sidePadding))
                }

                // Subtle edge shadows hint that more keys are available to the left or right.
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .drawWithContent {
                            drawContent()
                            val shadowWidth = EDGE_SHADOW_WIDTH_DP.dp.toPx()
                            if (scrollState.value > 0) {
                                drawRect(
                                    brush = Brush.horizontalGradient(
                                        colors = listOf(Color.Black.copy(alpha = 0.26f), Color.Transparent),
                                        startX = 0f,
                                        endX = shadowWidth,
                                    ),
                                    topLeft = Offset.Zero,
                                    size = Size(shadowWidth, size.height),
                                )
                            }
                            if (scrollState.value < scrollState.maxValue) {
                                drawRect(
                                    brush = Brush.horizontalGradient(
                                        colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.26f)),
                                        startX = size.width - shadowWidth,
                                        endX = size.width,
                                    ),
                                    topLeft = Offset(size.width - shadowWidth, 0f),
                                    size = Size(shadowWidth, size.height),
                                )
                            }
                        },
                )
            }
        }
    }
}

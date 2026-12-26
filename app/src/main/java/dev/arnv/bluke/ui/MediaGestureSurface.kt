package dev.arnv.bluke.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.systemGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import dev.arnv.bluke.media.MediaActionController
import dev.arnv.bluke.media.MediaGestureConfig
import dev.arnv.bluke.media.MediaProfile
import dev.arnv.bluke.media.classifyMediaGesture
import dev.arnv.bluke.media.isInGestureSafeArea
import dev.arnv.bluke.media.mediaActionForGesture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.max

/**
 * 全屏媒体手势层，只用 Compose pointerInput，不用悬浮窗或无障碍。
 * 只有手势开关打开时才挂监听；关闭时完全不挂监听、不拦截触摸。
 * 布局上位于按钮/触控板层下面：按钮区域由按钮层先处理，剩余空白区域才进入手势层，
 * 因此点击按钮不会误触发单击播放。层本身不再叠加黑色遮罩，避免把按钮压暗。
 */
@Composable
internal fun MediaGestureSurface(
    enabled: Boolean,
    config: MediaGestureConfig,
    @Suppress("UNUSED_PARAMETER") profile: MediaProfile,
    controller: MediaActionController,
    triggerVibration: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!enabled) return
    val localDensity = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val bars = WindowInsets.systemBars
    val gestures = WindowInsets.systemGestures
    val fallbackPx = with(localDensity) { config.fallbackEdgeMarginDp.dp.toPx() }

    fun withFallback(insetPx: Float): Float = if (insetPx > 0f) insetPx else fallbackPx

    // 读取系统真实手势/导航安全边距；系统未返回时用 48dp 兜底（40-60dp 之间）。
    val leftInset = withFallback(
        max(
            bars.getLeft(localDensity, layoutDirection),
            gestures.getLeft(localDensity, layoutDirection),
        ).toFloat(),
    )
    val rightInset = withFallback(
        max(
            bars.getRight(localDensity, layoutDirection),
            gestures.getRight(localDensity, layoutDirection),
        ).toFloat(),
    )
    val bottomInset = withFallback(
        max(
            bars.getBottom(localDensity),
            gestures.getBottom(localDensity),
        ).toFloat(),
    )
    val topInset = max(
        bars.getTop(localDensity),
        gestures.getTop(localDensity),
    ).toFloat()
    val pxPerDp = localDensity.density
    val scope = rememberCoroutineScope()

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("media_gesture_surface")
            .pointerInput(
                enabled, config, controller, leftInset, rightInset, bottomInset, topInset,
            ) {
                detectMediaGesture(
                    config = config,
                    controller = controller,
                    triggerVibration = triggerVibration,
                    scope = scope,
                    pxPerDp = pxPerDp,
                ) { x, y, width, height ->
                    isInGestureSafeArea(
                        x, y, width, height,
                        leftInset, rightInset, bottomInset, topInset, 0f,
                    )
                }
            },
    )
}

/**
 * 明确的盲操手势区：只有手势开关打开时才挂监听。
 * 用作竖屏“盲操手势区”面板内的真实手势区域，关闭时完全不拦截触摸。
 */
@Composable
internal fun MediaGesturePad(
    enabled: Boolean,
    config: MediaGestureConfig,
    controller: MediaActionController,
    triggerVibration: (Long) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit = {},
) {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val gestureModifier = if (enabled) {
        modifier.pointerInput(enabled, config, controller) {
            detectMediaGesture(
                config = config,
                controller = controller,
                triggerVibration = triggerVibration,
                scope = scope,
                pxPerDp = density.density,
            ) { _, _, _, _ -> true }
        }
    } else {
        modifier
    }
    Box(modifier = gestureModifier, content = content)
}

private suspend fun PointerInputScope.detectMediaGesture(
    config: MediaGestureConfig,
    controller: MediaActionController,
    triggerVibration: (Long) -> Unit,
    scope: CoroutineScope,
    pxPerDp: Float,
    safeStart: (Float, Float, Float, Float) -> Boolean,
) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        down.consume()
        val start = down.position
        val startTime = down.uptimeMillis
        val width = size.width.toFloat()
        val height = size.height.toFloat()
        var end = start
        var endTime = startTime
        var pointerCount = 1
        var cancelled = false
        while (true) {
            val event = awaitPointerEvent()
            val pressed = event.changes.count { it.pressed }
            pointerCount = max(pointerCount, pressed)
            event.changes.forEach { it.consume() }
            val change = event.changes.firstOrNull { it.id == down.id }
            if (change == null) {
                // Tracked finger disappeared; drain until every finger is up.
                if (pressed == 0) break
                continue
            }
            if (!change.pressed) {
                end = change.position
                endTime = change.uptimeMillis
                while (pressed > 0 && event.changes.any { it.pressed }) {
                    val next = awaitPointerEvent()
                    pointerCount = max(pointerCount, next.changes.count { it.pressed })
                    next.changes.forEach { it.consume() }
                    if (next.changes.none { it.pressed }) break
                }
                break
            }
            // Sliding out of the gesture surface cancels the gesture.
            if (change.position.x < 0f || change.position.x > width ||
                change.position.y < 0f || change.position.y > height
            ) {
                cancelled = true
            }
        }
        if (!safeStart(start.x, start.y, width, height) || pointerCount > 1 || cancelled) return@awaitEachGesture
        val dxDp = (end.x - start.x) / pxPerDp
        val dyDp = (end.y - start.y) / pxPerDp
        val duration = (endTime - startTime).coerceAtLeast(1L)
        val gesture = classifyMediaGesture(dxDp, dyDp, duration, pointerCount, config)
        val action = mediaActionForGesture(gesture) ?: return@awaitEachGesture
        if (!controller.onGestureAction(action)) {
            // Unbound or unsupported action: ignore and give a double short vibration.
            scope.launch {
                triggerVibration(22)
                delay(90)
                triggerVibration(22)
            }
        }
    }
}

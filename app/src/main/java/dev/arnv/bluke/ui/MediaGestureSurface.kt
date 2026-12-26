package dev.arnv.bluke.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.systemGestures
import androidx.compose.foundation.layout.systemGesturesPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.arnv.bluke.media.MediaAction
import dev.arnv.bluke.media.MediaActionController
import dev.arnv.bluke.media.MediaDefaults
import dev.arnv.bluke.media.MediaGestureConfig
import dev.arnv.bluke.media.MediaProfile
import dev.arnv.bluke.media.classifyMediaGesture
import dev.arnv.bluke.media.isInGestureSafeArea
import dev.arnv.bluke.media.mediaActionForGesture
import dev.arnv.bluke.media.mediaGestureLegend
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
    onGestureIgnored: (MediaAction) -> Unit = {},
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
                onIgnored = onGestureIgnored,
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
    onIgnored: (MediaAction) -> Unit = {},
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
            // Unbound or unsupported action: do not send; give a light hint and double short vibration.
            onIgnored(action)
            scope.launch {
                triggerVibration(22)
                delay(90)
                triggerVibration(22)
            }
        }
    }
}


/**
 * 盲操手势遮罩模式：盖在顶栏和所有按钮之上，深色高遮挡底色锁住下方控件防误触；
 * 中央大区域（屏幕主体，约 70%-80% 高度）为真实手势区，复用 MediaGesturePad 的 pointerInput 监听。
 * 顶部只保留短状态和明显“退出盲操”按钮；默认只显示一行极简提示，详细说明可点“说明”展开收起。
 * 手势未绑定或当前场景不支持时显示轻提示，不静默。
 */
@Composable
internal fun MediaGestureOverlay(
    profile: MediaProfile,
    config: MediaGestureConfig,
    controller: MediaActionController,
    triggerVibration: (Long) -> Unit,
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalMediaPalette.current
    var showHelp by remember { mutableStateOf(false) }
    var hint by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(hint) {
        if (hint != null) {
            delay(1800)
            hint = null
        }
    }
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(palette.overlayScrim)
            .testTag("media_gesture_overlay")
            // 吃掉遮罩空白处的全部触摸，下方原按钮不会收到点击，外层滚动也不会抢手势。
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        event.changes.forEach { it.consume() }
                    }
                }
            },
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemGesturesPadding()
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "盲操手势模式",
                        color = palette.content,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        "按钮已锁定 · 只在手势区内操作",
                        color = palette.muted,
                        fontSize = 11.sp,
                    )
                }
                Surface(
                    onClick = onExit,
                    shape = RoundedCornerShape(12.dp),
                    color = palette.content,
                    contentColor = Color(0xFF11161D),
                    border = BorderStroke(2.dp, palette.selectedBorder),
                    modifier = Modifier
                        .height(46.dp)
                        .testTag("media_gesture_exit_btn")
                        .semantics { contentDescription = "退出盲操，恢复原来的按钮界面" },
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 18.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "退出盲操",
                            color = Color(0xFF11161D),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
            MediaGesturePad(
                enabled = true,
                config = config,
                controller = controller,
                triggerVibration = triggerVibration,
                onGestureIgnored = { action ->
                    hint = "当前场景未绑定或不支持：${MediaDefaults.actionLabel(action, profile)}"
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(18.dp))
                    .background(palette.overlayPad)
                    .border(2.dp, palette.selectedBorder, RoundedCornerShape(18.dp))
                    .testTag("media_gesture_overlay_pad"),
            ) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        "在此区域单击或滑动",
                        color = palette.selectedText,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "上滑下一条 · 下滑上一条 · 单击播放/暂停",
                        color = palette.muted,
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                        textAlign = TextAlign.Center,
                    )
                    hint?.let { message ->
                        Spacer(Modifier.height(8.dp))
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = palette.toolButton,
                            border = BorderStroke(1.dp, palette.selectedBorder),
                        ) {
                            Text(
                                message,
                                color = palette.selectedText,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            )
                        }
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    "听声音操作，手势不发送未绑定的动作。",
                    color = palette.muted,
                    fontSize = 10.sp,
                    modifier = Modifier.weight(1f),
                )
                Surface(
                    onClick = { showHelp = !showHelp },
                    shape = RoundedCornerShape(8.dp),
                    color = palette.toolButton,
                    border = BorderStroke(1.dp, palette.border),
                    modifier = Modifier
                        .height(28.dp)
                        .testTag("media_gesture_help_toggle"),
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            if (showHelp) "收起说明" else "说明",
                            color = palette.content,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
            if (showHelp) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = palette.toolButton,
                    border = BorderStroke(1.dp, palette.border),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        mediaGestureLegend(profile),
                        color = palette.muted,
                        fontSize = 11.sp,
                        lineHeight = 16.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }
        }
    }
}

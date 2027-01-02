package dev.arnv.bluke.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import dev.arnv.bluke.media.MediaGesture
import dev.arnv.bluke.media.MediaGestureConfig
import dev.arnv.bluke.media.MediaProfile
import dev.arnv.bluke.media.ShortVideoFlavor
import dev.arnv.bluke.media.classifyBlindShortSwipe
import dev.arnv.bluke.media.classifyLongPressDrag
import dev.arnv.bluke.media.classifyMediaGesture
import dev.arnv.bluke.media.isInGestureSafeArea
import dev.arnv.bluke.media.mediaActionForGesture
import dev.arnv.bluke.media.mediaGestureHint
import dev.arnv.bluke.media.mediaGestureLegend
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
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
    profile: MediaProfile,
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
                enabled, config, controller, profile, leftInset, rightInset, bottomInset, topInset,
            ) {
                detectMediaGesture(
                    config = config,
                    controller = controller,
                    triggerVibration = triggerVibration,
                    scope = scope,
                    pxPerDp = pxPerDp,
                    profile = profile,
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
    profile: MediaProfile? = null,
    modifier: Modifier = Modifier,
    blind: Boolean = true,
    onGestureIgnored: (MediaAction) -> Unit = {},
    onLockedOnly: () -> Unit = {},
    content: @Composable BoxScope.() -> Unit = {},
) {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val gestureModifier = if (enabled) {
        modifier.pointerInput(enabled, config, controller, profile, blind) {
            detectMediaGesture(
                config = config,
                controller = controller,
                triggerVibration = triggerVibration,
                scope = scope,
                pxPerDp = density.density,
                profile = profile,
                blind = blind,
                onIgnored = onGestureIgnored,
                onLockedOnly = onLockedOnly,
            ) { _, _, _, _ -> true }
        }
    } else {
        modifier
    }
    Box(modifier = gestureModifier, content = content)
}

private const val MOVE_EVALUATE_INTERVAL_MS = 16L

/**
 * 手势识别：最上层消费全部触摸，滑动过程中节流评估（约 16ms 一次）并用浮点位移累计，
 * 跨过阈值立即触发一次动作，不等抬手；一次触摸序列最多触发一次动作（不拆分、不重复）。
 * 短视频/短剧：
 * - 普通上下滑 = 切集（不按左键）；普通左右滑不发送，防混用；
 * - 长按后上/下滑、左/右滑按快手型或番茄型各自映射；
 * - 番茄长按不拖动后抬手 = 临时2倍速。
 * 抬手只补一次判定（并判定单击），取消/多指正确收尾，未绑定或不支持时轻提示并双短震。
 */
private suspend fun PointerInputScope.detectMediaGesture(
    config: MediaGestureConfig,
    controller: MediaActionController,
    triggerVibration: (Long) -> Unit,
    scope: CoroutineScope,
    pxPerDp: Float,
    profile: MediaProfile? = null,
    blind: Boolean = false,
    onIgnored: (MediaAction) -> Unit = {},
    onLockedOnly: () -> Unit = {},
    safeStart: (Float, Float, Float, Float) -> Boolean,
) {
    val flavor = MediaDefaults.shortFlavorOf(profile)
    val sensitivity = config.sensitivity.coerceIn(0.3f, 3f)
    val tapSlop = config.tapMaxDistanceDp / sensitivity
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        down.consume()
        val start = down.position
        val startTime = down.uptimeMillis
        val width = size.width.toFloat()
        val height = size.height.toFloat()
        var last = start
        var accumulatedDx = 0f
        var accumulatedDy = 0f
        var endTime = startTime
        var pointerCount = 1
        var cancelled = false
        var fired = false
        var firedAction: MediaAction? = null
        var lastEvaluateAt = startTime
        var lastEventTime = startTime
        var longPressTimerDone = false
        val canStart = safeStart(start.x, start.y, width, height)

        fun dispatch(gesture: MediaGesture) {
            val action = mediaActionForGesture(gesture, profile) ?: return
            val holdOverride = if (blind) config.blindHoldMs else null
            val travelOverride = if (blind) config.blindSwipeTravelUnits else null
            if (!controller.onGestureAction(
                    action,
                    holdOverrideMs = holdOverride,
                    travelOverrideUnits = travelOverride,
                )
            ) {
                if (action == MediaAction.CANCEL_SPEED &&
                    flavor == ShortVideoFlavor.FANQIE && !controller.speedLocked
                ) {
                    onLockedOnly()
                } else {
                    onIgnored(action)
                }
                scope.launch {
                    triggerVibration(22)
                    delay(90)
                    triggerVibration(22)
                }
            } else {
                firedAction = action
            }
        }

        fun tryFire(now: Long, allowTap: Boolean) {
            if (fired || !canStart) return
            val dxDp = accumulatedDx / pxPerDp
            val dyDp = accumulatedDy / pxPerDp
            val duration = (now - startTime).coerceAtLeast(1L)
            val gesture = classifyMediaGesture(dxDp, dyDp, duration, pointerCount, config)
            when (gesture) {
                MediaGesture.SWIPE_LEFT, MediaGesture.SWIPE_RIGHT,
                MediaGesture.SWIPE_UP, MediaGesture.SWIPE_DOWN -> {
                    fired = true
                    dispatch(gesture)
                }
                MediaGesture.TAP -> if (allowTap) {
                    fired = true
                    dispatch(gesture)
                }
                else -> Unit
            }
        }

        fun tryShortFire(now: Long, allowTap: Boolean) {
            if (!canStart) return
            val dxDp = accumulatedDx / pxPerDp
            val dyDp = accumulatedDy / pxPerDp
            val ax = abs(dxDp)
            val ay = abs(dyDp)
            val distance = max(ax, ay)
            val duration = (now - startTime).coerceAtLeast(1L)
            val longPressReached = duration >= config.longPressMinMs
            if (fired) {
                // 快手型长按已启动持续倍速后，继续水平拖动可切换为快退/快进宏。
                if (flavor == ShortVideoFlavor.KUAISHOU && firedAction == MediaAction.SPEED &&
                    longPressReached && distance > tapSlop
                ) {
                    val drag = classifyLongPressDrag(dxDp, dyDp, config) ?: return
                    if (drag == MediaGesture.LONG_PRESS_DRAG_LEFT || drag == MediaGesture.LONG_PRESS_DRAG_RIGHT) {
                        dispatch(drag)
                    }
                }
                return
            }
            when {
                longPressReached && distance > tapSlop -> {
                    // 长按后拖动：按场景映射到快手进度/倍速或番茄锁定/取消。
                    val drag = classifyLongPressDrag(dxDp, dyDp, config) ?: return
                    fired = true
                    dispatch(drag)
                }
                longPressReached -> {
                    // 快手型：长按本身即持续倍速（模拟鼠标长按），抬手停止；番茄型等拖动或抬手判定。
                    if (flavor == ShortVideoFlavor.KUAISHOU) {
                        fired = true
                        dispatch(MediaGesture.LONG_PRESS)
                    }
                }
                else -> {
                    val gesture = if (blind) {
                        classifyBlindShortSwipe(dxDp, dyDp, duration, config)
                    } else {
                        classifyMediaGesture(dxDp, dyDp, duration, pointerCount, config)
                    }
                    when (gesture) {
                        MediaGesture.SWIPE_UP, MediaGesture.SWIPE_DOWN -> {
                            fired = true
                            dispatch(gesture)
                        }
                        // 短视频普通左右滑不发送任何宏，避免和长按后手势混用。
                        MediaGesture.SWIPE_LEFT, MediaGesture.SWIPE_RIGHT -> fired = true
                        MediaGesture.TAP -> if (allowTap) {
                            fired = true
                            dispatch(gesture)
                        }
                        else -> Unit
                    }
                }
            }
        }

        while (true) {
            // 快手型长按不滑动也要在按住期间启动持续倍速：用超时等待下一次触摸事件。
            val waitLongPress = flavor == ShortVideoFlavor.KUAISHOU && !fired && !cancelled &&
                pointerCount == 1 && !longPressTimerDone
            val event = if (waitLongPress) {
                val remaining = config.longPressMinMs - (lastEventTime - startTime)
                if (remaining > 0) {
                    withTimeoutOrNull(remaining) { awaitPointerEvent() }
                } else {
                    awaitPointerEvent()
                }
            } else {
                awaitPointerEvent()
            }
            if (event == null) {
                longPressTimerDone = true
                val dxDp = accumulatedDx / pxPerDp
                val dyDp = accumulatedDy / pxPerDp
                if (!fired && canStart && pointerCount == 1 && !cancelled &&
                    max(abs(dxDp), abs(dyDp)) <= tapSlop
                ) {
                    fired = true
                    dispatch(MediaGesture.LONG_PRESS)
                }
                lastEventTime = startTime + config.longPressMinMs
                continue
            }
            lastEventTime = event.changes.firstOrNull()?.uptimeMillis ?: lastEventTime
            val pressed = event.changes.count { it.pressed }
            pointerCount = max(pointerCount, pressed)
            event.changes.forEach { it.consume() }
            val change = event.changes.firstOrNull { it.id == down.id }
            if (change == null) {
                // Tracked finger disappeared; drain until every finger is up.
                if (pressed == 0) break
                continue
            }
            val now = change.uptimeMillis
            if (change.pressed) {
                // 浮点累计位移，保留残差，不取整、不丢小位移。
                accumulatedDx += change.position.x - last.x
                accumulatedDy += change.position.y - last.y
                last = change.position
                // Sliding out of the gesture surface cancels the gesture.
                if (last.x < 0f || last.x > width || last.y < 0f || last.y > height) {
                    cancelled = true
                }
                // 节流评估：避免每个 move 都分类/触发震动；不阻塞主线程，不重组。
                if (!cancelled && pointerCount == 1 && last != start &&
                    now - lastEvaluateAt >= MOVE_EVALUATE_INTERVAL_MS
                ) {
                    lastEvaluateAt = now
                    if (flavor == null) tryFire(now, allowTap = false) else tryShortFire(now, allowTap = false)
                }
            } else {
                accumulatedDx += change.position.x - last.x
                accumulatedDy += change.position.y - last.y
                endTime = now
                while (pressed > 0 && event.changes.any { it.pressed }) {
                    val next = awaitPointerEvent()
                    pointerCount = max(pointerCount, next.changes.count { it.pressed })
                    next.changes.forEach { it.consume() }
                    if (next.changes.none { it.pressed }) break
                }
                break
            }
        }
        if (pointerCount > 1) {
            if (fired) controller.onGestureCancelled()
            return@awaitEachGesture
        }
        if (cancelled) {
            // 滑出边界后已触发的手势按正常抬手收尾：有界宏继续完成，持续宏/进度拖动立即停止。
            if (fired) controller.onGestureEnd()
            return@awaitEachGesture
        }
        // 一次手势最多触发一次完整动作；快划在移动中已触发，这里只处理剩余位移或单击。
        if (!fired) {
            if (flavor == null) {
                tryFire(endTime, allowTap = true)
            } else if (canStart) {
                val dxDp = accumulatedDx / pxPerDp
                val dyDp = accumulatedDy / pxPerDp
                val distance = max(abs(dxDp), abs(dyDp))
                val duration = (endTime - startTime).coerceAtLeast(1L)
                if (duration >= config.longPressMinMs && distance <= tapSlop) {
                    // 番茄型：长按不拖动后释放 = 临时2倍速；快手型：长按持续倍速后立即松开停止。
                    if (flavor == ShortVideoFlavor.FANQIE || flavor == ShortVideoFlavor.KUAISHOU) {
                        fired = true
                        dispatch(MediaGesture.LONG_PRESS)
                    }
                } else if (duration <= config.tapMaxDurationMs && distance <= tapSlop) {
                    fired = true
                    dispatch(MediaGesture.TAP)
                } else {
                    val gesture = if (blind) {
                        classifyBlindShortSwipe(dxDp, dyDp, duration, config)
                    } else {
                        classifyMediaGesture(dxDp, dyDp, duration, pointerCount, config)
                    }
                    if (gesture == MediaGesture.SWIPE_UP || gesture == MediaGesture.SWIPE_DOWN) {
                        fired = true
                        dispatch(gesture)
                    }
                }
            }
        }
        // 抬手通知控制器：滚轮长行程立即停止并补满一轮；鼠标宏立即补发左键释放。
        // 番茄临时倍速是在抬手时触发的有界宏（自带按住后释放），不在这里提前取消。
        if (fired && firedAction != MediaAction.TEMP_SPEED) controller.onGestureEnd()
    }
}

/**
 * 盲操手势遮罩模式：盖在顶栏和所有按钮之上，深色高遮挡底色锁住下方控件防误触；
 * 中央大区域（屏幕主体，约 70%-80% 以上高度）为真实手势区，复用 MediaGesturePad 的 pointerInput 监听。
 * 顶部只保留短状态、“说明”和明显“退出盲操”按钮；默认只显示随场景变化的一行极简提示，
 * 详细说明收在“说明”里可展开收起。手势未绑定或当前场景不支持时显示轻提示，不静默。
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
            delay(2200)
            hint = null
        }
    }
    val scenarioHint = remember(profile.id, profile.bindings) { mediaGestureHint(profile) }
    val pointerHint = remember(profile.id) {
        if (MediaDefaults.shortFlavorOf(profile) != null) {
            "鼠标动作前先把主机指针放到视频画面内"
        } else {
            ""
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
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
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
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        "只在手势区内操作",
                        color = palette.muted,
                        fontSize = 10.sp,
                    )
                }
                Surface(
                    onClick = { showHelp = !showHelp },
                    shape = RoundedCornerShape(10.dp),
                    color = palette.toolButton,
                    border = BorderStroke(1.dp, palette.border),
                    modifier = Modifier
                        .height(36.dp)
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
                        modifier = Modifier.padding(horizontal = 16.dp),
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
            Box(
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentAlignment = Alignment.Center,
            ) {
            BoxWithConstraints(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
            val padSide = if (maxWidth < maxHeight) maxWidth else maxHeight
            MediaGesturePad(
                enabled = true,
                config = config,
                controller = controller,
                triggerVibration = triggerVibration,
                profile = profile,
                blind = true,
                onGestureIgnored = { action ->
                    hint = if (!MediaDefaults.isActionSupported(action, profile)) {
                        "当前场景不支持：${MediaDefaults.actionLabel(action, profile)}"
                    } else {
                        "当前场景未绑定：${MediaDefaults.actionLabel(action, profile)}"
                    }
                },
                onLockedOnly = {
                    hint = "倍速尚未锁定：请先长按上滑锁定，或先把本地状态改为已锁"
                },
                modifier = Modifier
                    .size(padSide)
                    .clip(RoundedCornerShape(18.dp))
                    .background(palette.overlayPad)
                    .border(2.dp, palette.selectedBorder, RoundedCornerShape(18.dp))
                    .testTag("media_gesture_overlay_pad"),
            ) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        "在此区域单击或滑动",
                        color = palette.selectedText,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        scenarioHint.ifBlank { "当前场景未绑定手势动作" },
                        color = palette.muted,
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                        textAlign = TextAlign.Center,
                    )
                    if (pointerHint.isNotEmpty()) {
                        Spacer(Modifier.height(3.dp))
                        Text(
                            pointerHint,
                            color = palette.muted,
                            fontSize = 10.sp,
                            lineHeight = 14.sp,
                            textAlign = TextAlign.Center,
                        )
                    }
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

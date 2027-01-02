package dev.arnv.bluke.media

import kotlin.math.abs
import kotlin.math.max

/** 一次触控序列的识别结果。 */
enum class MediaGesture {
    TAP,
    LONG_PRESS,
    SWIPE_LEFT,
    SWIPE_RIGHT,
    SWIPE_UP,
    SWIPE_DOWN,
    NONE,
    /** 多指触控，直接拒绝。 */
    MULTI_TOUCH,
    /** 长按后向左/右/上/下滑（仅短视频/短剧按预设使用）。 */
    LONG_PRESS_DRAG_LEFT,
    LONG_PRESS_DRAG_RIGHT,
    LONG_PRESS_DRAG_UP,
    LONG_PRESS_DRAG_DOWN,
}

data class MediaGestureConfig(
    val sensitivity: Float = 1f,
    val minSwipeDp: Float = 28f,
    val minVelocityDpPerSec: Float = 300f,
    val tapMaxDurationMs: Long = 260L,
    val tapMaxDistanceDp: Float = 14f,
    val longPressMinMs: Long = 450L,
    /** 系统没有返回真实手势安全边距时的兜底值（40-60dp 之间）。 */
    val fallbackEdgeMarginDp: Float = 48f,
    /** 盲操切集自动补长按时长（毫秒）。 */
    val blindHoldMs: Int = MediaDefaults.BLIND_HOLD_DEFAULT,
    /** 盲操切集相对鼠标滑动行程（HID 相对单位）。 */
    val blindSwipeTravelUnits: Int = MediaDefaults.BLIND_SWIPE_TRAVEL_DEFAULT,
    /** 盲操切集速度阈值（dp/秒，为主）。 */
    val blindSwipeMinVelocityDpPerSec: Int = MediaDefaults.BLIND_SWIPE_VELOCITY_DEFAULT,
    /** 盲操切集辅助行程阈值（dp，为辅）。 */
    val blindSwipeMinDistanceDp: Int = MediaDefaults.BLIND_SWIPE_DISTANCE_DEFAULT,
)

/**
 * 用位移、时长、手指数识别手势。距离单位 dp，速度单位 dp/s。
 * 斜滑只看主轴（位移更大的轴）；灵敏度同时缩放位移和速度阈值。
 */
fun classifyMediaGesture(
    dxDp: Float,
    dyDp: Float,
    durationMs: Long,
    pointerCount: Int = 1,
    config: MediaGestureConfig = MediaGestureConfig(),
): MediaGesture {
    if (pointerCount > 1) return MediaGesture.MULTI_TOUCH
    val sensitivity = config.sensitivity.coerceIn(0.3f, 3f)
    val ax = abs(dxDp)
    val ay = abs(dyDp)
    val distance = max(ax, ay)
    val duration = durationMs.coerceAtLeast(1L)
    val velocity = distance / (duration / 1000f)
    val minDistance = config.minSwipeDp / sensitivity
    val minVelocity = config.minVelocityDpPerSec / sensitivity
    // 快划按速度判定；刻意长距离拖动（约 1.5 倍阈值，默认 42dp）即使偏慢也算一次翻页滑动。
    val flick = distance >= minDistance && velocity >= minVelocity
    val deliberateDrag = distance >= minDistance * 1.5f
    if (flick || deliberateDrag) {
        return if (ax >= ay) {
            if (dxDp < 0f) MediaGesture.SWIPE_LEFT else MediaGesture.SWIPE_RIGHT
        } else {
            if (dyDp < 0f) MediaGesture.SWIPE_UP else MediaGesture.SWIPE_DOWN
        }
    }
    return when {
        durationMs <= config.tapMaxDurationMs && distance <= config.tapMaxDistanceDp / sensitivity ->
            MediaGesture.TAP
        durationMs >= config.longPressMinMs -> MediaGesture.LONG_PRESS
        else -> MediaGesture.NONE
    }
}

/** 非短视频场景的固定映射；是否真的发送由当前预设绑定决定。 */
fun mediaActionForGesture(gesture: MediaGesture): MediaAction? = when (gesture) {
    MediaGesture.TAP -> MediaAction.PLAY_PAUSE
    MediaGesture.SWIPE_LEFT -> MediaAction.REWIND
    MediaGesture.SWIPE_RIGHT -> MediaAction.FAST_FORWARD
    MediaGesture.SWIPE_UP -> MediaAction.NEXT
    MediaGesture.SWIPE_DOWN -> MediaAction.PREV
    MediaGesture.LONG_PRESS, MediaGesture.MULTI_TOUCH, MediaGesture.NONE,
    MediaGesture.LONG_PRESS_DRAG_LEFT, MediaGesture.LONG_PRESS_DRAG_RIGHT,
    MediaGesture.LONG_PRESS_DRAG_UP, MediaGesture.LONG_PRESS_DRAG_DOWN -> null
}

/**
 * 按场景映射手势：短视频/短剧的普通上下滑只切集，不按左键；
 * 长按后手势按快手型/番茄型分开，不能混用。
 */
fun mediaActionForGesture(gesture: MediaGesture, profile: MediaProfile?): MediaAction? {
    val flavor = MediaDefaults.shortFlavorOf(profile) ?: return mediaActionForGesture(gesture)
    return when (gesture) {
        MediaGesture.TAP -> MediaAction.PLAY_PAUSE
        MediaGesture.SWIPE_UP -> MediaAction.NEXT
        MediaGesture.SWIPE_DOWN -> MediaAction.PREV
        MediaGesture.SWIPE_LEFT, MediaGesture.SWIPE_RIGHT -> null
        // 快手型：长按本身即持续倍速（模拟鼠标长按），松开停止；番茄型长按不拖动为临时倍速。
        MediaGesture.LONG_PRESS -> if (flavor == ShortVideoFlavor.FANQIE) MediaAction.TEMP_SPEED else MediaAction.SPEED
        MediaGesture.LONG_PRESS_DRAG_LEFT ->
            if (flavor == ShortVideoFlavor.KUAISHOU) MediaAction.REWIND else null
        MediaGesture.LONG_PRESS_DRAG_RIGHT ->
            if (flavor == ShortVideoFlavor.KUAISHOU) MediaAction.FAST_FORWARD else null
        MediaGesture.LONG_PRESS_DRAG_UP ->
            if (flavor == ShortVideoFlavor.KUAISHOU) MediaAction.SPEED else MediaAction.LOCK_SPEED
        MediaGesture.LONG_PRESS_DRAG_DOWN ->
            if (flavor == ShortVideoFlavor.KUAISHOU) MediaAction.SPEED else MediaAction.CANCEL_SPEED
        MediaGesture.MULTI_TOUCH, MediaGesture.NONE -> null
    }
}

/**
 * 盲操切集判定：速度为主、行程辅助，且阈值按相对 dp 计算，不依赖屏幕长边。
 * - 速度达到 [minVelocityDpPerSec] 时，短距离快速滑动即可触发；
 * - 速度不够时，滑动距离达到 [minDistanceDp] 也可触发（辅助）；
 * - 最小死区 4dp，极短拖动不误触。
 * 只映射上下滑；普通左右滑不发送，避免和长按宏混用。
 */
fun classifyBlindShortSwipe(
    dxDp: Float,
    dyDp: Float,
    durationMs: Long,
    config: MediaGestureConfig = MediaGestureConfig(),
): MediaGesture {
    val sensitivity = config.sensitivity.coerceIn(0.3f, 3f)
    val ax = abs(dxDp)
    val ay = abs(dyDp)
    val distance = max(ax, ay)
    val deadZoneDp = 4f / sensitivity
    if (distance < deadZoneDp) return MediaGesture.NONE
    val duration = durationMs.coerceAtLeast(1L)
    val velocity = distance / (duration / 1000f)
    val speedThreshold = config.blindSwipeMinVelocityDpPerSec / sensitivity
    val distanceThreshold = config.blindSwipeMinDistanceDp / sensitivity
    val fastEnough = velocity >= speedThreshold
    val longEnough = distance >= distanceThreshold
    if (!fastEnough && !longEnough) return MediaGesture.NONE
    if (ax >= ay) {
        return if (dxDp < 0f) MediaGesture.SWIPE_LEFT else MediaGesture.SWIPE_RIGHT
    }
    return if (dyDp < 0f) MediaGesture.SWIPE_UP else MediaGesture.SWIPE_DOWN
}

/** 长按已成立后的滑动方向判定；距离不够时返回 null（继续等）。 */
fun classifyLongPressDrag(
    dxDp: Float,
    dyDp: Float,
    config: MediaGestureConfig = MediaGestureConfig(),
): MediaGesture? {
    val sensitivity = config.sensitivity.coerceIn(0.3f, 3f)
    val minDistance = config.minSwipeDp / sensitivity
    val ax = abs(dxDp)
    val ay = abs(dyDp)
    if (max(ax, ay) < minDistance) return null
    return if (ax >= ay) {
        if (dxDp < 0f) MediaGesture.LONG_PRESS_DRAG_LEFT else MediaGesture.LONG_PRESS_DRAG_RIGHT
    } else {
        if (dyDp < 0f) MediaGesture.LONG_PRESS_DRAG_UP else MediaGesture.LONG_PRESS_DRAG_DOWN
    }
}

/**
 * 起点是否在系统手势安全边距与额外边缘之外。Insets 与坐标使用同一单位（px）。
 */
fun isInGestureSafeArea(
    x: Float,
    y: Float,
    width: Float,
    height: Float,
    leftInset: Float,
    rightInset: Float,
    bottomInset: Float,
    topInset: Float,
    margin: Float,
): Boolean {
    if (width <= 0f || height <= 0f) return false
    val left = leftInset + margin
    val right = width - rightInset - margin
    val top = topInset + margin
    val bottom = height - bottomInset - margin
    return x in left..right && y in top..bottom
}

/**
 * 盲操手势区的主提示（极简一行），按当前场景能力动态显示：
 * - 短视频/信息流：上滑 下一个 · 下滑 上一个 · 单击 播放/暂停；
 * - 长视频/网页/可可脚本：上滑 下一集 · 下滑 上一集 · 单击 播放/暂停；
 * - 通用/系统媒体（音乐）：只显示单击 播放/暂停，不显示上下条。
 * 未绑定动作不写进主提示；全部未绑定时给出极简状态。
 */
fun mediaGestureHint(profile: MediaProfile? = null): String {
    val category = MediaDefaults.presetCategory(profile)
    fun label(action: MediaAction): String =
        if (profile == null) action.shortLabel else MediaDefaults.actionLabel(action, profile)
    fun usable(action: MediaAction): Boolean =
        (profile == null || MediaDefaults.isActionSupported(action, profile)) &&
            (profile == null || profile.binding(action).isBound)
    val parts = mutableListOf<String>()
    if (category != ProfileCategory.SYSTEM && category != ProfileCategory.MUSIC) {
        if (usable(MediaAction.NEXT)) parts += "上滑 ${label(MediaAction.NEXT)}"
        if (usable(MediaAction.PREV)) parts += "下滑 ${label(MediaAction.PREV)}"
    }
    if (usable(MediaAction.PLAY_PAUSE)) parts += "单击 ${label(MediaAction.PLAY_PAUSE)}"
    return parts.joinToString(" · ")
}

/**
 * 手势区详细说明：只列当前场景支持且会响应的动作，未绑定的动作标注出来。
 * 通用/系统媒体（音乐）不显示上下条和快退/快进；短视频支持快退/快进候选，所以会列出左右滑。
 */
fun mediaGestureLegend(profile: MediaProfile? = null): String {
    val category = MediaDefaults.presetCategory(profile)
    val flavor = MediaDefaults.shortFlavorOf(profile)
    fun label(action: MediaAction): String {
        val text = if (profile == null) action.shortLabel else MediaDefaults.buttonLabel(action, profile)
        return if (profile != null && !profile.binding(action).isBound) "$text（未绑定）" else text
    }
    fun allowed(action: MediaAction): Boolean =
        profile == null || MediaDefaults.isActionSupported(action, profile)
    val parts = mutableListOf<String>()
    if (allowed(MediaAction.PLAY_PAUSE)) parts += "单击 ${label(MediaAction.PLAY_PAUSE)}"
    if (flavor == ShortVideoFlavor.KUAISHOU) {
        if (allowed(MediaAction.NEXT)) parts += "上滑 ${label(MediaAction.NEXT)}"
        if (allowed(MediaAction.PREV)) parts += "下滑 ${label(MediaAction.PREV)}"
        if (allowed(MediaAction.SPEED)) parts += "长按 ${label(MediaAction.SPEED)}（松开停止）"
        parts += "长按后左/右滑 ${label(MediaAction.REWIND)}/${label(MediaAction.FAST_FORWARD)}"
    } else if (flavor == ShortVideoFlavor.FANQIE) {
        if (allowed(MediaAction.NEXT)) parts += "上滑 ${label(MediaAction.NEXT)}"
        if (allowed(MediaAction.PREV)) parts += "下滑 ${label(MediaAction.PREV)}"
        if (allowed(MediaAction.TEMP_SPEED)) parts += "长按 ${label(MediaAction.TEMP_SPEED)}"
        if (allowed(MediaAction.LOCK_SPEED)) parts += "长按上滑 ${label(MediaAction.LOCK_SPEED)}"
        if (allowed(MediaAction.CANCEL_SPEED)) parts += "长按下滑 ${label(MediaAction.CANCEL_SPEED)}"
    } else {
        if (category != ProfileCategory.SYSTEM && category != ProfileCategory.MUSIC) {
            if (allowed(MediaAction.REWIND)) parts += "左滑 ${label(MediaAction.REWIND)}"
            if (allowed(MediaAction.FAST_FORWARD)) parts += "右滑 ${label(MediaAction.FAST_FORWARD)}"
        }
        if (category != ProfileCategory.SYSTEM && category != ProfileCategory.MUSIC) {
            if (allowed(MediaAction.NEXT)) parts += "上滑 ${label(MediaAction.NEXT)}"
            if (allowed(MediaAction.PREV)) parts += "下滑 ${label(MediaAction.PREV)}"
        }
    }
    if (parts.isEmpty()) return "当前场景未绑定手势动作"
    return parts.joinToString(" · ")
}

/** 网页视频焦点提示（不再常驻黄底遮挡，只放入可收起的提示条）。 */
const val MEDIA_WEB_FOCUS_TIP =
    "先在主机点击视频画面或页面获取焦点，否则方向键和空格键可能滚动页面或移动光标"

/** 进入/切换预设时显示的简短提示。 */
fun mediaPresetTip(profile: MediaProfile, isWebLike: Boolean, gestureEnabled: Boolean): String {
    val parts = mutableListOf<String>()
    if (isWebLike) parts += MEDIA_WEB_FOCUS_TIP
    if (MediaDefaults.shortFlavorOf(profile) != null) {
        parts += "需先把主机指针放到视频画面内（触控板/鼠标模式）后，再点鼠标按钮或做长按宏手势"
    }
    if (gestureEnabled) parts += "手势：" + mediaGestureLegend(profile)
    parts += "当前预设：${profile.name}（${MediaDefaults.verificationOf(profile).label}）"
    return parts.joinToString(" · ")
}

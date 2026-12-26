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
}

data class MediaGestureConfig(
    val sensitivity: Float = 1f,
    val minSwipeDp: Float = 36f,
    val minVelocityDpPerSec: Float = 350f,
    val tapMaxDurationMs: Long = 260L,
    val tapMaxDistanceDp: Float = 14f,
    val longPressMinMs: Long = 450L,
    /** 系统没有返回真实手势安全边距时的兜底值（40-60dp 之间）。 */
    val fallbackEdgeMarginDp: Float = 48f,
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
    // 快划按速度判定；刻意长距离拖动（约 1.8 倍阈值）即使偏慢也算一次翻页滑动。
    val flick = distance >= minDistance && velocity >= minVelocity
    val deliberateDrag = distance >= minDistance * 1.8f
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

/** 手势到动作的固定映射；是否真的发送由当前预设绑定决定。 */
fun mediaActionForGesture(gesture: MediaGesture): MediaAction? = when (gesture) {
    MediaGesture.TAP -> MediaAction.PLAY_PAUSE
    MediaGesture.SWIPE_LEFT -> MediaAction.REWIND
    MediaGesture.SWIPE_RIGHT -> MediaAction.FAST_FORWARD
    MediaGesture.SWIPE_UP -> MediaAction.NEXT
    MediaGesture.SWIPE_DOWN -> MediaAction.PREV
    MediaGesture.LONG_PRESS, MediaGesture.MULTI_TOUCH, MediaGesture.NONE -> null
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

/** 手势区中文说明：按当前预设显示实际动作名，未绑定的动作标注出来。 */
fun mediaGestureLegend(profile: MediaProfile? = null): String {
    fun label(action: MediaAction): String {
        val text = if (profile == null) action.shortLabel else MediaDefaults.buttonLabel(action, profile)
        return if (profile != null && !profile.binding(action).isBound) "$text（未绑定）" else text
    }
    return "单击 ${label(MediaAction.PLAY_PAUSE)} · 左滑 ${label(MediaAction.REWIND)} · " +
        "右滑 ${label(MediaAction.FAST_FORWARD)} · 上滑 ${label(MediaAction.NEXT)} · 下滑 ${label(MediaAction.PREV)}"
}

/** 网页视频焦点提示（不再常驻黄底遮挡，只放入可收起的提示条）。 */
const val MEDIA_WEB_FOCUS_TIP =
    "先在主机点击视频画面或页面获取焦点，否则方向键和空格键可能滚动页面或移动光标"

/** 进入/切换预设时显示的简短提示。 */
fun mediaPresetTip(profile: MediaProfile, isWebLike: Boolean, gestureEnabled: Boolean): String {
    val parts = mutableListOf<String>()
    if (isWebLike) parts += MEDIA_WEB_FOCUS_TIP
    if (gestureEnabled) parts += "手势：" + mediaGestureLegend(profile)
    parts += "当前预设：${profile.name}（${MediaDefaults.verificationOf(profile).label}）"
    return parts.joinToString(" · ")
}

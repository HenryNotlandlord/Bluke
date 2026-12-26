package dev.arnv.bluke.ui

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * 媒体界面配色：深蓝（保持原样）与深灰（中性、不偏蓝）两套。
 * 每套都按 画布 → 控制面板 → 面板/顶栏 → 次要按钮 → 常用媒体按钮 → 选中态 分档，
 * 选中态使用柔和底色 + 浅色文字/图标，不用刺眼亮蓝配深字。
 */
@Immutable
data class MediaPalette(
    val canvas: Color,
    val controlPanel: Color,
    val panel: Color,
    val border: Color,
    val fixedButton: Color,
    val toolButton: Color,
    val button: Color,
    val touchpad: Color,
    val content: Color,
    val muted: Color,
    val selected: Color,
    val selectedBorder: Color,
    val selectedText: Color,
    val accent: Color,
    val switchOn: Color,
    val tipWarm: Color,
    val tipWarmText: Color,
    val tipWarmAccent: Color,
    val dialogCard: Color,
    val overlayScrim: Color,
    val overlayPad: Color,
    val isGray: Boolean,
) {
    companion object {
        val Blue = MediaPalette(
            canvas = Color(0xFF171C24),
            controlPanel = Color(0xFF1A222C),
            panel = Color(0xFF202834),
            border = Color(0xFF34404F),
            fixedButton = Color(0xFF27313D),
            toolButton = Color(0xFF2A3544),
            button = Color(0xFF334458),
            touchpad = Color(0xFF243040),
            content = Color(0xFFF0F4FA),
            muted = Color(0xFFB7C3D3),
            selected = Color(0xFF39567F),
            selectedBorder = Color(0xFF6E9AD6),
            selectedText = Color(0xFFF2F7FF),
            accent = Color(0xFFBBD4F7),
            switchOn = Color(0xFF3F6A55),
            tipWarm = Color(0xFF3A342C),
            tipWarmText = Color(0xFFF5EDE0),
            tipWarmAccent = Color(0xFFFFD9A3),
            dialogCard = Color(0xFF1D232C),
            overlayScrim = Color(0xE8141A22),
            overlayPad = Color(0xFF1B232E),
            isGray = false,
        )

        val Gray = MediaPalette(
            canvas = Color(0xFF1C1C1E),
            controlPanel = Color(0xFF232325),
            panel = Color(0xFF2A2A2D),
            border = Color(0xFF45454A),
            fixedButton = Color(0xFF303033),
            toolButton = Color(0xFF36363A),
            button = Color(0xFF44444A),
            touchpad = Color(0xFF2C2C2F),
            content = Color(0xFFF2F2F3),
            muted = Color(0xFFC0C0C4),
            selected = Color(0xFF55555C),
            selectedBorder = Color(0xFF9A9AA4),
            selectedText = Color(0xFFF4F4F5),
            accent = Color(0xFFD6D6DC),
            switchOn = Color(0xFF4A6654),
            tipWarm = Color(0xFF38342F),
            tipWarmText = Color(0xFFF3EFE7),
            tipWarmAccent = Color(0xFFEAD7B8),
            dialogCard = Color(0xFF262629),
            overlayScrim = Color(0xE81A1A1C),
            overlayPad = Color(0xFF28282B),
            isGray = true,
        )
    }
}

val LocalMediaPalette = staticCompositionLocalOf { MediaPalette.Blue }

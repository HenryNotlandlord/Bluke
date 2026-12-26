package dev.arnv.bluke.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.arnv.bluke.bluetooth.BluetoothKeyboardManager
import dev.arnv.bluke.bluetooth.ConsumerControl

@Composable
internal fun ConsumerButton(
    label: String,
    icon: ImageVector,
    control: ConsumerControl,
    btManager: BluetoothKeyboardManager,
    modifier: Modifier,
    fillHeight: Boolean = false,
) {
    RemoteHoldButton(
        label = label,
        icon = icon,
        modifier = modifier,
        fillHeight = fillHeight,
        onPressedChange = { pressed -> btManager.sendConsumerControl(if (pressed) control else null) },
    )
}

@Composable
internal fun KeyboardButton(
    label: String,
    keyCode: Int,
    btManager: BluetoothKeyboardManager,
    modifier: Modifier,
    fillHeight: Boolean = false,
) {
    RemoteHoldButton(
        label = label,
        icon = null,
        modifier = modifier,
        fillHeight = fillHeight,
        onPressedChange = { pressed -> btManager.sendKey(keyCode, pressed) },
    )
}

@Composable
internal fun RemoteHoldButton(
    label: String,
    icon: ImageVector?,
    modifier: Modifier,
    fillHeight: Boolean = false,
    showLabel: Boolean = true,
    compactLabel: Boolean = false,
    iconTint: Color? = null,
    iconSize: Dp = 20.dp,
    labelFontSize: TextUnit? = null,
    labelMaxLines: Int = 1,
    contentRotation: Float = 0f,
    cornerRadius: Dp = 16.dp,
    showBorder: Boolean = true,
    containerColor: Color? = null,
    contentColor: Color? = null,
    enabled: Boolean = true,
    onPressFeedback: () -> Unit = {},
    onLongPress: (() -> Unit)? = null,
    onPressedChange: (Boolean) -> Unit,
) {
    val currentPressHandler by rememberUpdatedState(onPressedChange)
    val currentPressFeedback by rememberUpdatedState(onPressFeedback)
    val currentLongPressHandler by rememberUpdatedState(onLongPress)
    val resolvedContainerColor = (containerColor ?: MaterialTheme.colorScheme.secondaryContainer)
        .let { if (enabled) it else it.copy(alpha = 0.35f) }
    val resolvedContentColor = (contentColor ?: MaterialTheme.colorScheme.onSecondaryContainer)
        .let { if (enabled) it else it.copy(alpha = 0.35f) }
    val resolvedIconColor = iconTint
        ?.let { if (enabled) it else it.copy(alpha = 0.35f) }
        ?: resolvedContentColor
    var isPressed by remember { mutableStateOf(false) }
    var longPressFired by remember { mutableStateOf(false) }
    val animatedContainerColor by animateColorAsState(
        targetValue = if (isPressed) {
            lerp(resolvedContainerColor, resolvedContentColor, 0.16f)
        } else {
            resolvedContainerColor
        },
        animationSpec = tween(durationMillis = 60),
        label = "remoteButtonPressColor",
    )
    Column(
        modifier = modifier
            .then(if (fillHeight) Modifier.fillMaxHeight() else Modifier.height(62.dp))
            .clip(RoundedCornerShape(cornerRadius))
            .background(animatedContainerColor)
            .then(
                if (showBorder) {
                    Modifier.border(
                        1.dp,
                        MaterialTheme.colorScheme.outlineVariant,
                        RoundedCornerShape(cornerRadius),
                    )
                } else {
                    Modifier
                },
            )
            .semantics {
                contentDescription = if (enabled) label else "$label（不可用）"
                role = Role.Button
                if (enabled) {
                    onClick {
                        currentPressFeedback()
                        currentPressHandler(true)
                        currentPressHandler(false)
                        true
                    }
                } else {
                    disabled()
                }
            }
            .pointerInput(enabled, onLongPress != null) {
                if (!enabled) return@pointerInput
                detectTapGestures(
                    onPress = {
                        longPressFired = false
                        isPressed = true
                        currentPressFeedback()
                        currentPressHandler(true)
                        try {
                            tryAwaitRelease()
                        } finally {
                            isPressed = false
                            if (!longPressFired) currentPressHandler(false) else currentPressHandler(false)
                            longPressFired = false
                        }
                    },
                    onLongPress = if (onLongPress != null) {
                        {
                            longPressFired = true
                            isPressed = false
                            currentPressHandler(false)
                            currentLongPressHandler?.invoke()
                        }
                    } else {
                        null
                    },
                )
            },
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (icon != null) {
            Icon(
                icon,
                null,
                tint = resolvedIconColor,
                modifier = Modifier
                    .size(iconSize)
                    .graphicsLayer { rotationZ = contentRotation },
            )
        }
        if (showLabel) {
            val baseStyle = if (compactLabel) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelMedium
            val labelStyle = if (labelFontSize != null) {
                baseStyle.copy(
                    fontSize = labelFontSize,
                    lineHeight = labelFontSize * 1.12f,
                    letterSpacing = 0.sp,
                )
            } else {
                baseStyle
            }
            Text(
                label,
                modifier = Modifier.graphicsLayer { rotationZ = contentRotation },
                style = labelStyle,
                fontWeight = FontWeight.SemiBold,
                color = resolvedContentColor,
                maxLines = labelMaxLines,
                softWrap = labelMaxLines > 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun RemoteIconHoldButton(
    label: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    emphasized: Boolean = false,
    containerColor: Color? = null,
    contentColor: Color? = null,
    onPressedChange: (Boolean) -> Unit,
) {
    val currentPressHandler by rememberUpdatedState(onPressedChange)
    val resolvedContainerColor = containerColor ?: if (emphasized) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.surfaceContainerHighest
    }
    val resolvedContentColor = contentColor ?: if (emphasized) {
        MaterialTheme.colorScheme.onPrimary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(resolvedContainerColor)
            .semantics {
                contentDescription = label
                role = Role.Button
                onClick {
                    currentPressHandler(true)
                    currentPressHandler(false)
                    true
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        currentPressHandler(true)
                        try {
                            tryAwaitRelease()
                        } finally {
                            currentPressHandler(false)
                        }
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = resolvedContentColor, modifier = Modifier.size(24.dp))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ToolbarPill(
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    containerColor: Color? = null,
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier = modifier
            .height(28.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(containerColor ?: Color.White.copy(alpha = 0.15f))
            .then(
                if (onLongClick == null) {
                    Modifier.clickable(onClick = onClick)
                } else {
                    Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick)
                },
            )
            .padding(horizontal = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

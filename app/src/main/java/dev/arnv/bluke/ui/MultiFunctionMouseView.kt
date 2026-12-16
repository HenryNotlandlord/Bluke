package dev.arnv.bluke.ui

import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Mouse
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.arnv.bluke.R
import dev.arnv.bluke.bluetooth.BluetoothKeyboardManager
import dev.arnv.bluke.sound.MouseSoundPlayer
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.roundToInt

const val MF_TOUCHPAD_SENSITIVITY_KEY = "mf_touchpad_sensitivity"
const val MF_SIDE_BUTTON_1_KEY = "mf_side_button_1"
const val MF_SIDE_BUTTON_2_KEY = "mf_side_button_2"

enum class SideButtonAction(val prefValue: String) {
    BACK("back"),
    FORWARD("forward"),
    NONE("none");

    fun next(): SideButtonAction = entries[(ordinal + 1) % entries.size]

    companion object {
        fun fromPref(value: String?): SideButtonAction =
            entries.firstOrNull { it.prefValue == value } ?: BACK
    }
}

private const val LONG_PRESS_MS = 420L

@Composable
fun MultiFunctionMouseView(
    btManager: BluetoothKeyboardManager,
    sharedPrefs: SharedPreferences,
    onClose: () -> Unit,
    onKeyboard: () -> Unit,
    onModeChange: (Int) -> Unit,
    mouseSoundPlayer: MouseSoundPlayer? = null,
) {
    val context = LocalContext.current
    val sender = remember(btManager) { MouseEventSender(btManager, mouseSoundPlayer) }
    var modeMenuExpanded by remember { mutableStateOf(false) }
    val enabledModes = remember(sharedPrefs) { sharedPrefs.enabledInputModes() }
    val connectedDevice by btManager.connectedDevice.collectAsState()

    var touchSensitivity by remember {
        mutableFloatStateOf(sharedPrefs.getFloat(MF_TOUCHPAD_SENSITIVITY_KEY, 1.4f))
    }
    var side1 by remember {
        mutableStateOf(SideButtonAction.fromPref(sharedPrefs.getString(MF_SIDE_BUTTON_1_KEY, null)))
    }
    var side2 by remember {
        mutableStateOf(
            sharedPrefs.getString(MF_SIDE_BUTTON_2_KEY, null)
                ?.let { value -> SideButtonAction.entries.firstOrNull { it.prefValue == value } }
                ?: SideButtonAction.FORWARD,
        )
    }
    var showSettings by remember { mutableStateOf(false) }

    val vibrate: (Long) -> Unit = { milliseconds ->
        try {
            val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            vibrator?.vibrate(VibrationEffect.createOneShot(milliseconds, VibrationEffect.DEFAULT_AMPLITUDE))
        } catch (_: Exception) {
        }
        Unit
    }

    DisposableEffect(sender) {
        onDispose { sender.releaseAll() }
    }
    // A Bluetooth drop must clear held buttons so reconnect starts clean.
    LaunchedEffect(connectedDevice) {
        if (connectedDevice == null) sender.releaseAll()
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, sender) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                sender.releaseAll()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFF2EEE6))
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // Compact top control strip: close, mode menu, mode switch, title, settings.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(40.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Color.Black.copy(alpha = 0.35f))
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            CompactPill(onClick = onClose, modifier = Modifier.testTag("mf_close")) {
                Icon(Icons.Default.Close, null, tint = Color.White, modifier = Modifier.size(13.dp))
                Spacer(Modifier.width(3.dp))
                Text(str(context, R.string.ui_close), color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            }
            Box {
                CompactPill(
                    onClick = { modeMenuExpanded = true },
                    modifier = Modifier.testTag("mf_mode_menu_btn"),
                ) {
                    Icon(Icons.Default.MoreVert, null, tint = Color.White, modifier = Modifier.size(14.dp))
                }
                DropdownMenu(
                    expanded = modeMenuExpanded,
                    onDismissRequest = { modeMenuExpanded = false },
                ) {
                    enabledModes.forEach { mode ->
                        DropdownMenuItem(
                            text = { Text(modeLabel(context, mode)) },
                            onClick = {
                                modeMenuExpanded = false
                                sender.releaseAll()
                                onModeChange(mode.id)
                            },
                        )
                    }
                }
            }
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(7.dp))
                    .clickable(onClick = onKeyboard)
                    .testTag("mf_mode_display_btn")
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Icon(Icons.Default.Mouse, null, tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(13.dp))
                Spacer(Modifier.width(4.dp))
                Text(
                    str(context, R.string.mf_title),
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
            }
            CompactPill(
                onClick = { showSettings = true },
                modifier = Modifier.testTag("mf_settings_btn"),
            ) {
                Icon(Icons.Default.Settings, null, tint = Color.White, modifier = Modifier.size(14.dp))
            }
        }

        // Three large mouse buttons: left, wheel/middle, right.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MouseButtonArea(
                label = str(context, R.string.mf_left),
                mask = MouseEventSender.LEFT,
                sender = sender,
                vibrate = vibrate,
                modifier = Modifier.weight(1f).fillMaxHeight().testTag("mf_left_btn"),
            )
            WheelButton(
                sender = sender,
                vibrate = vibrate,
                modifier = Modifier.width(66.dp).fillMaxHeight().testTag("mf_wheel"),
            )
            MouseButtonArea(
                label = str(context, R.string.mf_right),
                mask = MouseEventSender.RIGHT,
                sender = sender,
                vibrate = vibrate,
                modifier = Modifier.weight(1f).fillMaxHeight().testTag("mf_right_btn"),
            )
        }

        // Large touch surface with thumb side buttons on the left edge.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1.5f),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier
                    .width(46.dp)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                SideButton(
                    action = side1,
                    label = sideActionLabel(context, side1),
                    sender = sender,
                    modifier = Modifier.width(40.dp).height(40.dp),
                )
                SideButton(
                    action = side2,
                    label = sideActionLabel(context, side2),
                    sender = sender,
                    modifier = Modifier.width(40.dp).height(40.dp),
                )
            }
            TouchpadSurface(
                sender = sender,
                sensitivity = touchSensitivity,
                vibrate = vibrate,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .testTag("mf_touch_surface"),
            )
        }
    }

    if (showSettings) {
        AlertDialog(
            onDismissRequest = { showSettings = false },
            title = { Text(str(context, R.string.mf_settings)) },
            confirmButton = {
                TextButton(onClick = { showSettings = false }) { Text(str(context, R.string.ui_close)) }
            },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SettingSlider(
                        label = str(context, R.string.mf_touch_sensitivity),
                        value = touchSensitivity,
                        valueRange = 0.4f..3.0f,
                        onValueChange = { value ->
                            touchSensitivity = value
                            sharedPrefs.edit { putFloat(MF_TOUCHPAD_SENSITIVITY_KEY, value) }
                        },
                    )
                    SideMappingRow(
                        label = str(context, R.string.mf_side_1),
                        action = side1,
                        onCycle = {
                            side1 = side1.next()
                            sharedPrefs.edit { putString(MF_SIDE_BUTTON_1_KEY, side1.prefValue) }
                        },
                    )
                    SideMappingRow(
                        label = str(context, R.string.mf_side_2),
                        action = side2,
                        onCycle = {
                            side2 = side2.next()
                            sharedPrefs.edit { putString(MF_SIDE_BUTTON_2_KEY, side2.prefValue) }
                        },
                    )
                }
            },
        )
    }
}

@Composable
private fun SettingSlider(
    label: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
) {
    Column {
        Text("$label  ${"%.1f".format(value)}x", fontSize = 13.sp)
        Slider(value = value, onValueChange = onValueChange, valueRange = valueRange)
    }
}

@Composable
private fun SideMappingRow(
    label: String,
    action: SideButtonAction,
    onCycle: () -> Unit,
) {
    val context = LocalContext.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xFF2B2930))
            .clickable(onClick = onCycle)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, fontSize = 13.sp)
        Text(sideActionLabel(context, action), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

private fun sideActionLabel(context: Context, action: SideButtonAction): String = when (action) {
    SideButtonAction.BACK -> str(context, R.string.mf_back)
    SideButtonAction.FORWARD -> str(context, R.string.mf_forward)
    SideButtonAction.NONE -> str(context, R.string.mf_none)
}

private fun sideActionMask(action: SideButtonAction): Int? = when (action) {
    SideButtonAction.BACK -> MouseEventSender.BACK
    SideButtonAction.FORWARD -> MouseEventSender.FORWARD
    SideButtonAction.NONE -> null
}

private fun str(context: Context, id: Int): String = context.getString(id)

private fun modeLabel(context: Context, mode: InputMode): String = when (mode) {
    InputMode.KEYBOARD -> context.getString(R.string.ui_keyboard_mode)
    InputMode.TOUCHPAD -> context.getString(R.string.ui_touchpad_mode)
    InputMode.MEDIA_PRESENTATION -> context.getString(R.string.ui_multimedia)
    InputMode.PHONE_KEYBOARD -> context.getString(R.string.ui_phone_keyboard)
    InputMode.SCREEN_CAST -> context.getString(R.string.screen_cast_mode)
    InputMode.MULTIFUNCTION_MOUSE -> context.getString(R.string.mf_title)
}

@Composable
private fun CompactPill(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    background: Color = Color.White.copy(alpha = 0.15f),
    content: @Composable () -> Unit,
) {
    Row(
        modifier = modifier
            .height(28.dp)
            .clip(RoundedCornerShape(7.dp))
            .background(background)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        content()
    }
}

@Composable
private fun SideButton(
    action: SideButtonAction,
    label: String,
    sender: MouseEventSender,
    modifier: Modifier = Modifier,
) {
    val mask = sideActionMask(action)
    var pressed by remember { mutableStateOf(false) }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (pressed) Color(0xFF3B5C9C) else Color(0xFF2A2931))
            .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(10.dp))
            .pointerInput(mask, sender) {
                detectTapGestures(
                    onPress = {
                        if (mask != null) {
                            pressed = true
                            sender.setButton(mask, true)
                            try {
                                tryAwaitRelease()
                            } finally {
                                sender.setButton(mask, false)
                                pressed = false
                            }
                        }
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = if (mask == null) Color.White.copy(alpha = 0.35f) else Color.White,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun MouseButtonArea(
    label: String,
    mask: Int,
    sender: MouseEventSender,
    vibrate: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    var pressed by remember { mutableStateOf(false) }
    val currentVibrate by rememberUpdatedState(vibrate)
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (pressed) Color(0xFF34405A) else Color(0xFF232229))
            .border(1.5.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(14.dp))
            .pointerInput(mask, sender) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    pressed = true
                    sender.setButton(mask, true)
                    currentVibrate(12)
                    try {
                        while (true) {
                            val event = withTimeoutOrNull(100L) { awaitPointerEvent() } ?: continue
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                            change.consume()
                        }
                    } finally {
                        sender.setButton(mask, false)
                        pressed = false
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = Color.White.copy(alpha = 0.7f),
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun WheelButton(
    sender: MouseEventSender,
    vibrate: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    var pressed by remember { mutableStateOf(false) }
    val currentVibrate by rememberUpdatedState(vibrate)
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (pressed) Color(0xFF32435F) else Color(0xFF22252C))
            .border(1.5.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(14.dp))
            .pointerInput(sender) {
                val scrollStep = 14.dp.toPx()
                val slop = 8.dp.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var last = down.position
                    var total = 0f
                    var mode = 0 // 0 = pending, 1 = scroll, 2 = middle button held
                    var accum = 0f
                    var timeout = LONG_PRESS_MS
                    try {
                        while (true) {
                            val event = withTimeoutOrNull(timeout) { awaitPointerEvent() }
                            if (event == null) {
                                if (mode == 0) {
                                    mode = 2
                                    pressed = true
                                    sender.setButton(MouseEventSender.MIDDLE, true)
                                    currentVibrate(25)
                                }
                                timeout = 1_000_000L
                                continue
                            }
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                when (mode) {
                                    0 -> {
                                        sender.click(MouseEventSender.MIDDLE)
                                        currentVibrate(12)
                                    }
                                    2 -> sender.setButton(MouseEventSender.MIDDLE, false)
                                }
                                break
                            }
                            val delta = change.position - last
                            last = change.position
                            if (mode == 0) {
                                total += delta.getDistance()
                                if (total > slop) mode = 1
                            }
                            if (mode == 1) {
                                accum += delta.y
                                val steps = (accum / scrollStep).toInt()
                                if (steps != 0) {
                                    // Finger up (negative dy) sends positive wheel = scroll up.
                                    sender.wheel(-steps)
                                    accum -= steps * scrollStep
                                }
                            }
                            change.consume()
                        }
                    } finally {
                        if (mode == 2) sender.setButton(MouseEventSender.MIDDLE, false)
                        pressed = false
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            androidx.compose.ui.res.stringResource(R.string.mf_wheel),
            color = Color.White.copy(alpha = 0.7f),
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            textAlign = TextAlign.Center,
        )
    }
}

/**
 * Touch surface shared by the multi-function mouse and the phone keyboard's embedded touchpad.
 * Movement comes only from flat touch deltas. Floating residual keeps small moves from being lost.
 * Single tap = left click, long press + drag = hold left and drag, two-finger drag = scroll,
 * two-finger tap = right click.
 */
@Composable
internal fun TouchpadSurface(
    sender: MouseEventSender,
    sensitivity: Float,
    vibrate: (Long) -> Unit,
    modifier: Modifier = Modifier,
    label: String = androidx.compose.ui.res.stringResource(R.string.mf_touch),
) {
    val currentSensitivity by rememberUpdatedState(sensitivity)
    val currentVibrate by rememberUpdatedState(vibrate)
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF1E1E1E))
            .border(1.5.dp, Color.White.copy(alpha = 0.15f), RoundedCornerShape(16.dp))
            .pointerInput(sender) {
                val tapSlop = 12.dp.toPx()
                val scrollStep = 18.dp.toPx()
                awaitEachGesture {
                    val firstDown = awaitFirstDown(requireUnconsumed = false)
                    val downInfo = mutableMapOf<PointerId, Pair<Long, Offset>>()
                    downInfo[firstDown.id] = firstDown.uptimeMillis to firstDown.position
                    var singleId: PointerId? = firstDown.id
                    var lastSingle = firstDown.position
                    var residualX = 0f
                    var residualY = 0f
                    var singleMoved = false
                    var singleDragging = false
                    var longPressFired = false
                    var gestureHadMulti = false
                    var twoFinger = false
                    var twoFingerMoved = false
                    var lastTwo = Offset.Zero
                    var accumX = 0f
                    var accumY = 0f
                    var lastHorizontalAt = 0L
                    var gestureStartAt = firstDown.uptimeMillis
                    var finished = false
                    try {
                        while (!finished) {
                            val event = withTimeoutOrNull(40L) { awaitPointerEvent() }
                            if (event == null) {
                                if (!gestureHadMulti && !longPressFired && singleId != null && !singleMoved) {
                                    val now = SystemClock.uptimeMillis()
                                    if (now - gestureStartAt >= LONG_PRESS_MS) {
                                        longPressFired = true
                                        singleDragging = true
                                        sender.setButton(MouseEventSender.LEFT, true)
                                        currentVibrate(20)
                                    }
                                }
                                continue
                            }
                            event.changes.forEach { change ->
                                if (change.pressed && !change.previousPressed) {
                                    downInfo[change.id] = change.uptimeMillis to change.position
                                }
                            }
                            val pressed = event.changes.filter { it.pressed }
                            val downCount = pressed.size

                            if (downCount >= 2) {
                                if (!gestureHadMulti) {
                                    gestureHadMulti = true
                                    gestureStartAt = SystemClock.uptimeMillis()
                                    twoFingerMoved = false
                                }
                                if (singleDragging) {
                                    sender.setButton(MouseEventSender.LEFT, false)
                                    singleDragging = false
                                }
                                singleId = null
                                singleMoved = false
                                val average = Offset(
                                    pressed.sumOf { it.position.x.toDouble() }.toFloat() / downCount,
                                    pressed.sumOf { it.position.y.toDouble() }.toFloat() / downCount,
                                )
                                if (!twoFinger) {
                                    twoFinger = true
                                    lastTwo = average
                                    accumX = 0f
                                    accumY = 0f
                                } else {
                                    val delta = average - lastTwo
                                    lastTwo = average
                                    if (delta.getDistance() > 1.5f) twoFingerMoved = true
                                    accumY += delta.y
                                    val vSteps = (accumY / scrollStep).toInt()
                                    if (vSteps != 0) {
                                        sender.wheel(-vSteps)
                                        accumY -= vSteps * scrollStep
                                    }
                                    accumX += delta.x
                                    val hSteps = (accumX / scrollStep).toInt()
                                    if (hSteps != 0) {
                                        val now = SystemClock.uptimeMillis()
                                        if (now - lastHorizontalAt >= 40L) {
                                            sender.horizontalWheel(hSteps.coerceIn(-3, 3))
                                            lastHorizontalAt = now
                                        }
                                        accumX -= hSteps * scrollStep
                                    }
                                }
                            } else if (downCount == 1) {
                                if (twoFinger) {
                                    twoFinger = false
                                    accumX = 0f
                                    accumY = 0f
                                }
                                if (!gestureHadMulti) {
                                    val pointer = pressed[0]
                                    if (singleId != pointer.id) {
                                        singleId = pointer.id
                                        lastSingle = pointer.position
                                        residualX = 0f
                                        residualY = 0f
                                        singleMoved = false
                                        singleDragging = false
                                        longPressFired = false
                                        gestureStartAt = downInfo[pointer.id]?.first ?: pointer.uptimeMillis
                                    } else {
                                        val delta = pointer.position - lastSingle
                                        lastSingle = pointer.position
                                        val info = downInfo[pointer.id]
                                        if (!singleMoved && info != null &&
                                            (pointer.position - info.second).getDistance() > tapSlop
                                        ) {
                                            singleMoved = true
                                        }
                                        val allowMove = singleDragging || (singleMoved && !longPressFired)
                                        if (allowMove) {
                                            val dx = delta.x * currentSensitivity + residualX
                                            val dy = delta.y * currentSensitivity + residualY
                                            val ix = dx.roundToInt()
                                            val iy = dy.roundToInt()
                                            residualX = dx - ix
                                            residualY = dy - iy
                                            if (ix != 0 || iy != 0) sender.move(ix, iy)
                                        }
                                    }
                                }
                            }

                            event.changes.forEach { change ->
                                if (!finished && change.changedToUp()) {
                                    val info = downInfo.remove(change.id)
                                    val remainingPressed = event.changes.count { it.pressed }
                                    if (remainingPressed == 0) {
                                        val duration = change.uptimeMillis - gestureStartAt
                                        if (singleDragging) {
                                            sender.setButton(MouseEventSender.LEFT, false)
                                            singleDragging = false
                                        } else if (gestureHadMulti) {
                                            if (!twoFingerMoved && duration in 0..420) {
                                                sender.click(MouseEventSender.RIGHT)
                                                currentVibrate(15)
                                            }
                                        } else if (!singleMoved && !longPressFired && info != null) {
                                            val distance = (change.position - info.second).getDistance()
                                            if (duration in 0..380 && distance <= tapSlop) {
                                                sender.click(MouseEventSender.LEFT)
                                                currentVibrate(15)
                                            }
                                        }
                                        finished = true
                                    }
                                }
                            }
                        }
                    } finally {
                        if (singleDragging) sender.setButton(MouseEventSender.LEFT, false)
                        downInfo.clear()
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = Color.White.copy(alpha = 0.45f),
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            textAlign = TextAlign.Center,
        )
    }
}

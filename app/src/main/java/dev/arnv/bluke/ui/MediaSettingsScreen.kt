package dev.arnv.bluke.ui

import android.content.SharedPreferences
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.arnv.bluke.bluetooth.BluetoothKeyboardManager
import dev.arnv.bluke.bluetooth.InputOwner
import dev.arnv.bluke.media.ActionBinding
import dev.arnv.bluke.media.HostFamily
import dev.arnv.bluke.media.MediaChannel
import dev.arnv.bluke.media.ShortVideoFlavor
import dev.arnv.bluke.media.MediaAction
import dev.arnv.bluke.media.MediaActionController
import dev.arnv.bluke.media.MediaDefaults
import dev.arnv.bluke.media.MediaGroup
import dev.arnv.bluke.media.MediaProfile
import dev.arnv.bluke.media.MediaProfileConfig
import dev.arnv.bluke.media.MediaProfileJson
import dev.arnv.bluke.media.MediaProfileStore
import dev.arnv.bluke.media.MediaSendLog
import dev.arnv.bluke.media.MediaTransport
import dev.arnv.bluke.media.MediaVerification
import dev.arnv.bluke.media.mediaGestureLegend
import kotlin.math.abs
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MediaSettingsScreen(
    sharedPrefs: SharedPreferences,
    onBack: () -> Unit,
    btManager: BluetoothKeyboardManager? = null,
) {
    val store = remember(sharedPrefs) { MediaProfileStore(sharedPrefs) }
    var config by remember { mutableStateOf(store.load()) }
    fun save(newConfig: MediaProfileConfig) {
        config = store.save(newConfig)
    }
    val host = config.manualHost ?: HostFamily.OTHER
    val activeProfileId = config.activeProfileId(host)
    val activeProfile = config.profileById(activeProfileId) ?: config.activeProfile(host)
    var repairTarget by remember { mutableStateOf<MediaAction?>(null) }
    var showImportExport by remember { mutableStateOf(false) }
    var showResetAllConfirm by remember { mutableStateOf(false) }
    var showCreateScene by remember { mutableStateOf(false) }
    var renameProfile by remember { mutableStateOf<MediaProfile?>(null) }
    var deleteProfile by remember { mutableStateOf<MediaProfile?>(null) }
    var logRefresh by remember { mutableIntStateOf(0) }

    val scope = rememberCoroutineScope()
    val controller = remember(btManager) {
        btManager?.let { manager ->
            MediaActionController(
                transport = object : MediaTransport {
                    override fun sendConsumer(usageId: Int?) = manager.sendMediaConsumerUsage(usageId)
                    override fun sendKey(keyCode: Int, isPress: Boolean) = manager.sendMediaKey(keyCode, isPress)
                    override fun sendWheel(steps: Int) = manager.sendMouseReport(
                        buttons = 0,
                        x = 0,
                        y = 0,
                        wheel = steps.coerceIn(-127, 127).toByte(),
                        owner = InputOwner.MEDIA,
                    )
                    override fun sendMouseClick(isPress: Boolean) = manager.sendMouseReport(
                        buttons = if (isPress) 1 else 0,
                        x = 0,
                        y = 0,
                        wheel = 0,
                        owner = InputOwner.MEDIA,
                    )
                    override fun sendMouseDrag(dx: Int, dy: Int) = manager.sendMouseReport(
                        buttons = 1,
                        x = dx.coerceIn(-127, 127).toByte(),
                        y = dy.coerceIn(-127, 127).toByte(),
                        wheel = 0,
                        owner = InputOwner.MEDIA,
                    )
                    override fun sendMouseMove(dx: Int, dy: Int) = manager.sendMouseReport(
                        buttons = 0,
                        x = dx.coerceIn(-127, 127).toByte(),
                        y = dy.coerceIn(-127, 127).toByte(),
                        wheel = 0,
                        owner = InputOwner.MEDIA,
                    )
                    override fun releaseAll() = manager.releaseMediaInputs()
                },
                scope = scope,
                watchdogMillis = config.watchdogMillis.toLong(),
            )
        }
    }
    DisposableEffect(controller) {
        onDispose { controller?.releaseAll() }
    }
    LaunchedEffect(activeProfile, config.forceShowAll) {
        controller?.setForceShowAll(config.forceShowAll)
        controller?.setProfile(activeProfile)
    }
    LaunchedEffect(config.watchdogMillis) {
        controller?.setWatchdogMillis(config.watchdogMillis.toLong())
    }
    LaunchedEffect(config.progressHoldMs) {
        controller?.setProgressHoldMs(config.progressHoldMs)
    }

    fun selectProfile(profileId: String) {
        val updated = if (config.manualHost == null) {
            config.copy(activeProfileIdByHost = HostFamily.entries.associateWith { profileId })
        } else {
            config.withActiveProfile(host, profileId)
        }
        save(updated)
    }

    // 参数修改走 saveBindingEdit：首次改内置预设会自动生成“我的”副本，后续写入副本。
    fun editBindingParam(action: MediaAction, transform: (ActionBinding) -> ActionBinding) {
        val current = config.activeProfile(host)
        val updated = transform(current.binding(action))
        config = store.saveBindingEdit(config, current.id, action, updated)
    }

    var shortParamsExpanded by remember { mutableStateOf(false) }
    var manualSpeedLocked by remember { mutableStateOf(false) }

    val basePresets = config.profiles.filter { it.builtIn && it.category != dev.arnv.bluke.media.ProfileCategory.CUSTOM }
    val customProfiles = config.profiles.filter { !it.builtIn }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("媒体控制与手势") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SectionCard("普通用法") {
                Text(
                    "1. 在多媒体面板点顶部“编辑按键”，再点要改的按钮；按钮长按不再进入编辑。\n" +
                        "2. 点“测试发送”，再到主机确认；没反应就点“没反应，换下一个”，会自动换可试按键并再次发送。\n" +
                        "3. 有效就点“这个有效，保存”。首次修改内置预设会自动另存为“我的-原预设名”副本，内置模板不会被改。",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    "普通界面只显示大图标和中文功能名；键名只在编辑、修复和提示里显示。中间的上下左右、回车、退格、空格、退出键和触控板/滚轮是固定按键，不随预设变化；媒体动作按钮可编辑。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    "未连接主机时只能切换、编辑和修复预设，按键不会发送到主机；连接主机后生效。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            SectionCard("当前场景") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        MediaDefaults.displayName(activeProfile),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f),
                    )
                    PresetStatusChip(MediaDefaults.verificationOf(activeProfile))
                }
                val apps = MediaDefaults.applicableAppsOf(activeProfile)
                if (apps.isNotEmpty()) {
                    Text(
                        "适用软件：${apps.joinToString("、")}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    OutlinedButton(
                        onClick = { config = store.copyProfile(config, activeProfile.id) },
                        modifier = Modifier.testTag("media_settings_copy_profile"),
                    ) { Text("复制当前为我的场景") }
                    if (!activeProfile.builtIn) {
                        OutlinedButton(onClick = { renameProfile = activeProfile }) { Text("重命名") }
                        OutlinedButton(onClick = { deleteProfile = activeProfile }) { Text("删除") }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        config = store.resetProfile(config, activeProfile.id)
                    }) { Text("恢复默认") }
                    OutlinedButton(onClick = { showResetAllConfirm = true }) { Text("恢复全部默认") }
                }
            }

            val shortFlavor = MediaDefaults.shortFlavorOf(activeProfile)
            if (shortFlavor != null) {
                fun macroParamUpdate(
                    actions: List<MediaAction>,
                    horizontal: Boolean,
                    holdMs: Int? = null,
                    stepAbs: Int? = null,
                    steps: Int? = null,
                    intervalMs: Int? = null,
                ) {
                    actions.forEach { action ->
                        editBindingParam(action) { b ->
                            if (b.channel != MediaChannel.MOUSE_MACRO) b else {
                                val currentStep = if (horizontal) b.macroStepX else b.macroStepY
                                val newAbs = (stepAbs ?: abs(currentStep).coerceAtLeast(1))
                                    .coerceIn(1, 64)
                                val sign = if (currentStep >= 0) 1 else -1
                                b.copy(
                                    macroHoldMs = (holdMs ?: b.macroHoldMs)
                                        .coerceIn(MediaDefaults.MACRO_HOLD_MIN, MediaDefaults.MACRO_HOLD_MAX),
                                    macroStepX = if (horizontal) newAbs * sign else b.macroStepX,
                                    macroStepY = if (!horizontal) newAbs * sign else b.macroStepY,
                                    macroSteps = (steps ?: b.macroSteps)
                                        .coerceIn(0, MediaDefaults.MACRO_STEPS_MAX),
                                    repeatIntervalMs = (intervalMs ?: b.repeatIntervalMs)
                                        .coerceIn(MediaDefaults.MACRO_INTERVAL_MIN, MediaDefaults.MACRO_INTERVAL_MAX),
                                )
                            }
                        }
                    }
                }
                SectionCard("短视频参数") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "当前：${MediaDefaults.displayName(activeProfile)}。行程、间隔、长按阈值、方向都可调；改内置预设会自动另存为“我的”副本。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            onClick = { shortParamsExpanded = !shortParamsExpanded },
                            modifier = Modifier.testTag("short_params_toggle"),
                        ) { Text(if (shortParamsExpanded) "收起参数" else "展开参数") }
                    }
                    if (shortFlavor == ShortVideoFlavor.FANQIE) {
                        val locked = controller?.speedLocked ?: manualSpeedLocked
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                "番茄倍速本地状态：${if (locked) "已锁定" else "未锁定"}（纯 HID 无回执，可手动纠正）",
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedButton(
                                onClick = {
                                    if (controller != null) {
                                        controller.setSpeedLockedManually(!locked)
                                    } else {
                                        manualSpeedLocked = !locked
                                    }
                                },
                                modifier = Modifier.testTag("short_fanqie_lock_toggle"),
                            ) { Text(if (locked) "改为未锁" else "改为已锁") }
                        }
                    }
                    if (shortParamsExpanded) {
                        val prevB = activeProfile.binding(MediaAction.PREV)
                        val nextB = activeProfile.binding(MediaAction.NEXT)
                        Text("上/下集自动补长按宏", style = MaterialTheme.typography.titleSmall)
                        if (prevB.channel == MediaChannel.MOUSE_MACRO || nextB.channel == MediaChannel.MOUSE_MACRO) {
                            val hold = prevB.macroHoldMs
                            val step = abs(prevB.macroStepY).coerceAtLeast(1)
                            val steps = prevB.macroSteps.coerceAtLeast(1)
                            val interval = prevB.repeatIntervalMs
                            StepperRow(
                                "上/下集长按保持", "$hold 毫秒",
                                onMinus = if (hold > 0) { { macroParamUpdate(listOf(MediaAction.PREV, MediaAction.NEXT), false, holdMs = (hold - 100).coerceAtLeast(0)) } } else null,
                                onPlus = if (hold < MediaDefaults.MACRO_HOLD_MAX) { { macroParamUpdate(listOf(MediaAction.PREV, MediaAction.NEXT), false, holdMs = (hold + 100).coerceAtMost(MediaDefaults.MACRO_HOLD_MAX)) } } else null,
                            )
                            StepperRow(
                                "上/下集每步垂直位移", "$step",
                                onMinus = if (step > 1) { { macroParamUpdate(listOf(MediaAction.PREV, MediaAction.NEXT), false, stepAbs = step - 1) } } else null,
                                onPlus = if (step < 64) { { macroParamUpdate(listOf(MediaAction.PREV, MediaAction.NEXT), false, stepAbs = step + 1) } } else null,
                            )
                            StepperRow(
                                "上/下集拖动步数", "$steps 步（总行程 ${step * steps}）",
                                onMinus = if (steps > 1) { { macroParamUpdate(listOf(MediaAction.PREV, MediaAction.NEXT), false, steps = steps - 1) } } else null,
                                onPlus = if (steps < MediaDefaults.MACRO_STEPS_MAX) { { macroParamUpdate(listOf(MediaAction.PREV, MediaAction.NEXT), false, steps = steps + 1) } } else null,
                            )
                            StepperRow(
                                "上/下集拖动间隔", "$interval 毫秒",
                                onMinus = if (interval > MediaDefaults.MACRO_INTERVAL_MIN) { { macroParamUpdate(listOf(MediaAction.PREV, MediaAction.NEXT), false, intervalMs = (interval - 10).coerceAtLeast(MediaDefaults.MACRO_INTERVAL_MIN)) } } else null,
                                onPlus = if (interval < MediaDefaults.MACRO_INTERVAL_MAX) { { macroParamUpdate(listOf(MediaAction.PREV, MediaAction.NEXT), false, intervalMs = (interval + 10).coerceAtMost(MediaDefaults.MACRO_INTERVAL_MAX)) } } else null,
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    "方向：${if (prevB.macroStepY < 0) "已反向（上滑上一个/下滑下一个）" else "默认（下滑上一个/上滑下一个）"}",
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(
                                    onClick = {
                                        listOf(MediaAction.PREV, MediaAction.NEXT).forEach { action ->
                                            editBindingParam(action) { b ->
                                                if (b.channel == MediaChannel.MOUSE_MACRO) b.copy(macroStepY = -b.macroStepY) else b
                                            }
                                        }
                                    },
                                    modifier = Modifier.testTag("short_episode_reverse_btn"),
                                ) { Text("方向反转") }
                            }
                        } else {
                            Text(
                                "上下条当前不是自动补长按宏；换回鼠标宏候选后可改参数。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text("上下条滚轮", style = MaterialTheme.typography.titleSmall)
                        if (prevB.channel == MediaChannel.WHEEL || nextB.channel == MediaChannel.WHEEL) {
                            val grid = prevB.wheelGrid.coerceIn(
                                MediaDefaults.WHEEL_GRID_MIN, MediaDefaults.WHEEL_GRID_MAX,
                            )
                            val count = (abs(prevB.wheelSteps) / grid).coerceAtLeast(1)
                            val reversedWheel = prevB.wheelSteps < 0
                            val wheelInterval = prevB.repeatIntervalMs.coerceIn(
                                MediaDefaults.WHEEL_INTERVAL_MIN, MediaDefaults.WHEEL_INTERVAL_MAX,
                            )
                            fun applyWheel(newGrid: Int, newCount: Int, newInterval: Int) {
                                listOf(MediaAction.PREV, MediaAction.NEXT).forEach { action ->
                                    editBindingParam(action) { b ->
                                        if (b.channel != MediaChannel.WHEEL) b else {
                                            val sign = if (b.wheelSteps >= 0) 1 else -1
                                            b.copy(
                                                wheelGrid = newGrid.coerceIn(
                                                    MediaDefaults.WHEEL_GRID_MIN, MediaDefaults.WHEEL_GRID_MAX,
                                                ),
                                                wheelSteps = sign * newGrid.coerceIn(
                                                    MediaDefaults.WHEEL_GRID_MIN, MediaDefaults.WHEEL_GRID_MAX,
                                                ) * newCount.coerceIn(1, 20),
                                                repeatIntervalMs = newInterval.coerceIn(
                                                    MediaDefaults.WHEEL_INTERVAL_MIN, MediaDefaults.WHEEL_INTERVAL_MAX,
                                                ),
                                            )
                                        }
                                    }
                                }
                            }
                            StepperRow(
                                label = "每步格数",
                                value = "$grid 格",
                                onMinus = if (grid > MediaDefaults.WHEEL_GRID_MIN) {
                                    { applyWheel(grid - 1, count, wheelInterval) }
                                } else null,
                                onPlus = if (grid < MediaDefaults.WHEEL_GRID_MAX) {
                                    { applyWheel(grid + 1, count, wheelInterval) }
                                } else null,
                            )
                            StepperRow(
                                label = "次数（行程＝格数×次数）",
                                value = "$count 次（共 ${grid * count} 格）",
                                onMinus = if (count > 1) {
                                    { applyWheel(grid, count - 1, wheelInterval) }
                                } else null,
                                onPlus = if (count < 20) {
                                    { applyWheel(grid, count + 1, wheelInterval) }
                                } else null,
                            )
                            StepperRow(
                                label = "滚轮间隔",
                                value = "$wheelInterval 毫秒",
                                onMinus = if (wheelInterval > MediaDefaults.WHEEL_INTERVAL_MIN) {
                                    { applyWheel(grid, count, wheelInterval - 10) }
                                } else null,
                                onPlus = if (wheelInterval < MediaDefaults.WHEEL_INTERVAL_MAX) {
                                    { applyWheel(grid, count, wheelInterval + 10) }
                                } else null,
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    "方向：${if (reversedWheel) "已反向" else "默认（上滑下一个/下滑上一个）"}",
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(
                                    onClick = {
                                        listOf(MediaAction.PREV, MediaAction.NEXT).forEach { action ->
                                            editBindingParam(action) { b ->
                                                if (b.channel == MediaChannel.WHEEL) {
                                                    b.copy(wheelSteps = -b.wheelSteps)
                                                } else b
                                            }
                                        }
                                    },
                                    modifier = Modifier.testTag("short_wheel_reverse_btn"),
                                ) { Text("方向反转") }
                            }
                        } else {
                            Text(
                                "上下条当前不是滚轮绑定；调到滚轮候选后这里可改行程和方向。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (shortFlavor == ShortVideoFlavor.KUAISHOU) {
                            val seekB = activeProfile.binding(MediaAction.REWIND)
                            Text("快退/快进微调宏", style = MaterialTheme.typography.titleSmall)
                            if (seekB.channel == MediaChannel.MOUSE_MACRO) {
                                val hold = seekB.macroHoldMs
                                val step = abs(seekB.macroStepX).coerceAtLeast(1)
                                val steps = seekB.macroSteps.coerceAtLeast(1)
                                val interval = seekB.repeatIntervalMs
                                StepperRow(
                                    "长按保持", "$hold 毫秒",
                                    onMinus = if (hold > 0) { { macroParamUpdate(listOf(MediaAction.REWIND, MediaAction.FAST_FORWARD), true, holdMs = (hold - 100).coerceAtLeast(0)) } } else null,
                                    onPlus = if (hold < MediaDefaults.MACRO_HOLD_MAX) { { macroParamUpdate(listOf(MediaAction.REWIND, MediaAction.FAST_FORWARD), true, holdMs = (hold + 100).coerceAtMost(MediaDefaults.MACRO_HOLD_MAX)) } } else null,
                                )
                                StepperRow(
                                    "每步水平位移", "$step",
                                    onMinus = if (step > 1) { { macroParamUpdate(listOf(MediaAction.REWIND, MediaAction.FAST_FORWARD), true, stepAbs = step - 1) } } else null,
                                    onPlus = if (step < 64) { { macroParamUpdate(listOf(MediaAction.REWIND, MediaAction.FAST_FORWARD), true, stepAbs = step + 1) } } else null,
                                )
                                StepperRow(
                                    "拖动步数", "$steps 步",
                                    onMinus = if (steps > 1) { { macroParamUpdate(listOf(MediaAction.REWIND, MediaAction.FAST_FORWARD), true, steps = steps - 1) } } else null,
                                    onPlus = if (steps < MediaDefaults.MACRO_STEPS_MAX) { { macroParamUpdate(listOf(MediaAction.REWIND, MediaAction.FAST_FORWARD), true, steps = steps + 1) } } else null,
                                )
                                StepperRow(
                                    "拖动间隔", "$interval 毫秒",
                                    onMinus = if (interval > MediaDefaults.MACRO_INTERVAL_MIN) { { macroParamUpdate(listOf(MediaAction.REWIND, MediaAction.FAST_FORWARD), true, intervalMs = (interval - 10).coerceAtLeast(MediaDefaults.MACRO_INTERVAL_MIN)) } } else null,
                                    onPlus = if (interval < MediaDefaults.MACRO_INTERVAL_MAX) { { macroParamUpdate(listOf(MediaAction.REWIND, MediaAction.FAST_FORWARD), true, intervalMs = (interval + 10).coerceAtMost(MediaDefaults.MACRO_INTERVAL_MAX)) } } else null,
                                )
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        "方向：${if (seekB.macroStepX > 0) "已反向" else "默认（快退左移/快进右移）"}",
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.weight(1f),
                                    )
                                    TextButton(
                                        onClick = {
                                            listOf(MediaAction.REWIND, MediaAction.FAST_FORWARD).forEach { action ->
                                                editBindingParam(action) { b ->
                                                    if (b.channel == MediaChannel.MOUSE_MACRO) {
                                                        b.copy(macroStepX = -b.macroStepX)
                                                    } else b
                                                }
                                            }
                                        },
                                        modifier = Modifier.testTag("short_seek_reverse_btn"),
                                    ) { Text("方向反转") }
                                }
                            } else {
                                Text(
                                    "快退/快进当前不是鼠标宏绑定；换回鼠标宏候选后可改参数。",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Text("进度拖动自动补长按", style = MaterialTheme.typography.titleSmall)
                            val progressHold = config.progressHoldMs.coerceIn(
                                MediaDefaults.PROGRESS_HOLD_MIN, MediaDefaults.PROGRESS_HOLD_MAX,
                            )
                            StepperRow(
                                "进度补长按", "$progressHold 毫秒",
                                onMinus = if (progressHold > MediaDefaults.PROGRESS_HOLD_MIN) { { config = store.save(config.copy(progressHoldMs = (progressHold - 100).coerceAtLeast(MediaDefaults.PROGRESS_HOLD_MIN))) } } else null,
                                onPlus = if (progressHold < MediaDefaults.PROGRESS_HOLD_MAX) { { config = store.save(config.copy(progressHoldMs = (progressHold + 100).coerceAtMost(MediaDefaults.PROGRESS_HOLD_MAX))) } } else null,
                            )
                            val speedB = activeProfile.binding(MediaAction.SPEED)
                            Text("倍速（长按持续，松开停止，不锁定）", style = MaterialTheme.typography.titleSmall)
                            if (speedB.channel == MediaChannel.MOUSE_MACRO) {
                                val hold = speedB.macroHoldMs
                                val step = abs(speedB.macroStepY).coerceAtLeast(1)
                                val steps = speedB.macroSteps.coerceAtLeast(1)
                                val interval = speedB.repeatIntervalMs
                                StepperRow(
                                    "长按保持", "$hold 毫秒",
                                    onMinus = if (hold > 0) { { macroParamUpdate(listOf(MediaAction.SPEED), false, holdMs = (hold - 100).coerceAtLeast(0)) } } else null,
                                    onPlus = if (hold < MediaDefaults.MACRO_HOLD_MAX) { { macroParamUpdate(listOf(MediaAction.SPEED), false, holdMs = (hold + 100).coerceAtMost(MediaDefaults.MACRO_HOLD_MAX)) } } else null,
                                )
                                StepperRow(
                                    "每步垂直位移", "$step",
                                    onMinus = if (step > 1) { { macroParamUpdate(listOf(MediaAction.SPEED), false, stepAbs = step - 1) } } else null,
                                    onPlus = if (step < 64) { { macroParamUpdate(listOf(MediaAction.SPEED), false, stepAbs = step + 1) } } else null,
                                )
                                StepperRow(
                                    "拖动步数", "$steps 步（总行程 ${step * steps}）",
                                    onMinus = if (steps > 1) { { macroParamUpdate(listOf(MediaAction.SPEED), false, steps = steps - 1) } } else null,
                                    onPlus = if (steps < MediaDefaults.MACRO_STEPS_MAX) { { macroParamUpdate(listOf(MediaAction.SPEED), false, steps = steps + 1) } } else null,
                                )
                                StepperRow(
                                    "拖动间隔", "$interval 毫秒",
                                    onMinus = if (interval > MediaDefaults.MACRO_INTERVAL_MIN) { { macroParamUpdate(listOf(MediaAction.SPEED), false, intervalMs = (interval - 10).coerceAtLeast(MediaDefaults.MACRO_INTERVAL_MIN)) } } else null,
                                    onPlus = if (interval < MediaDefaults.MACRO_INTERVAL_MAX) { { macroParamUpdate(listOf(MediaAction.SPEED), false, intervalMs = (interval + 10).coerceAtMost(MediaDefaults.MACRO_INTERVAL_MAX)) } } else null,
                                )
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        "方向：${if (speedB.macroStepY > 0) "已反向（下滑）" else "默认（上滑）"}",
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.weight(1f),
                                    )
                                    TextButton(
                                        onClick = {
                                            editBindingParam(MediaAction.SPEED) { b ->
                                                if (b.channel == MediaChannel.MOUSE_MACRO) b.copy(macroStepY = -b.macroStepY) else b
                                            }
                                        },
                                        modifier = Modifier.testTag("short_speed_reverse_btn"),
                                    ) { Text("方向反转") }
                                }
                            } else {
                                Text(
                                    "倍速当前不是鼠标宏绑定；换回鼠标宏候选后可改参数。",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        } else {
                            val tempB = activeProfile.binding(MediaAction.TEMP_SPEED)
                            Text("临时2倍速（自动补长按后轻滑）", style = MaterialTheme.typography.titleSmall)
                            if (tempB.channel == MediaChannel.MOUSE_MACRO) {
                                val hold = tempB.macroHoldMs
                                StepperRow(
                                    "按住时长", "$hold 毫秒",
                                    onMinus = if (hold > 0) { { editBindingParam(MediaAction.TEMP_SPEED) { b -> if (b.channel == MediaChannel.MOUSE_MACRO) b.copy(macroHoldMs = (hold - 100).coerceAtLeast(0)) else b } } } else null,
                                    onPlus = if (hold < MediaDefaults.MACRO_HOLD_MAX) { { editBindingParam(MediaAction.TEMP_SPEED) { b -> if (b.channel == MediaChannel.MOUSE_MACRO) b.copy(macroHoldMs = (hold + 100).coerceAtMost(MediaDefaults.MACRO_HOLD_MAX)) else b } } } else null,
                                )
                            } else {
                                Text(
                                    "临时2倍速当前不是鼠标宏绑定。",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            val lockB = activeProfile.binding(MediaAction.LOCK_SPEED)
                            Text("锁定/取消倍速拖动宏", style = MaterialTheme.typography.titleSmall)
                            if (lockB.channel == MediaChannel.MOUSE_MACRO) {
                                val hold = lockB.macroHoldMs
                                val step = abs(lockB.macroStepY).coerceAtLeast(1)
                                val steps = lockB.macroSteps.coerceAtLeast(1)
                                val interval = lockB.repeatIntervalMs
                                StepperRow(
                                    "长按保持", "$hold 毫秒",
                                    onMinus = if (hold > 0) { { macroParamUpdate(listOf(MediaAction.LOCK_SPEED, MediaAction.CANCEL_SPEED), false, holdMs = (hold - 100).coerceAtLeast(0)) } } else null,
                                    onPlus = if (hold < MediaDefaults.MACRO_HOLD_MAX) { { macroParamUpdate(listOf(MediaAction.LOCK_SPEED, MediaAction.CANCEL_SPEED), false, holdMs = (hold + 100).coerceAtMost(MediaDefaults.MACRO_HOLD_MAX)) } } else null,
                                )
                                StepperRow(
                                    "每步垂直位移", "$step",
                                    onMinus = if (step > 1) { { macroParamUpdate(listOf(MediaAction.LOCK_SPEED, MediaAction.CANCEL_SPEED), false, stepAbs = step - 1) } } else null,
                                    onPlus = if (step < 64) { { macroParamUpdate(listOf(MediaAction.LOCK_SPEED, MediaAction.CANCEL_SPEED), false, stepAbs = step + 1) } } else null,
                                )
                                StepperRow(
                                    "拖动步数", "$steps 步（总行程 ${step * steps}）",
                                    onMinus = if (steps > 1) { { macroParamUpdate(listOf(MediaAction.LOCK_SPEED, MediaAction.CANCEL_SPEED), false, steps = steps - 1) } } else null,
                                    onPlus = if (steps < MediaDefaults.MACRO_STEPS_MAX) { { macroParamUpdate(listOf(MediaAction.LOCK_SPEED, MediaAction.CANCEL_SPEED), false, steps = steps + 1) } } else null,
                                )
                                StepperRow(
                                    "拖动间隔", "$interval 毫秒",
                                    onMinus = if (interval > MediaDefaults.MACRO_INTERVAL_MIN) { { macroParamUpdate(listOf(MediaAction.LOCK_SPEED, MediaAction.CANCEL_SPEED), false, intervalMs = (interval - 10).coerceAtLeast(MediaDefaults.MACRO_INTERVAL_MIN)) } } else null,
                                    onPlus = if (interval < MediaDefaults.MACRO_INTERVAL_MAX) { { macroParamUpdate(listOf(MediaAction.LOCK_SPEED, MediaAction.CANCEL_SPEED), false, intervalMs = (interval + 10).coerceAtMost(MediaDefaults.MACRO_INTERVAL_MAX)) } } else null,
                                )
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        "方向：${if (lockB.macroStepY > 0) "已反向（上滑取消/下滑锁定）" else "默认（上滑锁定/下滑取消）"}",
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.weight(1f),
                                    )
                                    TextButton(
                                        onClick = {
                                            listOf(MediaAction.LOCK_SPEED, MediaAction.CANCEL_SPEED).forEach { action ->
                                                editBindingParam(action) { b ->
                                                    if (b.channel == MediaChannel.MOUSE_MACRO) b.copy(macroStepY = -b.macroStepY) else b
                                                }
                                            }
                                        },
                                        modifier = Modifier.testTag("short_fanqie_reverse_btn"),
                                    ) { Text("方向反转") }
                                }
                            } else {
                                Text(
                                    "锁定/取消倍速当前不是鼠标宏绑定。",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Text("长按阈值", style = MaterialTheme.typography.titleSmall)
                        val threshold = config.longPressThresholdMs.coerceIn(
                            MediaDefaults.LONG_PRESS_THRESHOLD_MIN, MediaDefaults.LONG_PRESS_THRESHOLD_MAX,
                        )
                        StepperRow(
                            "长按多久算长按", "$threshold 毫秒",
                            onMinus = if (threshold > MediaDefaults.LONG_PRESS_THRESHOLD_MIN) {
                                { config = store.save(config.copy(longPressThresholdMs = (threshold - 50).coerceAtLeast(MediaDefaults.LONG_PRESS_THRESHOLD_MIN))) }
                            } else null,
                            onPlus = if (threshold < MediaDefaults.LONG_PRESS_THRESHOLD_MAX) {
                                { config = store.save(config.copy(longPressThresholdMs = (threshold + 50).coerceAtMost(MediaDefaults.LONG_PRESS_THRESHOLD_MAX))) }
                            } else null,
                        )
                        Text("盲操切集（大的方形滑块）", style = MaterialTheme.typography.titleSmall)
                        val blindHold = config.blindHoldMs.coerceIn(
                            MediaDefaults.AUTO_LONG_PRESS_MIN, MediaDefaults.AUTO_LONG_PRESS_MAX,
                        )
                        StepperRow(
                            "盲操补长按", "$blindHold 毫秒",
                            onMinus = if (blindHold > MediaDefaults.AUTO_LONG_PRESS_MIN) { { config = store.save(config.copy(blindHoldMs = (blindHold - 100).coerceAtLeast(MediaDefaults.AUTO_LONG_PRESS_MIN))) } } else null,
                            onPlus = if (blindHold < MediaDefaults.AUTO_LONG_PRESS_MAX) { { config = store.save(config.copy(blindHoldMs = (blindHold + 100).coerceAtMost(MediaDefaults.AUTO_LONG_PRESS_MAX))) } } else null,
                        )
                        val blindTravel = config.blindSwipeTravelUnits.coerceIn(
                            MediaDefaults.BLIND_SWIPE_TRAVEL_MIN, MediaDefaults.BLIND_SWIPE_TRAVEL_MAX,
                        )
                        StepperRow(
                            "盲操相对行程", "$blindTravel（相对单位）",
                            onMinus = if (blindTravel > MediaDefaults.BLIND_SWIPE_TRAVEL_MIN) { { config = store.save(config.copy(blindSwipeTravelUnits = (blindTravel - 8).coerceAtLeast(MediaDefaults.BLIND_SWIPE_TRAVEL_MIN))) } } else null,
                            onPlus = if (blindTravel < MediaDefaults.BLIND_SWIPE_TRAVEL_MAX) { { config = store.save(config.copy(blindSwipeTravelUnits = (blindTravel + 8).coerceAtMost(MediaDefaults.BLIND_SWIPE_TRAVEL_MAX))) } } else null,
                        )
                        val blindVelocity = config.blindSwipeMinVelocityDpPerSec.coerceIn(
                            MediaDefaults.BLIND_SWIPE_VELOCITY_MIN, MediaDefaults.BLIND_SWIPE_VELOCITY_MAX,
                        )
                        StepperRow(
                            "盲操速度阈值", "$blindVelocity dp/秒（为主）",
                            onMinus = if (blindVelocity > MediaDefaults.BLIND_SWIPE_VELOCITY_MIN) { { config = store.save(config.copy(blindSwipeMinVelocityDpPerSec = (blindVelocity - 50).coerceAtLeast(MediaDefaults.BLIND_SWIPE_VELOCITY_MIN))) } } else null,
                            onPlus = if (blindVelocity < MediaDefaults.BLIND_SWIPE_VELOCITY_MAX) { { config = store.save(config.copy(blindSwipeMinVelocityDpPerSec = (blindVelocity + 50).coerceAtMost(MediaDefaults.BLIND_SWIPE_VELOCITY_MAX))) } } else null,
                        )
                        val blindDistance = config.blindSwipeMinDistanceDp.coerceIn(
                            MediaDefaults.BLIND_SWIPE_DISTANCE_MIN, MediaDefaults.BLIND_SWIPE_DISTANCE_MAX,
                        )
                        StepperRow(
                            "盲操辅助行程", "$blindDistance dp（为辅）",
                            onMinus = if (blindDistance > MediaDefaults.BLIND_SWIPE_DISTANCE_MIN) { { config = store.save(config.copy(blindSwipeMinDistanceDp = (blindDistance - 4).coerceAtLeast(MediaDefaults.BLIND_SWIPE_DISTANCE_MIN))) } } else null,
                            onPlus = if (blindDistance < MediaDefaults.BLIND_SWIPE_DISTANCE_MAX) { { config = store.save(config.copy(blindSwipeMinDistanceDp = (blindDistance + 4).coerceAtMost(MediaDefaults.BLIND_SWIPE_DISTANCE_MAX))) } } else null,
                        )
                        Text(
                            "鼠标点击/鼠标宏都是未验证候选：先切触控板/多功能鼠标模式，并把主机指针放到视频画面内再操作。宏结束后会反向发送相对位移尝试把鼠标归位（待确认）；纯 HID 无法读回主机进度、倍速和锁定状态。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            SectionCard("按行为类型选择的预设") {
                Text(
                    "预设按行为类型收敛；品牌名只作为“适用软件”说明，不再拆成独立模板。带“未验证”或“低置信”的预设请先用“测试发送”确认。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                basePresets.forEach { profile ->
                    PresetCard(
                        profile = profile,
                        selected = profile.id == activeProfile.id,
                        onClick = { selectProfile(profile.id) },
                    )
                }
            }

            SectionCard("我的自定义覆盖（场景 / 站点）") {
                Text(
                    "每个自定义场景只覆盖个别动作，不改内置模板。可以从基础模板复制，也可以从空白开始；支持重命名、删除和恢复默认。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (customProfiles.isEmpty()) {
                    Text("还没有自定义场景。", style = MaterialTheme.typography.bodySmall)
                }
                customProfiles.forEach { profile ->
                    PresetCard(
                        profile = profile,
                        selected = profile.id == activeProfile.id,
                        onClick = { selectProfile(profile.id) },
                    )
                }
                Button(
                    onClick = { showCreateScene = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("media_settings_new_scene"),
                ) { Text("新建我的场景") }
            }

            SectionCard("动作列表（点“修改”换可试按键并测试）") {
                val category = MediaDefaults.presetCategory(activeProfile)
                Text(
                    "当前场景：${MediaDefaults.displayName(activeProfile)} · ${MediaDefaults.verificationOf(activeProfile).label}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                MediaGroup.entries.forEach { group ->
                    // 场景能力矩阵之外的动作在设置页也不显示、不可绑定。
                    val groupActions = group.actions.filter {
                        MediaDefaults.isActionSupported(it, activeProfile)
                    }
                    if (groupActions.isEmpty()) return@forEach
                    val groupBound = groupActions.any { activeProfile.binding(it).isBound }
                    Text(
                        "${group.label}${if (!groupBound) "（本预设未使用）" else ""}",
                        style = MaterialTheme.typography.titleSmall,
                        color = if (groupBound) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                    )
                    groupActions.forEach { action ->
                        val binding = activeProfile.binding(action)
                        val label = MediaDefaults.actionLabel(action, activeProfile)
                        val keyName = MediaDefaults.bindingDisplayName(action, binding)
                        val candidateCount = MediaDefaults.candidatesFor(action, activeProfile).size
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(label, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    "当前按键：$keyName",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (binding.isBound) MaterialTheme.colorScheme.onSurface
                                    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                )
                                if (binding.isBound &&
                                    (binding.channel == MediaChannel.MOUSE_CLICK || binding.channel == MediaChannel.MOUSE_MACRO)
                                ) {
                                    Text(
                                        "需先把主机指针放到视频画面内（触控板/鼠标模式）",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                                if (action == MediaAction.BRIGHTNESS_UP || action == MediaAction.BRIGHTNESS_DOWN) {
                                    Text(
                                        if (category == dev.arnv.bluke.media.ProfileCategory.SHORT_VIDEO) {
                                            "走系统亮度键（描述符已声明）；主机不接受时请换触控板或主机侧亮度调节"
                                        } else {
                                            "走系统亮度键；主机不接受时请换其他按键"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                } else if (action == MediaAction.SPEED &&
                                    MediaDefaults.shortFlavorOf(activeProfile) == ShortVideoFlavor.KUAISHOU
                                ) {
                                    Text(
                                        "倍速：长按即持续倍速、松开停止（不锁定）；需触控板/鼠标模式、指针在视频画面内，未经真机验证",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                } else if (action == MediaAction.CANCEL_SPEED) {
                                    Text(
                                        "仅已锁定时按；未锁定时按钮禁用；可手动改本地“已锁/未锁”，不代表主机真实状态",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                } else if (binding.isBound) {
                                    Text(
                                        "可试按键：$candidateCount 个",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            TextButton(onClick = { repairTarget = action }) {
                                Text("修改")
                            }
                        }
                    }
                    Spacer(Modifier.height(2.dp))
                }
                if (category == dev.arnv.bluke.media.ProfileCategory.CUSTOM) {
                    Text(
                        "提示：空白场景的所有动作默认未绑定；点“修改”选择可试按键并保存即可。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            SectionCard("全屏媒体手势") {
                SwitchRow(
                    title = "全屏媒体手势",
                    subtitle = "只在多媒体界面生效；关闭后不挂手势监听，不拦截触摸。按钮在按钮层处理，手势只在空白区生效；未绑定的手势忽略并双短震。",
                    checked = config.gestureEnabled,
                    onCheckedChange = { save(config.copy(gestureEnabled = it)) },
                )
                Text(
                    "手势灵敏度：${"%.2f".format(config.gestureSensitivity)}（越高越容易触发滑动）",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Slider(
                    value = config.gestureSensitivity,
                    onValueChange = { save(config.copy(gestureSensitivity = it)) },
                    valueRange = 0.3f..3f,
                    steps = 26,
                )
                Text(
                    "按当前预设显示：${mediaGestureLegend(activeProfile)}\n" +
                        "安全区读取系统真实手势/导航边距；系统未返回时用 48dp 兜底；横竖屏、折叠屏、挖孔屏会重新计算。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            SectionCard("高级设置（一般不需要）") {
                SwitchRow(
                    title = "强制显示全部媒体键 / 强制发送",
                    subtitle = "调试兜底：未绑定的动作也用默认键发送并显示。平时请保持关闭。",
                    checked = config.forceShowAll,
                    onCheckedChange = { save(config.copy(forceShowAll = it)) },
                )
                Text(
                    "防卡键自动释放：${config.watchdogMillis / 1000} 秒（3-15 秒可调）",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Slider(
                    value = (config.watchdogMillis / 1000f).coerceIn(3f, 15f),
                    onValueChange = {
                        save(config.copy(watchdogMillis = (it.roundToInt() * 1000)))
                    },
                    valueRange = 3f..15f,
                    steps = 11,
                )
                Text(
                    "主机类型（按设备名粗切，可手动覆盖）",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    "当前：${config.manualHost?.label ?: "自动（未知时按通用）"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = config.manualHost == null,
                        onClick = { save(config.copy(manualHost = null)) },
                        label = { Text("自动") },
                    )
                    HostFamily.entries.forEach { family ->
                        FilterChip(
                            selected = config.manualHost == family,
                            onClick = { save(config.copy(manualHost = family)) },
                            label = { Text(family.label) },
                        )
                    }
                }
                Text(
                    "键盘协议是单向无回执，无法自动探测主机前台软件或网站；只能按设备名粗切或手动选择。不会在后台自动检测或自动回退。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            SectionCard("配置管理") {
                OutlinedButton(onClick = { showImportExport = true }) { Text("导出 / 导入配置") }
                Text(
                    "导入会校验配置版本、发送方式、按键和系统媒体键；无效配置不会写入。旧版配置自动迁移：旧品牌预设收敛为行为类型预设，旧自定义配置保留为“我的”场景。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            SectionCard("发送日志（仅调试，不含输入文本）") {
                val lines = remember(logRefresh) { MediaSendLog.snapshot() }
                if (lines.isEmpty()) {
                    Text("暂无发送记录。", style = MaterialTheme.typography.bodySmall)
                } else {
                    Text(
                        lines.takeLast(16).joinToString("\n"),
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = Color(0xFF90A4AE),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { logRefresh++ }) { Text("刷新") }
                    TextButton(onClick = { MediaSendLog.clear(); logRefresh++ }) { Text("清空") }
                }
            }

            SectionCard("诚实边界") {
                Text(
                    "· 键盘协议无回执，读不到播放状态、进度、歌名，也读不到真实音量值；播放/暂停只发送切换指令，震动只表示指令已发出。\n" +
                        "· 系统媒体音量键控制的是系统总音量；多播放器并存时，媒体键可能被主机系统路由到其他播放器。\n" +
                        "· 亮度键走现有描述符已声明的系统亮度用途；如果主机不接受，界面不会在后台自动改发其他按键，请手动测试并换按键。\n" +
                        "· 网页视频需先在主机点击视频画面或页面获取焦点；可可影视脚本只匹配 kkys04.com，换域名需改脚本。\n" +
                        "· iPad 若把 F9键至F12键当成系统媒体键，可到 iPad 设置→通用→键盘→实体键盘开启“使用 F1、F2 等键作为标准功能键”，或换候选键。\n" +
                        "· 无法自动识别前台软件或网站；后台或锁屏手势不可用。\n" +
                        "· 崩溃或强杀无法补发释放；看门狗只在进程存活时生效。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    repairTarget?.let { action ->
        MediaRepairDialog(
            action = action,
            profile = activeProfile,
            currentBinding = activeProfile.binding(action),
            onDismiss = { repairTarget = null },
            onTest = { binding -> controller?.testBinding(action, binding, "设置测试") ?: false },
            onSave = { binding ->
                config = store.saveBindingEdit(config, activeProfile.id, action, binding)
                repairTarget = null
            },
            onRestoreDefault = {
                config = store.restoreBinding(config, activeProfile.id, action)
                repairTarget = null
            },
        )
    }

    if (showCreateScene) {
        CreateSceneDialog(
            basePresets = basePresets,
            onDismiss = { showCreateScene = false },
            onConfirm = { name, baseId, fromBlank ->
                config = store.createCustomProfile(config, name, baseId, fromBlank)
                showCreateScene = false
            },
        )
    }

    if (showImportExport) {
        ImportExportDialog(
            config = config,
            onDismiss = { showImportExport = false },
            onImported = { imported ->
                config = store.save(imported)
                showImportExport = false
            },
        )
    }

    if (showResetAllConfirm) {
        AlertDialog(
            onDismissRequest = { showResetAllConfirm = false },
            title = { Text("恢复全部默认？") },
            text = { Text("会重置所有预设、我的自定义场景、主机选择、手势设置、防卡键时间和强制开关。") },
            confirmButton = {
                Button(onClick = {
                    config = store.resetAll()
                    showResetAllConfirm = false
                }) { Text("恢复") }
            },
            dismissButton = { TextButton(onClick = { showResetAllConfirm = false }) { Text("取消") } },
        )
    }

    renameProfile?.let { profile ->
        NameDialog(
            title = "重命名我的场景",
            initial = profile.name,
            onDismiss = { renameProfile = null },
            onConfirm = { name ->
                config = store.renameProfile(config, profile.id, name)
                renameProfile = null
            },
        )
    }

    deleteProfile?.let { profile ->
        AlertDialog(
            onDismissRequest = { deleteProfile = null },
            title = { Text("删除“${profile.name}”？") },
            text = { Text("只会删除这个自定义场景，内置基础预设不受影响。") },
            confirmButton = {
                Button(onClick = {
                    config = store.deleteProfile(config, profile.id)
                    deleteProfile = null
                }) { Text("删除") }
            },
            dismissButton = { TextButton(onClick = { deleteProfile = null }) { Text("取消") } },
        )
    }
}

@Composable
private fun PresetStatusChip(status: MediaVerification) {
    val (container, content) = when (status) {
        MediaVerification.VERIFIED -> Color(0xFF1F5F3F) to Color(0xFFD8F5E3)
        MediaVerification.UNVERIFIED -> Color(0xFF5B4316) to Color(0xFFFFE3B0)
        MediaVerification.LOW_CONFIDENCE -> Color(0xFF454B55) to Color(0xFFE3E8F0)
    }
    Surface(shape = RoundedCornerShape(6.dp), color = container) {
        Text(
            status.label,
            color = content,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
        )
    }
}

@Composable
private fun PresetCard(
    profile: MediaProfile,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val status = MediaDefaults.verificationOf(profile)
    val apps = MediaDefaults.applicableAppsOf(profile)
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        colors = androidx.compose.material3.CardDefaults.cardColors(
            containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer
            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        ),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    (if (selected) "● " else "○ ") + MediaDefaults.displayName(profile),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                PresetStatusChip(status)
            }
            if (apps.isNotEmpty()) {
                Text(
                    "适用软件：${apps.joinToString("、")}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                "分类：${profile.category.label}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun StepperRow(
    label: String,
    value: String,
    onMinus: (() -> Unit)?,
    onPlus: (() -> Unit)?,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.weight(1f),
        )
        OutlinedButton(
            onClick = { onMinus?.invoke() },
            enabled = onMinus != null,
            contentPadding = PaddingValues(0.dp),
            modifier = Modifier.width(40.dp).height(32.dp).testTag("step_minus_$label"),
        ) { Text("−") }
        Text(
            value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 6.dp),
        )
        OutlinedButton(
            onClick = { onPlus?.invoke() },
            enabled = onPlus != null,
            contentPadding = PaddingValues(0.dp),
            modifier = Modifier.width(40.dp).height(32.dp).testTag("step_plus_$label"),
        ) { Text("+") }
    }
}

@Composable
private fun SectionCard(title: String, content: @Composable () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun CreateSceneDialog(
    basePresets: List<MediaProfile>,
    onDismiss: () -> Unit,
    onConfirm: (name: String, baseProfileId: String?, fromBlank: Boolean) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var baseId by remember { mutableStateOf<String?>(MediaDefaults.WEB_ID) }
    var fromBlank by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("新建我的场景") },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("场景名称（例如：可可备用、某网站）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("从哪个基础模板复制？", style = MaterialTheme.typography.bodySmall)
                FilterChip(
                    selected = fromBlank,
                    onClick = {
                        fromBlank = true
                        baseId = null
                    },
                    label = { Text("从空白开始") },
                )
                basePresets.forEach { preset ->
                    FilterChip(
                        selected = !fromBlank && baseId == preset.id,
                        onClick = {
                            fromBlank = false
                            baseId = preset.id
                        },
                        label = { Text("复制：${MediaDefaults.displayName(preset)}（${MediaDefaults.verificationOf(preset).label}）") },
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(name, baseId, fromBlank) },
                enabled = name.isNotBlank() && (fromBlank || baseId != null),
            ) { Text("新建") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@Composable
private fun NameDialog(
    title: String,
    initial: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var name by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("名称") },
                singleLine = true,
            )
        },
        confirmButton = {
            Button(
                onClick = { if (name.isNotBlank()) onConfirm(name.trim()) },
                enabled = name.isNotBlank(),
            ) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@Composable
private fun ImportExportDialog(
    config: MediaProfileConfig,
    onDismiss: () -> Unit,
    onImported: (MediaProfileConfig) -> Unit,
) {
    val clipboard = LocalClipboardManager.current
    var text by remember { mutableStateOf(MediaProfileJson.encode(config)) }
    var message by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("导出 / 导入配置（版本 ${MediaProfileJson.SCHEMA_VERSION}）") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 220.dp),
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        clipboard.setText(AnnotatedString(text))
                        message = "已复制到剪贴板"
                    }) { Text("复制") }
                    Button(onClick = {
                        MediaProfileJson.decode(text)
                            .onSuccess { onImported(it) }
                            .onFailure { message = "导入失败：${it.message}" }
                    }) { Text("导入并保存") }
                }
                message?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("关闭") } },
    )
}

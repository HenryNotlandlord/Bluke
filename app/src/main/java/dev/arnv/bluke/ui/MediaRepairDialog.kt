package dev.arnv.bluke.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.arnv.bluke.media.ActionBinding
import dev.arnv.bluke.media.MediaAction
import dev.arnv.bluke.media.MediaDefaults
import dev.arnv.bluke.media.MediaProfile

private val RepairCardColor: Color
    @Composable get() = LocalMediaPalette.current.dialogCard
private val RepairTextColor: Color
    @Composable get() = LocalMediaPalette.current.content
private val RepairMutedColor: Color
    @Composable get() = LocalMediaPalette.current.muted
private val RepairBoxColor: Color
    @Composable get() = LocalMediaPalette.current.toolButton
private val RepairPrimaryLight: Color
    @Composable get() = LocalMediaPalette.current.content
private val RepairPrimaryDarkText = Color(0xFF11161D)
private val RepairSaveLight: Color
    @Composable get() = if (LocalMediaPalette.current.isGray) Color(0xFFCFE3D6) else Color(0xFFC9E8D4)
private val RepairSaveDarkText = Color(0xFF0F2A1B)
private val RepairNeutral: Color
    @Composable get() = LocalMediaPalette.current.fixedButton
private val RepairFeedbackColor: Color
    @Composable get() = LocalMediaPalette.current.switchOn
private val RepairAccentLink: Color
    @Composable get() = LocalMediaPalette.current.accent

/**
 * 普通用户的按键修复弹窗：紧凑的深色卡片，主要内容一屏看完，信息多时只在提示区滚动。
 * 只显示中文功能名和中文键名；不显示通道、键码或英文按键名。
 * “没反应，换下一个”自动切到下一个可试按键并立即测试；“这个有效，保存”才写入配置。
 */
@Composable
internal fun MediaRepairDialog(
    action: MediaAction,
    profile: MediaProfile,
    currentBinding: ActionBinding,
    onDismiss: () -> Unit,
    onTest: (ActionBinding) -> Boolean,
    onSave: (ActionBinding) -> Unit,
    onRestoreDefault: () -> Unit,
) {
    val candidates = remember(profile.id, action, profile.bindings) {
        MediaDefaults.candidatesFor(action, profile).ifEmpty { listOf(currentBinding) }
    }
    var index by remember(profile.id, action, currentBinding) {
        mutableIntStateOf(MediaDefaults.candidateIndex(action, profile, currentBinding).coerceIn(0, (candidates.size - 1).coerceAtLeast(0)))
    }
    var feedback by remember(profile.id, action) { mutableStateOf<String?>(null) }
    var feedbackIsGood by remember(profile.id, action) { mutableStateOf(true) }
    var reversed by remember(profile.id, action, currentBinding, index) { mutableStateOf(false) }
    val baseCandidate = candidates.getOrElse(index) { currentBinding }
    val candidate = if (reversed) MediaDefaults.reversedBinding(baseCandidate) ?: baseCandidate else baseCandidate
    val canReverse = MediaDefaults.reversedBinding(candidate) != null
    val label = MediaDefaults.actionLabel(action, profile)
    val savedKeyName = MediaDefaults.bindingDisplayName(action, currentBinding)
    val candidateName = MediaDefaults.bindingDisplayName(action, candidate)

    fun sendTest(binding: ActionBinding) {
        val sent = runCatching { onTest(binding) }.getOrDefault(false)
        feedbackIsGood = sent
        feedback = if (sent) {
            "已发送，请在主机确认；没反应就换下一个"
        } else {
            "未发送：当前没有连接主机，或该按键不可用。"
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        val maxHeight = (LocalConfiguration.current.screenHeightDp.dp - 32.dp).coerceAtLeast(200.dp)
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = RepairCardColor,
            contentColor = RepairTextColor,
            tonalElevation = 0.dp,
            shadowElevation = 10.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .testTag("media_repair_dialog"),
        ) {
            Column(
                modifier = Modifier
                    .heightIn(max = maxHeight)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "修复按键",
                        color = RepairTextColor,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = onDismiss,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        modifier = Modifier.height(30.dp),
                    ) {
                        Text("关闭", color = RepairAccentLink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        "功能：$label",
                        color = RepairTextColor,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        "当前按键：$savedKeyName",
                        color = RepairMutedColor,
                        fontSize = 12.sp,
                    )
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = RepairBoxColor,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        "可试按键 ${index + 1}/${candidates.size}：$candidateName",
                        color = RepairTextColor,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    )
                }
                feedback?.let { message ->
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (feedbackIsGood) RepairFeedbackColor else Color(0xFF5A3A12),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            message,
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                    }
                }
                if (canReverse) {
                    OutlinedButton(
                        onClick = {
                            reversed = !reversed
                            val next = if (reversed) {
                                MediaDefaults.reversedBinding(baseCandidate) ?: baseCandidate
                            } else {
                                baseCandidate
                            }
                            sendTest(next)
                        },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(36.dp)
                            .testTag("media_repair_reverse_btn"),
                        border = BorderStroke(1.dp, Color(0xFF6B7888)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = RepairTextColor),
                    ) {
                        Text(
                            if (reversed) "方向反转：已反向（点此切回）" else "方向反转：反了？点此反向并测试",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
                Button(
                    onClick = { sendTest(candidate) },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(40.dp)
                        .testTag("media_repair_test_btn"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = RepairPrimaryLight,
                        contentColor = RepairPrimaryDarkText,
                    ),
                ) {
                    Text("测试发送", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
                Button(
                    onClick = {
                        if (candidates.size > 1) {
                            index = (index + 1) % candidates.size
                            sendTest(candidates[index])
                        }
                    },
                    enabled = candidates.size > 1,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(40.dp)
                        .testTag("media_repair_next_btn"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = RepairNeutral,
                        contentColor = Color.White,
                        disabledContainerColor = RepairBoxColor,
                        disabledContentColor = Color(0xFF7E8797),
                    ),
                ) {
                    Text("没反应，换下一个", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
                Button(
                    onClick = { onSave(candidate) },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(40.dp)
                        .testTag("media_repair_save_btn"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = RepairSaveLight,
                        contentColor = RepairSaveDarkText,
                    ),
                ) {
                    Text("这个有效，保存", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = onRestoreDefault,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(36.dp),
                    border = BorderStroke(1.dp, Color(0xFF6B7888)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = RepairTextColor),
                ) {
                    Text("恢复默认", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
                // 说明文字较多时只在这个小区域内滚动，不把按钮挤出屏幕。
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 54.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    Text(
                        repairHintText(action, profile, candidate),
                        color = RepairMutedColor,
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                    )
                }
            }
        }
    }
}

private fun repairHintText(action: MediaAction, profile: MediaProfile, candidate: ActionBinding): String {
    val category = MediaDefaults.presetCategory(profile)
    val flavor = MediaDefaults.shortFlavorOf(profile)
    val shortVideo = category == dev.arnv.bluke.media.ProfileCategory.SHORT_VIDEO
    val mouseClick = candidate.channel == dev.arnv.bluke.media.MediaChannel.MOUSE_CLICK
    val mouseMacro = candidate.channel == dev.arnv.bluke.media.MediaChannel.MOUSE_MACRO
    val mouseTip = when {
        mouseMacro -> when (action) {
            MediaAction.TEMP_SPEED ->
                "鼠标宏：请先切到触控板/多功能鼠标模式，并把主机指针放到视频画面内；左键保持不拖动后释放（未经真机验证）。"
            MediaAction.LOCK_SPEED ->
                "鼠标宏：请先切到触控板/多功能鼠标模式，并把主机指针放到视频画面内；左键保持→上拖→释放（未经真机验证）。"
            MediaAction.CANCEL_SPEED ->
                "鼠标宏：仅已锁定时按；请先把主机指针放到视频画面内；左键保持→下拖→释放（未经真机验证）。"
            MediaAction.REWIND ->
                "鼠标宏：请先切触控板/鼠标模式并把主机指针放到视频画面内；左键保持→向左水平拖动→释放（未经真机验证）。"
            MediaAction.FAST_FORWARD ->
                "鼠标宏：请先切触控板/鼠标模式并把主机指针放到视频画面内；左键保持→向右水平拖动→释放（未经真机验证）。"
            MediaAction.SPEED ->
                "鼠标宏：请先切触控板/鼠标模式并把主机指针放到视频画面内；左键保持→垂直拖动→释放（未经真机验证）。"
            else -> "鼠标宏：请先切到触控板/多功能鼠标模式，并把主机指针放到视频画面内。"
        }
        mouseClick -> when (action) {
            MediaAction.PLAY_PAUSE ->
                "鼠标左键：请先切到触控板/多功能鼠标模式，并把主机指针放到视频画面中心再点。"
            MediaAction.SPEED ->
                "鼠标左键：请先切到触控板/多功能鼠标模式，并把主机指针放到倍速菜单按钮上再点。"
            MediaAction.REWIND ->
                "鼠标左键：屏幕左侧点击（未经真机验证），请先切触控板/鼠标模式并把主机的指针放到画面左侧再点。"
            MediaAction.FAST_FORWARD ->
                "鼠标左键：屏幕右侧点击（未经真机验证），请先切触控板/鼠标模式并把主机的指针放到画面右侧再点。"
            else ->
                "鼠标左键：请先切到触控板/多功能鼠标模式，并把主机指针放到目标位置再点。"
        }
        else -> ""
    }
    if (shortVideo) {
        val specific = when (action) {
            MediaAction.PLAY_PAUSE ->
                "播放/暂停：默认鼠标左键点画面中心（需先切触控板/鼠标模式），候选有空格键、系统播放/暂停键、F9键、K键；"
            MediaAction.PREV, MediaAction.NEXT ->
                "上/下一条：默认滚轮长行程连续小步，一次点击/滑动会连续发多个小步报告后整条翻页，抬手停止；" +
                    "方向不对可直接点“方向反转”或换反向滚轮候选，还可试上/下一页键、方向键、系统上/下一曲键；"
            MediaAction.REWIND, MediaAction.FAST_FORWARD -> if (flavor == dev.arnv.bluke.media.ShortVideoFlavor.KUAISHOU) {
                "快退/快进：默认鼠标宏微调（左键保持→短水平拖动→释放），可连点累计；指针必须先放到视频画面内，" +
                    "也可用面板进度滑块；全部未经真机验证；候选含反向宏、侧边点击、方向键按住/连发/单次、系统快退/快进键（描述符已声明）。"
            } else {
                "快退/快进：番茄型短剧不做快进快退滑块，也未默认绑定（未经真机验证）；可在设置里自行测试候选。"
            }
            MediaAction.SPEED -> if (flavor == dev.arnv.bluke.media.ShortVideoFlavor.KUAISHOU) {
                "倍速：默认长按后上下滑的鼠标宏（左键保持→垂直拖动→释放），需触控板/鼠标模式和指针在视频画面内，" +
                    "未经真机验证；F6键只是弱候选。"
            } else {
                "倍速：番茄型使用下面三个倍速宏动作，不使用快手的进度宏。"
            }
            MediaAction.TEMP_SPEED ->
                "临时2倍速：长按鼠标宏候选（左键保持不拖动后释放），需触控板/鼠标模式和指针在视频画面内，未经真机验证；"
            MediaAction.LOCK_SPEED ->
                "锁定倍速：长按上滑鼠标宏候选（左键保持→上拖→释放），需触控板/鼠标模式和指针在视频画面内；" +
                    "发送后本地记为已锁，未经真机验证；"
            MediaAction.CANCEL_SPEED ->
                "取消倍速：仅已锁定时按；长按下滑鼠标宏候选（左键保持→下拖→释放），需触控板/鼠标模式和指针在视频画面内；" +
                    "未锁定时按钮禁用，可手动改本地已锁/未锁；未经真机验证；"
            MediaAction.BRIGHTNESS_UP, MediaAction.BRIGHTNESS_DOWN ->
                "亮度：现有描述符已声明系统亮度键，会直接发送；主机不接受时请换触控板或主机侧亮度调节，不要盲发；"
            MediaAction.VOL_UP, MediaAction.VOL_DOWN, MediaAction.MUTE ->
                "音量±/静音走系统媒体键；"
            else -> ""
        }
        return mouseTip + specific +
            "没反应就点“没反应，换下一个”，有效后点“这个有效，保存”。" +
            "若全部按键都无效，该App可能不支持外部键，请切触控板/多功能鼠标模式点击画面暂停或选集。"
    }
    val brightness = action == MediaAction.BRIGHTNESS_UP || action == MediaAction.BRIGHTNESS_DOWN
    val brightnessTip = if (brightness) {
        "亮度加/亮度减走系统亮度键；如果主机没有反应，说明主机不接受亮度键，可向主机确认或换其他按键。"
    } else {
        ""
    }
    return brightnessTip + mouseTip +
        "若全部按键都无效：先在主机点击视频画面或页面获取焦点；" +
        "iPad 可到“设置→通用→键盘→实体键盘”开启“使用 F1、F2 等键作为标准功能键”；" +
        "也可能是该软件不支持，或网页脚本没有监听这个按键。"
}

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
    val candidate = candidates.getOrElse(index) { currentBinding }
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
    val shortVideo = MediaDefaults.presetCategory(profile) == dev.arnv.bluke.media.ProfileCategory.SHORT_VIDEO
    val mouseTip = if (candidate.channel == dev.arnv.bluke.media.MediaChannel.MOUSE_CLICK) {
        "鼠标左键：请先切到触控板/多功能鼠标模式，并把主机的指针放到视频画面中心再点。"
    } else {
        ""
    }
    if (shortVideo) {
        return mouseTip +
            "短视频：上下条优先试下一页/上一页键，其次滚轮、方向键、系统下一曲/上一曲键；" +
            "播放/暂停优先试系统播放/暂停键，其次空格键、鼠标左键、F9键、K键；" +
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

package dev.arnv.bluke.media

import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.CopyOnWriteArrayList

/** 调试用发送日志：时间、来源、当前预设、动作、报告编号、键码/用途、修饰位图。不含输入文本。 */
object MediaSendLog {
    private const val MAX_LINES = 80
    private val lines = CopyOnWriteArrayList<String>()

    fun add(line: String) {
        val now = runCatching { SystemClock.elapsedRealtime() }
            .getOrElse { System.nanoTime() / 1_000_000L }
        lines.add("t=$now $line")
        while (lines.size > MAX_LINES) {
            lines.removeAt(0)
        }
    }

    fun snapshot(): List<String> = lines.toList()

    fun clear() {
        lines.clear()
    }
}

/** 底层发送接口。媒体层只释放自己归属的按键与系统媒体键，不碰键盘/鼠标按键。 */
interface MediaTransport {
    /** 发送一个系统媒体键用途，或 null 释放（仅释放媒体归属的）。 */
    fun sendConsumer(usageId: Int?)

    /** 直接发送报告编号 1 的键盘键码（不走快捷键翻译器），归属媒体。 */
    fun sendKey(keyCode: Int, isPress: Boolean)

    /** 发送鼠标滚轮步数（报告编号 2）；负数为向下/下一条，正数为向上/上一条。 */
    fun sendWheel(steps: Int) {}

    /** 鼠标左键按下/松开（报告编号 2），归属媒体。 */
    fun sendMouseClick(isPress: Boolean) {}

    /** 按住左键时的鼠标相对移动（报告编号 2，左键位保持按下）。 */
    fun sendMouseDrag(dx: Int, dy: Int) {}

    /** 松开左键后的鼠标相对移动（报告编号 2，按钮位为 0），用于宏结束后的鼠标归位补偿。 */
    fun sendMouseMove(dx: Int, dy: Int) {}

    /** 只释放归属为媒体的按键、修饰键和系统媒体键。 */
    fun releaseAll()
}

/**
 * 媒体动作执行器。
 * - 不做运行时探测，不做自动失败回退；候选切换只由用户操作触发。
 * - HOLD_NATIVE 与 PULSE_REPEAT 互斥；新动作前先释放旧动作。
 * - COMBO 顺序：修饰键按下 → 主键按下/保持或脉冲 → 主键释放 → 修饰键释放；异常时释放已按部分。
 * - 看门狗默认 5 秒（可调 3-15 秒），超时只释放媒体归属输入。
 */
class MediaActionController(
    private val transport: MediaTransport,
    private val scope: CoroutineScope,
    watchdogMillis: Long = DEFAULT_WATCHDOG_MILLIS,
    private val gestureHoldMillis: Long = DEFAULT_GESTURE_HOLD_MILLIS,
    private val pulseDownMillis: Long = DEFAULT_PULSE_DOWN_MILLIS,
    private val tapHoldMillis: Long = DEFAULT_TAP_HOLD_MILLIS,
    private val onLog: (String) -> Unit = {},
) {
    private val minimumTapHoldMillis: Long = tapHoldMillis.coerceIn(20L, 120L)
    private data class Active(
        val action: MediaAction,
        val binding: ActionBinding,
        val generation: Long,
        val keyDown: Boolean = false,
        val modifiersDown: List<Int> = emptyList(),
        val progressDrag: Boolean = false,
    )

    private var profile: MediaProfile = MediaDefaults.defaultProfiles().first()
    private var forceShowAll: Boolean = false
    private var watchdogMillis: Long = watchdogMillis.coerceIn(
        MediaDefaults.WATCHDOG_MIN_MILLIS.toLong(), MediaDefaults.WATCHDOG_MAX_MILLIS.toLong(),
    )
    private var generation: Long = 0L
    private var active: Active? = null
    private var repeatJob: Job? = null
    private var watchdogJob: Job? = null
    private var autoStopJob: Job? = null
    private var wheelJob: Job? = null
    private var wheelSent: Int = 0
    private var wheelMinimum: Int = 0
    private var wheelReleasePending: Boolean = false
    private var wheelReleaseLog: Boolean = false
    private var macroJob: Job? = null
    private var progressResidual: Float = 0f
    private var progressHolding: Boolean = false
    private var progressPendingX: Float = 0f
    private var progressPendingY: Float = 0f
    private var progressHoldMs: Long = MediaDefaults.PROGRESS_HOLD_DEFAULT.toLong()
    /** 当前鼠标宏/进度拖动已发送的相对位移总量，用于结束后反向补偿归位。 */
    private var mouseMovedX: Int = 0
    private var mouseMovedY: Int = 0

    /** 番茄型短剧的本地“已锁定倍速”标记；纯 HID 无回执，不代表主机真实状态。 */
    var speedLocked: Boolean by mutableStateOf(false)
        private set

    fun setSpeedLockedManually(locked: Boolean) {
        speedLocked = locked
    }

    fun clearSpeedLock() {
        speedLocked = false
    }

    /** 设置进度拖动自动补长按时长（毫秒），0 表示不补长按。 */
    fun setProgressHoldMs(millis: Int) {
        progressHoldMs = millis.coerceIn(
            MediaDefaults.PROGRESS_HOLD_MIN, MediaDefaults.PROGRESS_HOLD_MAX,
        ).toLong()
    }

    fun setProfile(newProfile: MediaProfile) {
        releaseAll()
        clearSpeedLock()
        profile = newProfile
    }

    fun setForceShowAll(enabled: Boolean) {
        if (forceShowAll == enabled) return
        forceShowAll = enabled
        releaseAll()
    }

    fun setWatchdogMillis(millis: Long) {
        watchdogMillis = millis.coerceIn(
            MediaDefaults.WATCHDOG_MIN_MILLIS.toLong(), MediaDefaults.WATCHDOG_MAX_MILLIS.toLong(),
        )
    }

    fun currentProfile(): MediaProfile = profile

    fun canSend(action: MediaAction): Boolean =
        MediaDefaults.effectiveBinding(action, profile, forceShowAll) != null

    /** 按下按钮/硬件键开始动作。返回 false 表示当前预设未绑定或无效，且没有发任何东西。 */
    fun onActionDown(action: MediaAction, source: String = "按钮"): Boolean {
        releaseActive(force = true)
        val binding = MediaDefaults.effectiveBinding(action, profile, forceShowAll) ?: return false
        return startAction(action, binding, source)
    }

    /**
     * 松开按钮结束当前动作，只释放当前动作按下的部分。
     * 单击类绑定（按键/鼠标左键）由短按时长定时释放，保证主机看到完整的按下→释放间隔。
     * 滚轮长行程抬手停止连续发送；已发小步不足一轮时补满一轮再停。
     */
    fun onActionUp(action: MediaAction) {
        val current = active ?: return
        if (current.action != action) return
        if (current.binding.channel == MediaChannel.MOUSE_MACRO) {
            // 持续宏（快手倍速）松开即停止；有界宏自行完成“补长按→滑动→松开”。
            if (current.binding.macroContinuous || current.progressDrag) releaseActive(force = true)
            return
        }
        if (isMinimumHoldChannel(current.binding.channel)) return
        releaseActive(force = false)
    }

    private fun isMinimumHoldChannel(channel: MediaChannel): Boolean =
        channel == MediaChannel.KEY_TAP || channel == MediaChannel.MOUSE_CLICK

    /**
     * 手势动作：按键/鼠标左键为一次带最小时长的点击；滚轮发一次；系统媒体键/按住/连发按时长自动释放。
     * 未绑定或不支持的动作不发送并返回 false（手势层据此轻提示并双短震）。
     */
    fun onGestureAction(
        action: MediaAction,
        source: String = "手势",
        holdOverrideMs: Int? = null,
        travelOverrideUnits: Int? = null,
    ): Boolean {
        releaseActive(force = true)
        val resolved = MediaDefaults.effectiveBinding(action, profile, forceShowAll) ?: return false
        val binding = if (resolved.channel == MediaChannel.MOUSE_MACRO) {
            applyGestureOverrides(action, resolved, holdOverrideMs, travelOverrideUnits)
        } else {
            resolved
        }
        if (!startAction(action, binding, source)) return false
        if (binding.channel == MediaChannel.WHEEL || binding.channel == MediaChannel.MOUSE_MACRO ||
            isMinimumHoldChannel(binding.channel)
        ) return true
        val gen = generation
        val hold = if (binding.channel == MediaChannel.CONSUMER) {
            CONSUMER_GESTURE_HOLD_MILLIS
        } else {
            gestureHoldMillis
        }
        autoStopJob?.cancel()
        autoStopJob = scope.launch {
            delay(hold)
            if (gen == generation) releaseActive(force = true, logRelease = false)
        }
        return true
    }

    /**
     * 手势抬手：滚轮长行程立即停止连续发送；若已发小步不足一轮，补满一轮后停止。
     * 其余手势通道保持原有定时收尾，不在这里提前松开。
     */
    fun onGestureEnd(action: MediaAction? = null) {
        val current = active ?: return
        if (action != null && current.action != action) return
        if (current.binding.channel == MediaChannel.MOUSE_MACRO) {
            // 持续宏（快手倍速）抬手即停；有界宏（自动补长按→滑动→松开）由自己收尾。
            if (current.binding.macroContinuous || current.progressDrag) {
                releaseActive(force = true, logRelease = false)
            }
            return
        }
        if (current.binding.channel != MediaChannel.WHEEL) return
        releaseActive(force = false, logRelease = false)
    }

    /** 盲操/长按手势覆盖：统一补长按；上下集可覆盖为可调相对行程竖向滑动。 */
    private fun applyGestureOverrides(
        action: MediaAction,
        binding: ActionBinding,
        holdOverrideMs: Int?,
        travelOverrideUnits: Int?,
    ): ActionBinding {
        val hold = holdOverrideMs?.coerceIn(MediaDefaults.MACRO_HOLD_MIN, MediaDefaults.MACRO_HOLD_MAX)
        val travelAction = action == MediaAction.PREV || action == MediaAction.NEXT
        if (travelOverrideUnits != null && travelAction) {
            val sign = if (action == MediaAction.PREV) 1 else -1
            val travel = travelOverrideUnits.coerceIn(1, 127)
            return binding.copy(
                macroHoldMs = hold ?: binding.macroHoldMs,
                macroStepX = 0,
                macroStepY = sign * travel,
                macroSteps = 1,
                macroContinuous = false,
            )
        }
        return if (hold != null) binding.copy(macroHoldMs = hold) else binding
    }

    /**
     * 手势取消或多指时收尾：点击类让它按最短时长自然收尾；
     * 滚轮长行程补满一轮后停止（滑出边缘也不算“只动一点”）；其余立即释放，避免卡键。
     */
    fun onGestureCancelled() {
        val current = active ?: return
        if (current.binding.channel == MediaChannel.WHEEL) {
            releaseActive(force = false, logRelease = false)
            return
        }
        // 鼠标点击/鼠标宏在多指、滑出边界、取消时立即补发左键释放，避免卡键。
        if (current.binding.channel == MediaChannel.MOUSE_CLICK ||
            current.binding.channel == MediaChannel.MOUSE_MACRO
        ) {
            releaseActive(force = true)
            return
        }
        if (isMinimumHoldChannel(current.binding.channel)) return
        releaseActive(force = true)
    }

    /**
     * 修复弹窗里的“测试发送”：按传入候选绑定发一次，不写入配置。
     * 与保存后的发送走同一条底层路径。
     */
    fun testBinding(action: MediaAction, binding: ActionBinding, source: String = "测试"): Boolean {
        releaseActive(force = true)
        if (!binding.isBound) return false
        if (MediaDefaults.validateBinding(binding, profile) != null) return false
        if (!startAction(action, binding, source, allowUnlockedCancel = true)) return false
        if (binding.channel == MediaChannel.WHEEL) {
            // 一次测试发送一整轮长行程：连续发满最少小步后自动停止。
            releaseActive(force = false, logRelease = false)
            return true
        }
        if (binding.channel == MediaChannel.MOUSE_MACRO) return true
        if (isMinimumHoldChannel(binding.channel)) return true
        val gen = generation
        autoStopJob?.cancel()
        autoStopJob = scope.launch {
            delay(if (binding.channel == MediaChannel.CONSUMER) CONSUMER_GESTURE_HOLD_MILLIS else TEST_HOLD_MILLIS)
            if (gen == generation) releaseActive(force = true, logRelease = false)
        }
        return true
    }

    /** 用当前已保存绑定测试发送一次。 */
    fun testCurrent(action: MediaAction, source: String = "测试"): Boolean {
        val binding = MediaDefaults.effectiveBinding(action, profile, forceShowAll) ?: return false
        return testBinding(action, binding, source)
    }

    /** 释放当前动作按下的部分；任何时刻都可安全调用。 */
    fun releaseActive() {
        releaseActive(force = true)
    }

    private fun releaseActive(force: Boolean, logRelease: Boolean = true) {
        autoStopJob?.cancel()
        autoStopJob = null
        repeatJob?.cancel()
        repeatJob = null
        watchdogJob?.cancel()
        watchdogJob = null
        macroJob?.cancel()
        macroJob = null
        progressResidual = 0f
        progressHolding = false
        progressPendingX = 0f
        progressPendingY = 0f
        val current = active
        if (current != null && current.binding.channel == MediaChannel.WHEEL) {
            if (!force && wheelSent < wheelMinimum) {
                // 一次点击/一次滑动至少发满一轮长行程，避免只动一点；
                // 抬手后不再继续加量，发满这一轮就停。
                wheelReleasePending = true
                wheelReleaseLog = logRelease
                return
            }
            wheelJob?.cancel()
            wheelJob = null
            wheelReleasePending = false
        }
        active = null
        generation++
        if (current == null) return
        emitReleases(current)
        if (logRelease) logRelease(current)
    }

    private fun emitReleases(current: Active) {
        val binding = current.binding
        when (binding.channel) {
            MediaChannel.CONSUMER -> transport.sendConsumer(null)
            MediaChannel.HOLD_NATIVE -> binding.keyCode?.let { transport.sendKey(it, false) }
            MediaChannel.PULSE_REPEAT -> binding.keyCode?.let { transport.sendKey(it, false) }
            MediaChannel.COMBO -> {
                binding.keyCode?.let { transport.sendKey(it, false) }
                current.modifiersDown.asReversed().forEach { transport.sendKey(it, false) }
            }
            MediaChannel.KEY_TAP -> binding.keyCode?.let { transport.sendKey(it, false) }
            MediaChannel.MOUSE_CLICK -> transport.sendMouseClick(false)
            MediaChannel.MOUSE_MACRO -> {
                transport.sendMouseClick(false)
                sendMouseReturn()
            }
            MediaChannel.WHEEL, MediaChannel.UNBOUND -> Unit
        }
    }

    /** 把当前动作期间发出的鼠标相对位移反向补回（待确认：纯 HID 无法读回指针真实位置）。 */
    private fun sendMouseReturn() {
        val movedX = mouseMovedX
        val movedY = mouseMovedY
        mouseMovedX = 0
        mouseMovedY = 0
        if (movedX == 0 && movedY == 0) return
        var remainX = -movedX
        var remainY = -movedY
        var guard = 0
        while ((remainX != 0 || remainY != 0) && guard < 64) {
            guard++
            val chunkX = remainX.coerceIn(-127, 127)
            val chunkY = remainY.coerceIn(-127, 127)
            transport.sendMouseMove(chunkX, chunkY)
            remainX -= chunkX
            remainY -= chunkY
        }
        MediaSendLog.add(
            "来源=归位 预设=${profile.name} 动作=鼠标归位 报告2 反向补偿X=${-movedX} Y=${-movedY}（待确认）",
        )
    }

    /** 只释放媒体层归属的按键、修饰键与系统媒体键；不触发全局释放。 */
    fun releaseAll() {
        releaseActive(force = true, logRelease = false)
        autoStopJob?.cancel()
        autoStopJob = null
        macroJob?.cancel()
        macroJob = null
        progressResidual = 0f
        progressHolding = false
        progressPendingX = 0f
        progressPendingY = 0f
        mouseMovedX = 0
        mouseMovedY = 0
        generation++
        transport.releaseAll()
        onLog("RELEASE_ALL")
        MediaSendLog.add("RELEASE_ALL")
    }

    /**
     * 进度滑块：按下立即按住左键，先自动补长按 [holdMs]（默认取设置），补满后再按手指位移拖动。
     * 手指在补长按期间的位移先累计，补满后统一发送；松手立即补发左键释放并做鼠标归位补偿。
     */
    fun startProgressDrag(source: String = "滑块", holdMs: Int? = null): Boolean {
        releaseActive(force = true)
        val gen = ++generation
        mouseMovedX = 0
        mouseMovedY = 0
        progressResidual = 0f
        progressPendingX = 0f
        progressPendingY = 0f
        val hold = (holdMs ?: progressHoldMs.toInt()).coerceIn(
            MediaDefaults.PROGRESS_HOLD_MIN, MediaDefaults.PROGRESS_HOLD_MAX,
        ).toLong()
        progressHolding = hold > 0L
        transport.sendMouseClick(true)
        val binding = ActionBinding(channel = MediaChannel.MOUSE_MACRO, macroHoldMs = hold.toInt())
        active = Active(
            action = MediaAction.FAST_FORWARD,
            binding = binding,
            generation = gen,
            keyDown = true,
            progressDrag = true,
        )
        MediaSendLog.add(
            "来源=$source 预设=${profile.name} 动作=progress_drag 方式=mouse_macro 报告2 " +
                "鼠标左键按下（立即保持）自动补长按=${hold}毫秒",
        )
        if (hold > 0L) {
            macroJob?.cancel()
            macroJob = scope.launch {
                delay(hold)
                if (gen == generation && active?.progressDrag == true) {
                    progressHolding = false
                    flushProgressPending()
                }
            }
        }
        startWatchdog(gen)
        return true
    }

    /** 进度滑块：按手指左右相对位移发送鼠标水平移动（正数向右/快进，负数向左/快退）。 */
    fun progressDragBy(dxDp: Float, dyDp: Float = 0f) {
        val current = active ?: return
        if (!current.progressDrag) return
        val unitsX = dxDp * MediaDefaults.SLIDER_UNITS_PER_DP
        if (progressHolding) {
            progressPendingX += unitsX
            progressPendingY += dyDp
            return
        }
        sendProgressUnits(unitsX, dyDp)
    }

    private fun flushProgressPending() {
        val pendingX = progressPendingX
        val pendingY = progressPendingY
        progressPendingX = 0f
        progressPendingY = 0f
        if (pendingX != 0f || pendingY != 0f) sendProgressUnits(pendingX, pendingY)
    }

    private fun sendProgressUnits(unitsX: Float, unitsY: Float) {
        progressResidual += unitsX
        val dx = kotlin.math.round(progressResidual).toInt()
        if (dx != 0) {
            progressResidual -= dx
            var remaining = dx
            while (remaining != 0) {
                val chunk = remaining.coerceIn(-127, 127)
                transport.sendMouseDrag(chunk, 0)
                mouseMovedX += chunk
                MediaSendLog.add("来源=滑块 预设=${profile.name} 动作=progress_drag 方式=mouse_macro 报告2 水平移动=$chunk")
                remaining -= chunk
            }
        }
        val dy = kotlin.math.round(unitsY).toInt()
        if (dy != 0) {
            val chunk = dy.coerceIn(-127, 127)
            transport.sendMouseDrag(0, chunk)
            mouseMovedY += chunk
            MediaSendLog.add("来源=滑块 预设=${profile.name} 动作=progress_drag 方式=mouse_macro 报告2 垂直移动=$chunk")
        }
    }

    /** 进度滑块：松手立即补发左键释放，并把拖动期间发出的位移反向补回（待确认）。 */
    fun endProgressDrag() {
        val current = active ?: return
        if (!current.progressDrag) return
        releaseActive(force = true)
    }

    private fun startAction(
        action: MediaAction,
        binding: ActionBinding,
        source: String,
        allowUnlockedCancel: Boolean = false,
    ): Boolean {
        val gen = ++generation
        when (binding.channel) {
            MediaChannel.UNBOUND -> return false
            MediaChannel.CONSUMER -> {
                val usage = binding.consumerUsage ?: return false
                transport.sendConsumer(usage)
                active = Active(action, binding, gen)
                log(action, binding, "用途=0x${usage.toString(16).uppercase()}", source)
                startWatchdog(gen)
            }
            MediaChannel.KEY_TAP -> {
                val key = binding.keyCode ?: return false
                // 先按下，至少保持一段短时长再释放，避免 0ms 连发被主机合并或丢弃。
                transport.sendKey(key, true)
                active = Active(action, binding, gen, keyDown = true)
                log(action, binding, "键码=0x${key.toString(16).uppercase()} 短按保持=${minimumTapHoldMillis}毫秒", source)
                scheduleMinimumRelease(gen)
                startWatchdog(gen)
            }
            MediaChannel.MOUSE_CLICK -> {
                transport.sendMouseClick(true)
                active = Active(action, binding, gen, keyDown = true)
                log(action, binding, "鼠标左键 短按保持=${minimumTapHoldMillis}毫秒", source)
                scheduleMinimumRelease(gen)
                startWatchdog(gen)
            }
            MediaChannel.MOUSE_MACRO -> {
                if (action == MediaAction.CANCEL_SPEED && !speedLocked && !allowUnlockedCancel) return false
                if (action == MediaAction.LOCK_SPEED) speedLocked = true
                if (action == MediaAction.CANCEL_SPEED) speedLocked = false
                mouseMovedX = 0
                mouseMovedY = 0
                transport.sendMouseClick(true)
                active = Active(action, binding, gen, keyDown = true)
                log(
                    action, binding,
                    "鼠标左键按下自动补长按=${binding.macroHoldMs}毫秒 拖动步数=${binding.macroSteps} " +
                        "每步X=${binding.macroStepX} Y=${binding.macroStepY} 间隔=${binding.repeatIntervalMs}毫秒 " +
                        "持续=${binding.macroContinuous}",
                    source,
                )
                startMacroLoop(gen, action, binding, source)
                startWatchdog(gen)
            }
            MediaChannel.WHEEL -> {
                val steps = binding.wheelSteps
                if (steps == 0) return false
                val grid = binding.wheelGrid.coerceIn(
                    MediaDefaults.WHEEL_GRID_MIN, MediaDefaults.WHEEL_GRID_MAX,
                )
                val total = kotlin.math.abs(steps)
                val step = (if (steps > 0) 1 else -1) * grid
                val count = (total / grid).coerceAtLeast(1)
                val interval = binding.repeatIntervalMs.coerceIn(
                    MediaDefaults.WHEEL_INTERVAL_MIN, MediaDefaults.WHEEL_INTERVAL_MAX,
                ).toLong()
                wheelSent = 0
                wheelMinimum = count
                wheelReleasePending = false
                wheelReleaseLog = false
                active = Active(action, binding, gen)
                log(
                    action, binding,
                    "滚轮步数=$steps 每步格数=$grid 次数=$count 小步值=$step 最少=${count}步 间隔=${interval}毫秒",
                    source,
                )
                startWheelLoop(gen, action, binding, step, count, interval, source)
                startWatchdog(gen)
            }
            MediaChannel.HOLD_NATIVE -> {
                val key = binding.keyCode ?: return false
                transport.sendKey(key, true)
                active = Active(action, binding, gen, keyDown = true)
                log(action, binding, "键码=0x${key.toString(16).uppercase()} 按住", source)
                startWatchdog(gen)
            }
            MediaChannel.PULSE_REPEAT -> {
                val key = binding.keyCode ?: return false
                active = Active(action, binding, gen)
                log(
                    action, binding,
                    "键码=0x${key.toString(16).uppercase()} 连发间隔=${binding.repeatIntervalMs}毫秒",
                    source,
                )
                startPulseLoop(gen, key, binding.repeatIntervalMs)
                startWatchdog(gen)
            }
            MediaChannel.COMBO -> {
                val key = binding.keyCode ?: return false
                val mods = binding.modifiers.distinct()
                val pressedMods = mutableListOf<Int>()
                var keyDown = false
                try {
                    mods.forEach {
                        transport.sendKey(it, true)
                        pressedMods += it
                    }
                    if (binding.comboPulse) {
                        active = Active(action, binding, gen, modifiersDown = mods)
                        log(
                            action, binding,
                            "键码=0x${key.toString(16).uppercase()} 组合连发间隔=${binding.repeatIntervalMs}毫秒",
                            source,
                        )
                        startPulseLoop(gen, key, binding.repeatIntervalMs)
                    } else {
                        transport.sendKey(key, true)
                        keyDown = true
                        active = Active(action, binding, gen, keyDown = true, modifiersDown = mods)
                        log(action, binding, "键码=0x${key.toString(16).uppercase()} 组合按住", source)
                    }
                    startWatchdog(gen)
                } catch (t: Throwable) {
                    runCatching { if (keyDown) transport.sendKey(key, false) }
                    pressedMods.asReversed().forEach { runCatching { transport.sendKey(it, false) } }
                    active = null
                    MediaSendLog.add("${action.id} 组合发送异常 已释放 ${t.javaClass.simpleName}")
                    return false
                }
            }
        }
        return true
    }

    private fun scheduleMinimumRelease(gen: Long) {
        autoStopJob?.cancel()
        autoStopJob = scope.launch {
            delay(minimumTapHoldMillis)
            if (gen == generation) releaseActive(force = true, logRelease = false)
        }
    }

    /**
     * 滚轮长行程：每次只发一个小步报告（±1），按间隔连续发送，模拟真实滚轮滑过较长距离。
     * 按住/持续滑动时继续发送；抬手后若不足最少步数就补满一轮再停，达到后立即停。
     */
    /**
     * 鼠标宏：左键已按下 → 保持 macroHoldMs → 连续 macroSteps 次相对移动 → 释放左键。
     * 全程有界；取消/多指/切后台/断连/切场景时 releaseActive 会立即补发左键释放。
     */
    private fun startMacroLoop(
        gen: Long,
        action: MediaAction,
        binding: ActionBinding,
        source: String,
    ) {
        macroJob?.cancel()
        macroJob = scope.launch {
            val hold = binding.macroHoldMs.coerceIn(
                MediaDefaults.MACRO_HOLD_MIN, MediaDefaults.MACRO_HOLD_MAX,
            ).toLong()
            if (hold > 0) delay(hold)
            if (!isActive || gen != generation) return@launch
            val interval = binding.repeatIntervalMs.coerceIn(
                MediaDefaults.MACRO_INTERVAL_MIN, MediaDefaults.MACRO_INTERVAL_MAX,
            ).toLong()
            val steps = binding.macroSteps.coerceIn(0, MediaDefaults.MACRO_STEPS_MAX)
            val stepX = binding.macroStepX.coerceIn(-127, 127)
            val stepY = binding.macroStepY.coerceIn(-127, 127)
            if (steps > 0 && (stepX != 0 || stepY != 0)) {
                for (i in 1..steps) {
                    if (!isActive || gen != generation) return@launch
                    transport.sendMouseDrag(stepX, stepY)
                    mouseMovedX += stepX
                    mouseMovedY += stepY
                    MediaSendLog.add(
                        "来源=$source 预设=${profile.name} 动作=${action.id} 方式=mouse_macro 报告2 " +
                            "鼠标宏拖动步=$i 每步X=$stepX Y=$stepY 间隔=${interval}毫秒",
                    )
                    if (i < steps) delay(interval)
                }
            }
            // 持续宏（快手倍速）保持左键按下，等松开/取消时统一释放并补偿归位。
            if (binding.macroContinuous) return@launch
            if (gen == generation) finishMacroRelease(gen)
        }
    }

    private fun finishMacroRelease(gen: Long) {
        if (gen != generation) return
        val current = active ?: return
        active = null
        generation++
        macroJob = null
        watchdogJob?.cancel()
        watchdogJob = null
        transport.sendMouseClick(false)
        sendMouseReturn()
        logRelease(current)
    }

    private fun startWheelLoop(
        gen: Long,
        action: MediaAction,
        binding: ActionBinding,
        step: Int,
        minimum: Int,
        interval: Long,
        source: String,
    ) {
        wheelJob?.cancel()
        wheelJob = scope.launch {
            var sent = 0
            while (isActive && gen == generation) {
                transport.sendWheel(step)
                sent++
                wheelSent = sent
                MediaSendLog.add(
                    "来源=$source 预设=${profile.name} 动作=${action.id} 方式=wheel 报告2 " +
                        "滚轮小步=$sent 步值=$step 最少=${minimum}步 间隔=${interval}毫秒 修饰位图=0x00",
                )
                if (sent >= wheelMinimum && wheelReleasePending) {
                    finishWheelRelease(gen)
                    break
                }
                delay(interval)
            }
        }
    }

    private fun finishWheelRelease(gen: Long) {
        if (gen != generation) return
        val current = active ?: return
        active = null
        generation++
        wheelJob = null
        wheelReleasePending = false
        if (wheelReleaseLog) logRelease(current)
    }

    private fun startWatchdog(gen: Long) {
        watchdogJob?.cancel()
        watchdogJob = scope.launch {
            delay(watchdogMillis)
            if (gen == generation) {
                MediaSendLog.add("WATCHDOG 自动释放媒体按键")
                onLog("WATCHDOG 自动释放媒体按键")
                releaseAll()
            }
        }
    }

    private fun startPulseLoop(gen: Long, keyCode: Int, intervalMs: Int) {
        repeatJob?.cancel()
        val interval = intervalMs.coerceIn(
            MediaDefaults.PULSE_INTERVAL_MIN, MediaDefaults.PULSE_INTERVAL_MAX,
        ).toLong()
        val downMillis = pulseDownMillis.coerceAtMost(interval / 2).coerceAtLeast(1L)
        repeatJob = scope.launch {
            while (isActive && gen == generation) {
                transport.sendKey(keyCode, true)
                delay(downMillis)
                transport.sendKey(keyCode, false)
                if (!isActive || gen != generation) break
                delay((interval - downMillis).coerceAtLeast(1L))
            }
        }
    }

    private fun log(action: MediaAction, binding: ActionBinding, detail: String, source: String) {
        val report = when (binding.channel) {
            MediaChannel.CONSUMER -> "报告4"
            MediaChannel.WHEEL, MediaChannel.MOUSE_CLICK, MediaChannel.MOUSE_MACRO -> "报告2"
            else -> "报告1"
        }
        val bitmap = if (binding.channel == MediaChannel.COMBO) {
            MediaDefaults.modifierBitmap(binding.modifiers)
        } else {
            0
        }
        val line = "来源=$source 预设=${profile.name} 动作=${action.id} 方式=${binding.channel.id} " +
            "$report $detail 修饰位图=0x${bitmap.toString(16).uppercase().padStart(2, '0')}"
        onLog(line)
        MediaSendLog.add(line)
    }

    private fun logRelease(current: Active) {
        val line = "来源=释放 预设=${profile.name} 动作=${current.action.id} 方式=${current.binding.channel.id} 已松开"
        onLog(line)
        MediaSendLog.add(line)
    }

    companion object {
        const val DEFAULT_WATCHDOG_MILLIS = 5_000L
        const val DEFAULT_GESTURE_HOLD_MILLIS = 450L
        const val DEFAULT_PULSE_DOWN_MILLIS = 12L
        const val TEST_HOLD_MILLIS = 180L
        const val CONSUMER_GESTURE_HOLD_MILLIS = 140L

        /** 单击按键/鼠标左键的最短按下时长，避免主机把 0ms 的按下+释放合并丢弃。 */
        const val DEFAULT_TAP_HOLD_MILLIS = 45L
    }
}

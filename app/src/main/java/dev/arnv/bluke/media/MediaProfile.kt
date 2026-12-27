package dev.arnv.bluke.media

import dev.arnv.bluke.bluetooth.isConsumerUsageDeclared
import dev.arnv.bluke.bluetooth.isLocalPlayerOnlyConsumerUsage
import dev.arnv.bluke.ui.KeyboardLayouts

/** 逻辑媒体动作，与主机和软件无关。界面只显示中文功能名。 */
enum class MediaAction(
    val id: String,
    val label: String,
    val shortLabel: String,
    val group: MediaGroup,
) {
    PLAY_PAUSE("play_pause", "播放/暂停", "播放/暂停", MediaGroup.PLAYBACK),
    PREV("prev", "上一集", "上一集", MediaGroup.PLAYBACK),
    NEXT("next", "下一集", "下一集", MediaGroup.PLAYBACK),
    REWIND("rewind", "快退", "快退", MediaGroup.NAVIGATION),
    FAST_FORWARD("fast_forward", "快进", "快进", MediaGroup.NAVIGATION),
    VIDEO_FULLSCREEN("video_fullscreen", "视频全屏/退出全屏", "视频全屏", MediaGroup.NAVIGATION),
    VOL_UP("vol_up", "音量加", "音量加", MediaGroup.VOLUME),
    VOL_DOWN("vol_down", "音量减", "音量减", MediaGroup.VOLUME),
    MUTE("mute", "静音", "静音", MediaGroup.VOLUME),
    BRIGHTNESS_UP("brightness_up", "亮度加", "亮度加", MediaGroup.VOLUME),
    BRIGHTNESS_DOWN("brightness_down", "亮度减", "亮度减", MediaGroup.VOLUME),
    SOURCE_SWITCH("source_switch", "换源", "换源", MediaGroup.EXTRA),
    SPEED("speed", "倍速", "倍速", MediaGroup.EXTRA),
    ;

    companion object {
        fun fromId(id: String?): MediaAction? = entries.firstOrNull { it.id == id }
    }
}

enum class MediaGroup(val label: String, val actions: List<MediaAction>) {
    VOLUME("音量与亮度", listOf(MediaAction.VOL_UP, MediaAction.VOL_DOWN, MediaAction.MUTE, MediaAction.BRIGHTNESS_UP, MediaAction.BRIGHTNESS_DOWN)),
    PLAYBACK("播放与选集", listOf(MediaAction.PREV, MediaAction.PLAY_PAUSE, MediaAction.NEXT)),
    NAVIGATION("导航与全屏", listOf(MediaAction.REWIND, MediaAction.FAST_FORWARD, MediaAction.VIDEO_FULLSCREEN)),
    EXTRA("换源与倍速", listOf(MediaAction.SOURCE_SWITCH, MediaAction.SPEED)),
}

/** 预设可信度标记；界面必须显示。 */
enum class MediaVerification(val label: String) {
    VERIFIED("已验证"),
    UNVERIFIED("未验证"),
    LOW_CONFIDENCE("低置信"),
}

/** 主机大类，只用于粗切与手动覆盖；界面全部使用中文名。 */
enum class HostFamily(val id: String, val label: String) {
    IOS("ios", "苹果平板/手机"),
    WINDOWS("windows", "微软电脑"),
    MACOS("macos", "苹果电脑"),
    LINUX("linux", "开源电脑"),
    ANDROID("android", "安卓设备"),
    OTHER("other", "通用"),
    ;

    companion object {
        fun fromId(id: String?): HostFamily? = entries.firstOrNull { it.id == id }
    }
}

/** 根据配对设备名做粗略主机判断，可随时手动覆盖。纯 HID 无法探测前台软件。 */
fun detectHostFamilyFromDeviceName(deviceName: String?): HostFamily? {
    val name = deviceName?.lowercase()?.trim().orEmpty()
    if (name.isEmpty()) return null
    return when {
        name.contains("ipad") || name.contains("iphone") || name.contains("ipod") -> HostFamily.IOS
        name.contains("macbook") || name.contains("imac") || name.contains("mac mini") ||
            name.contains("mac studio") || name.contains("mac pro") || name == "mac" ||
            name.startsWith("mac ") -> HostFamily.MACOS
        name.contains("linux") || name.contains("ubuntu") || name.contains("fedora") ||
            name.contains("debian") -> HostFamily.LINUX
        name.contains("windows") || name.contains("win10") || name.contains("win11") ||
            name.contains(" pc") || name.startsWith("pc") || name.contains("desktop") ||
            name.contains("laptop") -> HostFamily.WINDOWS
        name.contains("android") || name.contains("pixel") || name.contains("galaxy") ||
            name.contains("phone") -> HostFamily.ANDROID
        else -> null
    }
}

fun resolveHostFamily(manualHost: HostFamily?, deviceName: String?): HostFamily =
    manualHost ?: detectHostFamilyFromDeviceName(deviceName) ?: HostFamily.OTHER

/** 固定发送通道；界面用中文标签，不向普通用户展示英文通道名。 */
enum class MediaChannel(val id: String, val label: String) {
    UNBOUND("unbound", "未绑定"),
    CONSUMER("consumer", "系统媒体键"),
    KEY_TAP("key_tap", "单次按键"),
    HOLD_NATIVE("hold_native", "按住"),
    PULSE_REPEAT("pulse_repeat", "连发"),
    COMBO("combo", "组合键"),
    WHEEL("wheel", "滚轮"),
    MOUSE_CLICK("mouse_click", "鼠标左键"),
    ;

    companion object {
        fun fromId(id: String?): MediaChannel? = entries.firstOrNull { it.id == id }
    }
}

enum class ProfileCategory(val id: String, val label: String) {
    SYSTEM("system", "通用/系统媒体"),
    WEB("web", "网页/浏览器视频"),
    SCRIPT("script", "可可影视脚本"),
    MUSIC("music", "音乐"),
    LONG_VIDEO("long_video", "长视频"),
    SHORT_VIDEO("short_video", "短视频/信息流"),
    LOCAL_PLAYER("local_player", "本地播放器"),
    CUSTOM("custom", "我的自定义覆盖"),
    ;

    companion object {
        fun fromId(id: String?): ProfileCategory? = entries.firstOrNull { it.id == id }
    }
}

/**
 * 单个动作绑定。未使用的字段保持默认。modifiers 使用 HID 修饰键码 0xE0..0xE7。
 */
data class ActionBinding(
    val channel: MediaChannel = MediaChannel.UNBOUND,
    val consumerUsage: Int? = null,
    val keyCode: Int? = null,
    val modifiers: List<Int> = emptyList(),
    val repeatIntervalMs: Int = MediaDefaults.PULSE_INTERVAL_DEFAULT,
    val comboPulse: Boolean = false,
    /** 滚轮步数：负数向下（下一条/下一页），正数向上（上一条/上一页）。 */
    val wheelSteps: Int = 0,
) {
    val isBound: Boolean get() = channel != MediaChannel.UNBOUND
}

data class MediaProfile(
    val id: String,
    val name: String,
    val category: ProfileCategory,
    val builtIn: Boolean,
    val bindings: Map<MediaAction, ActionBinding>,
    /** 自定义副本来源的预设编号；内置预设为 null。 */
    val baseProfileId: String? = null,
) {
    fun binding(action: MediaAction): ActionBinding = bindings[action] ?: ActionBinding()

    fun withBinding(action: MediaAction, binding: ActionBinding): MediaProfile =
        copy(bindings = bindings + (action to binding))
}

data class MediaProfileConfig(
    val schemaVersion: Int = MediaDefaults.SCHEMA_VERSION,
    val manualHost: HostFamily? = null,
    val activeProfileIdByHost: Map<HostFamily, String> = emptyMap(),
    val profiles: List<MediaProfile> = emptyList(),
    val gestureEnabled: Boolean = false,
    val gestureSensitivity: Float = 1f,
    val forceShowAll: Boolean = false,
    val watchdogMillis: Int = MediaDefaults.WATCHDOG_DEFAULT_MILLIS,
) {
    fun profileById(id: String?): MediaProfile? = profiles.firstOrNull { it.id == id }

    fun activeProfileId(host: HostFamily): String =
        activeProfileIdByHost[host]?.takeIf { profileById(it) != null }
            ?: profiles.firstOrNull { it.id == MediaDefaults.SYSTEM_ID }?.id
            ?: profiles.firstOrNull()?.id
            ?: MediaDefaults.SYSTEM_ID

    fun activeProfile(host: HostFamily): MediaProfile =
        profileById(activeProfileId(host))
            ?: MediaDefaults.defaultProfiles().first { it.id == MediaDefaults.SYSTEM_ID }

    fun withActiveProfile(host: HostFamily, profileId: String): MediaProfileConfig =
        copy(activeProfileIdByHost = activeProfileIdByHost + (host to profileId))

    fun withProfile(profile: MediaProfile): MediaProfileConfig =
        copy(profiles = profiles.map { if (it.id == profile.id) profile else it })

    fun withAddedProfile(profile: MediaProfile): MediaProfileConfig =
        copy(profiles = profiles + profile)

    fun withRemovedProfile(profileId: String): MediaProfileConfig {
        val remaining = profiles.filterNot { it.id == profileId }
        if (remaining.isEmpty()) return this
        val ids = remaining.mapTo(mutableSetOf()) { it.id }
        return copy(
            profiles = remaining,
            activeProfileIdByHost = activeProfileIdByHost
                .mapValues { (_, id) -> if (id in ids) id else remaining.first().id },
        )
    }
}

/** 全中文界面使用的按键/功能显示名。内部键码保持标准 HID 值，不进入普通界面。 */
object MediaKeyNames {
    const val KEY_SPACE = KeyboardLayouts.KEY_SPACE
    const val KEY_LEFT_BRACKET = KeyboardLayouts.KEY_LBRACKET
    const val KEY_RIGHT_BRACKET = KeyboardLayouts.KEY_RBRACKET

    fun keyName(keyCode: Int?): String {
        if (keyCode == null) return "未设置"
        return when (keyCode) {
            KeyboardLayouts.KEY_SPACE -> "空格键"
            KeyboardLayouts.KEY_ENTER -> "回车键"
            KeyboardLayouts.KEY_ESC -> "退出键"
            KeyboardLayouts.KEY_TAB -> "制表键"
            KeyboardLayouts.KEY_BACKSPACE -> "退格键"
            KeyboardLayouts.KEY_DELETE -> "删除键"
            KeyboardLayouts.KEY_INSERT -> "插入键"
            KeyboardLayouts.KEY_HOME -> "行首键"
            KeyboardLayouts.KEY_END -> "行尾键"
            KeyboardLayouts.KEY_PAGEUP -> "上一页键"
            KeyboardLayouts.KEY_PAGEDOWN -> "下一页键"
            KeyboardLayouts.KEY_LEFT -> "左方向键"
            KeyboardLayouts.KEY_RIGHT -> "右方向键"
            KeyboardLayouts.KEY_UP -> "上方向键"
            KeyboardLayouts.KEY_DOWN -> "下方向键"
            KeyboardLayouts.KEY_CAPSLOCK -> "大小写锁定键"
            KeyboardLayouts.KEY_SCROLLLOCK -> "滚动锁定键"
            KeyboardLayouts.KEY_NUMLOCK -> "数字锁定键"
            KeyboardLayouts.KEY_PRINTSCREEN -> "打印屏幕键"
            KeyboardLayouts.KEY_PAUSE -> "暂停键"
            KeyboardLayouts.KEY_LBRACKET -> "左方括号键"
            KeyboardLayouts.KEY_RBRACKET -> "右方括号键"
            KeyboardLayouts.KEY_MINUS -> "减号键"
            KeyboardLayouts.KEY_EQUAL -> "等号键"
            KeyboardLayouts.KEY_COMMA -> "逗号键"
            KeyboardLayouts.KEY_PERIOD -> "句号键"
            KeyboardLayouts.KEY_SLASH -> "斜杠键"
            KeyboardLayouts.KEY_BACKSLASH -> "反斜杠键"
            KeyboardLayouts.KEY_SEMICOLON -> "分号键"
            KeyboardLayouts.KEY_APOSTROPHE -> "引号键"
            KeyboardLayouts.KEY_GRAVE -> "反引号键"
            KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.MOD_RCTRL -> "控制键"
            KeyboardLayouts.MOD_LSHIFT, KeyboardLayouts.MOD_RSHIFT -> "上档键"
            KeyboardLayouts.MOD_LALT, KeyboardLayouts.MOD_RALT -> "替代键"
            KeyboardLayouts.MOD_LWIN, KeyboardLayouts.MOD_RWIN -> "命令键"
            in KeyboardLayouts.KEY_A..KeyboardLayouts.KEY_Z -> {
                val letter = ('A' + (keyCode - KeyboardLayouts.KEY_A))
                "${letter}键"
            }
            in KeyboardLayouts.KEY_1..KeyboardLayouts.KEY_9 -> "${keyCode - KeyboardLayouts.KEY_1 + 1}键"
            KeyboardLayouts.KEY_0 -> "0键"
            in KeyboardLayouts.KEY_F1..KeyboardLayouts.KEY_F12 -> "F${keyCode - KeyboardLayouts.KEY_F1 + 1}键"
            else -> "按键"
        }
    }

    fun consumerName(usageId: Int?): String = when (usageId) {
        MediaDefaults.USAGE_PLAY_PAUSE -> "系统播放/暂停键"
        MediaDefaults.USAGE_NEXT -> "系统下一曲键"
        MediaDefaults.USAGE_PREV -> "系统上一曲键"
        MediaDefaults.USAGE_MUTE -> "系统静音键"
        MediaDefaults.USAGE_VOL_UP -> "系统音量加键"
        MediaDefaults.USAGE_VOL_DOWN -> "系统音量减键"
        MediaDefaults.USAGE_REWIND -> "系统快退键"
        MediaDefaults.USAGE_FAST_FORWARD -> "系统快进键"
        MediaDefaults.USAGE_BRIGHTNESS_UP -> "系统亮度加键"
        MediaDefaults.USAGE_BRIGHTNESS_DOWN -> "系统亮度减键"
        else -> "系统按键"
    }

    fun wheelName(steps: Int): String = when {
        steps < 0 -> "滚轮向下（长行程）"
        steps > 0 -> "滚轮向上（长行程）"
        else -> "滚轮"
    }

    fun modifierName(modifier: Int): String = when (modifier) {
        KeyboardLayouts.MOD_LCTRL, KeyboardLayouts.MOD_RCTRL -> "控制键"
        KeyboardLayouts.MOD_LSHIFT, KeyboardLayouts.MOD_RSHIFT -> "上档键"
        KeyboardLayouts.MOD_LALT, KeyboardLayouts.MOD_RALT -> "替代键"
        KeyboardLayouts.MOD_LWIN, KeyboardLayouts.MOD_RWIN -> "命令键"
        else -> "修饰键"
    }
}

object MediaDefaults {
    const val SCHEMA_VERSION = 3
    const val PULSE_INTERVAL_DEFAULT = 80
    const val PULSE_INTERVAL_MIN = 60
    const val PULSE_INTERVAL_MAX = 100
    const val WATCHDOG_DEFAULT_MILLIS = 5_000
    const val WATCHDOG_MIN_MILLIS = 3_000
    const val WATCHDOG_MAX_MILLIS = 15_000

    const val SYSTEM_ID = "system"
    const val WEB_ID = "web"
    const val KEKE_SCRIPT_ID = "keke_script"
    const val SHORT_VIDEO_ID = "short_video"
    const val CUSTOM_ID = "custom"

    const val USAGE_PLAY_PAUSE = 0xCD
    const val USAGE_NEXT = 0xB5
    const val USAGE_PREV = 0xB6
    const val USAGE_MUTE = 0xE2
    const val USAGE_VOL_UP = 0xE9
    const val USAGE_VOL_DOWN = 0xEA
    const val USAGE_REWIND = 0xB4
    const val USAGE_FAST_FORWARD = 0xB3
    /** Consumer Brightness Increment / Decrement；现有描述符 0x0000..0x03FF 已声明。 */
    const val USAGE_BRIGHTNESS_UP = 0x6F
    const val USAGE_BRIGHTNESS_DOWN = 0x70

    /** 短视频整条/整屏翻页的滚轮长行程：每次小步 1 格，连续发 10 个小步报告（默认间隔 60 毫秒）。 */
    const val SHORT_WHEEL_STEPS = 10

    /** 滚轮长行程每个小步报告之间的默认间隔（毫秒）。 */
    const val WHEEL_INTERVAL_DEFAULT = 60

    /** 品牌只作为“适用软件”标签，不再拆成独立预设。 */
    val MUSIC_BRANDS = listOf("酷狗音乐", "网易云音乐", "QQ音乐", "汽水音乐", "番茄音乐", "酷我音乐", "波点音乐")
    val LONG_VIDEO_BRANDS = listOf("哔哩哔哩", "腾讯视频", "爱奇艺", "优酷", "芒果TV")
    val SHORT_VIDEO_BRANDS = listOf("抖音", "快手", "红果短剧", "番茄短剧", "小红书")

    /** 旧版按品牌拆分的预设编号 → 新行为类型预设编号。 */
    fun legacyPresetTarget(profileId: String): String? = when {
        profileId.startsWith("music_", ignoreCase = true) -> SYSTEM_ID
        profileId.startsWith("long_", ignoreCase = true) -> WEB_ID
        profileId.startsWith("short_", ignoreCase = true) -> SHORT_VIDEO_ID
        else -> null
    }

    /** 预设状态：已验证 / 未验证 / 低置信。 */
    fun verificationOf(profile: MediaProfile?): MediaVerification {
        if (profile == null) return MediaVerification.LOW_CONFIDENCE
        val baseId = profile.baseProfileId ?: if (profile.builtIn || profile.id in defaultProfiles().map { it.id }) profile.id else null
        val base = baseId?.let { id -> defaultProfiles().firstOrNull { it.id == id } }
        if (base != null) return verificationForPreset(base)
        return verificationForPreset(profile)
    }

    private fun verificationForPreset(profile: MediaProfile): MediaVerification = when {
        profile.id == KEKE_SCRIPT_ID -> MediaVerification.VERIFIED
        profile.category == ProfileCategory.SCRIPT -> MediaVerification.VERIFIED
        profile.category == ProfileCategory.SYSTEM -> MediaVerification.VERIFIED
        profile.category == ProfileCategory.WEB -> MediaVerification.UNVERIFIED
        profile.category == ProfileCategory.SHORT_VIDEO -> MediaVerification.UNVERIFIED
        else -> MediaVerification.LOW_CONFIDENCE
    }

    /** 列表/弹窗显示名：去掉名字里自带的验证状态，状态只由独立标签显示一次。 */
    fun displayName(profile: MediaProfile?): String {
        if (profile == null) return ""
        var name = profile.name.trim()
        listOf("未验证", "已验证", "低置信").forEach { label ->
            name = name.removeSuffix("（$label）").trim()
            listOf("，", ",").forEach { comma ->
                val suffix = "$comma$label）"
                if (name.endsWith(suffix)) name = name.dropLast(suffix.length) + "）"
            }
        }
        return name.trim()
    }

    /** 顶部栏使用的短名：去掉键位细节和模板说明括号，例如“可可影视脚本（F4/F6/F7至F12）”→“可可影视脚本”。 */
    fun shortName(profile: MediaProfile?): String {
        if (profile == null) return ""
        var name = displayName(profile)
        listOf(
            "（F4/F6/F7至F12）",
            "（保守模板，未验证）",
            "（保守模板）",
            "（通用）",
        ).forEach { suffix -> name = name.removeSuffix(suffix).trim() }
        return name.ifBlank { profile.name }
    }

    /** 适用软件说明；品牌仅作为标签展示，不会展开成独立模板。 */
    fun applicableAppsOf(profile: MediaProfile?): List<String> {
        if (profile == null) return emptyList()
        val baseId = profile.baseProfileId ?: if (profile.builtIn || profile.id in defaultProfiles().map { it.id }) profile.id else null
        val base = baseId?.let { id -> defaultProfiles().firstOrNull { it.id == id } } ?: profile
        return when (base.id) {
            KEKE_SCRIPT_ID -> listOf("可可影视（kkys04.com）")
            SYSTEM_ID -> MUSIC_BRANDS + listOf("其他系统播放器")
            WEB_ID -> LONG_VIDEO_BRANDS + listOf("其他网页视频")
            SHORT_VIDEO_ID -> SHORT_VIDEO_BRANDS
            else -> when (base.category) {
                ProfileCategory.SCRIPT -> listOf("可可影视（kkys04.com）")
                ProfileCategory.SYSTEM -> MUSIC_BRANDS + listOf("其他系统播放器")
                ProfileCategory.WEB -> LONG_VIDEO_BRANDS + listOf("其他网页视频")
                ProfileCategory.SHORT_VIDEO -> SHORT_VIDEO_BRANDS
                else -> emptyList()
            }
        }
    }

    /** 普通界面按钮使用的短中文标签；不显示键名。 */
    fun buttonLabel(action: MediaAction, profile: MediaProfile?): String = when (action) {
        MediaAction.PREV -> when (presetCategory(profile)) {
            ProfileCategory.MUSIC, ProfileCategory.SYSTEM -> "上一曲"
            ProfileCategory.SHORT_VIDEO -> "上一个"
            else -> "上一集"
        }
        MediaAction.NEXT -> when (presetCategory(profile)) {
            ProfileCategory.MUSIC, ProfileCategory.SYSTEM -> "下一曲"
            ProfileCategory.SHORT_VIDEO -> "下一个"
            else -> "下一集"
        }
        else -> action.shortLabel
    }

    private val K = KeyboardLayouts

    /** 自定义副本沿用来源预设的类别语义（音乐/短视频叫法、音乐候选键）。 */
    fun presetCategory(profile: MediaProfile?): ProfileCategory? {
        if (profile == null) return null
        if (profile.category != ProfileCategory.CUSTOM) return profile.category
        val baseId = profile.baseProfileId ?: return profile.category
        return defaultProfiles().firstOrNull { it.id == baseId }?.category ?: profile.category
    }

    /** 动作在具体预设下显示的中文功能名（音乐/短视频使用不同叫法）。 */
    fun actionLabel(action: MediaAction, profile: MediaProfile?): String = when (action) {
        MediaAction.PREV -> when (presetCategory(profile)) {
            ProfileCategory.MUSIC, ProfileCategory.SYSTEM -> "上一曲"
            ProfileCategory.SHORT_VIDEO -> "上一个"
            else -> "上一集"
        }
        MediaAction.NEXT -> when (presetCategory(profile)) {
            ProfileCategory.MUSIC, ProfileCategory.SYSTEM -> "下一曲"
            ProfileCategory.SHORT_VIDEO -> "下一个"
            else -> "下一集"
        }
        else -> action.label
    }

    /** 音乐/通用系统媒体只保留的 6 个有效动作。 */
    private val COMPACT_PLAYBACK_ACTIONS = setOf(
        MediaAction.PLAY_PAUSE,
        MediaAction.PREV,
        MediaAction.NEXT,
        MediaAction.VOL_UP,
        MediaAction.VOL_DOWN,
        MediaAction.MUTE,
    )

    /**
     * 短视频/短剧动作矩阵：播放/暂停、上一条/下一条、快退/快进、倍速、
     * 亮度加/减、音量±、静音；不包含视频全屏与换源。
     */
    private val SHORT_VIDEO_ACTIONS = setOf(
        MediaAction.PLAY_PAUSE,
        MediaAction.PREV,
        MediaAction.NEXT,
        MediaAction.REWIND,
        MediaAction.FAST_FORWARD,
        MediaAction.SPEED,
        MediaAction.BRIGHTNESS_UP,
        MediaAction.BRIGHTNESS_DOWN,
        MediaAction.VOL_UP,
        MediaAction.VOL_DOWN,
        MediaAction.MUTE,
    )

    /**
     * 场景能力矩阵：界面显示、按键发送、手势执行、修复候选都以它为准。
     * - 音乐/系统媒体：只允许播放/暂停、上/下一曲、音量±、静音；
     * - 短视频/信息流：允许上一条/下一条、播放/暂停、快退/快进、倍速、亮度±、音量±、静音；
     * - 长视频/网页/可可脚本/本地播放器/自定义：允许全部动作（换源、倍速、亮度、快退/快进、视频全屏）。
     */
    fun allowedActions(profile: MediaProfile?): List<MediaAction> = when (presetCategory(profile)) {
        ProfileCategory.MUSIC, ProfileCategory.SYSTEM ->
            MediaAction.entries.filter { it in COMPACT_PLAYBACK_ACTIONS }
        ProfileCategory.SHORT_VIDEO ->
            MediaAction.entries.filter { it in SHORT_VIDEO_ACTIONS }
        else -> MediaAction.entries.toList()
    }

    fun isActionSupported(action: MediaAction, profile: MediaProfile?): Boolean =
        action in allowedActions(profile)

    /** 每个动作的内置候选键列表，按优先级排序。只由用户点“没反应，换下一个”驱动切换。 */
    fun candidatesFor(action: MediaAction, profile: MediaProfile?): List<ActionBinding> {
        val category = presetCategory(profile)
        val music = category == ProfileCategory.MUSIC || category == ProfileCategory.SYSTEM
        val short = category == ProfileCategory.SHORT_VIDEO
        return when (action) {
            MediaAction.PLAY_PAUSE -> when {
                music -> listOf(consumer(MediaAction.PLAY_PAUSE), keyTap(K.KEY_SPACE))
                short -> listOf(
                    mouseClick(),
                    keyTap(K.KEY_SPACE),
                    consumer(MediaAction.PLAY_PAUSE),
                    keyTap(K.KEY_F9),
                    keyTap(K.KEY_K),
                )
                else -> listOf(keyTap(K.KEY_F9), keyTap(K.KEY_SPACE), keyTap(K.KEY_K))
            }
            MediaAction.PREV -> when {
                music -> listOf(consumer(MediaAction.PREV), keyTap(K.KEY_PAGEUP), keyTap(K.KEY_LBRACKET))
                short -> listOf(
                    wheel(SHORT_WHEEL_STEPS),
                    wheel(-SHORT_WHEEL_STEPS),
                    keyTap(K.KEY_PAGEUP),
                    keyTap(K.KEY_UP),
                    consumer(MediaAction.PREV),
                    keyTap(K.KEY_F7),
                    keyTap(K.KEY_LBRACKET),
                    keyTap(K.KEY_N),
                )
                else -> listOf(
                    keyTap(K.KEY_F7),
                    keyTap(K.KEY_LBRACKET),
                    keyTap(K.KEY_RBRACKET),
                    keyTap(K.KEY_PAGEUP),
                    combo(listOf(K.MOD_LSHIFT), K.KEY_P),
                    keyTap(K.KEY_N),
                )
            }
            MediaAction.NEXT -> when {
                music -> listOf(consumer(MediaAction.NEXT), keyTap(K.KEY_PAGEDOWN), keyTap(K.KEY_RBRACKET))
                short -> listOf(
                    wheel(-SHORT_WHEEL_STEPS),
                    wheel(SHORT_WHEEL_STEPS),
                    keyTap(K.KEY_PAGEDOWN),
                    keyTap(K.KEY_DOWN),
                    consumer(MediaAction.NEXT),
                    keyTap(K.KEY_F8),
                    keyTap(K.KEY_RBRACKET),
                    keyTap(K.KEY_P),
                )
                else -> listOf(
                    keyTap(K.KEY_F8),
                    keyTap(K.KEY_RBRACKET),
                    keyTap(K.KEY_LBRACKET),
                    keyTap(K.KEY_PAGEDOWN),
                    combo(listOf(K.MOD_LSHIFT), K.KEY_N),
                    keyTap(K.KEY_P),
                )
            }
            MediaAction.REWIND -> if (short) listOf(
                holdKey(K.KEY_LEFT),
                pulseKey(K.KEY_LEFT, PULSE_INTERVAL_DEFAULT),
                keyTap(K.KEY_LEFT),
                consumerUsage(USAGE_REWIND),
                keyTap(K.KEY_J),
                mouseClick(),
            ) else listOf(
                keyTap(K.KEY_F10),
                holdKey(K.KEY_LEFT),
                pulseKey(K.KEY_J, PULSE_INTERVAL_DEFAULT),
            )
            MediaAction.FAST_FORWARD -> if (short) listOf(
                holdKey(K.KEY_RIGHT),
                pulseKey(K.KEY_RIGHT, PULSE_INTERVAL_DEFAULT),
                keyTap(K.KEY_RIGHT),
                consumerUsage(USAGE_FAST_FORWARD),
                keyTap(K.KEY_L),
                mouseClick(),
            ) else listOf(
                keyTap(K.KEY_F11),
                holdKey(K.KEY_RIGHT),
                pulseKey(K.KEY_L, PULSE_INTERVAL_DEFAULT),
            )
            MediaAction.VIDEO_FULLSCREEN -> listOf(
                keyTap(K.KEY_F12),
                keyTap(K.KEY_F11),
                keyTap(K.KEY_F),
                combo(listOf(K.MOD_LCTRL, K.MOD_LWIN), K.KEY_F),
            )
            MediaAction.SOURCE_SWITCH -> listOf(keyTap(K.KEY_F4))
            MediaAction.SPEED -> if (short) listOf(mouseClick(), keyTap(K.KEY_F6)) else listOf(keyTap(K.KEY_F6))
            MediaAction.MUTE -> listOf(consumer(MediaAction.MUTE), keyTap(K.KEY_M))
            MediaAction.VOL_UP -> listOf(consumer(MediaAction.VOL_UP))
            MediaAction.VOL_DOWN -> listOf(consumer(MediaAction.VOL_DOWN))
            MediaAction.BRIGHTNESS_UP -> listOf(consumer(MediaAction.BRIGHTNESS_UP))
            MediaAction.BRIGHTNESS_DOWN -> listOf(consumer(MediaAction.BRIGHTNESS_DOWN))
        }
    }

    fun candidateIndex(action: MediaAction, profile: MediaProfile?, binding: ActionBinding): Int {
        val list = candidatesFor(action, profile)
        if (list.isEmpty()) return 0
        val index = list.indexOfFirst { it == binding }
        return if (index >= 0) index else 0
    }

    fun nextCandidate(action: MediaAction, profile: MediaProfile?, current: ActionBinding): ActionBinding? {
        val list = candidatesFor(action, profile)
        if (list.isEmpty()) return null
        val index = candidateIndex(action, profile, current)
        return list[(index + 1) % list.size]
    }

    fun defaultConsumerUsage(action: MediaAction): Int = when (action) {
        MediaAction.PLAY_PAUSE -> USAGE_PLAY_PAUSE
        MediaAction.PREV -> USAGE_PREV
        MediaAction.NEXT -> USAGE_NEXT
        MediaAction.REWIND -> USAGE_REWIND
        MediaAction.FAST_FORWARD -> USAGE_FAST_FORWARD
        MediaAction.VIDEO_FULLSCREEN -> USAGE_PLAY_PAUSE
        MediaAction.SOURCE_SWITCH -> USAGE_PLAY_PAUSE
        MediaAction.SPEED -> USAGE_PLAY_PAUSE
        MediaAction.VOL_UP -> USAGE_VOL_UP
        MediaAction.VOL_DOWN -> USAGE_VOL_DOWN
        MediaAction.MUTE -> USAGE_MUTE
        MediaAction.BRIGHTNESS_UP -> USAGE_BRIGHTNESS_UP
        MediaAction.BRIGHTNESS_DOWN -> USAGE_BRIGHTNESS_DOWN
    }

    fun keyTap(keyCode: Int): ActionBinding =
        ActionBinding(channel = MediaChannel.KEY_TAP, keyCode = keyCode)

    fun holdKey(keyCode: Int): ActionBinding =
        ActionBinding(channel = MediaChannel.HOLD_NATIVE, keyCode = keyCode)

    fun pulseKey(keyCode: Int, intervalMs: Int = PULSE_INTERVAL_DEFAULT): ActionBinding =
        ActionBinding(
            channel = MediaChannel.PULSE_REPEAT,
            keyCode = keyCode,
            repeatIntervalMs = intervalMs.coerceIn(PULSE_INTERVAL_MIN, PULSE_INTERVAL_MAX),
        )

    fun consumer(action: MediaAction): ActionBinding =
        ActionBinding(channel = MediaChannel.CONSUMER, consumerUsage = defaultConsumerUsage(action))

    fun consumerUsage(usage: Int): ActionBinding =
        ActionBinding(channel = MediaChannel.CONSUMER, consumerUsage = usage)

    fun combo(modifiers: List<Int>, keyCode: Int): ActionBinding =
        ActionBinding(
            channel = MediaChannel.COMBO,
            keyCode = keyCode,
            modifiers = modifiers,
        )

    fun wheel(
        steps: Int = -SHORT_WHEEL_STEPS,
        intervalMs: Int = WHEEL_INTERVAL_DEFAULT,
    ): ActionBinding = ActionBinding(
        channel = MediaChannel.WHEEL,
        wheelSteps = steps.coerceIn(-127, 127),
        repeatIntervalMs = intervalMs.coerceIn(PULSE_INTERVAL_MIN, PULSE_INTERVAL_MAX),
    )

    fun mouseClick(): ActionBinding = ActionBinding(channel = MediaChannel.MOUSE_CLICK)

    /** 强制显示全部并强制发送时的兜底绑定，只作为调试兜底。 */
    fun forcedFallback(action: MediaAction): ActionBinding = when (action) {
        MediaAction.REWIND -> holdKey(K.KEY_LEFT)
        MediaAction.FAST_FORWARD -> holdKey(K.KEY_RIGHT)
        MediaAction.PLAY_PAUSE, MediaAction.PREV, MediaAction.NEXT,
        MediaAction.VOL_UP, MediaAction.VOL_DOWN, MediaAction.MUTE,
        MediaAction.BRIGHTNESS_UP, MediaAction.BRIGHTNESS_DOWN -> consumer(action)
        MediaAction.VIDEO_FULLSCREEN -> keyTap(K.KEY_F)
        MediaAction.SOURCE_SWITCH -> keyTap(K.KEY_F4)
        MediaAction.SPEED -> keyTap(K.KEY_F6)
    }

    private fun profileOf(
        id: String,
        name: String,
        category: ProfileCategory,
        builtIn: Boolean,
        bindings: Map<MediaAction, ActionBinding>,
        baseProfileId: String? = null,
    ) = MediaProfile(
        id = id,
        name = name,
        category = category,
        builtIn = builtIn,
        bindings = MediaAction.entries.associateWith { bindings[it] ?: ActionBinding() },
        baseProfileId = baseProfileId,
    )

    private fun volumeBindings(includeBrightness: Boolean = true): Map<MediaAction, ActionBinding> = buildMap {
        put(MediaAction.VOL_UP, consumer(MediaAction.VOL_UP))
        put(MediaAction.VOL_DOWN, consumer(MediaAction.VOL_DOWN))
        put(MediaAction.MUTE, consumer(MediaAction.MUTE))
        if (includeBrightness) {
            put(MediaAction.BRIGHTNESS_UP, consumer(MediaAction.BRIGHTNESS_UP))
            put(MediaAction.BRIGHTNESS_DOWN, consumer(MediaAction.BRIGHTNESS_DOWN))
        }
    }

    private fun systemProfile() = profileOf(
        SYSTEM_ID,
        "通用/系统媒体",
        ProfileCategory.SYSTEM,
        true,
        volumeBindings(includeBrightness = false) + mapOf(
            MediaAction.PLAY_PAUSE to consumer(MediaAction.PLAY_PAUSE),
            MediaAction.PREV to consumer(MediaAction.PREV),
            MediaAction.NEXT to consumer(MediaAction.NEXT),
        ),
    )

    private fun webProfile() = profileOf(
        WEB_ID,
        "网页/浏览器视频（通用）",
        ProfileCategory.WEB,
        true,
        volumeBindings() + mapOf(
            MediaAction.PLAY_PAUSE to keyTap(K.KEY_SPACE),
            MediaAction.PREV to keyTap(K.KEY_LBRACKET),
            MediaAction.NEXT to keyTap(K.KEY_RBRACKET),
            MediaAction.REWIND to holdKey(K.KEY_LEFT),
            MediaAction.FAST_FORWARD to holdKey(K.KEY_RIGHT),
            MediaAction.VIDEO_FULLSCREEN to keyTap(K.KEY_F),
            // 通用网页不默认绑定 F4/F6；换源/倍速保留为可用动作，由用户在设置/修复里按站点绑定。
        ),
    )

    private fun kekeScriptProfile() = profileOf(
        KEKE_SCRIPT_ID,
        "可可影视脚本（F4/F6/F7至F12）",
        ProfileCategory.SCRIPT,
        true,
        volumeBindings() + mapOf(
            MediaAction.SOURCE_SWITCH to keyTap(K.KEY_F4),
            MediaAction.SPEED to keyTap(K.KEY_F6),
            MediaAction.PREV to keyTap(K.KEY_F7),
            MediaAction.NEXT to keyTap(K.KEY_F8),
            MediaAction.PLAY_PAUSE to keyTap(K.KEY_F9),
            MediaAction.REWIND to keyTap(K.KEY_F10),
            MediaAction.FAST_FORWARD to keyTap(K.KEY_F11),
            MediaAction.VIDEO_FULLSCREEN to keyTap(K.KEY_F12),
        ),
    )

    // 短视频/短剧（红果、番茄短剧、快手、抖音）：
    // - 上/下一条默认滚轮长行程：一次点击/一次上下滑连续发 10 个小步滚轮报告（间隔 60 毫秒），抬手停止；
    //   方向不对可换反向滚轮候选，PageDown/PageUp、方向键、系统上下曲键保留为候选。
    // - 播放/暂停默认鼠标左键点击画面中心（报告 2，按下保持至少 45 毫秒）；空格、系统播放/暂停键、F9、K 为候选。
    // - 快退/快进默认左右方向键按住，候选含方向键连发/单次、系统快退快进键 0xB4/0xB3、鼠标侧边点击；均未经真机验证。
    // - 倍速默认鼠标左键点击倍速菜单（需触控板/鼠标模式），盲操不把倍速当默认有效。
    // - 亮度走描述符已声明的系统亮度键 0x6F/0x70；音量±、静音走系统媒体键。
    private fun shortVideoProfile() = profileOf(
        SHORT_VIDEO_ID,
        "短视频/信息流（保守模板，未验证）",
        ProfileCategory.SHORT_VIDEO,
        true,
        volumeBindings() + mapOf(
            MediaAction.PLAY_PAUSE to mouseClick(),
            MediaAction.PREV to wheel(SHORT_WHEEL_STEPS),
            MediaAction.NEXT to wheel(-SHORT_WHEEL_STEPS),
            MediaAction.REWIND to holdKey(K.KEY_LEFT),
            MediaAction.FAST_FORWARD to holdKey(K.KEY_RIGHT),
            MediaAction.SPEED to mouseClick(),
        ),
    )

    private fun customProfile() = profileOf(
        CUSTOM_ID,
        "我的自定义覆盖",
        ProfileCategory.CUSTOM,
        false,
        webProfile().bindings,
        baseProfileId = WEB_ID,
    )

    /** 按行为类型收敛的预设：通用系统、网页通用、可可脚本、短视频保守模板、我的自定义覆盖。 */
    fun defaultProfiles(): List<MediaProfile> = listOf(
        systemProfile(),
        webProfile(),
        kekeScriptProfile(),
        shortVideoProfile(),
        customProfile(),
    )

    /** 按行为类型收敛的基础预设（不含自定义场景）。 */
    fun basePresets(): List<MediaProfile> = defaultProfiles().filter { it.builtIn }

    fun defaultConfig(): MediaProfileConfig = MediaProfileConfig(
        schemaVersion = SCHEMA_VERSION,
        profiles = defaultProfiles(),
    )

    /** 预设/动作的内置默认绑定；自定义副本按其来源预设恢复。 */
    fun defaultBindingFor(action: MediaAction, profile: MediaProfile): ActionBinding {
        val baseId = profile.baseProfileId ?: if (profile.builtIn) profile.id else null
        val base = baseId?.let { id -> defaultProfiles().firstOrNull { it.id == id } }
        if (base != null) return base.binding(action)
        return ActionBinding()
    }

    /** 面板显示的分组行：默认只显示已绑定动作；强制显示全部时显示全部动作。 */
    fun panelRows(profile: MediaProfile, forceShowAll: Boolean): List<List<MediaAction>> {
        val rows = listOf(
            listOf(MediaAction.PREV, MediaAction.PLAY_PAUSE, MediaAction.NEXT),
            listOf(MediaAction.REWIND, MediaAction.FAST_FORWARD, MediaAction.VIDEO_FULLSCREEN),
            listOf(MediaAction.VOL_UP, MediaAction.VOL_DOWN, MediaAction.MUTE),
            listOf(MediaAction.BRIGHTNESS_UP, MediaAction.BRIGHTNESS_DOWN, MediaAction.SOURCE_SWITCH),
            listOf(MediaAction.SPEED),
        )
        val allowed = allowedActions(profile).toSet()
        return rows.map { row ->
            row.filter { action ->
                action in allowed && (forceShowAll || profile.binding(action).isBound)
            }
        }.filter { it.isNotEmpty() }
    }

    /** 设置页动作列表：已绑定动作在前，其余动作也列出以便修复/补绑。 */
    fun settingsActions(profile: MediaProfile): List<MediaAction> {
        val allowed = allowedActions(profile)
        return allowed.filter { profile.binding(it).isBound }.sortedBy { it.ordinal } +
            allowed.filter { !profile.binding(it).isBound }
    }

    fun validateBinding(binding: ActionBinding, profile: MediaProfile): String? {
        return when (binding.channel) {
            MediaChannel.UNBOUND -> null
            MediaChannel.CONSUMER -> {
                val usage = binding.consumerUsage ?: return "缺少系统媒体键"
                if (!isConsumerUsageDeclared(usage)) return "描述符未声明该媒体键"
                val seekAllowed = profile.category == ProfileCategory.LOCAL_PLAYER ||
                    presetCategory(profile) == ProfileCategory.SHORT_VIDEO
                if (isLocalPlayerOnlyConsumerUsage(usage) && !seekAllowed) {
                    return "该媒体键仅限本地播放器/短视频预设"
                }
                null
            }
            MediaChannel.KEY_TAP, MediaChannel.HOLD_NATIVE -> {
                val key = binding.keyCode
                when {
                    key == null -> "缺少按键"
                    key !in 0x04..0xE7 -> "按键无效"
                    else -> null
                }
            }
            MediaChannel.PULSE_REPEAT -> {
                val key = binding.keyCode
                when {
                    key == null -> "缺少按键"
                    key !in 0x04..0xE7 -> "按键无效"
                    binding.repeatIntervalMs !in PULSE_INTERVAL_MIN..PULSE_INTERVAL_MAX ->
                        "连发间隔需在 ${PULSE_INTERVAL_MIN}-${PULSE_INTERVAL_MAX} 毫秒"
                    else -> null
                }
            }
            MediaChannel.COMBO -> {
                val key = binding.keyCode
                when {
                    key == null -> "缺少主按键"
                    key !in 0x04..0xE7 -> "主按键无效"
                    binding.modifiers.any { it !in 0xE0..0xE7 } -> "修饰键无效"
                    binding.comboPulse && binding.repeatIntervalMs !in PULSE_INTERVAL_MIN..PULSE_INTERVAL_MAX ->
                        "连发间隔需在 ${PULSE_INTERVAL_MIN}-${PULSE_INTERVAL_MAX} 毫秒"
                    else -> null
                }
            }
            MediaChannel.WHEEL -> when {
                binding.wheelSteps == 0 -> "缺少滚轮步数"
                binding.wheelSteps !in -127..127 -> "滚轮步数无效"
                binding.repeatIntervalMs !in PULSE_INTERVAL_MIN..PULSE_INTERVAL_MAX ->
                    "滚轮间隔需在 ${PULSE_INTERVAL_MIN}-${PULSE_INTERVAL_MAX} 毫秒"
                else -> null
            }
            MediaChannel.MOUSE_CLICK -> null
        }
    }

    fun effectiveBinding(
        action: MediaAction,
        profile: MediaProfile,
        forceShowAll: Boolean,
    ): ActionBinding? {
        // 场景能力矩阵之外的动作（如音乐里的视频全屏/亮度）一律不发送。
        if (!isActionSupported(action, profile)) return null
        val binding = profile.binding(action)
        if (binding.isBound) {
            return binding.takeIf { validateBinding(it, profile) == null }
        }
        return if (forceShowAll) forcedFallback(action) else null
    }

    /** 界面显示的中文键名，例如“F7键”“上一页键”“命令键+F键”。 */
    fun bindingDisplayName(action: MediaAction, binding: ActionBinding): String = when (binding.channel) {
        MediaChannel.UNBOUND -> "未绑定"
        MediaChannel.CONSUMER -> MediaKeyNames.consumerName(binding.consumerUsage ?: defaultConsumerUsage(action))
        MediaChannel.KEY_TAP -> MediaKeyNames.keyName(binding.keyCode)
        MediaChannel.HOLD_NATIVE -> "${MediaKeyNames.keyName(binding.keyCode)}（按住）"
        MediaChannel.PULSE_REPEAT -> "${MediaKeyNames.keyName(binding.keyCode)}（连发）"
        MediaChannel.COMBO -> {
            val mods = binding.modifiers.joinToString("+") { MediaKeyNames.modifierName(it) }
            val key = MediaKeyNames.keyName(binding.keyCode)
            if (mods.isEmpty()) key else "$mods+$key"
        }
        MediaChannel.WHEEL -> MediaKeyNames.wheelName(binding.wheelSteps)
        MediaChannel.MOUSE_CLICK -> when (action) {
            MediaAction.PLAY_PAUSE -> "鼠标左键（点击画面中心）"
            MediaAction.SPEED -> "鼠标左键（点击倍速菜单）"
            MediaAction.REWIND -> "鼠标左键（屏幕左侧点击）"
            MediaAction.FAST_FORWARD -> "鼠标左键（屏幕右侧点击）"
            else -> "鼠标左键"
        }
    }

    fun triggerDescription(binding: ActionBinding): String = when (binding.channel) {
        MediaChannel.UNBOUND -> "未绑定"
        MediaChannel.CONSUMER -> "系统媒体键"
        MediaChannel.KEY_TAP -> "单次按键"
        MediaChannel.HOLD_NATIVE -> "按住"
        MediaChannel.PULSE_REPEAT -> "连发"
        MediaChannel.COMBO -> if (binding.comboPulse) "组合键（连发）" else "组合键（按住）"
        MediaChannel.WHEEL -> "滚轮"
        MediaChannel.MOUSE_CLICK -> "鼠标左键"
    }

    fun repeatDescription(binding: ActionBinding): String =
        if (binding.channel == MediaChannel.PULSE_REPEAT ||
            (binding.channel == MediaChannel.COMBO && binding.comboPulse)
        ) {
            "连发间隔 ${binding.repeatIntervalMs} 毫秒"
        } else {
            "不连发"
        }

    /** 兼容旧调用：返回全中文的绑定摘要。 */
    fun bindingSummary(action: MediaAction, binding: ActionBinding): String =
        bindingDisplayName(action, binding)

    fun keyName(keyCode: Int?): String = MediaKeyNames.keyName(keyCode)

    fun modifierName(modifier: Int): String = MediaKeyNames.modifierName(modifier)

    /** 调试日志使用的修饰位图。 */
    fun modifierBitmap(modifiers: List<Int>): Int =
        modifiers.fold(0) { acc, mod ->
            if (mod in 0xE0..0xE7) acc or (1 shl (mod - 0xE0)) else acc
        }
}

/** 设置页高级编辑可选键位；界面显示全中文键名。 */
enum class MediaKeyCatalog(val hidCode: Int) {
    SPACE(KeyboardLayouts.KEY_SPACE),
    ENTER(KeyboardLayouts.KEY_ENTER),
    ESC(KeyboardLayouts.KEY_ESC),
    TAB(KeyboardLayouts.KEY_TAB),
    BACKSPACE(KeyboardLayouts.KEY_BACKSPACE),
    DELETE(KeyboardLayouts.KEY_DELETE),
    LEFT(KeyboardLayouts.KEY_LEFT),
    RIGHT(KeyboardLayouts.KEY_RIGHT),
    UP(KeyboardLayouts.KEY_UP),
    DOWN(KeyboardLayouts.KEY_DOWN),
    PAGEUP(KeyboardLayouts.KEY_PAGEUP),
    PAGEDOWN(KeyboardLayouts.KEY_PAGEDOWN),
    HOME(KeyboardLayouts.KEY_HOME),
    END(KeyboardLayouts.KEY_END),
    LBRACKET(KeyboardLayouts.KEY_LBRACKET),
    RBRACKET(KeyboardLayouts.KEY_RBRACKET),
    KEY_A(KeyboardLayouts.KEY_A),
    KEY_B(KeyboardLayouts.KEY_B),
    KEY_C(KeyboardLayouts.KEY_C),
    KEY_D(KeyboardLayouts.KEY_D),
    KEY_E(KeyboardLayouts.KEY_E),
    KEY_F(KeyboardLayouts.KEY_F),
    KEY_G(KeyboardLayouts.KEY_G),
    KEY_H(KeyboardLayouts.KEY_H),
    KEY_I(KeyboardLayouts.KEY_I),
    KEY_J(KeyboardLayouts.KEY_J),
    KEY_K(KeyboardLayouts.KEY_K),
    KEY_L(KeyboardLayouts.KEY_L),
    KEY_M(KeyboardLayouts.KEY_M),
    KEY_N(KeyboardLayouts.KEY_N),
    KEY_O(KeyboardLayouts.KEY_O),
    KEY_P(KeyboardLayouts.KEY_P),
    KEY_Q(KeyboardLayouts.KEY_Q),
    KEY_R(KeyboardLayouts.KEY_R),
    KEY_S(KeyboardLayouts.KEY_S),
    KEY_T(KeyboardLayouts.KEY_T),
    KEY_U(KeyboardLayouts.KEY_U),
    KEY_V(KeyboardLayouts.KEY_V),
    KEY_W(KeyboardLayouts.KEY_W),
    KEY_X(KeyboardLayouts.KEY_X),
    KEY_Y(KeyboardLayouts.KEY_Y),
    KEY_Z(KeyboardLayouts.KEY_Z),
    KEY_1(KeyboardLayouts.KEY_1),
    KEY_2(KeyboardLayouts.KEY_2),
    KEY_3(KeyboardLayouts.KEY_3),
    KEY_4(KeyboardLayouts.KEY_4),
    KEY_5(KeyboardLayouts.KEY_5),
    KEY_6(KeyboardLayouts.KEY_6),
    KEY_7(KeyboardLayouts.KEY_7),
    KEY_8(KeyboardLayouts.KEY_8),
    KEY_9(KeyboardLayouts.KEY_9),
    KEY_0(KeyboardLayouts.KEY_0),
    F1(KeyboardLayouts.KEY_F1),
    F2(KeyboardLayouts.KEY_F2),
    F3(KeyboardLayouts.KEY_F3),
    F4(KeyboardLayouts.KEY_F4),
    F5(KeyboardLayouts.KEY_F5),
    F6(KeyboardLayouts.KEY_F6),
    F7(KeyboardLayouts.KEY_F7),
    F8(KeyboardLayouts.KEY_F8),
    F9(KeyboardLayouts.KEY_F9),
    F10(KeyboardLayouts.KEY_F10),
    F11(KeyboardLayouts.KEY_F11),
    F12(KeyboardLayouts.KEY_F12),
    ;

    val label: String get() = MediaKeyNames.keyName(hidCode)
}

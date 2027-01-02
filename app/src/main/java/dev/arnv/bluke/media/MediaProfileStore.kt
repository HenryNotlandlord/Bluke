package dev.arnv.bluke.media

import android.content.SharedPreferences
import androidx.core.content.edit
import org.json.JSONArray
import org.json.JSONObject

/**
 * JSON 配置编解码。当前版本 3：预设按行为类型收敛，旧品牌预设/旧自定义配置/YouTube 配置逐项迁移。
 * 迁移可重复执行：写出后版本为 3，再次读取不会再迁移。
 */
object MediaProfileJson {
    const val SCHEMA_VERSION = MediaDefaults.SCHEMA_VERSION

    fun encode(config: MediaProfileConfig): String {
        val root = JSONObject()
        root.put("schemaVersion", SCHEMA_VERSION)
        config.manualHost?.let { root.put("manualHost", it.id) }
        val active = JSONObject()
        config.activeProfileIdByHost.forEach { (host, id) -> active.put(host.id, id) }
        root.put("activeProfileIdByHost", active)
        root.put("gestureEnabled", config.gestureEnabled)
        root.put("gestureSensitivity", config.gestureSensitivity.toDouble())
        root.put("forceShowAll", config.forceShowAll)
        root.put(
            "watchdogMillis",
            config.watchdogMillis.coerceIn(MediaDefaults.WATCHDOG_MIN_MILLIS, MediaDefaults.WATCHDOG_MAX_MILLIS),
        )
        root.put(
            "longPressThresholdMs",
            config.longPressThresholdMs.coerceIn(
                MediaDefaults.LONG_PRESS_THRESHOLD_MIN,
                MediaDefaults.LONG_PRESS_THRESHOLD_MAX,
            ),
        )
        root.put(
            "progressHoldMs",
            config.progressHoldMs.coerceIn(MediaDefaults.PROGRESS_HOLD_MIN, MediaDefaults.PROGRESS_HOLD_MAX),
        )
        root.put(
            "blindHoldMs",
            config.blindHoldMs.coerceIn(MediaDefaults.AUTO_LONG_PRESS_MIN, MediaDefaults.AUTO_LONG_PRESS_MAX),
        )
        root.put(
            "blindSwipeTravelUnits",
            config.blindSwipeTravelUnits.coerceIn(
                MediaDefaults.BLIND_SWIPE_TRAVEL_MIN, MediaDefaults.BLIND_SWIPE_TRAVEL_MAX,
            ),
        )
        root.put(
            "blindSwipeMinVelocityDpPerSec",
            config.blindSwipeMinVelocityDpPerSec.coerceIn(
                MediaDefaults.BLIND_SWIPE_VELOCITY_MIN, MediaDefaults.BLIND_SWIPE_VELOCITY_MAX,
            ),
        )
        root.put(
            "blindSwipeMinDistanceDp",
            config.blindSwipeMinDistanceDp.coerceIn(
                MediaDefaults.BLIND_SWIPE_DISTANCE_MIN, MediaDefaults.BLIND_SWIPE_DISTANCE_MAX,
            ),
        )
        val profiles = JSONArray()
        config.profiles.forEach { profile ->
            val p = JSONObject()
            p.put("id", profile.id)
            p.put("name", profile.name)
            p.put("category", profile.category.id)
            p.put("builtIn", profile.builtIn)
            profile.baseProfileId?.let { p.put("baseProfileId", it) }
            val bindings = JSONObject()
            MediaAction.entries.forEach { action ->
                bindings.put(action.id, encodeBinding(profile.binding(action)))
            }
            p.put("bindings", bindings)
            profiles.put(p)
        }
        root.put("profiles", profiles)
        return root.toString(2)
    }

    private fun encodeBinding(binding: ActionBinding): JSONObject {
        val o = JSONObject()
        o.put("channel", binding.channel.id)
        binding.consumerUsage?.let { o.put("consumerUsage", it) }
        binding.keyCode?.let { o.put("keyCode", it) }
        val mods = JSONArray()
        binding.modifiers.forEach { mods.put(it) }
        o.put("modifiers", mods)
        o.put("repeatIntervalMs", binding.repeatIntervalMs)
        o.put("comboPulse", binding.comboPulse)
        if (binding.wheelSteps != 0) o.put("wheelSteps", binding.wheelSteps)
        if (binding.wheelGrid != MediaDefaults.WHEEL_GRID_DEFAULT) o.put("wheelGrid", binding.wheelGrid)
        if (binding.macroHoldMs != 0) o.put("macroHoldMs", binding.macroHoldMs)
        if (binding.macroStepX != 0) o.put("macroStepX", binding.macroStepX)
        if (binding.macroStepY != 0) o.put("macroStepY", binding.macroStepY)
        if (binding.macroSteps != 0) o.put("macroSteps", binding.macroSteps)
        if (binding.macroContinuous) o.put("macroContinuous", true)
        return o
    }

    fun decode(text: String): Result<MediaProfileConfig> = runCatching {
        val root = JSONObject(text)
        val version = if (root.has("schemaVersion")) root.getInt("schemaVersion") else 0
        if (version > SCHEMA_VERSION) {
            error("不支持的配置版本 $version（当前 $SCHEMA_VERSION）")
        }
        val manualHost = if (root.has("manualHost") && !root.isNull("manualHost")) {
            HostFamily.fromId(root.optString("manualHost"))
        } else {
            null
        }
        val profilesJson = root.optJSONArray("profiles") ?: error("缺少预设列表")
        if (profilesJson.length() == 0) error("预设列表为空")
        val strict = version >= SCHEMA_VERSION
        val decodedProfiles = mutableListOf<MediaProfile>()
        for (i in 0 until profilesJson.length()) {
            val p = profilesJson.getJSONObject(i)
            val id = p.optString("id").takeIf { it.isNotBlank() } ?: error("预设缺少编号")
            if (decodedProfiles.any { it.id == id }) error("预设编号重复: $id")
            val name = p.optString("name").takeIf { it.isNotBlank() } ?: id
            val category = ProfileCategory.fromId(p.optString("category")) ?: ProfileCategory.SYSTEM
            val builtIn = p.optBoolean("builtIn", false)
            val baseProfileId = p.optString("baseProfileId").takeIf { it.isNotBlank() }
            val bindingsJson = p.optJSONObject("bindings") ?: JSONObject()
            val bindings = mutableMapOf<MediaAction, ActionBinding>()
            MediaAction.entries.forEach { action ->
                val b = bindingsJson.optJSONObject(action.id)
                bindings[action] = if (b == null) ActionBinding() else decodeBinding(b)
            }
            val profile = MediaProfile(id, name, category, builtIn, bindings, baseProfileId)
            if (strict) {
                MediaAction.entries.forEach { action ->
                    val err = MediaDefaults.validateBinding(profile.binding(action), profile)
                    if (err != null) error("$name / ${action.label}: $err")
                }
            }
            decodedProfiles += profile
        }
        val activeRaw = mutableMapOf<HostFamily, String>()
        root.optJSONObject("activeProfileIdByHost")?.let { obj ->
            obj.keys().forEach { key ->
                val host = HostFamily.fromId(key) ?: return@forEach
                val profileId = obj.optString(key)
                if (profileId.isNotBlank()) activeRaw[host] = profileId
            }
        }
        val gestureEnabled = root.optBoolean("gestureEnabled", false)
        val gestureSensitivity = root.optDouble("gestureSensitivity", 1.0)
            .toFloat().coerceIn(0.3f, 3f)
        val forceShowAll = root.optBoolean("forceShowAll", false)
        val watchdogMillis = root.optInt("watchdogMillis", MediaDefaults.WATCHDOG_DEFAULT_MILLIS)
            .coerceIn(MediaDefaults.WATCHDOG_MIN_MILLIS, MediaDefaults.WATCHDOG_MAX_MILLIS)
        val longPressThresholdMs = root.optInt(
            "longPressThresholdMs",
            MediaDefaults.LONG_PRESS_THRESHOLD_DEFAULT,
        ).coerceIn(MediaDefaults.LONG_PRESS_THRESHOLD_MIN, MediaDefaults.LONG_PRESS_THRESHOLD_MAX)
        val progressHoldMs = root.optInt("progressHoldMs", MediaDefaults.PROGRESS_HOLD_DEFAULT)
            .coerceIn(MediaDefaults.PROGRESS_HOLD_MIN, MediaDefaults.PROGRESS_HOLD_MAX)
        val blindHoldMs = root.optInt("blindHoldMs", MediaDefaults.BLIND_HOLD_DEFAULT)
            .coerceIn(MediaDefaults.AUTO_LONG_PRESS_MIN, MediaDefaults.AUTO_LONG_PRESS_MAX)
        val blindSwipeTravelUnits = root.optInt(
            "blindSwipeTravelUnits",
            MediaDefaults.BLIND_SWIPE_TRAVEL_DEFAULT,
        ).coerceIn(MediaDefaults.BLIND_SWIPE_TRAVEL_MIN, MediaDefaults.BLIND_SWIPE_TRAVEL_MAX)
        val blindSwipeMinVelocityDpPerSec = root.optInt(
            "blindSwipeMinVelocityDpPerSec",
            MediaDefaults.BLIND_SWIPE_VELOCITY_DEFAULT,
        ).coerceIn(MediaDefaults.BLIND_SWIPE_VELOCITY_MIN, MediaDefaults.BLIND_SWIPE_VELOCITY_MAX)
        val blindSwipeMinDistanceDp = root.optInt(
            "blindSwipeMinDistanceDp",
            MediaDefaults.BLIND_SWIPE_DISTANCE_DEFAULT,
        ).coerceIn(MediaDefaults.BLIND_SWIPE_DISTANCE_MIN, MediaDefaults.BLIND_SWIPE_DISTANCE_MAX)

        if (strict) {
            // 旧版内置系统/短视频预设刷新为最新默认（能力矩阵与整页翻页键修正）；
            // 用户改过的预设会存为副本，其他内置预设的导入/导出保持原样。
            val latestDefaults = MediaDefaults.defaultProfiles().associateBy { it.id }
            val K = dev.arnv.bluke.ui.KeyboardLayouts
            fun needsLegacyRefresh(profile: MediaProfile): Boolean = when (profile.id) {
                // 旧短视频内置默认（滚轮 ±6、方向键、空格播放暂停、PageDown/PageUp、系统播放/暂停键 0xCD、未绑定）
                // 刷新为最新默认：长行程连续小步滚轮上下条 + 鼠标左键点击画面中心播放/暂停，
                // 并补齐快退/快进、倍速、亮度绑定。
                MediaDefaults.SHORT_VIDEO_ID -> {
                    val latest = latestDefaults[MediaDefaults.SHORT_VIDEO_ID]
                    latest == null || profile.bindings != latest.bindings
                }
                // 旧番茄型内置默认（滚轮上下条、按住左键不拖动、短促宏）刷新为自动补长按宏。
                MediaDefaults.FANQIE_DRAMA_ID -> {
                    val latest = latestDefaults[MediaDefaults.FANQIE_DRAMA_ID]
                    latest == null || profile.bindings != latest.bindings
                }
                // 旧系统默认绑定了视频全屏/快退快进/亮度/换源/倍速，或主键不是系统媒体键。
                MediaDefaults.SYSTEM_ID ->
                    MediaAction.entries.any { action ->
                        action !in MediaDefaults.allowedActions(profile) && profile.binding(action).isBound
                    } ||
                        listOf(MediaAction.PLAY_PAUSE, MediaAction.PREV, MediaAction.NEXT).any {
                            profile.binding(it).channel != MediaChannel.CONSUMER
                        }
                // 旧通用网页默认把换源/倍速绑在 F4/F6；新默认不绑定，仅可可脚本保留 F4/F6。
                MediaDefaults.WEB_ID ->
                    profile.binding(MediaAction.SOURCE_SWITCH) == MediaDefaults.keyTap(K.KEY_F4) ||
                        profile.binding(MediaAction.SPEED) == MediaDefaults.keyTap(K.KEY_F6)
                else -> false
            }
            val refreshedBase = decodedProfiles.map { profile ->
                if (profile.builtIn && needsLegacyRefresh(profile)) {
                    latestDefaults[profile.id] ?: profile
                } else {
                    profile
                }
            }
            // 新增的番茄型短剧预设在旧配置中不存在时补上，旧数据不丢。
            val refreshed = if (refreshedBase.none { it.id == MediaDefaults.FANQIE_DRAMA_ID }) {
                val insertAt = refreshedBase.indexOfFirst { it.id == MediaDefaults.CUSTOM_ID }
                    .takeIf { it >= 0 } ?: refreshedBase.size
                latestDefaults[MediaDefaults.FANQIE_DRAMA_ID]?.let { fanqie ->
                    refreshedBase.toMutableList().apply { add(insertAt, fanqie) }
                } ?: refreshedBase
            } else {
                refreshedBase
            }
            val ids = refreshed.mapTo(mutableSetOf()) { it.id }
            val fallback = if (MediaDefaults.SYSTEM_ID in ids) MediaDefaults.SYSTEM_ID else refreshed.first().id
            val active = activeRaw.mapValues { (_, id) -> if (id in ids) id else fallback }
            MediaProfileConfig(
                schemaVersion = SCHEMA_VERSION,
                manualHost = manualHost,
                activeProfileIdByHost = active,
                profiles = refreshed,
                gestureEnabled = gestureEnabled,
                gestureSensitivity = gestureSensitivity,
                forceShowAll = forceShowAll,
                watchdogMillis = watchdogMillis,
                longPressThresholdMs = longPressThresholdMs,
                progressHoldMs = progressHoldMs,
                blindHoldMs = blindHoldMs,
                blindSwipeTravelUnits = blindSwipeTravelUnits,
                blindSwipeMinVelocityDpPerSec = blindSwipeMinVelocityDpPerSec,
                blindSwipeMinDistanceDp = blindSwipeMinDistanceDp,
            )
        } else {
            migrateLegacy(
                legacyProfiles = decodedProfiles,
                activeRaw = activeRaw,
                manualHost = manualHost,
                gestureEnabled = gestureEnabled,
                gestureSensitivity = gestureSensitivity,
                forceShowAll = forceShowAll,
                watchdogMillis = watchdogMillis,
                longPressThresholdMs = longPressThresholdMs,
                progressHoldMs = progressHoldMs,
                blindHoldMs = blindHoldMs,
                blindSwipeTravelUnits = blindSwipeTravelUnits,
                blindSwipeMinVelocityDpPerSec = blindSwipeMinVelocityDpPerSec,
                blindSwipeMinDistanceDp = blindSwipeMinDistanceDp,
            )
        }
    }

    private fun isYoutubeProfile(profile: MediaProfile): Boolean =
        profile.id.startsWith("youtube", ignoreCase = true) ||
            profile.name.contains("youtube", ignoreCase = true)

    private fun uniqueId(base: String, used: Set<String>): String {
        if (base !in used) return base
        var i = 2
        while ("${base}_$i" in used) i++
        return "${base}_$i"
    }

    private fun legacyTargetFor(profile: MediaProfile): String? {
        if (isYoutubeProfile(profile)) return MediaDefaults.WEB_ID
        MediaDefaults.legacyPresetTarget(profile.id)?.let { return it }
        return when (profile.category) {
            ProfileCategory.MUSIC -> MediaDefaults.SYSTEM_ID
            ProfileCategory.LONG_VIDEO -> MediaDefaults.WEB_ID
            ProfileCategory.SHORT_VIDEO -> MediaDefaults.SHORT_VIDEO_ID
            else -> null
        }
    }

    /**
     * 旧版本（v1/v2）迁移到 v3：
     * - 删除 YouTube 模板；旧品牌内置预设（按品牌拆分的音乐、长视频、短视频）收敛为行为类型预设，不再保留独立品牌模板；
     * - 内置预设升级为新版默认，旧自定义预设和自定义副本保留为“我的自定义覆盖”场景；
     * - 旧自定义副本的来源（baseProfileId）映射到新的基础预设；
     * - 指向 YouTube、旧品牌或未知预设的选择回退到通用预设。重复读取不会再次迁移。
     */
    private fun migrateLegacy(
        legacyProfiles: List<MediaProfile>,
        activeRaw: Map<HostFamily, String>,
        manualHost: HostFamily?,
        gestureEnabled: Boolean,
        gestureSensitivity: Float,
        forceShowAll: Boolean,
        watchdogMillis: Int,
        longPressThresholdMs: Int,
        progressHoldMs: Int,
        blindHoldMs: Int,
        blindSwipeTravelUnits: Int,
        blindSwipeMinVelocityDpPerSec: Int,
        blindSwipeMinDistanceDp: Int,
    ): MediaProfileConfig {
        val defaults = MediaDefaults.defaultProfiles()
        val defaultIds = defaults.mapTo(mutableSetOf()) { it.id }
        val result = defaults.toMutableList()
        val usedIds = result.mapTo(mutableSetOf()) { it.id }
        val remap = mutableMapOf<String, String>()

        fun mapBaseId(id: String?): String? {
            if (id == null) return null
            if (id in defaultIds) return id
            if (id.startsWith("youtube", ignoreCase = true)) return MediaDefaults.WEB_ID
            MediaDefaults.legacyPresetTarget(id)?.let { return it }
            return null
        }

        legacyProfiles.forEach { legacy ->
            if (isYoutubeProfile(legacy)) {
                remap[legacy.id] = MediaDefaults.WEB_ID
                return@forEach
            }
            if (legacy.builtIn) {
                val target = if (legacy.id in defaultIds) legacy.id else legacyTargetFor(legacy) ?: MediaDefaults.SYSTEM_ID
                remap[legacy.id] = target
                return@forEach
            }
            if (legacy.id == MediaDefaults.CUSTOM_ID) {
                val base = mapBaseId(legacy.baseProfileId) ?: legacyTargetFor(legacy) ?: MediaDefaults.WEB_ID
                val preserved = legacy.copy(
                    id = MediaDefaults.CUSTOM_ID,
                    name = if (legacy.name.isBlank() || legacy.name == "自定义") "我的自定义覆盖" else legacy.name,
                    category = ProfileCategory.CUSTOM,
                    builtIn = false,
                    baseProfileId = base,
                )
                val index = result.indexOfFirst { it.id == MediaDefaults.CUSTOM_ID }
                if (index >= 0) result[index] = preserved
                remap[legacy.id] = MediaDefaults.CUSTOM_ID
                return@forEach
            }
            val newId = if (legacy.id in usedIds) uniqueId("custom_${legacy.id}", usedIds) else legacy.id
            usedIds += newId
            val mappedBase = mapBaseId(legacy.baseProfileId) ?: when (legacy.category) {
                ProfileCategory.MUSIC -> MediaDefaults.SYSTEM_ID
                ProfileCategory.LONG_VIDEO -> MediaDefaults.WEB_ID
                ProfileCategory.SHORT_VIDEO -> MediaDefaults.SHORT_VIDEO_ID
                else -> null
            }
            val migrated = legacy.copy(
                id = newId,
                name = if (newId != legacy.id) "我的-${legacy.name}" else legacy.name,
                category = when (legacy.category) {
                    ProfileCategory.LOCAL_PLAYER -> ProfileCategory.LOCAL_PLAYER
                    ProfileCategory.SYSTEM -> ProfileCategory.CUSTOM
                    else -> ProfileCategory.CUSTOM
                },
                builtIn = false,
                baseProfileId = mappedBase,
            )
            result += migrated
            remap[legacy.id] = newId
        }

        val finalIds = result.mapTo(mutableSetOf()) { it.id }
        val fallback = if (MediaDefaults.SYSTEM_ID in finalIds) MediaDefaults.SYSTEM_ID else result.first().id
        val active = activeRaw.mapNotNull { (host, oldId) ->
            val mapped = remap[oldId] ?: oldId
            host to (if (mapped in finalIds) mapped else fallback)
        }.toMap()

        return MediaProfileConfig(
            schemaVersion = SCHEMA_VERSION,
            manualHost = manualHost,
            activeProfileIdByHost = active,
            profiles = result,
            gestureEnabled = gestureEnabled,
            gestureSensitivity = gestureSensitivity,
            forceShowAll = forceShowAll,
            watchdogMillis = watchdogMillis,
            longPressThresholdMs = longPressThresholdMs,
            progressHoldMs = progressHoldMs,
            blindHoldMs = blindHoldMs,
            blindSwipeTravelUnits = blindSwipeTravelUnits,
            blindSwipeMinVelocityDpPerSec = blindSwipeMinVelocityDpPerSec,
            blindSwipeMinDistanceDp = blindSwipeMinDistanceDp,
        )
    }

    private fun decodeBinding(o: JSONObject): ActionBinding {
        val channelId = o.optString("channel", MediaChannel.UNBOUND.id)
        val channel = MediaChannel.fromId(channelId) ?: error("未知发送方式: $channelId")
        val usage = if (o.has("consumerUsage") && !o.isNull("consumerUsage")) {
            o.getInt("consumerUsage")
        } else {
            null
        }
        val key = if (o.has("keyCode") && !o.isNull("keyCode")) {
            o.getInt("keyCode")
        } else {
            null
        }
        val mods = mutableListOf<Int>()
        o.optJSONArray("modifiers")?.let { array ->
            for (i in 0 until array.length()) mods += array.getInt(i)
        }
        return ActionBinding(
            channel = channel,
            consumerUsage = usage,
            keyCode = key,
            modifiers = mods.distinct(),
            repeatIntervalMs = o.optInt("repeatIntervalMs", MediaDefaults.PULSE_INTERVAL_DEFAULT),
            comboPulse = o.optBoolean("comboPulse", false),
            wheelSteps = o.optInt("wheelSteps", 0),
            wheelGrid = o.optInt("wheelGrid", MediaDefaults.WHEEL_GRID_DEFAULT),
            macroHoldMs = o.optInt("macroHoldMs", 0),
            macroStepX = o.optInt("macroStepX", 0),
            macroStepY = o.optInt("macroStepY", 0),
            macroSteps = o.optInt("macroSteps", 0),
            macroContinuous = o.optBoolean("macroContinuous", false),
        )
    }

    /** 通道切换时补齐该通道需要的字段，仅供旧设置页/迁移使用。 */
    fun normalizeBindingForChannel(
        action: MediaAction,
        previous: ActionBinding,
        channel: MediaChannel,
        profile: MediaProfile,
    ): ActionBinding {
        val fallbackKey = previous.keyCode ?: MediaKeyCatalog.entries.firstOrNull { it.hidCode == 0x2C }?.hidCode
        return when (channel) {
            MediaChannel.UNBOUND -> ActionBinding(channel = MediaChannel.UNBOUND)
            MediaChannel.CONSUMER -> ActionBinding(
                channel = MediaChannel.CONSUMER,
                consumerUsage = arrowAdjustUsage(action, previous.consumerUsage, profile)
                    ?: MediaDefaults.defaultConsumerUsage(action),
            )
            MediaChannel.KEY_TAP -> ActionBinding(
                channel = MediaChannel.KEY_TAP,
                keyCode = fallbackKey ?: MediaDefaults.keyTap(0x2C).keyCode,
            )
            MediaChannel.HOLD_NATIVE -> ActionBinding(
                channel = MediaChannel.HOLD_NATIVE,
                keyCode = previous.keyCode ?: arrowDefaultKey(action),
            )
            MediaChannel.PULSE_REPEAT -> ActionBinding(
                channel = MediaChannel.PULSE_REPEAT,
                keyCode = previous.keyCode ?: arrowDefaultKey(action),
                repeatIntervalMs = previous.repeatIntervalMs.coerceIn(
                    MediaDefaults.PULSE_INTERVAL_MIN, MediaDefaults.PULSE_INTERVAL_MAX,
                ),
            )
            MediaChannel.COMBO -> ActionBinding(
                channel = MediaChannel.COMBO,
                keyCode = previous.keyCode ?: arrowDefaultKey(action),
                modifiers = previous.modifiers,
                repeatIntervalMs = previous.repeatIntervalMs.coerceIn(
                    MediaDefaults.PULSE_INTERVAL_MIN, MediaDefaults.PULSE_INTERVAL_MAX,
                ),
                comboPulse = previous.comboPulse,
            )
            MediaChannel.WHEEL -> ActionBinding(
                channel = MediaChannel.WHEEL,
                wheelSteps = previous.wheelSteps.takeIf { it != 0 } ?: when (action) {
                    MediaAction.NEXT -> -MediaDefaults.SHORT_WHEEL_STEPS
                    MediaAction.PREV -> MediaDefaults.SHORT_WHEEL_STEPS
                    else -> -MediaDefaults.SHORT_WHEEL_STEPS
                },
                repeatIntervalMs = (if (previous.channel == MediaChannel.WHEEL) {
                    previous.repeatIntervalMs
                } else {
                    MediaDefaults.WHEEL_INTERVAL_DEFAULT
                }).coerceIn(MediaDefaults.WHEEL_INTERVAL_MIN, MediaDefaults.WHEEL_INTERVAL_MAX),
                wheelGrid = previous.wheelGrid.coerceIn(
                    MediaDefaults.WHEEL_GRID_MIN, MediaDefaults.WHEEL_GRID_MAX,
                ),
            )
            MediaChannel.MOUSE_CLICK -> ActionBinding(channel = MediaChannel.MOUSE_CLICK)
            MediaChannel.MOUSE_MACRO -> MediaDefaults.mouseMacro(
                holdMs = previous.macroHoldMs.takeIf { previous.channel == MediaChannel.MOUSE_MACRO }
                    ?: MediaDefaults.MACRO_HOLD_DEFAULT,
                stepX = if (previous.channel == MediaChannel.MOUSE_MACRO) previous.macroStepX else 0,
                stepY = if (previous.channel == MediaChannel.MOUSE_MACRO) previous.macroStepY else -MediaDefaults.MACRO_STEP_DEFAULT,
                steps = if (previous.channel == MediaChannel.MOUSE_MACRO) previous.macroSteps else MediaDefaults.MACRO_STEPS_DEFAULT,
                intervalMs = if (previous.channel == MediaChannel.MOUSE_MACRO) previous.repeatIntervalMs
                    else MediaDefaults.MACRO_INTERVAL_DEFAULT,
                continuous = if (previous.channel == MediaChannel.MOUSE_MACRO) previous.macroContinuous
                    else action == MediaAction.SPEED && MediaDefaults.shortFlavorOf(profile) == ShortVideoFlavor.KUAISHOU,
            )
        }
    }

    private fun arrowAdjustUsage(
        action: MediaAction,
        previousUsage: Int?,
        profile: MediaProfile,
    ): Int? {
        if (action != MediaAction.REWIND && action != MediaAction.FAST_FORWARD) return null
        val seekAllowed = profile.category == ProfileCategory.LOCAL_PLAYER ||
            MediaDefaults.presetCategory(profile) == ProfileCategory.SHORT_VIDEO
        if (!seekAllowed) {
            return previousUsage?.takeIf { !dev.arnv.bluke.bluetooth.isLocalPlayerOnlyConsumerUsage(it) }
        }
        return previousUsage ?: MediaDefaults.defaultConsumerUsage(action)
    }

    private fun arrowDefaultKey(action: MediaAction): Int = when (action) {
        MediaAction.REWIND -> dev.arnv.bluke.ui.KeyboardLayouts.KEY_LEFT
        MediaAction.FAST_FORWARD -> dev.arnv.bluke.ui.KeyboardLayouts.KEY_RIGHT
        else -> MediaDefaults.keyTap(dev.arnv.bluke.ui.KeyboardLayouts.KEY_SPACE).keyCode
            ?: dev.arnv.bluke.ui.KeyboardLayouts.KEY_SPACE
    }
}

/**
 * 媒体预设与候选修复的唯一持久化仓库；设置页、媒体面板、手势共用。
 */
class MediaProfileStore(private val prefs: SharedPreferences) {
    fun load(): MediaProfileConfig {
        val raw = prefs.getString(KEY, null) ?: return MediaDefaults.defaultConfig()
        return MediaProfileJson.decode(raw).getOrElse { MediaDefaults.defaultConfig() }
    }

    fun save(config: MediaProfileConfig): MediaProfileConfig {
        val normalized = config.copy(schemaVersion = MediaProfileJson.SCHEMA_VERSION)
        prefs.edit { putString(KEY, MediaProfileJson.encode(normalized)) }
        return normalized
    }

    fun resetAll(): MediaProfileConfig = save(MediaDefaults.defaultConfig())

    /**
     * 保存单键候选修复。首次修改内置预设时自动深拷贝为“我的-原预设名”并设为当前预设，
     * 内置模板保持不变；后续修改直接写入当前自定义场景。
     */
    fun saveBindingEdit(
        config: MediaProfileConfig,
        profileId: String,
        action: MediaAction,
        newBinding: ActionBinding,
    ): MediaProfileConfig {
        val profile = config.profileById(profileId) ?: return config
        if (newBinding.isBound && MediaDefaults.validateBinding(newBinding, profile) != null) return config
        if (profile.builtIn) {
            val copyId = uniqueCustomCopyId(config, profile.id)
            val copy = profile.copy(
                id = copyId,
                name = "我的-${profile.name}",
                category = ProfileCategory.CUSTOM,
                builtIn = false,
                bindings = profile.bindings + (action to newBinding),
                baseProfileId = profile.id,
            )
            val withCopy = config.withAddedProfile(copy)
            return save(activate(withCopy, copyId))
        }
        return save(config.withProfile(profile.withBinding(action, newBinding)))
    }

    /** 复制当前预设为“我的”自定义场景并设为当前场景。 */
    fun copyProfile(config: MediaProfileConfig, profileId: String): MediaProfileConfig {
        val profile = config.profileById(profileId) ?: return config
        val copyId = uniqueCustomCopyId(config, profile.id)
        val copy = profile.copy(
            id = copyId,
            name = "我的-${profile.name.removePrefix("我的-")}",
            category = ProfileCategory.CUSTOM,
            builtIn = false,
            bindings = profile.bindings,
            baseProfileId = profile.baseProfileId ?: profile.id,
        )
        return save(activate(config.withAddedProfile(copy), copyId))
    }

    /**
     * 新建我的场景/站点覆盖：可以从基础模板复制，也可以从空白开始；
     * 新建后自动设为当前场景。
     */
    fun createCustomProfile(
        config: MediaProfileConfig,
        name: String,
        baseProfileId: String?,
        fromBlank: Boolean = false,
    ): MediaProfileConfig {
        val base = if (fromBlank) null else {
            config.profileById(baseProfileId)
                ?: MediaDefaults.defaultProfiles().firstOrNull { it.id == baseProfileId }
        }
        val id = uniqueCustomCopyId(config, base?.id ?: "scene")
        val bindings = if (base == null) {
            MediaAction.entries.associateWith { ActionBinding() }
        } else {
            base.bindings
        }
        val baseId = when {
            base == null -> null
            base.builtIn -> base.id
            else -> base.baseProfileId
        }
        val profile = MediaProfile(
            id = id,
            name = name.trim().ifBlank { "我的场景" },
            category = ProfileCategory.CUSTOM,
            builtIn = false,
            bindings = bindings,
            baseProfileId = baseId,
        )
        return save(activate(config.withAddedProfile(profile), id))
    }

    /** 重命名自定义场景。 */
    fun renameProfile(config: MediaProfileConfig, profileId: String, newName: String): MediaProfileConfig {
        val profile = config.profileById(profileId) ?: return config
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) return config
        return save(config.withProfile(profile.copy(name = trimmed)))
    }

    /** 只删除自定义场景；内置基础预设不可删除。 */
    fun deleteProfile(config: MediaProfileConfig, profileId: String): MediaProfileConfig {
        val profile = config.profileById(profileId) ?: return config
        if (profile.builtIn) return config
        return save(config.withRemovedProfile(profileId))
    }

    /** 恢复单个动作的默认键；自定义场景按来源预设恢复，空白场景恢复为未绑定。 */
    fun restoreBinding(
        config: MediaProfileConfig,
        profileId: String,
        action: MediaAction,
    ): MediaProfileConfig {
        val profile = config.profileById(profileId) ?: return config
        val default = MediaDefaults.defaultBindingFor(action, profile)
        return save(config.withProfile(profile.withBinding(action, default)))
    }

    /** 恢复整个预设/场景；内置预设恢复默认，自定义场景恢复来源预设，空白场景清空绑定。 */
    fun resetProfile(config: MediaProfileConfig, profileId: String): MediaProfileConfig {
        val current = config.profileById(profileId) ?: return config
        val defaults = MediaDefaults.defaultProfiles()
        val replacement = if (current.builtIn) {
            defaults.firstOrNull { it.id == current.id }?.copy(name = current.name) ?: current
        } else {
            val base = current.baseProfileId?.let { id -> defaults.firstOrNull { it.id == id } }
            current.copy(
                bindings = base?.bindings ?: MediaAction.entries.associateWith { ActionBinding() },
                category = ProfileCategory.CUSTOM,
                builtIn = false,
            )
        }
        return save(config.withProfile(replacement))
    }

    private fun uniqueCustomCopyId(config: MediaProfileConfig, baseId: String): String {
        val used = config.profiles.mapTo(mutableSetOf()) { it.id }
        var candidate = "custom_$baseId"
        var index = 2
        while (candidate in used) {
            candidate = "custom_${baseId}_$index"
            index++
        }
        return candidate
    }

    private fun activate(config: MediaProfileConfig, profileId: String): MediaProfileConfig =
        if (config.manualHost == null) {
            config.copy(activeProfileIdByHost = HostFamily.entries.associateWith { profileId })
        } else {
            config.withActiveProfile(config.manualHost, profileId)
        }

    companion object {
        /** 沿用同一个键名，旧版本保存的 JSON 会在读取时迁移到 v2。 */
        const val KEY = "media_profile_config_v1"
    }
}

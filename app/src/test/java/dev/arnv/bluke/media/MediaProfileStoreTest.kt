package dev.arnv.bluke.media

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.arnv.bluke.ui.KeyboardLayouts
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MediaProfileStoreTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private fun newPrefs() = context.getSharedPreferences("media-store-test", Context.MODE_PRIVATE).also {
        it.edit().clear().commit()
    }

    @Test
    fun encodeDecodeRoundTripsProfilesBindingsWatchdogAndBasePreset() {
        val config = MediaDefaults.defaultConfig()
            .withActiveProfile(HostFamily.IOS, MediaDefaults.WEB_ID)
            .withActiveProfile(HostFamily.WINDOWS, MediaDefaults.KEKE_SCRIPT_ID)
            .copy(
                manualHost = HostFamily.WINDOWS,
                gestureEnabled = true,
                gestureSensitivity = 1.4f,
                forceShowAll = true,
                watchdogMillis = 7_000,
                longPressThresholdMs = 600,
                progressHoldMs = 1_400,
                blindHoldMs = 1_200,
                blindSwipeTravelUnits = 64,
                blindSwipeMinVelocityDpPerSec = 650,
                blindSwipeMinDistanceDp = 44,
            )
            .withProfile(
                MediaDefaults.defaultConfig().profiles.first { it.id == MediaDefaults.WEB_ID }
                    .withBinding(
                        MediaAction.NEXT,
                        ActionBinding(
                            channel = MediaChannel.COMBO,
                            keyCode = 0x11,
                            modifiers = listOf(0xE0, 0xE1),
                            repeatIntervalMs = 90,
                            comboPulse = true,
                        ),
                    ),
            )
            .withAddedProfile(
                MediaProfile(
                    id = "custom_web",
                    name = "我的-网页",
                    category = ProfileCategory.CUSTOM,
                    builtIn = false,
                    bindings = MediaDefaults.defaultConfig().profiles.first { it.id == MediaDefaults.WEB_ID }.bindings,
                    baseProfileId = MediaDefaults.WEB_ID,
                ),
            )
        val json = MediaProfileJson.encode(config)
        val decoded = MediaProfileJson.decode(json).getOrThrow()
        assertEquals(3, MediaProfileJson.SCHEMA_VERSION)
        assertEquals(3, decoded.schemaVersion)
        assertEquals(HostFamily.WINDOWS, decoded.manualHost)
        assertTrue(decoded.gestureEnabled)
        assertTrue(decoded.forceShowAll)
        assertEquals(1.4f, decoded.gestureSensitivity, 0.001f)
        assertEquals(7_000, decoded.watchdogMillis)
        assertEquals(600, decoded.longPressThresholdMs)
        assertEquals(1_400, decoded.progressHoldMs)
        assertEquals(1_200, decoded.blindHoldMs)
        assertEquals(64, decoded.blindSwipeTravelUnits)
        assertEquals(650, decoded.blindSwipeMinVelocityDpPerSec)
        assertEquals(44, decoded.blindSwipeMinDistanceDp)
        assertEquals(MediaDefaults.WEB_ID, decoded.activeProfileId(HostFamily.IOS))
        assertEquals(MediaDefaults.KEKE_SCRIPT_ID, decoded.activeProfileId(HostFamily.WINDOWS))
        assertEquals(config.profiles.map { it.id }, decoded.profiles.map { it.id })
        assertEquals(MediaDefaults.WEB_ID, decoded.profileById("custom_web")!!.baseProfileId)
        config.profiles.forEach { original ->
            val copy = decoded.profiles.first { it.id == original.id }
            MediaAction.entries.forEach { action ->
                assertEquals(original.binding(action), copy.binding(action))
            }
        }
    }

    @Test
    fun importRejectsNewerSchemaInvalidChannelAndUndeclaredUsage() {
        assertTrue(MediaProfileJson.decode("not json").isFailure)
        assertTrue(MediaProfileJson.decode("""{"schemaVersion":99,"profiles":[]}""").isFailure)
        val valid = MediaProfileJson.encode(MediaDefaults.defaultConfig())
        val badChannel = valid.replace("\"channel\": \"consumer\"", "\"channel\": \"magic\"")
        assertTrue(MediaProfileJson.decode(badChannel).isFailure)
        val badUsage = valid.replace("\"consumerUsage\": 205", "\"consumerUsage\": 1200")
        assertTrue(MediaProfileJson.decode(badUsage).isFailure)
        val localOnlyInWeb = MediaProfileJson.encode(
            MediaDefaults.defaultConfig().withProfile(
                MediaDefaults.defaultConfig().profiles.first { it.id == MediaDefaults.WEB_ID }
                    .withBinding(
                        MediaAction.REWIND,
                        ActionBinding(channel = MediaChannel.CONSUMER, consumerUsage = 0xB4),
                    ),
            ),
        )
        assertTrue(MediaProfileJson.decode(localOnlyInWeb).isFailure)
    }

    @Test
    fun legacyV1WithYoutubeMigratesSafelyToNewPresetsAndIsIdempotent() {
        val legacy = """
            {
              "schemaVersion": 1,
              "manualHost": "ios",
              "activeProfileIdByHost": { "ios": "youtube_template", "windows": "removed_unknown_id" },
              "gestureEnabled": true,
              "gestureSensitivity": 1.25,
              "forceShowAll": false,
              "profiles": [
                {
                  "id": "system",
                  "name": "通用/系统播放器",
                  "category": "system",
                  "builtIn": true,
                  "bindings": { "play_pause": { "channel": "consumer", "consumerUsage": 205 } }
                },
                {
                  "id": "web",
                  "name": "网页/浏览器视频（通用）",
                  "category": "web",
                  "builtIn": true,
                  "bindings": {
                    "play_pause": { "channel": "key_tap", "keyCode": 44 },
                    "next": { "channel": "unbound" },
                    "prev": { "channel": "unbound" }
                  }
                },
                {
                  "id": "youtube_template",
                  "name": "YouTube 模板（可编辑，不保证）",
                  "category": "web",
                  "builtIn": true,
                  "bindings": {}
                },
                {
                  "id": "custom_old",
                  "name": "我的旧站点",
                  "category": "web",
                  "builtIn": false,
                  "bindings": {
                    "play_pause": { "channel": "key_tap", "keyCode": 14 }
                  }
                }
              ]
            }
        """.trimIndent()
        val migrated = MediaProfileJson.decode(legacy).getOrThrow()
        assertEquals(3, migrated.schemaVersion)
        assertEquals(MediaDefaults.WATCHDOG_DEFAULT_MILLIS, migrated.watchdogMillis)
        assertTrue(migrated.gestureEnabled)
        assertEquals(1.25f, migrated.gestureSensitivity, 0.001f)
        assertTrue(migrated.profiles.none { it.id.contains("youtube", true) })
        assertTrue(migrated.profiles.none { it.name.contains("youtube", true) })
        // Built-in web is upgraded: prev/next are now bound.
        val web = migrated.profileById(MediaDefaults.WEB_ID)!!
        assertTrue(web.binding(MediaAction.NEXT).isBound)
        assertTrue(web.binding(MediaAction.PREV).isBound)
        // New behavior presets exist; old brand templates do not.
        assertNotNull(migrated.profileById(MediaDefaults.KEKE_SCRIPT_ID))
        assertNotNull(migrated.profileById(MediaDefaults.SHORT_VIDEO_ID))
        assertNull(migrated.profileById("music_kugou"))
        assertNull(migrated.profileById("long_bilibili"))
        assertNull(migrated.profileById("short_douyin"))
        // Old custom site is preserved.
        val custom = migrated.profileById("custom_old")!!
        assertEquals("我的旧站点", custom.name)
        assertEquals(KeyboardLayouts.KEY_K, custom.binding(MediaAction.PLAY_PAUSE).keyCode)
        assertEquals(ProfileCategory.CUSTOM, custom.category)
        // YouTube selection falls back to web; unknown profile id falls back to generic system.
        assertEquals(MediaDefaults.WEB_ID, migrated.activeProfileId(HostFamily.IOS))
        assertEquals(MediaDefaults.SYSTEM_ID, migrated.activeProfileId(HostFamily.WINDOWS))

        // Idempotent: encode the migrated config and decode again -> identical profile list.
        val json = MediaProfileJson.encode(migrated)
        val again = MediaProfileJson.decode(json).getOrThrow()
        assertEquals(migrated.profiles.map { it.id }, again.profiles.map { it.id })
        assertEquals(migrated.activeProfileIdByHost, again.activeProfileIdByHost)
        assertEquals(3, again.schemaVersion)
    }

    @Test
    fun legacyV2BrandPresetsConvergeAndCustomCopiesKeepTheirEdits() {
        val legacy = """
            {
              "schemaVersion": 2,
              "manualHost": "ios",
              "activeProfileIdByHost": {
                "ios": "music_kugou",
                "windows": "long_bilibili",
                "android": "short_douyin",
                "other": "custom_music_kugou"
              },
              "gestureEnabled": false,
              "profiles": [
                { "id": "system", "name": "通用/系统播放器", "category": "system", "builtIn": true, "bindings": {} },
                { "id": "web", "name": "网页/浏览器视频（通用）", "category": "web", "builtIn": true, "bindings": {} },
                { "id": "keke_script", "name": "可可影视脚本（F4/F6/F7至F12）", "category": "script", "builtIn": true, "bindings": {} },
                { "id": "music_kugou", "name": "酷狗音乐（客户端版）", "category": "music", "builtIn": true, "bindings": {} },
                { "id": "long_bilibili", "name": "哔哩哔哩（网页版）", "category": "long_video", "builtIn": true, "bindings": {} },
                { "id": "short_douyin", "name": "抖音（网页版）", "category": "short_video", "builtIn": true, "bindings": {} },
                {
                  "id": "custom_music_kugou",
                  "name": "我的-酷狗覆盖",
                  "category": "custom",
                  "builtIn": false,
                  "baseProfileId": "music_kugou",
                  "bindings": { "play_pause": { "channel": "key_tap", "keyCode": 44 } }
                }
              ]
            }
        """.trimIndent()
        val migrated = MediaProfileJson.decode(legacy).getOrThrow()
        assertEquals(3, migrated.schemaVersion)
        assertNull(migrated.profileById("music_kugou"))
        assertNull(migrated.profileById("long_bilibili"))
        assertNull(migrated.profileById("short_douyin"))
        // Old brand selections converge to behavior presets.
        assertEquals(MediaDefaults.SYSTEM_ID, migrated.activeProfileId(HostFamily.IOS))
        assertEquals(MediaDefaults.WEB_ID, migrated.activeProfileId(HostFamily.WINDOWS))
        assertEquals(MediaDefaults.SHORT_VIDEO_ID, migrated.activeProfileId(HostFamily.ANDROID))
        // Old custom copy survives and its base points at the new behavior preset.
        val kept = migrated.profileById("custom_music_kugou")!!
        assertEquals("我的-酷狗覆盖", kept.name)
        assertEquals(MediaDefaults.SYSTEM_ID, kept.baseProfileId)
        assertEquals(ProfileCategory.CUSTOM, kept.category)
        assertEquals(KeyboardLayouts.KEY_SPACE, kept.binding(MediaAction.PLAY_PAUSE).keyCode)
        assertEquals("custom_music_kugou", migrated.activeProfileId(HostFamily.OTHER))

        val again = MediaProfileJson.decode(MediaProfileJson.encode(migrated)).getOrThrow()
        assertEquals(migrated.profiles.map { it.id }, again.profiles.map { it.id })
        assertEquals(migrated.activeProfileIdByHost, again.activeProfileIdByHost)
    }

    @Test
    fun legacyV0UnknownCategoryAndUnknownActiveProfileFallBackToGeneric() {
        val legacy = """
            {
              "schemaVersion": 0,
              "activeProfileIdByHost": { "other": "nope" },
              "profiles": [
                {
                  "id": "system",
                  "name": "旧系统",
                  "category": "system",
                  "builtIn": true,
                  "bindings": {
                    "play_pause": { "channel": "consumer", "consumerUsage": 205 }
                  }
                },
                {
                  "id": "weird",
                  "name": "奇怪配置",
                  "category": "not_a_category",
                  "builtIn": false,
                  "bindings": {}
                }
              ]
            }
        """.trimIndent()
        val config = MediaProfileJson.decode(legacy).getOrThrow()
        assertEquals(3, config.schemaVersion)
        assertNull(config.manualHost)
        assertFalse(config.gestureEnabled)
        assertFalse(config.forceShowAll)
        assertEquals(MediaDefaults.WATCHDOG_DEFAULT_MILLIS, config.watchdogMillis)
        assertEquals(MediaDefaults.SYSTEM_ID, config.activeProfileId(HostFamily.OTHER))
        assertNotNull(config.profileById("weird"))
        assertEquals(ProfileCategory.CUSTOM, config.profileById("weird")!!.category)
        assertEquals(
            MediaChannel.CONSUMER,
            config.profileById(MediaDefaults.SYSTEM_ID)!!.binding(MediaAction.PLAY_PAUSE).channel,
        )
        assertFalse(config.profileById(MediaDefaults.SYSTEM_ID)!!.binding(MediaAction.REWIND).isBound)
    }

    @Test
    fun firstEditOfBuiltInDeepCopiesToMineAndKeepsBuiltInUntouched() {
        val prefs = newPrefs()
        val store = MediaProfileStore(prefs)
        val start = store.load()
        val builtInKeke = start.profileById(MediaDefaults.KEKE_SCRIPT_ID)!!
        val originalPrev = builtInKeke.binding(MediaAction.PREV)

        // User picks the next candidate for PREV on the built-in Keke preset and saves.
        val nextCandidate = MediaDefaults.nextCandidate(MediaAction.PREV, builtInKeke, originalPrev)!!
        val edited = store.saveBindingEdit(start, MediaDefaults.KEKE_SCRIPT_ID, MediaAction.PREV, nextCandidate)

        // Built-in template is untouched.
        assertEquals(originalPrev, edited.profileById(MediaDefaults.KEKE_SCRIPT_ID)!!.binding(MediaAction.PREV))
        // A deep copy exists, is active for all hosts, and has the new candidate.
        val copy = edited.activeProfile(HostFamily.OTHER)
        assertFalse(copy.builtIn)
        assertEquals("我的-可可影视脚本（F4/F6/F7至F12）", copy.name)
        assertEquals(MediaDefaults.KEKE_SCRIPT_ID, copy.baseProfileId)
        assertEquals(ProfileCategory.CUSTOM, copy.category)
        assertEquals(MediaVerification.VERIFIED, MediaDefaults.verificationOf(copy))
        assertEquals(nextCandidate, copy.binding(MediaAction.PREV))
        // Other actions are copied from the built-in preset.
        assertEquals(edited.profileById(MediaDefaults.KEKE_SCRIPT_ID)!!.binding(MediaAction.PLAY_PAUSE), copy.binding(MediaAction.PLAY_PAUSE))

        // Persisted across a fresh store instance (app restart).
        val reloaded = MediaProfileStore(prefs).load()
        assertEquals(copy.id, reloaded.activeProfileId(HostFamily.OTHER))
        assertEquals(copy.name, reloaded.activeProfile(HostFamily.OTHER).name)

        // Editing the copy again edits it in place and never adds another profile.
        val nextNext = MediaDefaults.nextCandidate(MediaAction.PREV, copy, nextCandidate)!!
        val editedAgain = store.saveBindingEdit(reloaded, copy.id, MediaAction.PREV, nextNext)
        assertEquals(reloaded.profiles.size, editedAgain.profiles.size)
        assertEquals(nextNext, editedAgain.profileById(copy.id)!!.binding(MediaAction.PREV))
        assertEquals(originalPrev, editedAgain.profileById(MediaDefaults.KEKE_SCRIPT_ID)!!.binding(MediaAction.PREV))
    }

    @Test
    fun customScenarioLifecycleFromTemplateAndBlank() {
        val prefs = newPrefs()
        val store = MediaProfileStore(prefs)
        val start = store.load()

        // Copy current built-in preset as "我的-" scene.
        val copied = store.copyProfile(start, MediaDefaults.WEB_ID)
        val copy = copied.activeProfile(HostFamily.OTHER)
        assertFalse(copy.builtIn)
        assertEquals("我的-网页/浏览器视频（通用）", copy.name)
        assertEquals(MediaDefaults.WEB_ID, copy.baseProfileId)
        assertEquals(start.profileById(MediaDefaults.WEB_ID)!!.bindings, copy.bindings)

        // Change PREV to the first candidate, then restore that single key.
        val changed = store.saveBindingEdit(copied, copy.id, MediaAction.PREV, MediaDefaults.keyTap(KeyboardLayouts.KEY_F7))
        assertEquals(KeyboardLayouts.KEY_F7, changed.profileById(copy.id)!!.binding(MediaAction.PREV).keyCode)
        val restoredSingle = store.restoreBinding(changed, copy.id, MediaAction.PREV)
        assertEquals(KeyboardLayouts.KEY_LBRACKET, restoredSingle.profileById(copy.id)!!.binding(MediaAction.PREV).keyCode)
        // Reset the whole custom preset to its base defaults.
        val modified = store.saveBindingEdit(restoredSingle, copy.id, MediaAction.NEXT, MediaDefaults.keyTap(KeyboardLayouts.KEY_N))
        val resetPreset = store.resetProfile(modified, copy.id)
        val resetCopy = resetPreset.profileById(copy.id)!!
        assertEquals(copy.name, resetCopy.name)
        assertEquals(KeyboardLayouts.KEY_RBRACKET, resetCopy.binding(MediaAction.NEXT).keyCode)
        assertEquals(KeyboardLayouts.KEY_LBRACKET, resetCopy.binding(MediaAction.PREV).keyCode)

        // Create a named scene from the Keke template; only the edited action changes.
        val sceneConfig = store.createCustomProfile(resetPreset, "可可备用", MediaDefaults.KEKE_SCRIPT_ID)
        val scene = sceneConfig.activeProfile(HostFamily.OTHER)
        assertFalse(scene.builtIn)
        assertEquals("可可备用", scene.name)
        assertEquals(MediaDefaults.KEKE_SCRIPT_ID, scene.baseProfileId)
        assertEquals(ProfileCategory.CUSTOM, scene.category)
        assertEquals(MediaVerification.VERIFIED, MediaDefaults.verificationOf(scene))
        assertEquals(sceneConfig.profileById(MediaDefaults.KEKE_SCRIPT_ID)!!.bindings, scene.bindings)
        val nextPrev = MediaDefaults.nextCandidate(MediaAction.PREV, scene, scene.binding(MediaAction.PREV))!!
        val sceneEdited = store.saveBindingEdit(sceneConfig, scene.id, MediaAction.PREV, nextPrev)
        assertEquals(nextPrev, sceneEdited.profileById(scene.id)!!.binding(MediaAction.PREV))
        assertEquals(
            sceneConfig.profileById(scene.id)!!.binding(MediaAction.PLAY_PAUSE),
            sceneEdited.profileById(scene.id)!!.binding(MediaAction.PLAY_PAUSE),
        )
        assertEquals(
            sceneConfig.profileById(MediaDefaults.KEKE_SCRIPT_ID)!!.binding(MediaAction.PREV),
            sceneEdited.profileById(MediaDefaults.KEKE_SCRIPT_ID)!!.binding(MediaAction.PREV),
        )
        val renamed = store.renameProfile(sceneEdited, scene.id, "可可备用二")
        assertEquals("可可备用二", renamed.profileById(scene.id)!!.name)

        // Create a blank scene: starts unbound, low confidence, can bind one action.
        val blankConfig = store.createCustomProfile(renamed, "我的空白场景", null, fromBlank = true)
        val blank = blankConfig.activeProfile(HostFamily.OTHER)
        assertNull(blank.baseProfileId)
        assertEquals("我的空白场景", blank.name)
        assertTrue(blank.bindings.values.none { it.isBound })
        assertEquals(MediaVerification.LOW_CONFIDENCE, MediaDefaults.verificationOf(blank))
        val blankBound = store.saveBindingEdit(blankConfig, blank.id, MediaAction.PLAY_PAUSE, MediaDefaults.keyTap(KeyboardLayouts.KEY_SPACE))
        assertEquals(KeyboardLayouts.KEY_SPACE, blankBound.profileById(blank.id)!!.binding(MediaAction.PLAY_PAUSE).keyCode)
        val blankRestored = store.restoreBinding(blankBound, blank.id, MediaAction.PLAY_PAUSE)
        assertFalse(blankRestored.profileById(blank.id)!!.binding(MediaAction.PLAY_PAUSE).isBound)
        val blankReset = store.resetProfile(blankBound, blank.id)
        assertTrue(blankReset.profileById(blank.id)!!.bindings.values.none { it.isBound })

        // Delete custom scene only; built-in presets cannot be deleted.
        val deleted = store.deleteProfile(blankConfig, scene.id)
        assertNull(deleted.profileById(scene.id))
        assertNotNull(deleted.profileById(MediaDefaults.KEKE_SCRIPT_ID))
        val protectedConfig = store.deleteProfile(start, MediaDefaults.KEKE_SCRIPT_ID)
        assertEquals(start.profiles.map { it.id }, protectedConfig.profiles.map { it.id })

        // Reset all removes custom scenes and restores defaults.
        val resetAll = store.resetAll()
        assertNull(resetAll.profileById(scene.id))
        assertNull(resetAll.profileById(blank.id))
        assertNull(resetAll.manualHost)
        assertFalse(resetAll.gestureEnabled)
        assertEquals(MediaDefaults.defaultProfiles().map { it.id }, resetAll.profiles.map { it.id })
    }

    @Test
    fun strictV3RefreshesOldBuiltInWebShortSystemDefaultsButKeepsCustomCopies() {
        val defaults = MediaDefaults.defaultProfiles().associateBy { it.id }
        val oldWeb = defaults[MediaDefaults.WEB_ID]!!
            .withBinding(MediaAction.SOURCE_SWITCH, MediaDefaults.keyTap(KeyboardLayouts.KEY_F4))
            .withBinding(MediaAction.SPEED, MediaDefaults.keyTap(KeyboardLayouts.KEY_F6))
        // 上一版短视频内置默认：PageUp/PageDown + 系统播放/暂停键 0xCD，且没有快退/快进/倍速/亮度绑定。
        val oldShort = defaults[MediaDefaults.SHORT_VIDEO_ID]!!
            .withBinding(MediaAction.PREV, MediaDefaults.keyTap(KeyboardLayouts.KEY_PAGEUP))
            .withBinding(MediaAction.NEXT, MediaDefaults.keyTap(KeyboardLayouts.KEY_PAGEDOWN))
            .withBinding(MediaAction.PLAY_PAUSE, MediaDefaults.consumer(MediaAction.PLAY_PAUSE))
            .withBinding(MediaAction.REWIND, ActionBinding())
            .withBinding(MediaAction.FAST_FORWARD, ActionBinding())
            .withBinding(MediaAction.SPEED, ActionBinding())
            .withBinding(MediaAction.BRIGHTNESS_UP, ActionBinding())
            .withBinding(MediaAction.BRIGHTNESS_DOWN, ActionBinding())
        val oldSystem = defaults[MediaDefaults.SYSTEM_ID]!!
            .withBinding(MediaAction.VIDEO_FULLSCREEN, MediaDefaults.keyTap(KeyboardLayouts.KEY_F))
        val customShort = defaults[MediaDefaults.SHORT_VIDEO_ID]!!.copy(
            id = "custom_short_feed",
            name = "我的-短视频站",
            category = ProfileCategory.CUSTOM,
            builtIn = false,
            baseProfileId = MediaDefaults.SHORT_VIDEO_ID,
            bindings = defaults[MediaDefaults.SHORT_VIDEO_ID]!!.bindings +
                (MediaAction.NEXT to MediaDefaults.keyTap(KeyboardLayouts.KEY_PAGEDOWN)),
        )
        val old = MediaDefaults.defaultConfig()
            .withProfile(oldWeb)
            .withProfile(oldShort)
            .withProfile(oldSystem)
            .withAddedProfile(customShort)
        val decoded = MediaProfileJson.decode(MediaProfileJson.encode(old)).getOrThrow()

        // 旧内置通用网页的 F4/F6 默认被去掉；旧内置短视频刷新为长行程滚轮上下条 + 鼠标左键播放/暂停，
        // 并补齐快退/快进、倍速、亮度绑定；旧内置系统去掉能力外动作。
        val web = decoded.profileById(MediaDefaults.WEB_ID)!!
        assertFalse(web.binding(MediaAction.SOURCE_SWITCH).isBound)
        assertFalse(web.binding(MediaAction.SPEED).isBound)
        val short = decoded.profileById(MediaDefaults.SHORT_VIDEO_ID)!!
        assertEquals(MediaChannel.MOUSE_MACRO, short.binding(MediaAction.NEXT).channel)
        assertEquals(MediaDefaults.AUTO_LONG_PRESS_DEFAULT, short.binding(MediaAction.NEXT).macroHoldMs)
        assertTrue(short.binding(MediaAction.NEXT).macroStepY < 0)
        assertEquals(MediaChannel.MOUSE_MACRO, short.binding(MediaAction.PREV).channel)
        assertEquals(MediaDefaults.AUTO_LONG_PRESS_DEFAULT, short.binding(MediaAction.PREV).macroHoldMs)
        assertTrue(short.binding(MediaAction.PREV).macroStepY > 0)
        assertEquals(MediaChannel.MOUSE_CLICK, short.binding(MediaAction.PLAY_PAUSE).channel)
        assertEquals(MediaChannel.MOUSE_MACRO, short.binding(MediaAction.REWIND).channel)
        assertTrue(short.binding(MediaAction.REWIND).macroStepX < 0)
        assertEquals(MediaChannel.MOUSE_MACRO, short.binding(MediaAction.FAST_FORWARD).channel)
        assertTrue(short.binding(MediaAction.FAST_FORWARD).macroStepX > 0)
        assertEquals(MediaChannel.MOUSE_MACRO, short.binding(MediaAction.SPEED).channel)
        assertEquals(0x6F, short.binding(MediaAction.BRIGHTNESS_UP).consumerUsage)
        // 旧配置里没有番茄型短剧预设时自动补上，旧自定义副本保持。
        val fanqie = decoded.profileById(MediaDefaults.FANQIE_DRAMA_ID)!!
        assertEquals(MediaChannel.MOUSE_MACRO, fanqie.binding(MediaAction.TEMP_SPEED).channel)
        assertEquals(MediaDefaults.AUTO_LONG_PRESS_DEFAULT, fanqie.binding(MediaAction.TEMP_SPEED).macroHoldMs)
        assertEquals(MediaChannel.MOUSE_MACRO, fanqie.binding(MediaAction.LOCK_SPEED).channel)
        assertEquals(MediaDefaults.FANQIE_SPEED_TRAVEL_STEPS, fanqie.binding(MediaAction.LOCK_SPEED).macroSteps)
        assertEquals(MediaChannel.MOUSE_MACRO, fanqie.binding(MediaAction.CANCEL_SPEED).channel)
        assertEquals(0x70, short.binding(MediaAction.BRIGHTNESS_DOWN).consumerUsage)
        val system = decoded.profileById(MediaDefaults.SYSTEM_ID)!!
        assertFalse(system.binding(MediaAction.VIDEO_FULLSCREEN).isBound)
        assertEquals(MediaChannel.CONSUMER, system.binding(MediaAction.PLAY_PAUSE).channel)
        // 可可脚本默认 F4/F6 不变。
        val keke = decoded.profileById(MediaDefaults.KEKE_SCRIPT_ID)!!
        assertEquals(KeyboardLayouts.KEY_F4, keke.binding(MediaAction.SOURCE_SWITCH).keyCode)
        assertEquals(KeyboardLayouts.KEY_F6, keke.binding(MediaAction.SPEED).keyCode)
        // 用户自定义副本保留自己的 PageDown 绑定，不被刷新。
        val custom = decoded.profileById("custom_short_feed")!!
        assertEquals(KeyboardLayouts.KEY_PAGEDOWN, custom.binding(MediaAction.NEXT).keyCode)

        // 自定义副本里的滚轮步数与间隔写入并读取后保持不变。
        val customWheel = customShort.copy(
            bindings = customShort.bindings +
                (MediaAction.NEXT to MediaDefaults.wheel(-MediaDefaults.SHORT_WHEEL_STEPS)),
        )
        val withCustomWheel = decoded.withProfile(customWheel)
        val wheelRoundTrip = MediaProfileJson.decode(MediaProfileJson.encode(withCustomWheel)).getOrThrow()
        assertEquals(
            -MediaDefaults.SHORT_WHEEL_STEPS,
            wheelRoundTrip.profileById("custom_short_feed")!!.binding(MediaAction.NEXT).wheelSteps,
        )
        assertEquals(
            MediaDefaults.WHEEL_INTERVAL_DEFAULT,
            wheelRoundTrip.profileById("custom_short_feed")!!.binding(MediaAction.NEXT).repeatIntervalMs,
        )
    }

    @Test
    fun strictV3WithoutFanqieAddsFanqiePresetAndKeepsCustomFanqieCopies() {
        val defaults = MediaDefaults.defaultProfiles().associateBy { it.id }
        val old = MediaDefaults.defaultConfig().copy(
            profiles = MediaDefaults.defaultConfig().profiles.filterNot { it.id == MediaDefaults.FANQIE_DRAMA_ID },
        )
        val decoded = MediaProfileJson.decode(MediaProfileJson.encode(old)).getOrThrow()
        assertNotNull(decoded.profileById(MediaDefaults.FANQIE_DRAMA_ID))
        assertEquals(
            defaults[MediaDefaults.FANQIE_DRAMA_ID]!!.bindings,
            decoded.profileById(MediaDefaults.FANQIE_DRAMA_ID)!!.bindings,
        )
        // 自定义番茄副本与参数写入后读回保持一致。
        val custom = defaults[MediaDefaults.FANQIE_DRAMA_ID]!!.copy(
            id = "custom_fanqie_drama",
            name = "我的-番茄短剧",
            category = ProfileCategory.CUSTOM,
            builtIn = false,
            baseProfileId = MediaDefaults.FANQIE_DRAMA_ID,
            bindings = defaults[MediaDefaults.FANQIE_DRAMA_ID]!!.bindings +
                (MediaAction.LOCK_SPEED to MediaDefaults.mouseMacro(holdMs = 180, stepY = -6, steps = 8, intervalMs = 50)) +
                (MediaAction.NEXT to MediaDefaults.wheel(-12, intervalMs = 80, grid = 3)),
        )
        val withCustom = decoded.withAddedProfile(custom).copy(longPressThresholdMs = 700)
        val roundTrip = MediaProfileJson.decode(MediaProfileJson.encode(withCustom)).getOrThrow()
        val restored = roundTrip.profileById("custom_fanqie_drama")!!
        assertEquals(700, roundTrip.longPressThresholdMs)
        assertEquals(MediaDefaults.mouseMacro(holdMs = 180, stepY = -6, steps = 8, intervalMs = 50), restored.binding(MediaAction.LOCK_SPEED))
        assertEquals(-12, restored.binding(MediaAction.NEXT).wheelSteps)
        assertEquals(3, restored.binding(MediaAction.NEXT).wheelGrid)
        assertEquals(80, restored.binding(MediaAction.NEXT).repeatIntervalMs)
    }

    @Test
    fun firstShortVideoEditDeepCopiesToMineAndRemembersCandidateAndDirectionReversal() {
        val prefs = newPrefs()
        val store = MediaProfileStore(prefs)
        val start = store.load()
        val builtIn = start.profileById(MediaDefaults.SHORT_VIDEO_ID)!!
        assertFalse(builtIn.binding(MediaAction.NEXT).wheelSteps > 0)

        // “没反应，换下一个”选到反向滚轮候选；首次修改生成自定义副本并记住，内置默认仍是自动补长按宏。
        val reversedWheel = MediaDefaults.candidatesFor(MediaAction.NEXT, builtIn)
            .first { it.channel == MediaChannel.WHEEL && it.wheelSteps > 0 }
        assertEquals(MediaChannel.WHEEL, reversedWheel.channel)
        assertEquals(MediaDefaults.SHORT_WHEEL_STEPS, reversedWheel.wheelSteps)
        val edited = store.saveBindingEdit(start, MediaDefaults.SHORT_VIDEO_ID, MediaAction.NEXT, reversedWheel)
        assertEquals(MediaChannel.MOUSE_MACRO, edited.profileById(MediaDefaults.SHORT_VIDEO_ID)!!.binding(MediaAction.NEXT).channel)
        assertTrue(edited.profileById(MediaDefaults.SHORT_VIDEO_ID)!!.binding(MediaAction.NEXT).macroStepY < 0)
        val copy = edited.activeProfile(HostFamily.OTHER)
        assertFalse(copy.builtIn)
        assertEquals(MediaDefaults.SHORT_VIDEO_ID, copy.baseProfileId)
        assertEquals(reversedWheel, copy.binding(MediaAction.NEXT))
        assertTrue(copy.binding(MediaAction.PREV).macroStepY > 0)
        val reloaded = MediaProfileStore(prefs).load()
        val reloadedCopy = reloaded.profileById(copy.id)!!
        assertEquals(MediaDefaults.SHORT_WHEEL_STEPS, reloadedCopy.binding(MediaAction.NEXT).wheelSteps)
        assertEquals(MediaDefaults.WHEEL_INTERVAL_DEFAULT, reloadedCopy.binding(MediaAction.NEXT).repeatIntervalMs)

        // 快退改到系统快退键 0xB4 后也记住（短视频允许候选发送已声明的 0xB4）。
        val rewindConsumer = MediaDefaults.candidatesFor(MediaAction.REWIND, reloadedCopy)
            .first { it.channel == MediaChannel.CONSUMER }
        assertEquals(0xB4, rewindConsumer.consumerUsage)
        val editedSeek = store.saveBindingEdit(reloaded, copy.id, MediaAction.REWIND, rewindConsumer)
        val savedSeek = MediaProfileStore(prefs).load().profileById(copy.id)!!.binding(MediaAction.REWIND)
        assertEquals(MediaChannel.CONSUMER, savedSeek.channel)
        assertEquals(0xB4, savedSeek.consumerUsage)

        // 恢复默认回到自动补长按后上滑的鼠标宏。
        val restored = store.restoreBinding(editedSeek, copy.id, MediaAction.NEXT)
        assertEquals(
            MediaDefaults.defaultBindingFor(MediaAction.NEXT, copy),
            restored.profileById(copy.id)!!.binding(MediaAction.NEXT),
        )
        assertEquals(MediaChannel.MOUSE_MACRO, restored.profileById(copy.id)!!.binding(MediaAction.NEXT).channel)
    }

    @Test
    fun legacyV3JsonWithoutNewShortVideoFieldsReadsWithSafeDefaults() {
        val defaults = MediaDefaults.defaultConfig()
        val customLegacy = defaults.profileById(MediaDefaults.SHORT_VIDEO_ID)!!.copy(
            id = "custom_legacy_short",
            name = "旧版副本",
            category = ProfileCategory.CUSTOM,
            builtIn = false,
            baseProfileId = MediaDefaults.SHORT_VIDEO_ID,
            bindings = defaults.profileById(MediaDefaults.SHORT_VIDEO_ID)!!.bindings +
                (MediaAction.SPEED to MediaDefaults.mouseMacro(holdMs = 900, stepY = -3, steps = 2)),
        )
        val json = MediaProfileJson.encode(defaults.withAddedProfile(customLegacy))
        // 模拟旧版 v3 JSON：没有新增的进度补长按与盲操参数，也没有 macroContinuous 字段。
        val root = JSONObject(json)
        listOf(
            "progressHoldMs",
            "blindHoldMs",
            "blindSwipeTravelUnits",
            "blindSwipeMinVelocityDpPerSec",
            "blindSwipeMinDistanceDp",
        ).forEach { root.remove(it) }
        val profiles = root.getJSONArray("profiles")
        for (i in 0 until profiles.length()) {
            val bindings = profiles.getJSONObject(i).optJSONObject("bindings") ?: continue
            val keys = bindings.keys()
            val names = mutableListOf<String>()
            while (keys.hasNext()) names += keys.next()
            names.forEach { name ->
                val binding = bindings.optJSONObject(name) ?: return@forEach
                binding.remove("macroContinuous")
            }
        }
        val stripped = root.toString()
        val decoded = MediaProfileJson.decode(stripped).getOrThrow()
        assertEquals(3, decoded.schemaVersion)
        assertEquals(MediaDefaults.PROGRESS_HOLD_DEFAULT, decoded.progressHoldMs)
        assertEquals(MediaDefaults.BLIND_HOLD_DEFAULT, decoded.blindHoldMs)
        assertEquals(MediaDefaults.BLIND_SWIPE_TRAVEL_DEFAULT, decoded.blindSwipeTravelUnits)
        assertEquals(MediaDefaults.BLIND_SWIPE_VELOCITY_DEFAULT, decoded.blindSwipeMinVelocityDpPerSec)
        assertEquals(MediaDefaults.BLIND_SWIPE_DISTANCE_DEFAULT, decoded.blindSwipeMinDistanceDp)
        val short = decoded.profileById(MediaDefaults.SHORT_VIDEO_ID)!!
        assertEquals(MediaDefaults.AUTO_LONG_PRESS_DEFAULT, short.binding(MediaAction.NEXT).macroHoldMs)
        assertEquals(MediaChannel.MOUSE_MACRO, short.binding(MediaAction.NEXT).channel)
        // 旧内置短视频按最新默认刷新：快手倍速默认长按持续（松开即停）。
        assertTrue(short.binding(MediaAction.SPEED).macroContinuous)
        // 自定义副本缺少 macroContinuous 时安全默认 false，不会误持续按住。
        val customDecoded = decoded.profileById("custom_legacy_short")!!
        assertFalse(customDecoded.binding(MediaAction.SPEED).macroContinuous)
        assertEquals(900, customDecoded.binding(MediaAction.SPEED).macroHoldMs)
    }

    @Test
    fun audioMuteDefaultsRemainConsumerAndMuteCandidateSwitchesToM() {
        val store = MediaProfileStore(newPrefs())
        val config = store.load()
        val web = config.profileById(MediaDefaults.WEB_ID)!!
        val mute = web.binding(MediaAction.MUTE)
        assertEquals(0xE2, mute.consumerUsage)
        val next = MediaDefaults.nextCandidate(MediaAction.MUTE, web, mute)!!
        assertEquals(KeyboardLayouts.KEY_M, next.keyCode)
        assertEquals("M键", MediaDefaults.bindingDisplayName(MediaAction.MUTE, next))
    }

    @Test
    fun brightnessBindingsPersistAndRestoreThroughStore() {
        val prefs = newPrefs()
        val store = MediaProfileStore(prefs)
        val start = store.load()
        val web = start.profileById(MediaDefaults.WEB_ID)!!
        assertEquals(0x6F, web.binding(MediaAction.BRIGHTNESS_UP).consumerUsage)
        assertEquals(0x70, web.binding(MediaAction.BRIGHTNESS_DOWN).consumerUsage)
        // Edit brightness on a built-in -> deep copy keeps the new binding and persists.
        val changed = store.saveBindingEdit(
            start,
            MediaDefaults.WEB_ID,
            MediaAction.BRIGHTNESS_UP,
            MediaDefaults.consumerUsage(0x6F),
        )
        val copy = changed.activeProfile(HostFamily.OTHER)
        assertEquals("我的-网页/浏览器视频（通用）", copy.name)
        assertEquals(0x6F, copy.binding(MediaAction.BRIGHTNESS_UP).consumerUsage)
        val reloaded = MediaProfileStore(prefs).load()
        assertEquals(copy.id, reloaded.activeProfileId(HostFamily.OTHER))
        assertEquals(0x6F, reloaded.activeProfile(HostFamily.OTHER).binding(MediaAction.BRIGHTNESS_UP).consumerUsage)
        assertEquals(0x70, reloaded.activeProfile(HostFamily.OTHER).binding(MediaAction.BRIGHTNESS_DOWN).consumerUsage)
        val restored = store.restoreBinding(reloaded, copy.id, MediaAction.BRIGHTNESS_UP)
        assertEquals(0x6F, restored.profileById(copy.id)!!.binding(MediaAction.BRIGHTNESS_UP).consumerUsage)
        assertEquals(0x70, restored.profileById(copy.id)!!.binding(MediaAction.BRIGHTNESS_DOWN).consumerUsage)
    }
}

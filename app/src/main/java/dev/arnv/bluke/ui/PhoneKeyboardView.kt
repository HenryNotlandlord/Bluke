package dev.arnv.bluke.ui

import android.Manifest
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.HapticFeedbackConstants
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.arnv.bluke.QuickCycleActivity
import dev.arnv.bluke.R
import dev.arnv.bluke.bluetooth.BluetoothKeyboardManager
import dev.arnv.bluke.keyboard.TargetHostOs
import dev.arnv.bluke.keyboard.modifierLegendForKey
import dev.arnv.bluke.screencast.TextBridgeServer
import dev.arnv.bluke.screencast.WebCastBrowserServer
import dev.arnv.bluke.sound.KeyboardSoundSynthesizer
import dev.arnv.bluke.sound.MouseSoundPlayer
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray

const val HOST_LAYOUT_PREFERENCE = "host_layout"
const val UNICODE_ENTRY_MODE_PREFERENCE = "unicode_entry_mode"
const val PHONE_KEYBOARD_HELP_DISMISSED_PREFERENCE = "phone_keyboard_help_dismissed"
const val PHONE_CLIPBOARD_HISTORY_PREFERENCE = "phone_clipboard_history"
private const val PHONE_KEYBOARD_SOUND_PREFERENCE = "phone_keyboard_sound_enabled"
private const val PHONE_KEYBOARD_VIBRATION_PREFERENCE = "phone_keyboard_vibration_enabled"

private val PhoneKeyboardCanvasColor = Color(0xFF1D1D1D)

/** How long the record of sent keys stays up after the last keystroke. */
private const val ECHO_TIMEOUT_MILLIS = 4_000L

/** Queued strokes (about half a second's worth) above which progress and Stop are shown. */
private const val SHOW_PROGRESS_STROKES = 100

/** How many recent clipboard entries are kept. */
private const val CLIPBOARD_HISTORY_LIMIT = 5

private fun isAsciiText(text: String): Boolean =
    text.all { it.code in 0x20..0x7E || it == '\n' || it == '\r' || it == '\t' }

private fun loadClipboardHistory(prefs: SharedPreferences): List<String> {
    val raw = prefs.getString(PHONE_CLIPBOARD_HISTORY_PREFERENCE, null) ?: return emptyList()
    return try {
        val array = JSONArray(raw)
        (0 until array.length())
            .mapNotNull { index -> array.optString(index).takeIf { it.isNotEmpty() } }
            .take(CLIPBOARD_HISTORY_LIMIT)
    } catch (_: Exception) {
        emptyList()
    }
}

/**
 * Types on the host with the phone's own system keyboard.
 *
 * The top area is a flat touchpad (mouse movement, left click, drag, two-finger scroll). Below it
 * sits a focused input area that opens the phone's system soft keyboard, so 9-key / 26-key
 * layouts, pinyin candidates, punctuation and symbols are all handled by the phone IME. Pinyin
 * composing letters are streamed as pure HID keystrokes; a chosen Chinese candidate sends the
 * host's own confirm key (Space/Enter) so the host input method commits its candidate. Nothing in
 * the typing or voice path needs a webpage, text bridge, projection or clipboard.
 */
@Composable
fun PhoneKeyboardView(
    isConnected: Boolean,
    sharedPrefs: SharedPreferences,
    soundSynth: KeyboardSoundSynthesizer,
    launchMode: Int,
    onModeChange: (Int) -> Unit,
    onClose: () -> Unit,
    sendKey: (keyCode: Int, isPress: Boolean) -> Unit,
    /** Lets go of every key and modifier on the host. */
    releaseAll: () -> Unit,
    hostOs: TargetHostOs? = null,
    /** Physical modifier that means "primary command" on the current keyboard scheme. */
    pasteModifier: Int = KeyboardLayouts.MOD_LCTRL,
    btManager: BluetoothKeyboardManager? = null,
    mouseSoundPlayer: MouseSoundPlayer? = null,
) {
    val resourceContext = androidx.compose.ui.platform.LocalContext.current
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()

    val hostLayout = remember(sharedPrefs) {
        HostLayouts.byId(sharedPrefs.getString(HOST_LAYOUT_PREFERENCE, null))
    }
    val unicodeMode = remember(sharedPrefs) {
        UnicodeEntry.UnicodeEntryMode.byId(sharedPrefs.getString(UNICODE_ENTRY_MODE_PREFERENCE, null))
    }
    val keyRows = remember(sharedPrefs) { ImeKeyBar.resolve(ImeKeyBar.load(sharedPrefs)) }

    // Off by default: the phone keyboard already clicks and buzzes for its own keys, and doubling
    // that up is the more common complaint. These cover the key bar too, which has no other feedback.
    var isSoundEnabled by remember {
        mutableStateOf(sharedPrefs.getBoolean(PHONE_KEYBOARD_SOUND_PREFERENCE, false))
    }
    var isVibrationEnabled by remember {
        // Until toggled here, follow the app-wide haptics choice from Look & Feel.
        mutableStateOf(
            sharedPrefs.getBoolean(
                PHONE_KEYBOARD_VIBRATION_PREFERENCE,
                sharedPrefs.getBoolean("haptics_enabled", true),
            )
        )
    }

    var showHelp by remember {
        mutableStateOf(!sharedPrefs.getBoolean(PHONE_KEYBOARD_HELP_DISMISSED_PREFERENCE, false))
    }
    var history by remember { mutableStateOf(loadClipboardHistory(sharedPrefs)) }
    var droppedNotice by remember { mutableStateOf<String?>(null) }
    var statusNotice by remember { mutableStateOf<String?>(null) }
    var composing by remember { mutableStateOf("") }

    // ModifierLatch is plain state mutated from the InputConnection too; bumping this after every
    // keystroke is what lets the key bar redraw when a one-shot modifier is used up.
    var latchRevision by remember { mutableIntStateOf(0) }
    val latch = remember { ModifierLatch() }
    val echo = remember { KeystrokeEcho() }
    var echoClears by remember { mutableIntStateOf(0) }
    var pendingStrokes by remember { mutableIntStateOf(0) }
    val isSending by remember { derivedStateOf { pendingStrokes > 0 } }
    LaunchedEffect(latchRevision, isSending) {
        if (isSending) return@LaunchedEffect
        delay(ECHO_TIMEOUT_MILLIS)
        if (echo.entries.isNotEmpty()) {
            echo.clear()
            echoClears++
        }
    }

    // One unbounded queue drained by one long-lived consumer.
    val strokeQueue = remember { Channel<Pair<Int, Boolean>>(Channel.UNLIMITED) }
    fun enqueue(stroke: Pair<Int, Boolean>) {
        if (strokeQueue.trySend(stroke).isSuccess) pendingStrokes++
    }
    LaunchedEffect(strokeQueue) {
        for ((code, press) in strokeQueue) {
            sendKey(code, press)
            pendingStrokes = (pendingStrokes - 1).coerceAtLeast(0)
            delay(4)
        }
    }

    /** Drops whatever has not gone out yet, such as the rest of a long send. */
    fun stopSending() {
        if (pendingStrokes == 0) return
        while (strokeQueue.tryReceive().isSuccess) Unit
        pendingStrokes = 0
        releaseAll()
        statusNotice = resourceContext.getString(R.string.ui_stopped_the_rest_was_not_sent)
    }

    // Leaving the app mid-send must not keep typing into the host where nobody is watching.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) stopSending()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Existing clipboard support keeps its local bridge server; typing and voice never use it.
    LaunchedEffect(Unit) { TextBridgeServer.start(context) }
    DisposableEffect(Unit) {
        onDispose { TextBridgeServer.stop() }
    }

    val feedback = {
        if (isSoundEnabled) soundSynth.playPress()
        if (isVibrationEnabled) view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
    }

    var bridgeRef: PhoneKeyboardBridge? = null

    fun pasteShortcut() {
        // Uses the source keyboard's primary command modifier; the shared translator maps it to
        // Command+V on Apple hosts and Ctrl+V on Windows/Linux/Android hosts.
        bridgeRef?.tapKey(KeyboardLayouts.KEY_V, listOf(pasteModifier))
        feedback()
    }

    fun schedulePaste() {
        scope.launch {
            // Give the host page a moment to receive the text and write its clipboard first.
            delay(250)
            pasteShortcut()
        }
    }

    fun rememberHistory(text: String) {
        val updated = (listOf(text) + history.filterNot { it == text }).take(CLIPBOARD_HISTORY_LIMIT)
        history = updated
        val array = JSONArray()
        updated.forEach { array.put(it) }
        sharedPrefs.edit { putString(PHONE_CLIPBOARD_HISTORY_PREFERENCE, array.toString()) }
    }

    fun hasTextBridgeClient(): Boolean =
        WebCastBrowserServer.hasActiveClient() || TextBridgeServer.hasClient()

    fun pushTextToBridge(text: String): Boolean =
        WebCastBrowserServer.sendClipboardToHost(text) || TextBridgeServer.sendClipboardToHost(text)

    fun sendClipboardText(text: String) {
        if (text.isEmpty()) {
            statusNotice = resourceContext.getString(R.string.ui_clipboard_is_empty)
            return
        }
        if (hasTextBridgeClient() && pushTextToBridge(text)) {
            rememberHistory(text)
            statusNotice = resourceContext.getString(R.string.phone_clipboard_sent)
            schedulePaste()
            return
        }
        if (isAsciiText(text)) {
            // Pure HID fallback: ASCII only, typed character by character.
            bridgeRef?.typeText(text)
            rememberHistory(text)
            statusNotice = resourceContext.getString(R.string.phone_clipboard_hid_typed)
        } else {
            statusNotice = resourceContext.getString(R.string.phone_text_needs_bridge)
        }
    }

    fun sendClipboardFromPhone() {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val text = try {
            val clip = clipboard?.primaryClip
            if (clip != null && clip.itemCount > 0) {
                clip.getItemAt(0).coerceToText(context).toString()
            } else {
                ""
            }
        } catch (_: Exception) {
            ""
        }
        if (text.isEmpty()) {
            statusNotice = resourceContext.getString(R.string.ui_clipboard_is_empty)
            return
        }
        sendClipboardText(text)
    }

    val bridge = remember(hostLayout, unicodeMode) {
        PhoneKeyboardBridge(
            hostLayout = { hostLayout },
            unicodeMode = { unicodeMode },
            modifiers = latch,
            emit = { strokes ->
                strokes.forEach(::enqueue)
                droppedNotice = null
                latchRevision++
            },
            onDropped = { droppedNotice = it },
            echo = echo,
            nonAsciiToPinyin = { text -> PinyinSupport.toPinyin(text) },
            onFallbackHint = {
                statusNotice = resourceContext.getString(R.string.phone_pinyin_fallback_hint)
            },
        ).also { bridgeRef = it }
    }
    // Keep the holder in sync after recomposition without changing the live bridge instance.
    bridgeRef = bridge

    // Embedded touchpad shares the same serialized mouse sender as the multi-function mouse.
    val mouseSender = remember(btManager) {
        btManager?.let { MouseEventSender(it, mouseSoundPlayer) }
    }
    val mouseVibrate: (Long) -> Unit = { _ ->
        if (isVibrationEnabled) {
            try {
                view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            } catch (_: Exception) {
            }
        }
        Unit
    }
    DisposableEffect(mouseSender) {
        onDispose { mouseSender?.releaseAll() }
    }

    val inputView = remember(bridge) {
        HidInputView(
            context = context,
            bridge = bridge,
            onComposingChanged = { composing = it },
            onKeystroke = { feedback() },
            onPaste = {
                pasteShortcut()
                feedback()
            },
        )
    }

    // Pure-HID voice input: the recognized English goes out directly, Chinese is converted to
    // pinyin locally and confirmed with Space/Enter on the host's own input method.
    var voiceListening by remember { mutableStateOf(false) }
    var voiceHintShown by remember { mutableStateOf(false) }
    val speechRecognizer: SpeechRecognizer? = remember(context) {
        try {
            SpeechRecognizer.createSpeechRecognizer(context)
        } catch (_: Exception) {
            null
        }
    }
    fun showVoiceNoticeOnce(message: String) {
        if (!voiceHintShown) {
            voiceHintShown = true
            statusNotice = message
        }
    }
    fun startVoiceListening() {
        val recognizer = speechRecognizer
        if (recognizer == null || !SpeechRecognizer.isRecognitionAvailable(context)) {
            showVoiceNoticeOnce(resourceContext.getString(R.string.phone_voice_unavailable))
            return
        }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, java.util.Locale.getDefault().toLanguageTag())
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        try {
            recognizer.startListening(intent)
            voiceListening = true
            statusNotice = resourceContext.getString(R.string.phone_voice_listening)
        } catch (_: Exception) {
            voiceListening = false
            showVoiceNoticeOnce(resourceContext.getString(R.string.phone_voice_failed))
        }
    }
    DisposableEffect(speechRecognizer) {
        val recognizer = speechRecognizer
        if (recognizer != null) {
            val listener = object : android.speech.RecognitionListener {
                override fun onReadyForSpeech(params: android.os.Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onError(error: Int) {
                    voiceListening = false
                    statusNotice = when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH,
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> resourceContext.getString(R.string.phone_voice_empty)
                        else -> resourceContext.getString(R.string.phone_voice_failed)
                    }
                }
                override fun onResults(results: android.os.Bundle?) {
                    voiceListening = false
                    val text = results
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        .orEmpty()
                    if (text.isBlank()) {
                        statusNotice = resourceContext.getString(R.string.phone_voice_empty)
                    } else if (bridge.typeVoiceText(text)) {
                        statusNotice = null
                        feedback()
                    }
                }
                override fun onPartialResults(partialResults: android.os.Bundle?) {}
                override fun onEvent(eventType: Int, params: android.os.Bundle?) {}
            }
            try {
                recognizer.setRecognitionListener(listener)
            } catch (_: Exception) {
            }
        }
        onDispose {
            voiceListening = false
            if (recognizer != null) {
                try {
                    recognizer.setRecognitionListener(null)
                    recognizer.destroy()
                } catch (_: Exception) {
                }
            }
        }
    }
    val voicePermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startVoiceListening()
        } else {
            showVoiceNoticeOnce(resourceContext.getString(R.string.phone_voice_permission_needed))
        }
    }

    // The system keyboard is always shown in this mode. Touching the touchpad or empty space does
    // not hide it; only the system keyboard's own hide arrow collapses it.
    LaunchedEffect(inputView) {
        delay(150)
        inputView.showKeyboard()
    }

    DisposableEffect(Unit) {
        onDispose {
            strokeQueue.close()
            latch.clear()
            releaseAll()
        }
    }

    fun onKeyBarPress(def: ImeKeyBar.KeyDef) {
        when (val action = def.action) {
            is ImeKeyBar.Action.Key -> bridge.tapKey(action.keyCode)
            is ImeKeyBar.Action.Combo -> bridge.tapKey(action.keyCode, action.modifiers)
            is ImeKeyBar.Action.Char -> bridge.typeText(action.char.toString())
            is ImeKeyBar.Action.Modifier -> {
                latch.tap(action.keyCode)
                latchRevision++
            }
            is ImeKeyBar.Action.Special -> when (action.builtin) {
                ImeKeyBar.Action.Builtin.SEND_CLIPBOARD -> sendClipboardFromPhone()
            }
        }
        feedback()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PhoneKeyboardCanvasColor)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            // Keeps the key bar directly above the soft keyboard.
            .imePadding()
            .padding(horizontal = 8.dp, vertical = 6.dp)
            .testTag("phone_keyboard_view_root"),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            ToolbarPill(onClick = {
                inputView.hideKeyboard()
                onClose()
            }) {
                Icon(Icons.Default.Close, resourceContext.getString(R.string.ui_close), tint = Color.White, modifier = Modifier.size(12.dp))
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.ui_close), color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            }
            ToolbarPill(
                onClick = {
                    inputView.hideKeyboard()
                    onModeChange(nextEnabledInputModeId(launchMode, sharedPrefs.enabledInputModes()))
                },
                onLongClick = {
                    context.startActivity(Intent(context, QuickCycleActivity::class.java))
                },
                modifier = Modifier.testTag("phone_keyboard_mode_select_btn"),
            ) {
                Icon(Icons.Default.MoreVert, resourceContext.getString(R.string.ui_next_input_mode), tint = Color.White, modifier = Modifier.size(14.dp))
            }
            // Mode display button shows the current mode name.
            // Clicking follows the mode display target rule.
            val phoneDisplayLabel = modeDisplayLabel(launchMode)
            ToolbarPill(
                onClick = {
                    inputView.hideKeyboard()
                    modeDisplayTarget(launchMode)?.let { mode ->
                        onModeChange(mode)
                    }
                },
                modifier = Modifier.testTag("phone_keyboard_mode_display_btn"),
            ) {
                Icon(Icons.Default.PhoneAndroid, resourceContext.getString(R.string.ui_switch_mode_action), tint = Color.White, modifier = Modifier.size(12.dp))
                Spacer(Modifier.width(4.dp))
                Text(
                    phoneDisplayLabel ?: "",
                    color = Color.White,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            // The one clipboard entry: read the phone clipboard, push it to the host page and send
            // the paste shortcut, or fall back to HID typing for ASCII text.
            ToolbarPill(
                onClick = {
                    sendClipboardFromPhone()
                    feedback()
                },
                modifier = Modifier.testTag("phone_keyboard_phone_clipboard"),
            ) {
                Icon(
                    Icons.Default.ContentPaste,
                    resourceContext.getString(R.string.phone_send_clipboard_btn),
                    tint = Color.White,
                    modifier = Modifier.size(12.dp),
                )
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.phone_send_clipboard_btn), color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            }
            ToolbarPill(
                onClick = {
                    val recognizer = speechRecognizer
                    if (voiceListening) {
                        try {
                            recognizer?.stopListening()
                        } catch (_: Exception) {
                        }
                        voiceListening = false
                    } else if (recognizer == null || !SpeechRecognizer.isRecognitionAvailable(context)) {
                        showVoiceNoticeOnce(resourceContext.getString(R.string.phone_voice_unavailable))
                    } else {
                        val granted = ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.RECORD_AUDIO,
                        ) == PackageManager.PERMISSION_GRANTED
                        if (granted) {
                            startVoiceListening()
                        } else {
                            voicePermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    }
                    feedback()
                },
                modifier = Modifier.testTag("phone_keyboard_voice_btn"),
            ) {
                Icon(
                    Icons.Default.Mic,
                    resourceContext.getString(R.string.phone_mode_voice),
                    tint = if (voiceListening) MaterialTheme.colorScheme.primary else Color.White,
                    modifier = Modifier.size(12.dp),
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    stringResource(R.string.phone_mode_voice),
                    color = if (voiceListening) MaterialTheme.colorScheme.primary else Color.White,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            ToolbarPill(onClick = {
                isSoundEnabled = !isSoundEnabled
                sharedPrefs.edit { putBoolean(PHONE_KEYBOARD_SOUND_PREFERENCE, isSoundEnabled) }
                if (isSoundEnabled) soundSynth.playPress()
            }) {
                Icon(
                    if (isSoundEnabled) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                    if (isSoundEnabled) resourceContext.getString(R.string.ui_key_sounds_on) else resourceContext.getString(R.string.ui_key_sounds_off),
                    tint = Color.White.copy(alpha = if (isSoundEnabled) 1f else 0.5f),
                    modifier = Modifier.size(14.dp).testTag("phone_keyboard_sound_toggle"),
                )
            }
            ToolbarPill(onClick = {
                isVibrationEnabled = !isVibrationEnabled
                sharedPrefs.edit { putBoolean(PHONE_KEYBOARD_VIBRATION_PREFERENCE, isVibrationEnabled) }
                if (isVibrationEnabled) view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            }) {
                Icon(
                    Icons.Default.Vibration,
                    if (isVibrationEnabled) resourceContext.getString(R.string.ui_vibration_on) else resourceContext.getString(R.string.ui_vibration_off),
                    tint = Color.White.copy(alpha = if (isVibrationEnabled) 1f else 0.5f),
                    modifier = Modifier.size(14.dp).testTag("phone_keyboard_vibration_toggle"),
                )
            }
            ToolbarPill(onClick = { showHelp = true }, modifier = Modifier.testTag("phone_keyboard_help_btn")) {
                Text("?", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
        }

        // Embedded touchpad in the top area. The software keyboard stays resident; no tap-to-show
        // and no tap-to-hide.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .heightIn(min = 72.dp)
                .testTag("phone_keyboard_surface"),
        ) {
            if (mouseSender != null) {
                TouchpadSurface(
                    sender = mouseSender,
                    sensitivity = sharedPrefs.getFloat(MF_TOUCHPAD_SENSITIVITY_KEY, 1.4f),
                    vibrate = mouseVibrate,
                    modifier = Modifier.fillMaxSize().testTag("phone_keyboard_touchpad"),
                )
            }
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                if (composing.isNotEmpty()) {
                    Text(
                        text = resourceContext.getString(R.string.ui_composing_1_s, composing),
                        color = MaterialTheme.colorScheme.primary,
                        fontSize = 11.sp,
                        modifier = Modifier.testTag("phone_keyboard_composing"),
                    )
                }
                droppedNotice?.let { dropped ->
                    Text(
                        text = if (unicodeMode == UnicodeEntry.UnicodeEntryMode.OFF) {
                            "Skipped \"$dropped\" - not on a ${hostLayout.displayName} keyboard. " +
                                "Turn on Unicode entry in Phone Keyboard settings to send these."
                        } else {
                            "Skipped \"$dropped\" - ${unicodeMode.displayName} cannot express these"
                        },
                        color = MaterialTheme.colorScheme.error,
                        fontSize = 10.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.testTag("phone_keyboard_dropped_notice"),
                    )
                }
                statusNotice?.let { status ->
                    Text(
                        text = status,
                        color = Color.White.copy(alpha = 0.75f),
                        fontSize = 10.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.testTag("phone_keyboard_status_notice"),
                    )
                }
                SendProgress(pending = { pendingStrokes }, onStop = ::stopSending)
            }
        }

        // Recent clipboard entries: one tap sends the entry again and triggers paste.
        if (history.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                history.forEach { entry ->
                    ToolbarPill(
                        onClick = {
                            sendClipboardText(entry)
                            feedback()
                        },
                        modifier = Modifier.testTag("phone_clipboard_history_item"),
                    ) {
                        Text(
                            entry.replace('\n', ' ').take(24),
                            color = Color.White,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        // Focused input area: opens the phone's own system keyboard (candidates, symbols, 9-key).
        val inputShape = RoundedCornerShape(10.dp)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(46.dp)
                .clip(inputShape)
                .background(Color(0xFF2A2A30))
                .border(1.dp, Color.White.copy(alpha = 0.15f), inputShape)
                .clickable { inputView.showKeyboard() }
                .testTag("phone_input_area"),
            contentAlignment = Alignment.CenterStart,
        ) {
            AndroidView(factory = { inputView }, modifier = Modifier.size(1.dp).alpha(0f))
            Text(
                text = if (composing.isEmpty()) {
                    resourceContext.getString(R.string.phone_input_hint)
                } else {
                    composing
                },
                color = if (composing.isEmpty()) Color.White.copy(alpha = 0.55f) else MaterialTheme.colorScheme.primary,
                fontSize = 12.sp,
                maxLines = 1,
                modifier = Modifier
                    .padding(horizontal = 12.dp)
                    .testTag("phone_input_hint"),
            )
        }

        // Everything here goes to the *host*: "Back" is the host's back navigation (Alt+Left),
        // not this phone's back gesture.
        val latchStates = remember(latchRevision) { latch.snapshot() }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                keyRows.forEach { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        row.forEach { def ->
                            val latchState = (def.action as? ImeKeyBar.Action.Modifier)
                                ?.let { latchStates[it.keyCode] }
                                ?: ModifierLatch.State.OFF
                            val label = (def.action as? ImeKeyBar.Action.Modifier)
                                ?.let { modifierLegendForKey(it.keyCode, hostOs) }
                                ?: def.label
                            KeyBarKey(
                                label = label,
                                latchState = latchState,
                                modifier = Modifier.weight(1f),
                                testTagSuffix = def.id,
                                onClick = { onKeyBarPress(def) },
                            )
                        }
                    }
                }
            }
            ArrowCluster(onPress = ::onKeyBarPress)
        }
    }

    if (showHelp) {
        AlertDialog(
            onDismissRequest = { showHelp = false },
            title = { Text(stringResource(R.string.phone_keyboard_help_title)) },
            text = {
                Text(
                    text = stringResource(R.string.phone_keyboard_help_text),
                    fontSize = 13.sp,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showHelp = false
                    sharedPrefs.edit { putBoolean(PHONE_KEYBOARD_HELP_DISMISSED_PREFERENCE, true) }
                }) {
                    Text(stringResource(R.string.ui_got_it))
                }
            },
        )
    }
}

@Composable
private fun SendProgress(pending: () -> Int, onStop: () -> Unit) {
    val resourceContext = androidx.compose.ui.platform.LocalContext.current
    val left = pending()
    if (left <= SHOW_PROGRESS_STROKES) return
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = resourceContext.getString(R.string.ui_sending_1_d_keystrokes_to_go, left),
            color = MaterialTheme.colorScheme.primary,
            fontSize = 11.sp,
            modifier = Modifier.testTag("phone_keyboard_send_progress"),
        )
        ToolbarPill(onClick = onStop) {
            Text(
                resourceContext.getString(R.string.ui_stop),
                color = Color.White,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.testTag("phone_keyboard_stop_sending"),
            )
        }
    }
}

/** The arrows as an inverted T on their own tinted panel, so they read as one control. */
@Composable
private fun ArrowCluster(onPress: (ImeKeyBar.KeyDef) -> Unit) {
    val (up, left, down, right) = ImeKeyBar.ARROW_CLUSTER
    val accent = MaterialTheme.colorScheme.primary
    val shape = RoundedCornerShape(10.dp)
    Column(
        modifier = Modifier
            .clip(shape)
            .background(accent.copy(alpha = 0.14f))
            .border(1.dp, accent.copy(alpha = 0.45f), shape)
            .padding(4.dp)
            .testTag("phone_keyboard_arrows"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        @Composable
        fun Arrow(def: ImeKeyBar.KeyDef) = KeyBarKey(
            label = def.label,
            latchState = ModifierLatch.State.OFF,
            modifier = Modifier.width(40.dp),
            testTagSuffix = def.id,
            fontSize = 18.sp,
        ) { onPress(def) }
        Arrow(up)
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Arrow(left)
            Arrow(down)
            Arrow(right)
        }
    }
}

@Composable
private fun KeyBarKey(
    label: String,
    latchState: ModifierLatch.State,
    modifier: Modifier = Modifier,
    /** Distinguishes keys that share a label. */
    testTagSuffix: String,
    fontSize: TextUnit = 13.sp,
    onClick: () -> Unit,
) {
    val accent = MaterialTheme.colorScheme.primary
    // ONCE is outlined, LOCKED is filled, so the two are told apart at a glance.
    val background = when (latchState) {
        ModifierLatch.State.LOCKED -> accent
        else -> Color.White.copy(alpha = 0.12f)
    }
    val border = when (latchState) {
        ModifierLatch.State.OFF -> Color.White.copy(alpha = 0.08f)
        else -> accent
    }
    val textColor = if (latchState == ModifierLatch.State.LOCKED) MaterialTheme.colorScheme.onPrimary else Color.White
    val effectiveFontSize = when {
        label.length >= 7 -> (fontSize.value * 0.82f).sp
        label.length >= 6 -> (fontSize.value * 0.9f).sp
        else -> fontSize
    }
    Box(
        modifier = modifier
            .height(40.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(background)
            .border(if (latchState == ModifierLatch.State.OFF) 1.dp else 2.dp, border, RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .testTag("phone_keyboard_key_$testTagSuffix"),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = textColor,
            fontSize = effectiveFontSize,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
    }
}

package dev.arnv.bluke.ui

import android.Manifest
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.HapticFeedbackConstants
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Mouse
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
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
import dev.arnv.bluke.screencast.WebCastBrowserServer
import dev.arnv.bluke.sound.KeyboardSoundSynthesizer
import dev.arnv.bluke.sound.MouseSoundPlayer
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

const val HOST_LAYOUT_PREFERENCE = "host_layout"
const val UNICODE_ENTRY_MODE_PREFERENCE = "unicode_entry_mode"
const val PHONE_KEYBOARD_LAYOUT_PREFERENCE = "phone_keyboard_layout"
const val PHONE_KEYBOARD_TYPING_MODE_PREFERENCE = "phone_keyboard_typing_mode"
const val PHONE_KEYBOARD_TEXT_BRIDGE_PREFERENCE = "phone_keyboard_text_bridge"
const val PHONE_KEYBOARD_MAC_INPUT_PREFERENCE = "phone_keyboard_mac_input"
const val PHONE_KEYBOARD_HELP_DISMISSED_PREFERENCE = "phone_keyboard_help_dismissed"
private const val PHONE_KEYBOARD_SOUND_PREFERENCE = "phone_keyboard_sound_enabled"
private const val PHONE_KEYBOARD_VIBRATION_PREFERENCE = "phone_keyboard_vibration_enabled"

private val PhoneKeyboardCanvasColor = Color(0xFF1D1D1D)

/** How long the record of sent keys stays up after the last keystroke. */
private const val ECHO_TIMEOUT_MILLIS = 4_000L

/** Queued strokes (about half a second's worth) above which progress and Stop are shown. */
private const val SHOW_PROGRESS_STROKES = 100

private val T9_GROUPS = mapOf(
    2 to "abc",
    3 to "def",
    4 to "ghi",
    5 to "jkl",
    6 to "mno",
    7 to "pqrs",
    8 to "tuv",
    9 to "wxyz",
)

private val SPECIAL_SYMBOLS = listOf(
    "!@#$%^&*()",
    "-_=+[]{}|\\",
    ";:'\",.<>/?",
    "，。？！：；、“”（）",
)

/**
 * Types on the host with whichever keyboard app the phone has installed.
 *
 * The top area embeds a flat touchpad (mouse movement, left click, drag, two-finger scroll),
 * the built-in 26-key/9-key panel types Chinese pinyin letters or digits as standard HID keys and
 * can instead send confirmed text over the web cast WebSocket text channel. Voice input and the
 * phone clipboard use the same text channel. Above the soft keyboard sits the configurable key bar.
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
    btManager: BluetoothKeyboardManager? = null,
    mouseSoundPlayer: MouseSoundPlayer? = null,
) {
    val resourceContext = androidx.compose.ui.platform.LocalContext.current
    val context = LocalContext.current
    val view = LocalView.current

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

    // Input panel state (persisted).
    var layoutStyle by remember {
        mutableStateOf(sharedPrefs.getString(PHONE_KEYBOARD_LAYOUT_PREFERENCE, "qwerty") ?: "qwerty")
    }
    var typingMode by remember {
        mutableStateOf(sharedPrefs.getString(PHONE_KEYBOARD_TYPING_MODE_PREFERENCE, "typing") ?: "typing")
    }
    var textBridge by remember {
        mutableStateOf(sharedPrefs.getBoolean(PHONE_KEYBOARD_TEXT_BRIDGE_PREFERENCE, false))
    }
    var macInput by remember {
        mutableStateOf(sharedPrefs.getBoolean(PHONE_KEYBOARD_MAC_INPUT_PREFERENCE, false))
    }
    var showHelp by remember {
        mutableStateOf(!sharedPrefs.getBoolean(PHONE_KEYBOARD_HELP_DISMISSED_PREFERENCE, false))
    }
    var showSymbols by remember { mutableStateOf(false) }
    var bridgeBuffer by remember { mutableStateOf("") }
    var t9LastDigit by remember { mutableIntStateOf(0) }
    var t9LetterIndex by remember { mutableIntStateOf(0) }
    var t9SlotActive by remember { mutableStateOf(false) }
    var isListening by remember { mutableStateOf(false) }
    var pendingVoiceStart by remember { mutableStateOf(false) }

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

    val bridge = remember(hostLayout, unicodeMode) {
        PhoneKeyboardBridge(
            hostLayout = { hostLayout },
            unicodeMode = { unicodeMode },
            modifiers = latch,
            emit = { strokes ->
                strokes.forEach(::enqueue)
                droppedNotice = null
                statusNotice = null
                latchRevision++
            },
            onDropped = { droppedNotice = it },
            echo = echo,
            onBridgeText = { text ->
                if (textBridge) {
                    val sent = WebCastBrowserServer.sendBridgeTextToHost(text)
                    statusNotice = resourceContext.getString(
                        if (sent) R.string.phone_text_sent else R.string.phone_web_not_connected
                    )
                    sent
                } else {
                    false
                }
            },
        )
    }

    val feedback = {
        if (isSoundEnabled) soundSynth.playPress()
        if (isVibrationEnabled) view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
    }

    // Embedded touchpad shares the same serialized mouse sender as the multi-function mouse.
    val mouseSender = remember(btManager) {
        btManager?.let { MouseEventSender(it, mouseSoundPlayer) }
    }
    val mouseVibrate: (Long) -> Unit = { milliseconds ->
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

    fun pasteShortcut() {
        bridge.tapKey(KeyboardLayouts.KEY_V, listOf(KeyboardLayouts.MOD_LCTRL))
        feedback()
    }

    // Host clipboard ack: paste into the target app using the existing shortcut translation layer.
    DisposableEffect(Unit) {
        val mainHandler = Handler(Looper.getMainLooper())
        WebCastBrowserServer.setClipboardAckListener { ok ->
            mainHandler.post {
                if (ok) {
                    pasteShortcut()
                    statusNotice = resourceContext.getString(R.string.phone_clipboard_copied)
                } else {
                    statusNotice = resourceContext.getString(R.string.phone_clipboard_copy_failed)
                }
            }
        }
        onDispose {
            WebCastBrowserServer.setClipboardAckListener(null)
        }
    }

    fun sendPhoneClipboard() {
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
        if (text.isBlank()) {
            statusNotice = resourceContext.getString(R.string.phone_clipboard_foreground)
            return
        }
        if (!WebCastBrowserServer.hasActiveClient()) {
            statusNotice = resourceContext.getString(R.string.phone_web_not_connected)
            return
        }
        if (WebCastBrowserServer.sendClipboardToHost(text)) {
            statusNotice = resourceContext.getString(R.string.phone_clipboard_sent)
        } else {
            statusNotice = resourceContext.getString(R.string.phone_web_not_connected)
        }
    }

    // --- Built-in HID Pinyin / Text bridge key panel ---
    fun resetT9() {
        t9SlotActive = false
        t9LastDigit = 0
        t9LetterIndex = 0
    }

    fun emitPanelChar(ch: Char) {
        if (textBridge) {
            bridgeBuffer += ch
        } else {
            // Chinese punctuation is sent as the matching HID symbol key (Shift combo when needed).
            val hidChar = when (ch) {
                '，' -> ','
                '。' -> '.'
                '？' -> '?'
                '！' -> '!'
                '：' -> ':'
                '；' -> ';'
                '、' -> ','
                '“', '”' -> '"'
                '（' -> '('
                '）' -> ')'
                else -> ch
            }
            bridge.typeText(hidChar.toString())
        }
    }

    fun onPanelLetter(ch: Char) {
        resetT9()
        emitPanelChar(ch)
        feedback()
    }

    fun onPanelSymbol(ch: Char) {
        resetT9()
        emitPanelChar(ch)
        feedback()
    }

    fun onPanelDigit(digit: Int) {
        if (digit !in T9_GROUPS) {
            resetT9()
            emitPanelChar(digit.toString().first())
            feedback()
            return
        }
        val group = T9_GROUPS[digit] ?: return
        val replace = t9SlotActive && t9LastDigit == digit
        val nextIndex = if (replace) (t9LetterIndex + 1) % group.length else 0
        t9LastDigit = digit
        t9LetterIndex = nextIndex
        t9SlotActive = true
        val ch = group[nextIndex]
        if (textBridge) {
            if (replace && bridgeBuffer.isNotEmpty()) {
                bridgeBuffer = bridgeBuffer.dropLast(1) + ch
            } else {
                bridgeBuffer += ch
            }
        } else {
            if (replace) bridge.tapKey(KeyboardLayouts.KEY_BACKSPACE)
            bridge.typeText(ch.toString())
        }
        feedback()
    }

    fun onPanelBackspace() {
        resetT9()
        if (textBridge) {
            if (bridgeBuffer.isNotEmpty()) bridgeBuffer = bridgeBuffer.dropLast(1)
        } else {
            bridge.tapKey(KeyboardLayouts.KEY_BACKSPACE)
        }
        feedback()
    }

    fun onPanelSpace() {
        resetT9()
        if (textBridge) {
            bridgeBuffer += " "
        } else {
            bridge.tapKey(KeyboardLayouts.KEY_SPACE)
        }
        feedback()
    }

    fun onPanelEnter() {
        resetT9()
        bridge.tapKey(KeyboardLayouts.KEY_ENTER)
        feedback()
    }

    fun confirmTyping() {
        resetT9()
        if (textBridge) {
            if (bridgeBuffer.isEmpty()) {
                statusNotice = resourceContext.getString(R.string.phone_bridge_empty)
                return
            }
            val sent = WebCastBrowserServer.sendBridgeTextToHost(bridgeBuffer)
            if (sent) {
                bridgeBuffer = ""
                statusNotice = resourceContext.getString(R.string.phone_text_sent)
            } else {
                statusNotice = resourceContext.getString(R.string.phone_web_not_connected)
            }
        } else {
            // Android input style confirms the host IME with Enter; Mac input style uses Space.
            bridge.tapKey(if (macInput) KeyboardLayouts.KEY_SPACE else KeyboardLayouts.KEY_ENTER)
        }
        feedback()
    }

    // --- Voice input (SpeechRecognizer -> WebSocket text bridge) ---
    val speechHolder = remember { arrayOfNulls<SpeechRecognizer>(1) }
    val voicePermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            pendingVoiceStart = true
        } else {
            statusNotice = resourceContext.getString(R.string.phone_voice_permission_needed)
        }
    }

    fun ensureRecognizer(): SpeechRecognizer {
        speechHolder[0]?.let { return it }
        val recognizer = SpeechRecognizer.createSpeechRecognizer(context)
        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onError(error: Int) {
                isListening = false
                statusNotice = resourceContext.getString(
                    if (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                        R.string.phone_voice_empty
                    } else {
                        R.string.phone_voice_failed
                    }
                )
            }

            override fun onResults(results: Bundle?) {
                isListening = false
                val text = results
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.trim()
                    .orEmpty()
                if (text.isEmpty()) {
                    statusNotice = resourceContext.getString(R.string.phone_voice_empty)
                    return
                }
                val sent = WebCastBrowserServer.sendBridgeTextToHost(text)
                statusNotice = resourceContext.getString(
                    if (sent) R.string.phone_text_sent else R.string.phone_web_not_connected
                )
            }

            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        speechHolder[0] = recognizer
        return recognizer
    }

    fun startVoice() {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            voicePermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            statusNotice = resourceContext.getString(R.string.phone_voice_unavailable)
            return
        }
        if (isListening) return
        val recognizer = try {
            ensureRecognizer()
        } catch (_: Exception) {
            statusNotice = resourceContext.getString(R.string.phone_voice_unavailable)
            return
        }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, java.util.Locale.getDefault().toLanguageTag())
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        try {
            recognizer.startListening(intent)
            isListening = true
            statusNotice = resourceContext.getString(R.string.phone_voice_listening)
        } catch (_: Exception) {
            isListening = false
            statusNotice = resourceContext.getString(R.string.phone_voice_failed)
        }
    }

    fun stopVoice() {
        if (!isListening) return
        isListening = false
        try {
            speechHolder[0]?.stopListening()
        } catch (_: Exception) {
        }
    }

    LaunchedEffect(pendingVoiceStart) {
        if (pendingVoiceStart) {
            pendingVoiceStart = false
            startVoice()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            try {
                speechHolder[0]?.destroy()
            } catch (_: Exception) {
            }
            speechHolder[0] = null
        }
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

    // The keyboard is always shown in this mode.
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
                ImeKeyBar.Action.Builtin.SEND_CLIPBOARD -> {
                    pasteShortcut()
                    statusNotice = resourceContext.getString(R.string.phone_paste_hint)
                }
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
            ToolbarPill(onClick = {
                sendPhoneClipboard()
                feedback()
            }, modifier = Modifier.testTag("phone_keyboard_phone_clipboard")) {
                Icon(
                    Icons.Default.ContentPaste,
                    resourceContext.getString(R.string.phone_clipboard_btn),
                    tint = Color.White,
                    modifier = Modifier.size(12.dp),
                )
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.phone_clipboard_btn), color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            }
            ToolbarPill(onClick = {
                pasteShortcut()
                statusNotice = resourceContext.getString(R.string.phone_paste_sent) + " " +
                    resourceContext.getString(R.string.phone_paste_hint)
            }, modifier = Modifier.testTag("phone_keyboard_paste")) {
                Icon(
                    Icons.Default.ContentPaste,
                    resourceContext.getString(R.string.phone_paste_host_btn),
                    tint = Color.White,
                    modifier = Modifier.size(12.dp).testTag("phone_keyboard_paste_icon"),
                )
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.phone_paste_host_btn), color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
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
            ToolbarPill(onClick = { inputView.showKeyboard() }) {
                Icon(Icons.Default.Keyboard, resourceContext.getString(R.string.ui_show_keyboard), tint = Color.White, modifier = Modifier.size(14.dp))
            }
            ToolbarPill(onClick = { showHelp = true }, modifier = Modifier.testTag("phone_keyboard_help_btn")) {
                Text("?", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
        }

        // Embedded touchpad in the top area. The software keyboard stays resident; no tap-to-show.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .heightIn(min = 56.dp)
                .testTag("phone_keyboard_surface"),
        ) {
            AndroidView(factory = { inputView }, modifier = Modifier.size(1.dp).alpha(0f))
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

        // Input panel controls: layout, typing/voice mode, HID pinyin/text bridge, Android/Mac input.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            PanelTogglePill(
                text = if (layoutStyle == "t9") {
                    resourceContext.getString(R.string.phone_layout_t9)
                } else {
                    resourceContext.getString(R.string.phone_layout_qwerty)
                },
                active = layoutStyle == "t9",
                modifier = Modifier.testTag("phone_layout_toggle"),
            ) {
                layoutStyle = if (layoutStyle == "t9") "qwerty" else "t9"
                showSymbols = false
                resetT9()
                sharedPrefs.edit { putString(PHONE_KEYBOARD_LAYOUT_PREFERENCE, layoutStyle) }
            }
            PanelTogglePill(
                text = if (typingMode == "voice") {
                    resourceContext.getString(R.string.phone_mode_voice)
                } else {
                    resourceContext.getString(R.string.phone_mode_typing)
                },
                active = typingMode == "voice",
                modifier = Modifier.testTag("phone_typing_mode_toggle"),
            ) {
                typingMode = if (typingMode == "voice") "typing" else "voice"
                stopVoice()
                sharedPrefs.edit { putString(PHONE_KEYBOARD_TYPING_MODE_PREFERENCE, typingMode) }
            }
            PanelTogglePill(
                text = resourceContext.getString(
                    if (textBridge) R.string.phone_bridge_text else R.string.phone_bridge_hid
                ),
                active = textBridge,
                modifier = Modifier.testTag("phone_text_bridge_toggle"),
            ) {
                textBridge = !textBridge
                resetT9()
                bridgeBuffer = ""
                sharedPrefs.edit { putBoolean(PHONE_KEYBOARD_TEXT_BRIDGE_PREFERENCE, textBridge) }
            }
            PanelTogglePill(
                text = resourceContext.getString(
                    if (macInput) R.string.phone_input_mac else R.string.phone_input_android
                ),
                active = macInput,
                modifier = Modifier.testTag("phone_mac_input_toggle"),
            ) {
                macInput = !macInput
                sharedPrefs.edit { putBoolean(PHONE_KEYBOARD_MAC_INPUT_PREFERENCE, macInput) }
            }
            if (textBridge && bridgeBuffer.isNotEmpty()) {
                Text(
                    text = bridgeBuffer,
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    modifier = Modifier.testTag("phone_bridge_buffer"),
                )
            }
        }

        // Built-in 26-key / 9-key panel. HID pinyin is the default; Text bridge composes locally.
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            if (showSymbols) {
                SPECIAL_SYMBOLS.forEach { rowSymbols ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        rowSymbols.forEach { symbol ->
                            PhonePanelKey(
                                label = symbol.toString(),
                                modifier = Modifier.weight(1f),
                                fontSize = 13.sp,
                            ) { onPanelSymbol(symbol) }
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    PhonePanelKey(
                        label = resourceContext.getString(R.string.phone_symbols),
                        modifier = Modifier.weight(1.4f),
                        fontSize = 10.sp,
                        background = Color(0xFF2B3A55),
                    ) { showSymbols = false }
                    PhonePanelKey(
                        label = resourceContext.getString(R.string.phone_enter),
                        modifier = Modifier.weight(1f),
                        fontSize = 11.sp,
                    ) { onPanelEnter() }
                }
            } else if (layoutStyle == "t9") {
                val enterLabel = resourceContext.getString(R.string.phone_enter)
                val spaceLabel = resourceContext.getString(R.string.phone_space)
                val symbolsLabel = resourceContext.getString(R.string.phone_symbols)
                val confirmLabel = resourceContext.getString(R.string.phone_confirm_hold)
                val t9Rows = listOf(
                    listOf("1", "2", "3", "⌫"),
                    listOf("4", "5", "6", enterLabel),
                    listOf("7", "8", "9", spaceLabel),
                    listOf(symbolsLabel, "0", "。", confirmLabel),
                )
                t9Rows.forEach { rowKeys ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        rowKeys.forEach { key ->
                            val digit = key.toIntOrNull()
                            val label = when {
                                digit != null && digit in T9_GROUPS -> "$digit ${T9_GROUPS[digit]}"
                                else -> key
                            }
                            val isConfirm = key == confirmLabel
                            PhonePanelKey(
                                label = label,
                                modifier = Modifier
                                    .weight(if (isConfirm) 1.6f else 1f)
                                    .testTag(
                                        when {
                                            digit != null -> "phone_t9_$digit"
                                            key == "⌫" -> "phone_backspace"
                                            key == enterLabel -> "phone_enter"
                                            key == spaceLabel -> "phone_space"
                                            key == symbolsLabel -> "phone_symbols"
                                            key == "。" -> "phone_period"
                                            isConfirm -> "phone_confirm_hold"
                                            else -> "phone_t9_key"
                                        }
                                    ),
                                fontSize = if (label.contains(' ')) 9.sp else 12.sp,
                                holdToTalk = isConfirm,
                                onHoldStart = {
                                    if (typingMode == "voice") startVoice() else confirmTyping()
                                },
                                onHoldEnd = {
                                    if (typingMode == "voice") stopVoice()
                                },
                            ) {
                                when {
                                    digit != null -> onPanelDigit(digit)
                                    key == "⌫" -> onPanelBackspace()
                                    key == enterLabel -> onPanelEnter()
                                    key == spaceLabel -> onPanelSpace()
                                    key == symbolsLabel -> {
                                        resetT9()
                                        showSymbols = true
                                    }
                                    key == "。" -> onPanelSymbol('。')
                                    else -> confirmTyping()
                                }
                            }
                        }
                    }
                }
            } else {
                listOf("qwertyuiop", "asdfghjkl", "zxcvbnm").forEachIndexed { rowIndex, rowLetters ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        rowLetters.forEach { letter ->
                            PhonePanelKey(
                                label = letter.toString(),
                                modifier = Modifier.weight(1f).testTag("phone_key_$letter"),
                                fontSize = 13.sp,
                            ) { onPanelLetter(letter) }
                        }
                        if (rowIndex == 2) {
                            PhonePanelKey(
                                label = "⌫",
                                modifier = Modifier.weight(1f).testTag("phone_backspace"),
                                fontSize = 12.sp,
                            ) { onPanelBackspace() }
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    PhonePanelKey(
                        label = resourceContext.getString(R.string.phone_symbols),
                        modifier = Modifier.weight(1f).testTag("phone_symbols"),
                        fontSize = 10.sp,
                    ) {
                        resetT9()
                        showSymbols = true
                    }
                    PhonePanelKey(
                        label = resourceContext.getString(R.string.phone_space),
                        modifier = Modifier.weight(1.3f).testTag("phone_space"),
                        fontSize = 11.sp,
                    ) { onPanelSpace() }
                    PhonePanelKey(
                        label = resourceContext.getString(R.string.phone_confirm_hold),
                        modifier = Modifier.weight(1.7f).testTag("phone_confirm_hold"),
                        fontSize = 11.sp,
                        background = Color(0xFF2B3A55),
                        holdToTalk = true,
                        onHoldStart = {
                            if (typingMode == "voice") startVoice() else confirmTyping()
                        },
                        onHoldEnd = {
                            if (typingMode == "voice") stopVoice()
                        },
                    ) {}
                    PhonePanelKey(
                        label = resourceContext.getString(R.string.phone_enter),
                        modifier = Modifier.weight(1f).testTag("phone_enter"),
                        fontSize = 11.sp,
                    ) { onPanelEnter() }
                }
            }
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
private fun PanelTogglePill(
    text: String,
    active: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .height(28.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (active) Color(0xFF2B5FBA) else Color.White.copy(alpha = 0.14f))
            .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
private fun PhonePanelKey(
    label: String,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 12.sp,
    background: Color = Color(0xFF2A2A30),
    holdToTalk: Boolean = false,
    onHoldStart: () -> Unit = {},
    onHoldEnd: () -> Unit = {},
    onClick: () -> Unit = {},
) {
    var pressed by remember { mutableStateOf(false) }
    val currentOnClick by rememberUpdatedState(onClick)
    val currentOnHoldStart by rememberUpdatedState(onHoldStart)
    val currentOnHoldEnd by rememberUpdatedState(onHoldEnd)
    Box(
        modifier = modifier
            .height(33.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(if (pressed) Color(0xFF3B5C9C) else background)
            .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(6.dp))
            .then(
                if (holdToTalk) {
                    Modifier.pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            pressed = true
                            currentOnHoldStart()
                            try {
                                while (true) {
                                    val event = withTimeoutOrNull(100L) { awaitPointerEvent() } ?: continue
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    if (!change.pressed) break
                                }
                            } finally {
                                pressed = false
                                currentOnHoldEnd()
                            }
                        }
                    }
                } else {
                    Modifier.clickable(onClick = currentOnClick)
                }
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = Color.White,
            fontSize = fontSize,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            maxLines = 2,
            lineHeight = fontSize,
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
    fontSize: TextUnit = 11.sp,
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
            fontSize = fontSize,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
    }
}

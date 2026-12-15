package dev.arnv.bluke.sound

import android.content.Context
import android.util.Log
import androidx.core.content.edit
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.zip.ZipInputStream
import kotlin.math.roundToLong

const val SELECTED_MOUSE_SOUND_PACK_PREFERENCE = "selected_mouse_sound_pack_id"
const val MOUSE_SOUND_ENABLED_PREFERENCE = "mouse_sound_enabled"

/** Sound cues that a mouse pack can define. */
enum class MouseSoundCue {
    LEFT_PRESS,
    LEFT_RELEASE,
    RIGHT_PRESS,
    RIGHT_RELEASE,
    MIDDLE_PRESS,
    MIDDLE_RELEASE,
    BACK_PRESS,
    BACK_RELEASE,
    FORWARD_PRESS,
    FORWARD_RELEASE,
    WHEEL_UP,
    WHEEL_DOWN,
}

enum class MouseSoundButton {
    LEFT,
    RIGHT,
    MIDDLE,
    BACK,
    FORWARD,
}

data class MouseSoundPack(
    val id: String,
    val name: String,
    val directory: File,
    val cueFiles: Map<MouseSoundCue, List<File>>,
    val defaultPressFiles: List<File> = emptyList(),
    val defaultReleaseFiles: List<File> = emptyList(),
)

sealed interface MouseSoundImportResult {
    data class Success(val pack: MouseSoundPack) : MouseSoundImportResult
    data class Duplicate(val pack: MouseSoundPack) : MouseSoundImportResult
    data class Failure(val message: String) : MouseSoundImportResult
}

/**
 * Stores mouse sound packs separately from keyboard packs.
 * The same ZIP can therefore be imported as a keyboard pack, a mouse pack, or both.
 */
internal class MouseSoundPackRepository(
    private val context: Context,
    private val audioSpriteConverter: AudioSpriteConverter = AndroidAudioSpriteConverter(),
) {
    private companion object {
        const val MAX_ARCHIVE_ENTRIES = 512
        const val MAX_UNCOMPRESSED_BYTES = 64L * 1024L * 1024L
        const val MAX_ENTRY_BYTES = 16L * 1024L * 1024L
        val AUDIO_EXTENSIONS = setOf("mp3", "ogg", "wav", "m4a", "aac", "flac")
    }

    private val packsDirectory = File(context.filesDir, "mouse_soundpacks")
    private val preferences = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)

    fun selectedPackId(): String? = preferences.getString(SELECTED_MOUSE_SOUND_PACK_PREFERENCE, null)

    fun select(packId: String?) {
        preferences.edit {
            if (packId == null) remove(SELECTED_MOUSE_SOUND_PACK_PREFERENCE)
            else putString(SELECTED_MOUSE_SOUND_PACK_PREFERENCE, packId)
        }
    }

    fun isEnabled(): Boolean = preferences.getBoolean(MOUSE_SOUND_ENABLED_PREFERENCE, true)

    fun setEnabled(enabled: Boolean) {
        preferences.edit { putBoolean(MOUSE_SOUND_ENABLED_PREFERENCE, enabled) }
    }

    fun selectedPack(): MouseSoundPack? {
        val selectedId = selectedPackId() ?: return null
        return findPack(selectedId) ?: run {
            select(null)
            null
        }
    }

    fun listPacks(): List<MouseSoundPack> = packsDirectory.listFiles()
        .orEmpty()
        .filter { it.isDirectory }
        .mapNotNull { directory -> runCatching { parsePack(directory) }.getOrNull() }
        .sortedBy { it.name.lowercase() }

    fun findPack(id: String): MouseSoundPack? {
        val directory = File(packsDirectory, safePackId(id))
        if (!directory.isDirectory) return null
        return runCatching { parsePack(directory) }.getOrNull()
    }

    fun deletePack(id: String): Boolean {
        val pack = findPack(id) ?: return false
        val wasSelected = selectedPackId() == pack.id
        val deleted = pack.directory.deleteRecursively()
        if (deleted && wasSelected) select(null)
        return deleted
    }

    fun importZip(input: InputStream): MouseSoundImportResult {
        packsDirectory.mkdirs()
        val staging = File(packsDirectory, ".import-${System.nanoTime()}")
        return try {
            staging.mkdirs()
            extractZip(input, staging)
            val configFile = findConfigFile(staging)
                ?: return MouseSoundImportResult.Failure("The archive does not contain a config.json file.")
                    .also { staging.deleteRecursively() }
            val root = configFile.parentFile ?: staging
            val parsed = preparePack(root)
            findPack(parsed.id)?.let { existing ->
                staging.deleteRecursively()
                return MouseSoundImportResult.Duplicate(existing)
            }
            val destination = File(packsDirectory, safePackId(parsed.id))
            if (!root.renameTo(destination)) {
                root.copyRecursively(destination, overwrite = true)
            }
            staging.deleteRecursively()
            val installed = parsePack(destination)
            select(installed.id)
            setEnabled(true)
            MouseSoundImportResult.Success(installed)
        } catch (error: MouseSoundPackException) {
            staging.deleteRecursively()
            MouseSoundImportResult.Failure(error.message ?: "Unsupported mouse sound pack.")
        } catch (error: JSONException) {
            staging.deleteRecursively()
            MouseSoundImportResult.Failure("Invalid config.json: JSON syntax error (${error.message ?: "malformed JSON"}).")
        } catch (error: Exception) {
            staging.deleteRecursively()
            MouseSoundImportResult.Failure(error.message ?: "Could not import this mouse sound pack.")
        }
    }

    private fun directConfigFile(root: File): File? = root.listFiles()
        ?.firstOrNull { it.isFile && it.name.equals("config.json", ignoreCase = true) }

    private fun findConfigFile(staging: File): File? {
        directConfigFile(staging)?.let { return it }
        val topLevel = staging.listFiles()
            ?.filterNot { it.name == "__MACOSX" || it.name.startsWith(".") }
            .orEmpty()
        if (topLevel.size == 1 && topLevel.single().isDirectory) {
            directConfigFile(topLevel.single())?.let { return it }
        }
        return staging.walkTopDown()
            .firstOrNull { it.isFile && it.name.equals("config.json", ignoreCase = true) }
    }

    private fun readConfig(root: File): Pair<File, JSONObject> {
        val configFile = directConfigFile(root)
            ?: File(root, "config.json").takeIf { it.isFile }
            ?: throw MouseSoundPackException("The sound pack config.json is missing at the pack root.")
        val text = try {
            configFile.readText()
        } catch (error: Exception) {
            throw MouseSoundPackException("Could not read config.json: ${error.message ?: "unknown error"}.")
        }
        val config = try {
            JSONObject(text)
        } catch (error: JSONException) {
            throw MouseSoundPackException("Invalid config.json: JSON syntax error (${error.message ?: "malformed JSON"}).")
        }
        return configFile to config
    }

    private fun preparePack(root: File): MouseSoundPack {
        val (configFile, config) = readConfig(root)
        val rawConfigText = configFile.readText()
        if (isMechvibesV2Config(config)) {
            convertMechvibesV2MousePack(root, configFile, config, rawConfigText)
        } else {
            convertLegacyMousePack(root, configFile, config, rawConfigText)
        }
        return parsePack(root)
    }

    private fun isMechvibesV2Config(config: JSONObject): Boolean =
        config.has("definitions") || config.has("defs") ||
            config.has("definition_method") || config.has("audio_file") ||
            config.has("config_version")

    private fun validateMechvibesV2ConfigVersion(config: JSONObject) {
        if (!config.has("config_version") || config.isNull("config_version")) return
        val raw = config.opt("config_version")
        val version = when (raw) {
            is Number -> if (raw.toDouble() == raw.toInt().toDouble()) raw.toInt().toString() else raw.toString()
            else -> raw?.toString()?.trim()
        }
        if (version != "2") {
            throw MouseSoundPackException(
                "Unsupported mouse sound pack version ($version). Only Mechvibes V2 packs are supported."
            )
        }
    }

    private fun definitionEntry(definitions: JSONObject, rawKey: String): JSONObject? {
        definitions.optJSONObject(rawKey)?.let { return it }
        val audioPath = definitions.optString(rawKey).trim()
        if (audioPath.isNotEmpty()) return JSONObject().put("audio_file", audioPath)
        return null
    }

    private fun parseV2Timings(entry: JSONObject): List<Pair<Long, Long>> {
        val timings = entry.optJSONArray("timing") ?: return emptyList()
        if (timings.length() > 2) return emptyList()
        val result = mutableListOf<Pair<Long, Long>>()
        for (index in 0 until timings.length()) {
            val pair = timings.optJSONArray(index) ?: continue
            if (pair.length() < 2) continue
            val start = (pair.opt(0) as? Number)?.toDouble() ?: continue
            val end = (pair.opt(1) as? Number)?.toDouble() ?: continue
            if (!start.isFinite() || !end.isFinite()) continue
            val startMillis = start.roundToLong()
            val endMillis = end.roundToLong()
            if (startMillis < 0 || endMillis <= startMillis) continue
            result.add(startMillis to endMillis)
        }
        return result
    }

    /** Maps Mechvibes mouse event names to Bluke's press/release cues. */
    private fun mouseCuesForDefinition(rawKey: String): Pair<MouseSoundCue, MouseSoundCue?>? =
        when (rawKey.trim().lowercase()) {
            "mouseleft", "button1", "leftbutton", "1" -> MouseSoundCue.LEFT_PRESS to MouseSoundCue.LEFT_RELEASE
            "mouseright", "button2", "rightbutton", "2" -> MouseSoundCue.RIGHT_PRESS to MouseSoundCue.RIGHT_RELEASE
            "mousemiddle", "mousewheel", "mousewheelclick", "button3", "middlebutton", "4" ->
                MouseSoundCue.MIDDLE_PRESS to MouseSoundCue.MIDDLE_RELEASE
            "mousewheelup", "wheelup" -> MouseSoundCue.WHEEL_UP to null
            "mousewheeldown", "wheeldown" -> MouseSoundCue.WHEEL_DOWN to null
            "mouse4", "button4", "back" -> MouseSoundCue.BACK_PRESS to MouseSoundCue.BACK_RELEASE
            "mouse5", "button5", "forward" -> MouseSoundCue.FORWARD_PRESS to MouseSoundCue.FORWARD_RELEASE
            else -> null
        }

    /**
     * Converts official Mechvibes V2 mouse packs (single audio slices or per-button files)
     * into Bluke's normalized mouse pack config.
     */
    private fun convertMechvibesV2MousePack(
        root: File,
        configFile: File,
        config: JSONObject,
        rawConfigText: String,
    ) {
        validateMechvibesV2ConfigVersion(config)
        val definitions = config.optJSONObject("definitions") ?: config.optJSONObject("defs")
        if (definitions == null || definitions.length() == 0) {
            throw MouseSoundPackException("The sound pack config.json has no definitions.")
        }
        val method = config.optString("definition_method").trim().lowercase().ifEmpty {
            val firstEntry = definitions.keys().asSequence().firstOrNull()
                ?.let { definitionEntry(definitions, it) }
            if (firstEntry?.optString("audio_file")?.isNotBlank() == true) "multi" else "single"
        }
        if (method != "single" && method != "multi") {
            throw MouseSoundPackException(
                "Unsupported mouse sound pack format (definition_method=$method)."
            )
        }

        val sampleDirectory = File(root, ".bluke-mouse-samples")
        sampleDirectory.deleteRecursively()
        val cuePaths = LinkedHashMap<MouseSoundCue, MutableList<String>>()
        fun addFile(cue: MouseSoundCue, file: File) {
            val relativePath = file.relativeTo(root).invariantSeparatorsPath
            cuePaths.getOrPut(cue) { mutableListOf() }.add(relativePath)
        }

        val mainPattern = config.optString("audio_file").trim()
        val mainFiles = resolveAudioPattern(root, mainPattern)
        val mainFile = mainFiles.singleOrNull()

        if (method == "single") {
            if (mainFile == null) {
                throw MouseSoundPackException(
                    if (mainFiles.isEmpty())
                        "The mouse sound pack is missing playable audio files. Check audio_file in config.json."
                    else "The mouse sound pack must reference one main audio_file for single playback."
                )
            }
            val assignments = mutableListOf<Triple<MouseSoundCue, AudioSpriteSlice, String>>()
            definitions.keys().forEach { rawKey ->
                val target = mouseCuesForDefinition(rawKey) ?: return@forEach
                val entry = definitionEntry(definitions, rawKey) ?: return@forEach
                parseV2Timings(entry).forEachIndexed { segment, timing ->
                    val cue = when (segment) {
                        0 -> target.first
                        1 -> target.second
                        else -> null
                    } ?: return@forEachIndexed
                    if (assignments.none { it.first == cue }) {
                        assignments.add(Triple(
                            cue,
                            AudioSpriteSlice(
                                key = cue.name,
                                startMillis = timing.first,
                                durationMillis = timing.second - timing.first,
                            ),
                            cue.name,
                        ))
                    }
                }
            }
            if (assignments.isEmpty()) {
                throw MouseSoundPackException(
                    "The archive has no mouse button or wheel sounds. Check MouseLeft, MouseRight, MouseMiddle, MouseWheelUp or MouseWheelDown in config.json."
                )
            }
            val converted = runCatching {
                audioSpriteConverter.convert(mainFile, File(sampleDirectory, "single"), assignments.map { it.second })
            }.getOrElse { error ->
                throw MouseSoundPackException("Could not convert mouse sound audio: ${error.message ?: "unknown error"}.")
            }
            assignments.forEach { (cue, slice, _) ->
                converted[slice.key]?.let { addFile(cue, it) }
            }
        } else {
            var groupIndex = 0
            definitions.keys().forEach { rawKey ->
                val target = mouseCuesForDefinition(rawKey) ?: return@forEach
                val entry = definitionEntry(definitions, rawKey) ?: return@forEach
                val ownPattern = entry.optString("audio_file").trim()
                val sourceFiles = resolveAudioPattern(root, ownPattern.ifEmpty { mainPattern })
                if (sourceFiles.isEmpty()) return@forEach
                val timings = parseV2Timings(entry)
                if (timings.isEmpty()) {
                    addFile(target.first, sourceFiles.first())
                    return@forEach
                }
                val sourceFile = sourceFiles.first()
                val slices = mutableListOf<Pair<MouseSoundCue, AudioSpriteSlice>>()
                timings.forEachIndexed { segment, timing ->
                    val cue = when (segment) {
                        0 -> target.first
                        1 -> target.second
                        else -> null
                    } ?: return@forEachIndexed
                    slices.add(cue to AudioSpriteSlice(
                        key = cue.name,
                        startMillis = timing.first,
                        durationMillis = timing.second - timing.first,
                    ))
                }
                if (slices.isEmpty()) return@forEach
                val converted = runCatching {
                    audioSpriteConverter.convert(
                        sourceFile,
                        File(sampleDirectory, "multi_${groupIndex++}"),
                        slices.map { it.second },
                    )
                }.getOrNull() ?: return@forEach
                slices.forEach { (cue, slice) -> converted[slice.key]?.let { addFile(cue, it) } }
            }
        }

        if (cuePaths.isEmpty()) {
            throw MouseSoundPackException(
                "The archive has no mouse button or wheel sounds. Check MouseLeft, MouseRight, MouseMiddle, MouseWheelUp or MouseWheelDown in config.json."
            )
        }
        writeNormalizedConfig(root, configFile, config, rawConfigText, cuePaths, null, null)
    }

    /** Supports legacy multi-file mouse packs whose keys are MouseLeft/MouseRight or 1/2/4. */
    private fun convertLegacyMousePack(
        root: File,
        configFile: File,
        config: JSONObject,
        rawConfigText: String,
    ) {
        val type = config.optString("key_define_type").trim().lowercase()
        if (type != "multi") {
            throw MouseSoundPackException(
                "Unsupported mouse sound pack format. Import a Mechvibes V2 pack or a multi-file mouse pack."
            )
        }
        val definitions = config.optJSONObject("defines") ?: JSONObject()
        val cuePaths = LinkedHashMap<MouseSoundCue, MutableList<String>>()
        definitions.keys().forEach { rawKey ->
            val target = mouseCuesForDefinition(rawKey) ?: return@forEach
            val files = resolveAudioPattern(root, definitions.optString(rawKey))
            if (files.isNotEmpty()) {
                val relativePath = files.first().relativeTo(root).invariantSeparatorsPath
                cuePaths.getOrPut(target.first) { mutableListOf() }.add(relativePath)
            }
        }
        val defaultPress = resolveAudioPattern(root, config.optString("sound"))
            .map { it.relativeTo(root).invariantSeparatorsPath }
        val defaultRelease = resolveAudioPattern(root, config.optString("soundup"))
            .map { it.relativeTo(root).invariantSeparatorsPath }
        if (cuePaths.isEmpty() && defaultPress.isEmpty()) {
            throw MouseSoundPackException(
                "The archive has no mouse button or wheel sounds. Check MouseLeft, MouseRight, MouseMiddle, MouseWheelUp or MouseWheelDown in config.json."
            )
        }
        writeNormalizedConfig(root, configFile, config, rawConfigText, cuePaths, defaultPress, defaultRelease)
    }

    private fun writeNormalizedConfig(
        root: File,
        configFile: File,
        config: JSONObject,
        rawConfigText: String,
        cuePaths: Map<MouseSoundCue, List<String>>,
        defaultPress: List<String>?,
        defaultRelease: List<String>?,
    ) {
        val name = config.optString("name").trim().ifEmpty { "Imported mouse pack" }
        val configuredId = config.optString("id").trim()
        val id = safePackId(configuredId.ifEmpty { stableId(name, rawConfigText) })
        if (!File(root, "config.original.json").exists()) {
            File(root, "config.original.json").writeText(config.toString(2))
        }
        val sounds = JSONObject()
        cuePaths.forEach { (cue, paths) ->
            sounds.put(cue.name, JSONArray(paths))
        }
        config.put("id", id)
        config.put("name", name)
        config.put("version", 2)
        config.put("key_define_type", "mouse")
        config.put("mouse_sounds", sounds)
        if (!defaultPress.isNullOrEmpty()) config.put("default_press", JSONArray(defaultPress))
        else config.remove("default_press")
        if (!defaultRelease.isNullOrEmpty()) config.put("default_release", JSONArray(defaultRelease))
        else config.remove("default_release")
        config.remove("definitions")
        config.remove("defs")
        config.remove("definition_method")
        config.remove("audio_file")
        config.remove("config_version")
        config.remove("defines")
        config.remove("sound")
        config.remove("soundup")
        configFile.writeText(config.toString(2))
    }

    private fun parsePack(root: File): MouseSoundPack {
        val (configFile, config) = readConfig(root)
        if (config.optString("key_define_type").trim().lowercase() != "mouse") {
            throw MouseSoundPackException(
                "Unsupported mouse sound pack format. Import a Mechvibes V2 mouse pack."
            )
        }
        val name = config.optString("name").trim().ifEmpty { "Imported mouse pack" }
        val configuredId = config.optString("id").trim()
        val id = safePackId(configuredId.ifEmpty { stableId(name, configFile.readText()) })
        val sounds = config.optJSONObject("mouse_sounds") ?: JSONObject()
        val cueFiles = mutableMapOf<MouseSoundCue, List<File>>()
        MouseSoundCue.entries.forEach { cue ->
            val files = resolveSoundList(root, sounds.opt(cue.name))
            if (files.isNotEmpty()) cueFiles[cue] = files
        }
        val defaultPress = resolveSoundList(root, config.opt("default_press"))
        val defaultRelease = resolveSoundList(root, config.opt("default_release"))
        if (cueFiles.isEmpty() && defaultPress.isEmpty()) {
            throw MouseSoundPackException(
                "The mouse sound pack is missing playable audio files. Check the audio paths in config.json."
            )
        }
        return MouseSoundPack(
            id = id,
            name = name,
            directory = root,
            cueFiles = cueFiles,
            defaultPressFiles = defaultPress,
            defaultReleaseFiles = defaultRelease,
        )
    }

    private fun resolveSoundList(root: File, raw: Any?): List<File> {
        val patterns = when (raw) {
            is JSONArray -> (0 until raw.length()).mapNotNull { index -> raw.optString(index).takeIf { it.isNotBlank() } }
            is String -> if (raw.isBlank()) emptyList() else listOf(raw)
            else -> emptyList()
        }
        return patterns.flatMap { pattern -> resolveAudioPattern(root, pattern) }.distinct()
    }

    private fun resolveAudioPattern(root: File, pattern: String): List<File> {
        if (pattern.isBlank()) return emptyList()
        val candidates = runCatching { expandNumberRange(pattern) }.getOrElse { return emptyList() }
        return candidates.mapNotNull { relativePath ->
            val safePath = normalizeAudioPath(relativePath) ?: return@mapNotNull null
            val file = findAudioFile(root, safePath) ?: return@mapNotNull null
            val rootPath = root.canonicalPath + File.separator
            file.takeIf { it.isFile && it.canonicalPath.startsWith(rootPath) }
        }
    }

    private fun normalizeAudioPath(rawPath: String): String? {
        val validated = runCatching { validatedArchivePath(rawPath.trim()) }.getOrNull() ?: return null
        val cleaned = validated.split('/').filter { it.isNotEmpty() && it != "." }.joinToString("/")
        return cleaned.ifEmpty { null }
    }

    private fun findAudioFile(root: File, relativePath: String): File? {
        if (relativePath.substringAfterLast('.', "").lowercase() !in AUDIO_EXTENSIONS) return null
        val rootPath = root.canonicalPath + File.separator
        val direct = File(root, relativePath)
        if (direct.isFile && direct.canonicalPath.startsWith(rootPath)) return direct
        val target = relativePath.lowercase()
        return root.walkTopDown()
            .filter { it.isFile && it.extension.lowercase() in AUDIO_EXTENSIONS }
            .firstOrNull { it.relativeTo(root).invariantSeparatorsPath.lowercase() == target }
            ?.takeIf { it.canonicalPath.startsWith(rootPath) }
    }

    private fun extractZip(input: InputStream, destination: File) {
        var entryCount = 0
        var totalBytes = 0L
        ZipInputStream(input.buffered()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                entryCount++
                require(entryCount <= MAX_ARCHIVE_ENTRIES) { "The archive contains too many files." }
                val relativePath = validatedArchivePath(entry.name)
                if (relativePath.isEmpty()) continue
                val output = File(destination, relativePath)
                val destinationPath = destination.canonicalPath + File.separator
                require(output.canonicalPath.startsWith(destinationPath)) { "Unsafe path in sound pack archive." }
                if (entry.isDirectory) {
                    output.mkdirs()
                } else {
                    output.parentFile?.mkdirs()
                    output.outputStream().buffered().use { target ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        var entryBytes = 0L
                        while (true) {
                            val count = zip.read(buffer)
                            if (count < 0) break
                            entryBytes += count
                            totalBytes += count
                            require(entryBytes <= MAX_ENTRY_BYTES) { "A sound pack file is too large." }
                            require(totalBytes <= MAX_UNCOMPRESSED_BYTES) { "The sound pack is too large." }
                            target.write(buffer, 0, count)
                        }
                    }
                }
                zip.closeEntry()
            }
        }
    }

    private fun stableId(name: String, config: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("mouse\n$name\n$config".toByteArray())
            .take(8)
            .joinToString("") { byte -> "%02x".format(byte) }
        return "mouse-$digest"
    }

    private fun safePackId(value: String): String = value
        .lowercase()
        .replace(Regex("[^a-z0-9._-]+"), "-")
        .trim('-', '.')
        .take(80)
        .ifEmpty { "imported-mouse-pack" }
}

private class MouseSoundPackException(message: String) : IllegalArgumentException(message)

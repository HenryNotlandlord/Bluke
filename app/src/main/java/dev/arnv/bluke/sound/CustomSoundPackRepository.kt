package dev.arnv.bluke.sound

import android.content.Context
import android.util.Log
import androidx.core.content.edit
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.zip.ZipInputStream
import kotlin.math.roundToLong

const val CUSTOM_SOUND_PACK_PREFERENCE = "custom_sound_pack_id"

data class CustomSoundPack(
    val id: String,
    val name: String,
    val directory: File,
    val defaultPressFiles: List<File>,
    val defaultReleaseFiles: List<File>,
    val pressFiles: Map<Int, List<File>>,
    val releaseFiles: Map<Int, List<File>>,
)

sealed interface SoundPackImportResult {
    data class Success(val pack: CustomSoundPack) : SoundPackImportResult
    data class Duplicate(val pack: CustomSoundPack) : SoundPackImportResult
    data class Failure(val message: String) : SoundPackImportResult
}

internal class CustomSoundPackRepository(
    private val context: Context,
    private val audioSpriteConverter: AudioSpriteConverter = AndroidAudioSpriteConverter(),
) {
    private companion object {
        const val MAX_ARCHIVE_ENTRIES = 512
        const val MAX_UNCOMPRESSED_BYTES = 64L * 1024L * 1024L
        const val MAX_ENTRY_BYTES = 16L * 1024L * 1024L
        val AUDIO_EXTENSIONS = setOf("mp3", "ogg", "wav", "m4a", "aac", "flac")
    }

    private val packsDirectory = File(context.filesDir, "soundpacks")
    private val preferences = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)

    fun selectedPackId(): String? = preferences.getString(CUSTOM_SOUND_PACK_PREFERENCE, null)

    fun select(packId: String?) {
        preferences.edit {
            if (packId == null) remove(CUSTOM_SOUND_PACK_PREFERENCE)
            else putString(CUSTOM_SOUND_PACK_PREFERENCE, packId)
        }
    }

    fun selectedPack(): CustomSoundPack? {
        val selectedId = selectedPackId() ?: return null
        return findPack(selectedId) ?: run {
            select(null)
            null
        }
    }

    fun listPacks(): List<CustomSoundPack> = packsDirectory.listFiles()
        .orEmpty()
        .filter { it.isDirectory }
        .mapNotNull { directory -> runCatching { parsePack(directory) }.getOrNull() }
        .sortedBy { it.name.lowercase() }

    fun findPack(id: String): CustomSoundPack? {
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

    fun importZip(input: InputStream): SoundPackImportResult {
        packsDirectory.mkdirs()
        val staging = File(packsDirectory, ".import-${System.nanoTime()}")
        return try {
            staging.mkdirs()
            extractZip(input, staging)
            // Compatibility fix: prefer root config.json, also detect one wrapper folder, then keep the old recursive search.
            val configFile = findConfigFile(staging)
                ?: return SoundPackImportResult.Failure("The archive does not contain a config.json file.")
                    .also { staging.deleteRecursively() }
            val root = configFile.parentFile ?: staging
            val parsed = preparePack(root)
            findPack(parsed.id)?.let { existing ->
                staging.deleteRecursively()
                return SoundPackImportResult.Duplicate(existing)
            }
            val destination = File(packsDirectory, safePackId(parsed.id))
            if (!root.renameTo(destination)) {
                root.copyRecursively(destination, overwrite = true)
            }
            staging.deleteRecursively()
            val installed = parsePack(destination)
            select(installed.id)
            SoundPackImportResult.Success(installed)
        } catch (error: SoundPackImportException) {
            staging.deleteRecursively()
            SoundPackImportResult.Failure(error.message ?: "Unsupported sound pack.")
        } catch (error: UnsupportedSoundPackException) {
            staging.deleteRecursively()
            SoundPackImportResult.Failure(error.message ?: "Unsupported sound pack.")
        } catch (error: JSONException) {
            // Compatibility fix: report JSON syntax errors with a clear reason.
            staging.deleteRecursively()
            SoundPackImportResult.Failure("Invalid config.json: JSON syntax error (${error.message ?: "malformed JSON"}).")
        } catch (error: Exception) {
            staging.deleteRecursively()
            SoundPackImportResult.Failure(error.message ?: "Could not import this sound pack.")
        }
    }

    // Compatibility fix: find config.json at the folder root without case sensitivity.
    private fun directConfigFile(root: File): File? = root.listFiles()
        ?.firstOrNull { it.isFile && it.name.equals("config.json", ignoreCase = true) }

    // Compatibility fix: support root config.json, a single wrapper folder, and old nested layouts.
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

    // Compatibility fix: parse config.json with separate error messages for missing config and bad JSON.
    private fun readConfig(root: File): Pair<File, JSONObject> {
        val configFile = directConfigFile(root)
            ?: File(root, "config.json").takeIf { it.isFile }
            ?: throw SoundPackImportException("The sound pack config.json is missing at the pack root.")
        val text = try {
            configFile.readText()
        } catch (error: Exception) {
            throw SoundPackImportException("Could not read config.json: ${error.message ?: "unknown error"}.")
        }
        val config = try {
            JSONObject(text)
        } catch (error: JSONException) {
            throw SoundPackImportException(
                "Invalid config.json: JSON syntax error (${error.message ?: "malformed JSON"})."
            )
        }
        return configFile to config
    }

    // Compatibility fix: report unsupported config versions clearly while keeping V2 packs working.
    private fun requireSupportedVersion(config: JSONObject) {
        if (!config.has("version") || config.isNull("version")) return
        val raw = config.opt("version")
        val version = when (raw) {
            is Number -> raw.toDouble().takeIf { it == it.toInt().toDouble() }?.toInt()?.toString()
            else -> raw?.toString()?.trim()
        }
        if (version != "2") {
            throw UnsupportedSoundPackException(
                "Unsupported sound pack version ($version). Only Mechvibes V2 packs are supported."
            )
        }
    }

    private fun preparePack(root: File): CustomSoundPack {
        val (configFile, config) = readConfig(root)
        // Compatibility fix: official Mechvibes V2 packs use definitions/config_version/audio_file.
        if (isMechvibesV2Config(config)) {
            convertMechvibesV2Pack(root, configFile, config)
        } else if (config.optString("key_define_type").trim().lowercase() == "single") {
            // Compatibility fix: tolerate extra spaces or upper case in key_define_type.
            convertAudioSpritePack(root, configFile, config)
        }
        return parsePack(root)
    }

    private data class V2SliceAssignment(
        val numericKey: Int,
        val segment: Int,
        val slice: AudioSpriteSlice,
    )

    // Compatibility fix: detect the official Mechvibes 3 (config_version 2) schema.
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
            throw UnsupportedSoundPackException(
                "Unsupported sound pack version ($version). Only Mechvibes V2 packs are supported."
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

    /**
     * Compatibility fix: convert official Mechvibes V2 packs (single audio slices or per-key
     * audio files) into the multi-file layout Bluke already plays.
     */
    private fun convertMechvibesV2Pack(root: File, configFile: File, config: JSONObject) {
        validateMechvibesV2ConfigVersion(config)
        val definitions = config.optJSONObject("definitions") ?: config.optJSONObject("defs")
        if (definitions == null || definitions.length() == 0) {
            throw SoundPackImportException("The sound pack config.json has no definitions.")
        }
        val method = config.optString("definition_method").trim().lowercase().ifEmpty {
            val firstEntry = definitions.keys().asSequence().firstOrNull()
                ?.let { definitionEntry(definitions, it) }
            if (firstEntry?.optString("audio_file")?.isNotBlank() == true) "multi" else "single"
        }
        if (method != "single" && method != "multi") {
            throw SoundPackImportException(
                "Unsupported sound pack format (definition_method=$method). Only Mechvibes V2 single or multi packs are supported."
            )
        }

        val sampleDirectory = File(root, ".bluke-v2-samples")
        sampleDirectory.deleteRecursively()
        val defines = JSONObject()
        var firstPressPath: String? = null
        var firstReleasePath: String? = null
        val mainPattern = config.optString("audio_file").trim()
        val mainFiles = resolveAudioPattern(root, mainPattern)
        val mainFile = mainFiles.singleOrNull()

        if (method == "single") {
            if (mainFile == null) {
                throw SoundPackImportException(
                    if (mainFiles.isEmpty())
                        "The sound pack is missing playable audio files. Check audio_file in config.json."
                    else "The sound pack must reference one main audio_file for single playback."
                )
            }
            val assignments = mutableListOf<V2SliceAssignment>()
            definitions.keys().forEach { rawKey ->
                val numericKey = mechvibesKeyCodeForEventCode(rawKey) ?: return@forEach
                val entry = definitionEntry(definitions, rawKey) ?: return@forEach
                parseV2Timings(entry).forEachIndexed { segment, timing ->
                    val sliceKey = "${numericKey}_$segment"
                    if (assignments.none { it.slice.key == sliceKey }) {
                        assignments.add(V2SliceAssignment(
                            numericKey = numericKey,
                            segment = segment,
                            slice = AudioSpriteSlice(
                                key = sliceKey,
                                startMillis = timing.first,
                                durationMillis = timing.second - timing.first,
                            ),
                        ))
                    }
                }
            }
            if (assignments.isEmpty()) {
                throw SoundPackImportException(
                    "The sound pack has no supported key timings. Check definitions in config.json."
                )
            }
            val converted = runCatching {
                audioSpriteConverter.convert(mainFile, File(sampleDirectory, "single"), assignments.map { it.slice })
            }.getOrElse { error ->
                throw SoundPackImportException("Could not convert Mechvibes V2 audio: ${error.message ?: "unknown error"}.")
            }
            assignments.forEach { assignment ->
                val file = converted[assignment.slice.key] ?: return@forEach
                val relativePath = file.relativeTo(root).invariantSeparatorsPath
                if (assignment.segment == 0) {
                    defines.put(assignment.numericKey.toString(), relativePath)
                    if (firstPressPath == null) firstPressPath = relativePath
                } else {
                    defines.put("${assignment.numericKey}-up", relativePath)
                    if (firstReleasePath == null) firstReleasePath = relativePath
                }
            }
        } else {
            val groups = LinkedHashMap<File, MutableList<V2SliceAssignment>>()
            definitions.keys().forEach { rawKey ->
                val numericKey = mechvibesKeyCodeForEventCode(rawKey) ?: return@forEach
                val entry = definitionEntry(definitions, rawKey) ?: return@forEach
                val ownPattern = entry.optString("audio_file").trim()
                val sourceFiles = resolveAudioPattern(root, ownPattern.ifEmpty { mainPattern })
                if (sourceFiles.isEmpty()) return@forEach
                val timings = parseV2Timings(entry)
                if (timings.isEmpty()) {
                    val relativePath = sourceFiles.first().relativeTo(root).invariantSeparatorsPath
                    defines.put(numericKey.toString(), relativePath)
                    if (firstPressPath == null) firstPressPath = relativePath
                } else {
                    val sourceFile = sourceFiles.first()
                    val list = groups.getOrPut(sourceFile) { mutableListOf() }
                    timings.forEachIndexed { segment, timing ->
                        val sliceKey = "${numericKey}_$segment"
                        if (list.none { it.slice.key == sliceKey }) {
                            list.add(V2SliceAssignment(
                                numericKey = numericKey,
                                segment = segment,
                                slice = AudioSpriteSlice(
                                    key = sliceKey,
                                    startMillis = timing.first,
                                    durationMillis = timing.second - timing.first,
                                ),
                            ))
                        }
                    }
                }
            }
            var sourceIndex = 0
            groups.forEach { (sourceFile, assignments) ->
                val converted = runCatching {
                    audioSpriteConverter.convert(
                        sourceFile,
                        File(sampleDirectory, "multi_${sourceIndex++}"),
                        assignments.map { it.slice },
                    )
                }.getOrNull() ?: return@forEach
                assignments.forEach { assignment ->
                    val file = converted[assignment.slice.key] ?: return@forEach
                    val relativePath = file.relativeTo(root).invariantSeparatorsPath
                    if (assignment.segment == 0) {
                        defines.put(assignment.numericKey.toString(), relativePath)
                        if (firstPressPath == null) firstPressPath = relativePath
                    } else {
                        defines.put("${assignment.numericKey}-up", relativePath)
                        if (firstReleasePath == null) firstReleasePath = relativePath
                    }
                }
            }
        }

        val defaultPress = firstPressPath
        if (defines.length() == 0 || defaultPress == null) {
            throw SoundPackImportException(
                "The sound pack is missing playable audio files. Check audio paths in config.json."
            )
        }
        if (!File(root, "config.original.json").exists()) {
            File(root, "config.original.json").writeText(config.toString(2))
        }
        config.put("key_define_type", "multi")
        config.put("version", 2)
        config.put("sound", defaultPress)
        config.put("soundup", firstReleasePath ?: "")
        config.put("defines", defines)
        config.remove("definitions")
        config.remove("defs")
        config.remove("definition_method")
        config.remove("audio_file")
        config.remove("config_version")
        configFile.writeText(config.toString(2))
    }

    private fun convertAudioSpritePack(root: File, configFile: File, config: JSONObject) {
        val sourceFiles = resolveAudioPattern(root, config.optString("sound"))
        require(sourceFiles.size == 1) { "The audio-sprite pack must reference one playable sound file." }
        val definitions = config.optJSONObject("defines")
            ?: error("The audio-sprite pack has no key definitions.")
        val slices = definitions.keys().asSequence().mapNotNull { key ->
            val range = definitions.optJSONArray(key) ?: return@mapNotNull null
            if (range.length() < 2) return@mapNotNull null
            AudioSpriteSlice(
                key = key,
                startMillis = range.optLong(0, -1),
                durationMillis = range.optLong(1, -1),
            )
        }.toList()
        require(slices.isNotEmpty()) { "The audio-sprite pack has no valid key ranges." }

        val generatedDirectory = File(root, ".bluke-samples")
        val converted = audioSpriteConverter.convert(sourceFiles.single(), generatedDirectory, slices)
        require(converted.isNotEmpty()) { "No audio-sprite samples could be converted." }
        val convertedDefinitions = JSONObject()
        converted.forEach { (key, file) ->
            convertedDefinitions.put(key, file.relativeTo(root).invariantSeparatorsPath)
        }
        val defaultFile = converted["30"] ?: converted.values.first()
        if (!File(root, "config.original.json").exists()) {
            File(root, "config.original.json").writeText(config.toString(2))
        }
        config.put("key_define_type", "multi")
        config.put("sound", defaultFile.relativeTo(root).invariantSeparatorsPath)
        config.put("soundup", "")
        config.put("defines", convertedDefinitions)
        config.put("version", 2)
        configFile.writeText(config.toString(2))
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

    private fun parsePack(root: File): CustomSoundPack {
        val (configFile, config) = readConfig(root)
        val type = config.optString("key_define_type").trim().lowercase()
        if (type == "single") {
            throw UnsupportedSoundPackException(
                "This audio-sprite pack has not been converted for low-latency playback."
            )
        }
        // Compatibility fix: distinguish version mismatch from missing config or bad JSON.
        if (type != "multi") {
            throw UnsupportedSoundPackException(
                "Unsupported sound pack version/format. Only Mechvibes V2 multi-file packs are supported."
            )
        }
        requireSupportedVersion(config)

        val name = config.optString("name").trim().ifEmpty { "Imported sound pack" }
        val configuredId = config.optString("id").trim()
        val id = safePackId(configuredId.ifEmpty { stableId(name, configFile.readText()) })
        val defaultPress = resolveAudioPattern(root, config.optString("sound"))
        val defaultRelease = resolveAudioPattern(root, config.optString("soundup"))
        val press = mutableMapOf<Int, List<File>>()
        val release = mutableMapOf<Int, List<File>>()
        val definitions = config.optJSONObject("defines") ?: JSONObject()
        definitions.keys().forEach { rawKey ->
            // Compatibility fix: skip unknown or unparseable keys and keep loading the rest of the pack.
            try {
                val isRelease = rawKey.endsWith("-up")
                val keyCode = rawKey.removeSuffix("-up").trim().toIntOrNull() ?: return@forEach
                if (!isKnownSoundKeyCode(keyCode)) return@forEach
                val files = resolveAudioPattern(root, definitions.optString(rawKey))
                if (files.isNotEmpty()) {
                    if (isRelease) release[keyCode] = files else press[keyCode] = files
                }
            } catch (error: Exception) {
                Log.w("CustomSoundPack", "Skipping key definition $rawKey: ${error.message}")
            }
        }
        if (defaultPress.isEmpty() && press.isEmpty()) {
            // Compatibility fix: tell the user that referenced audio files are missing.
            throw SoundPackImportException(
                "The sound pack is missing playable audio files. Check the audio paths in config.json."
            )
        }
        return CustomSoundPack(
            id = id,
            name = name,
            directory = root,
            defaultPressFiles = defaultPress,
            defaultReleaseFiles = defaultRelease,
            pressFiles = press,
            releaseFiles = release,
        )
    }

    private fun resolveAudioPattern(root: File, pattern: String): List<File> {
        if (pattern.isBlank()) return emptyList()
        val candidates = expandNumberRange(pattern)
        return candidates.mapNotNull { relativePath ->
            // Compatibility fix: clean extra "./" segments and match paths case-insensitively.
            val safePath = normalizeAudioPath(relativePath) ?: return@mapNotNull null
            val file = findAudioFile(root, safePath) ?: return@mapNotNull null
            val rootPath = root.canonicalPath + File.separator
            file.takeIf { it.isFile && it.canonicalPath.startsWith(rootPath) }
        }
    }

    // Compatibility fix: normalize relative audio paths without weakening traversal checks.
    private fun normalizeAudioPath(rawPath: String): String? {
        val validated = runCatching { validatedArchivePath(rawPath.trim()) }.getOrNull() ?: return null
        val cleaned = validated.split('/').filter { it.isNotEmpty() && it != "." }.joinToString("/")
        return cleaned.ifEmpty { null }
    }

    // Compatibility fix: exact path first, then case-insensitive relative path lookup inside the pack.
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

    // Compatibility fix: skip key codes that Bluke cannot map from any HID key.
    private fun isKnownSoundKeyCode(keyCode: Int): Boolean = keyCode in knownSoundKeyCodes

    private fun stableId(name: String, config: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("$name\n$config".toByteArray())
            .take(8)
            .joinToString("") { byte -> "%02x".format(byte) }
        return "pack-$digest"
    }

    private fun safePackId(value: String): String = value
        .lowercase()
        .replace(Regex("[^a-z0-9._-]+"), "-")
        .trim('-', '.')
        .take(80)
        .ifEmpty { "imported-pack" }
}

internal fun validatedArchivePath(path: String): String {
    val normalized = path.replace('\\', '/').trimStart('/')
    require(normalized.isNotBlank()) { "Empty path in sound pack archive." }
    require(!Regex("^[A-Za-z]:").containsMatchIn(normalized)) { "Unsafe path in sound pack archive." }
    require(normalized.split('/').none { it == ".." }) { "Unsafe path in sound pack archive." }
    return normalized
}

internal fun expandNumberRange(pattern: String): List<String> {
    val match = Regex("\\{(-?\\d+)-(-?\\d+)\\}").find(pattern) ?: return listOf(pattern)
    val start = match.groupValues[1].toInt()
    val end = match.groupValues[2].toInt()
    require(end >= start && end - start <= 64) { "Invalid or excessive audio-file range." }
    return (start..end).map { value -> pattern.replaceRange(match.range, value.toString()) }
}

// Compatibility fix: key codes reachable from Bluke HID keys.
private val knownSoundKeyCodes: Set<Int> by lazy {
    (0..0xFF).mapNotNull(::mechvibesKeyCodeForHid).toSet()
}

private class UnsupportedSoundPackException(message: String) : IllegalArgumentException(message)

// Compatibility fix: dedicated import failure with a clear user-facing reason.
private class SoundPackImportException(message: String) : IllegalArgumentException(message)

// Compatibility fix: map W3C KeyboardEvent.code names used by Mechvibes V2 to Bluke sound keys.
internal fun mechvibesKeyCodeForEventCode(eventCode: String): Int? {
    val code = eventCode.trim()
    val hidCode: Int? = when {
        code.length == 4 && code.startsWith("Key") && code[3] in 'A'..'Z' ->
            0x04 + (code[3] - 'A')
        code.length == 6 && code.startsWith("Digit") && code[5] in '0'..'9' ->
            if (code[5] == '0') 0x27 else 0x1E + (code[5] - '1')
        code.length in 2..3 && code[0] == 'F' && code.substring(1).toIntOrNull() in 1..12 ->
            0x3A + (code.substring(1).toInt() - 1)
        else -> when (code) {
            "Escape" -> 0x29
            "Minus" -> 0x2D
            "Equal" -> 0x2E
            "Backspace" -> 0x2A
            "Tab" -> 0x2B
            "Space" -> 0x2C
            "BracketLeft" -> 0x2F
            "BracketRight" -> 0x30
            "Backslash" -> 0x31
            "IntlBackslash", "NonUSHash" -> 0x32
            "Semicolon" -> 0x33
            "Quote" -> 0x34
            "Backquote" -> 0x35
            "Comma" -> 0x36
            "Period" -> 0x37
            "Slash" -> 0x38
            "CapsLock" -> 0x39
            "Enter" -> 0x28
            "PrintScreen" -> 0x46
            "ScrollLock" -> 0x47
            "Pause" -> 0x48
            "Insert" -> 0x49
            "Home" -> 0x4A
            "PageUp" -> 0x4B
            "Delete" -> 0x4C
            "End" -> 0x4D
            "PageDown" -> 0x4E
            "ArrowRight" -> 0x4F
            "ArrowLeft" -> 0x50
            "ArrowDown" -> 0x51
            "ArrowUp" -> 0x52
            "NumLock" -> 0x53
            "NumpadDivide" -> 0x54
            "NumpadMultiply" -> 0x55
            "NumpadSubtract" -> 0x56
            "NumpadAdd" -> 0x57
            "NumpadEnter" -> 0x58
            "Numpad1" -> 0x59
            "Numpad2" -> 0x5A
            "Numpad3" -> 0x5B
            "Numpad4" -> 0x5C
            "Numpad5" -> 0x5D
            "Numpad6" -> 0x5E
            "Numpad7" -> 0x5F
            "Numpad8" -> 0x60
            "Numpad9" -> 0x61
            "Numpad0" -> 0x62
            "NumpadDecimal" -> 0x63
            "ControlLeft" -> 0xE0
            "ShiftLeft" -> 0xE1
            "AltLeft" -> 0xE2
            "MetaLeft", "OSLeft" -> 0xE3
            "ControlRight" -> 0xE4
            "ShiftRight" -> 0xE5
            "AltRight", "AltGraph" -> 0xE6
            "MetaRight", "OSRight" -> 0xE7
            else -> null
        }
    }
    return hidCode?.let(::mechvibesKeyCodeForHid)
}

internal fun mechvibesKeyCodeForHid(hidCode: Int): Int? = when (hidCode) {
    in 0x04..0x1d -> intArrayOf(
        30, 48, 46, 32, 18, 33, 34, 35, 23, 36, 37, 38, 50,
        49, 24, 25, 16, 19, 31, 20, 22, 47, 17, 45, 21, 44,
    )[hidCode - 0x04]
    in 0x1e..0x26 -> hidCode - 0x1c
    0x27 -> 11
    0x28 -> 28
    0x29 -> 1
    0x2a -> 14
    0x2b -> 15
    0x2c -> 57
    0x2d -> 12
    0x2e -> 13
    0x2f -> 26
    0x30 -> 27
    0x31 -> 43
    0x33 -> 39
    0x34 -> 40
    0x35 -> 41
    0x36 -> 51
    0x37 -> 52
    0x38 -> 53
    0x39 -> 58
    in 0x3a..0x43 -> 59 + (hidCode - 0x3a)
    0x44 -> 87
    0x45 -> 88
    0x46 -> 3639
    0x47 -> 70
    0x48 -> 3653
    0x49 -> 3666
    0x4a -> 3655
    0x4b -> 3657
    0x4c -> 3667
    0x4d -> 3663
    0x4e -> 3665
    0x4f -> 57421
    0x50 -> 57419
    0x51 -> 57424
    0x52 -> 57416
    0x53 -> 69
    0x54 -> 98
    0x55 -> 55
    0x56 -> 74
    0x57 -> 78
    0x58 -> 96
    0x59 -> 79
    0x5a -> 80
    0x5b -> 81
    0x5c -> 75
    0x5d -> 76
    0x5e -> 77
    0x5f -> 71
    0x60 -> 72
    0x61 -> 73
    0x62 -> 82
    0x63 -> 83
    0xe0 -> 29
    0xe1 -> 42
    0xe2 -> 56
    0xe3 -> 3675
    0xe4 -> 3613
    0xe5 -> 54
    0xe6 -> 3640
    0xe7 -> 3676
    else -> null
}

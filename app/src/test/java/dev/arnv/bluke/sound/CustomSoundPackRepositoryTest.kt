package dev.arnv.bluke.sound

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CustomSoundPackRepositoryTest {
    @Test
    fun importsAndSelectsV2MultiFilePack() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repository = CustomSoundPackRepository(context)
        val archive = zip(
            "pack/config.json" to """
                {
                  "id": "test-multi-pack",
                  "name": "Test Multi",
                  "version": 2,
                  "key_define_type": "multi",
                  "sound": "press_{0-1}.ogg",
                  "soundup": "release.ogg",
                  "defines": { "30": "a.ogg" }
                }
            """.trimIndent().toByteArray(),
            "pack/press_0.ogg" to byteArrayOf(1),
            "pack/press_1.ogg" to byteArrayOf(2),
            "pack/release.ogg" to byteArrayOf(3),
            "pack/a.ogg" to byteArrayOf(4),
        )

        val result = repository.importZip(ByteArrayInputStream(archive))

        assertTrue(result is SoundPackImportResult.Success)
        val pack = (result as SoundPackImportResult.Success).pack
        assertEquals("test-multi-pack", repository.selectedPackId())
        assertEquals(2, pack.defaultPressFiles.size)
        assertEquals(1, pack.pressFiles.getValue(30).size)
    }

    @Test
    fun rejectsTraversalAndConvertsSpritePacks() {
        try {
            validatedArchivePath("../outside.ogg")
            fail("Traversal path should be rejected")
        } catch (_: IllegalArgumentException) {
            // Expected.
        }

        val context = ApplicationProvider.getApplicationContext<Context>()
        val repository = CustomSoundPackRepository(
            context = context,
            audioSpriteConverter = AudioSpriteConverter { _, outputDirectory, slices ->
                outputDirectory.mkdirs()
                slices.associate { slice ->
                    val output = outputDirectory.resolve("${slice.key}.wav")
                    output.writeBytes(byteArrayOf(1, 2, 3))
                    slice.key to output
                }
            },
        )
        val archive = zip(
            "config.json" to """
                {
                  "name": "Sprite Pack",
                  "key_define_type": "single",
                  "sound": "sound.ogg",
                  "defines": { "30": [0, 100] }
                }
            """.trimIndent().toByteArray(),
            "sound.ogg" to byteArrayOf(1),
        )

        val result = repository.importZip(ByteArrayInputStream(archive))

        assertTrue(result is SoundPackImportResult.Success)
        val pack = (result as SoundPackImportResult.Success).pack
        assertTrue(pack.defaultPressFiles.isNotEmpty())
        assertTrue(pack.pressFiles.containsKey(30))
    }

    @Test
    fun mapsHidUsagesToMechvibesStandardKeycodes() {
        assertEquals(30, mechvibesKeyCodeForHid(0x04))
        assertEquals(16, mechvibesKeyCodeForHid(0x14))
        assertEquals(57, mechvibesKeyCodeForHid(0x2c))
        assertEquals(57416, mechvibesKeyCodeForHid(0x52))
    }

    @Test
    fun staleSelectedPackIsClearedForBuiltInFallback() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repository = CustomSoundPackRepository(context)
        repository.select("pack-that-does-not-exist")

        assertNull(repository.selectedPack())
        assertNull(repository.selectedPackId())
    }

    @Test
    fun duplicateImportDoesNotOverwriteOrSelectTheInstalledPack() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repository = CustomSoundPackRepository(context)
        val original = multiFileArchive(id = "duplicate-test-pack", name = "Original")
        val duplicate = multiFileArchive(id = "duplicate-test-pack", name = "Replacement")
        assertTrue(repository.importZip(ByteArrayInputStream(original)) is SoundPackImportResult.Success)
        repository.select(null)

        val result = repository.importZip(ByteArrayInputStream(duplicate))

        assertTrue(result is SoundPackImportResult.Duplicate)
        assertEquals("Original", repository.findPack("duplicate-test-pack")?.name)
        assertNull(repository.selectedPackId())
    }

    @Test
    fun deletingAnImportedPackRemovesItAndClearsItsSelection() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repository = CustomSoundPackRepository(context)
        val archive = multiFileArchive(id = "delete-test-pack", name = "Delete Me")
        assertTrue(repository.importZip(ByteArrayInputStream(archive)) is SoundPackImportResult.Success)

        assertTrue(repository.deletePack("delete-test-pack"))

        assertNull(repository.findPack("delete-test-pack"))
        assertNull(repository.selectedPackId())
    }

    @Test
    fun importsWrapperFolderPackWithLoosePathsAndUnknownKeys() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repository = CustomSoundPackRepository(context)
        val archive = zip(
            "Wrapped Pack/config.json" to """
                {
                  "id": "loose-v2-pack",
                  "name": "Loose V2",
                  "version": 2,
                  "key_define_type": "multi",
                  "sound": "./Sound/Press_{0-1}.OGG",
                  "soundup": "./SOUND/Release.mp3",
                  "defines": {
                    "30": "./sound/PRESS_0.ogg",
                    "not_a_key": "missing.ogg",
                    "999999": "unknown.ogg"
                  }
                }
            """.trimIndent().toByteArray(),
            "Wrapped Pack/Sound/PRESS_0.OGG" to byteArrayOf(1),
            "Wrapped Pack/sound/press_1.ogg" to byteArrayOf(2),
            "Wrapped Pack/SOUND/RELEASE.MP3" to byteArrayOf(3),
            "Wrapped Pack/sound/press_0.ogg" to byteArrayOf(4),
        )

        val result = repository.importZip(ByteArrayInputStream(archive))

        assertTrue(result is SoundPackImportResult.Success)
        val pack = (result as SoundPackImportResult.Success).pack
        assertEquals("loose-v2-pack", repository.selectedPackId())
        assertEquals(2, pack.defaultPressFiles.size)
        assertEquals(1, pack.defaultReleaseFiles.size)
        assertEquals(1, pack.pressFiles.getValue(30).size)
        assertTrue(!pack.pressFiles.containsKey(999999))
    }

    @Test
    fun importsOfficialMechvibesV2SinglePack() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repository = CustomSoundPackRepository(
            context = context,
            audioSpriteConverter = fakeSliceConverter(),
        )
        val archive = zip(
            "config.json" to """
                {
                  "config_version": "2",
                  "id": "keyboard-cherrymx-blue-pbt",
                  "name": "Official V2 Single",
                  "author": "Mechvibes",
                  "version": "1",
                  "definition_method": "single",
                  "audio_file": "sound.ogg",
                  "definitions": {
                    "KeyA": { "timing": [[0, 100], [100, 200]] },
                    "Space": { "timing": [[200.0, 300.0]] },
                    "MouseLeft": { "timing": [[0, 10]] },
                    "NotAKey": { "timing": [[0, 10]] }
                  }
                }
            """.trimIndent().toByteArray(),
            "sound.ogg" to byteArrayOf(1, 2, 3),
        )

        val result = repository.importZip(ByteArrayInputStream(archive))

        assertTrue(result is SoundPackImportResult.Success)
        val pack = (result as SoundPackImportResult.Success).pack
        assertEquals("keyboard-cherrymx-blue-pbt", repository.selectedPackId())
        assertEquals(1, pack.pressFiles.getValue(30).size)
        assertEquals(1, pack.releaseFiles.getValue(30).size)
        assertEquals(1, pack.pressFiles.getValue(57).size)
        assertTrue(!pack.releaseFiles.containsKey(57))
        assertEquals(1, pack.defaultPressFiles.size)
        assertEquals(1, pack.defaultReleaseFiles.size)
    }

    @Test
    fun importsOfficialMechvibesV2MultiPack() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repository = CustomSoundPackRepository(
            context = context,
            audioSpriteConverter = fakeSliceConverter(),
        )
        val archive = zip(
            "config.json" to """
                {
                  "config_version": 2,
                  "id": "official-v2-multi",
                  "name": "Official V2 Multi",
                  "author": "Mechvibes",
                  "definition_method": "multi",
                  "definitions": {
                    "KeyA": { "audio_file": "a.ogg", "timing": [[0, 50], [50, 90]] },
                    "Enter": { "audio_file": "enter.ogg" }
                  }
                }
            """.trimIndent().toByteArray(),
            "a.ogg" to byteArrayOf(1, 2, 3),
            "enter.ogg" to byteArrayOf(4, 5, 6),
        )

        val result = repository.importZip(ByteArrayInputStream(archive))

        assertTrue(result is SoundPackImportResult.Success)
        val pack = (result as SoundPackImportResult.Success).pack
        assertEquals("official-v2-multi", repository.selectedPackId())
        assertEquals(1, pack.pressFiles.getValue(30).size)
        assertEquals(1, pack.releaseFiles.getValue(30).size)
        assertEquals(1, pack.pressFiles.getValue(28).size)
    }

    @Test
    fun mapsOfficialV2EventCodesToBlukeKeys() {
        assertEquals(30, mechvibesKeyCodeForEventCode("KeyA"))
        assertEquals(57, mechvibesKeyCodeForEventCode("Space"))
        assertEquals(28, mechvibesKeyCodeForEventCode("Enter"))
        assertEquals(14, mechvibesKeyCodeForEventCode("Backspace"))
        assertEquals(57416, mechvibesKeyCodeForEventCode("ArrowUp"))
        assertNull(mechvibesKeyCodeForEventCode("MouseLeft"))
    }

    @Test
    fun reportsDistinctImportFailureMessages() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repository = CustomSoundPackRepository(context)

        val missingConfig = repository.importZip(ByteArrayInputStream(zip("readme.txt" to byteArrayOf(1))))
        assertTrue(missingConfig is SoundPackImportResult.Failure)
        assertTrue((missingConfig as SoundPackImportResult.Failure).message.contains("config.json"))

        val badJson = repository.importZip(
            ByteArrayInputStream(zip("config.json" to "{ broken".toByteArray()))
        )
        assertTrue(badJson is SoundPackImportResult.Failure)
        assertTrue((badJson as SoundPackImportResult.Failure).message.contains("JSON"))

        val badVersion = repository.importZip(
            ByteArrayInputStream(zip(
                "config.json" to """
                    { "name": "Old", "version": 1, "key_define_type": "multi", "sound": "a.ogg" }
                """.trimIndent().toByteArray(),
                "a.ogg" to byteArrayOf(1),
            ))
        )
        assertTrue(badVersion is SoundPackImportResult.Failure)
        assertTrue((badVersion as SoundPackImportResult.Failure).message.contains("version"))

        val missingAudio = repository.importZip(
            ByteArrayInputStream(zip(
                "config.json" to """
                    { "name": "No Audio", "version": 2, "key_define_type": "multi", "sound": "missing.ogg" }
                """.trimIndent().toByteArray(),
            ))
        )
        assertTrue(missingAudio is SoundPackImportResult.Failure)
        assertTrue((missingAudio as SoundPackImportResult.Failure).message.contains("audio"))
    }

    private fun fakeSliceConverter() = AudioSpriteConverter { _, outputDirectory, slices ->
        outputDirectory.mkdirs()
        slices.associate { slice ->
            val output = outputDirectory.resolve("${slice.key}.wav")
            output.writeBytes(byteArrayOf(1, 2, 3))
            slice.key to output
        }
    }

    private fun multiFileArchive(id: String, name: String): ByteArray = zip(
        "config.json" to """
            {
              "id": "$id",
              "name": "$name",
              "version": 2,
              "key_define_type": "multi",
              "sound": "press.ogg"
            }
        """.trimIndent().toByteArray(),
        "press.ogg" to byteArrayOf(1, 2, 3),
    )

    private fun zip(vararg entries: Pair<String, ByteArray>): ByteArray {
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            entries.forEach { (name, bytes) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return output.toByteArray()
    }
}

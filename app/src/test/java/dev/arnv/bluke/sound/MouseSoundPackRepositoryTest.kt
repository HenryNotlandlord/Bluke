package dev.arnv.bluke.sound

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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
class MouseSoundPackRepositoryTest {
    @Test
    fun importsOfficialV2SingleMousePack() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repository = MouseSoundPackRepository(context, fakeSliceConverter())
        val archive = zip(
            "config.json" to """
                {
                  "config_version": "2",
                  "id": "mouse-test-single",
                  "name": "Mouse Single",
                  "author": "Tester",
                  "definition_method": "single",
                  "audio_file": "mouse.ogg",
                  "definitions": {
                    "MouseLeft": { "timing": [[0, 100], [100, 200]] },
                    "MouseRight": { "timing": [[200, 300], [300, 400]] },
                    "MouseMiddle": { "timing": [[400, 500]] },
                    "MouseWheelUp": { "timing": [[500, 600]] },
                    "MouseWheelDown": { "timing": [[600, 700]] },
                    "KeyA": { "timing": [[700, 800]] }
                  }
                }
            """.trimIndent().toByteArray(),
            "mouse.ogg" to byteArrayOf(1, 2, 3),
        )

        val result = repository.importZip(ByteArrayInputStream(archive))

        assertTrue(result is MouseSoundImportResult.Success)
        val pack = (result as MouseSoundImportResult.Success).pack
        assertEquals("mouse-test-single", repository.selectedPackId())
        assertTrue(repository.isEnabled())
        assertEquals(1, pack.cueFiles.getValue(MouseSoundCue.LEFT_PRESS).size)
        assertEquals(1, pack.cueFiles.getValue(MouseSoundCue.LEFT_RELEASE).size)
        assertEquals(1, pack.cueFiles.getValue(MouseSoundCue.RIGHT_PRESS).size)
        assertEquals(1, pack.cueFiles.getValue(MouseSoundCue.MIDDLE_PRESS).size)
        assertEquals(1, pack.cueFiles.getValue(MouseSoundCue.WHEEL_UP).size)
        assertEquals(1, pack.cueFiles.getValue(MouseSoundCue.WHEEL_DOWN).size)
        assertFalse(pack.cueFiles.containsKey(MouseSoundCue.MIDDLE_RELEASE))
    }

    @Test
    fun importsOfficialV2MultiMousePack() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repository = MouseSoundPackRepository(context, fakeSliceConverter())
        val archive = zip(
            "Wrapped/config.json" to """
                {
                  "config_version": 2,
                  "id": "mouse-test-multi",
                  "name": "Mouse Multi",
                  "author": "Tester",
                  "definition_method": "multi",
                  "definitions": {
                    "MouseLeft": { "audio_file": "left.ogg", "timing": [[0, 80], [80, 160]] },
                    "MouseWheelDown": { "audio_file": "wheel.ogg" }
                  }
                }
            """.trimIndent().toByteArray(),
            "Wrapped/left.ogg" to byteArrayOf(1),
            "Wrapped/wheel.ogg" to byteArrayOf(2),
        )

        val result = repository.importZip(ByteArrayInputStream(archive))

        assertTrue(result is MouseSoundImportResult.Success)
        val pack = (result as MouseSoundImportResult.Success).pack
        assertEquals("mouse-test-multi", pack.id)
        assertEquals(1, pack.cueFiles.getValue(MouseSoundCue.LEFT_PRESS).size)
        assertEquals(1, pack.cueFiles.getValue(MouseSoundCue.LEFT_RELEASE).size)
        assertEquals("wheel.ogg", pack.cueFiles.getValue(MouseSoundCue.WHEEL_DOWN).single().name)
    }

    @Test
    fun rejectsPackWithoutMouseDefinitions() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repository = MouseSoundPackRepository(context, fakeSliceConverter())
        val archive = zip(
            "config.json" to """
                {
                  "config_version": "2",
                  "name": "Keyboard Only",
                  "author": "Tester",
                  "definition_method": "single",
                  "audio_file": "keys.ogg",
                  "definitions": { "KeyA": { "timing": [[0, 100]] } }
                }
            """.trimIndent().toByteArray(),
            "keys.ogg" to byteArrayOf(1),
        )

        val result = repository.importZip(ByteArrayInputStream(archive))

        assertTrue(result is MouseSoundImportResult.Failure)
        assertTrue((result as MouseSoundImportResult.Failure).message.contains("mouse", ignoreCase = true))
    }

    @Test
    fun duplicateAndDeleteKeepSelectionRules() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repository = MouseSoundPackRepository(context)
        val archive = zip(
            "config.json" to """
                {
                  "name": "Legacy Mouse",
                  "version": 2,
                  "key_define_type": "multi",
                  "sound": "default.ogg",
                  "defines": { "1": "left.ogg", "2": "right.ogg", "4": "middle.ogg" }
                }
            """.trimIndent().toByteArray(),
            "default.ogg" to byteArrayOf(1),
            "left.ogg" to byteArrayOf(2),
            "right.ogg" to byteArrayOf(3),
            "middle.ogg" to byteArrayOf(4),
        )

        val success = repository.importZip(ByteArrayInputStream(archive))
        assertTrue(success is MouseSoundImportResult.Success)
        val pack = (success as MouseSoundImportResult.Success).pack
        assertEquals(1, pack.defaultPressFiles.size)
        assertTrue(pack.cueFiles.containsKey(MouseSoundCue.LEFT_PRESS))
        assertTrue(pack.cueFiles.containsKey(MouseSoundCue.RIGHT_PRESS))
        assertTrue(pack.cueFiles.containsKey(MouseSoundCue.MIDDLE_PRESS))
        repository.select(null)

        val duplicate = repository.importZip(ByteArrayInputStream(archive))
        assertTrue(duplicate is MouseSoundImportResult.Duplicate)
        assertNull(repository.selectedPackId())

        repository.select(pack.id)
        assertTrue(repository.deletePack(pack.id))
        assertNull(repository.findPack(pack.id))
        assertNull(repository.selectedPackId())
    }

    private fun fakeSliceConverter() = AudioSpriteConverter { _, outputDirectory, slices ->
        outputDirectory.mkdirs()
        slices.associate { slice ->
            val output = outputDirectory.resolve("${slice.key}.wav")
            output.writeBytes(byteArrayOf(1, 2, 3))
            slice.key to output
        }
    }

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

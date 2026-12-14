package dev.arnv.bluke.bluetooth

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class GamepadDescriptorTest {
    @Test fun switchUsesLatestModeWhenToggleArrivesDuringRegistration() = runBlocking {
        var selected = GamepadDpadOutputMode.ANDROID
        var registered: GamepadDpadOutputMode? = null
        val attempts = mutableListOf<GamepadDpadOutputMode>()
        assertTrue(registerLatestGamepadDescriptor({ selected }, { registered }) {
            attempts.add(selected)
            registered = selected
            if (attempts.size == 1) selected = GamepadDpadOutputMode.WEB_BUTTONS
            true
        })
        assertEquals(listOf(GamepadDpadOutputMode.ANDROID), attempts)
    }

    @Test fun nativeToWebDuringRegistrationNeedsNoSecondDescriptor() = runBlocking {
        var selected = GamepadDpadOutputMode.NATIVE_HAT
        var attempts = 0
        assertTrue(registerLatestGamepadDescriptor({ selected }, { GamepadDpadOutputMode.NATIVE_HAT }) {
            attempts++
            selected = GamepadDpadOutputMode.WEB_BUTTONS
            true
        })
        assertEquals(1, attempts)
    }

    @Test fun failedSwitchStopsWithoutUnboundedRetry() = runBlocking {
        var attempts = 0
        assertFalse(registerLatestGamepadDescriptor({ GamepadDpadOutputMode.ANDROID }, { null }) {
            attempts++
            false
        })
        assertEquals(1, attempts)
    }

    @Test fun allProfilesShareKeyboardAndMouseDescriptor() {
        for (mode in GamepadDpadOutputMode.entries) {
            val descriptor = hidDescriptorForMode(mode)
            assertArrayEquals(hidDescriptorForMode(GamepadDpadOutputMode.NATIVE_HAT), descriptor)
        }
    }

    @Test fun androidAndDesktopAdvertiseIdenticalDescriptors() {
        val desktop = hidDescriptorForMode(GamepadDpadOutputMode.NATIVE_HAT)
        val android = hidDescriptorForMode(GamepadDpadOutputMode.ANDROID)
        assertEquals(desktop.size, android.size)
        val changed = desktop.indices.filter { desktop[it] != android[it] }
        assertTrue(changed.isEmpty())
    }

    @Test fun noModeTransitionRequiresRegistrationRestart() {
        for (previous in GamepadDpadOutputMode.entries) {
            for (next in GamepadDpadOutputMode.entries) {
                assertFalse(requiresGamepadDescriptorRestart(previous, next))
            }
        }
    }

    @Test fun descriptorsAreIndependentCopies() {
        hidDescriptorForMode(GamepadDpadOutputMode.ANDROID).fill(0)
        allProfilesShareKeyboardAndMouseDescriptor()
        androidAndDesktopAdvertiseIdenticalDescriptors()
    }

    @Test fun androidRightAxesKeepIndependentSixteenBitFields() {
        val report = buildGamepadReport(0, 0, 0f, 0f, -1f, 1f, GamepadDpadOutputMode.ANDROID)
        assertEquals(14, report.size)
        assertArrayEquals(byteArrayOf(0, 0, 0, 0, 0xff.toByte(), 0xff.toByte()), report.copyOfRange(8, 14))
        val reversed = buildGamepadReport(0, 0, 0f, 0f, 1f, -1f, GamepadDpadOutputMode.ANDROID)
        assertArrayEquals(byteArrayOf(0xff.toByte(), 0xff.toByte(), 0xff.toByte(), 0xff.toByte(), 0, 0), reversed.copyOfRange(8, 14))
    }

    @Test fun descriptorInputLengthsMatchKeyboardAndMouseReports() {
        val descriptor = hidDescriptorForMode(GamepadDpadOutputMode.ANDROID)
        val bits = mutableMapOf<Int, Int>()
        val reportIds = mutableSetOf<Int>()
        var id = 0
        var size = 0
        var count = 0
        var offset = 0
        while (offset < descriptor.size) {
            val prefix = descriptor[offset++].toInt() and 255
            val length = when (prefix and 3) { 3 -> 4; else -> prefix and 3 }
            var value = 0
            repeat(length) { value = value or ((descriptor[offset++].toInt() and 255) shl (8 * it)) }
            when (prefix and 0xfc) {
                0x84 -> {
                    id = value
                    reportIds.add(value)
                }
                0x74 -> size = value
                0x94 -> count = value
                0x80 -> bits[id] = bits.getOrDefault(id, 0) + size * count
            }
        }
        assertEquals(setOf(1, 2), reportIds)
        assertEquals(mapOf(1 to 64, 2 to 32), bits)
        val items = descriptor.asList().windowed(2)
        assertEquals(2, items.count { it == listOf(0x81.toByte(), 0x01.toByte()) })
        assertEquals(1, items.count { it == listOf(0x91.toByte(), 0x01.toByte()) })
        assertFalse(items.contains(listOf(0x81.toByte(), 0x03.toByte())))
        assertFalse(items.contains(listOf(0x91.toByte(), 0x03.toByte())))
        assertFalse(items.contains(listOf(0x01.toByte(), 0xae.toByte())))
    }
}

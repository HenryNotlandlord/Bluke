package dev.arnv.bluke.bluetooth

internal val SHARED_HID_DESCRIPTOR = byteArrayOf(
    0x05.toByte(), 0x01.toByte(),         // USAGE_PAGE (Generic Desktop)
    0x09.toByte(), 0x06.toByte(),         // USAGE (Keyboard)
    0xa1.toByte(), 0x01.toByte(),         // COLLECTION (Application)
    0x85.toByte(), 0x01.toByte(),         //   REPORT_ID (1)
    0x05.toByte(), 0x07.toByte(),         //   USAGE_PAGE (Keyboard)
    0x19.toByte(), 0xe0.toByte(),         //   USAGE_MINIMUM (Keyboard LeftControl)
    0x29.toByte(), 0xe7.toByte(),         //   USAGE_MAXIMUM (Keyboard Right GUI)
    0x15.toByte(), 0x00.toByte(),         //   LOGICAL_MINIMUM (0)
    0x25.toByte(), 0x01.toByte(),         //   LOGICAL_MAXIMUM (1)
    0x75.toByte(), 0x01.toByte(),         //   REPORT_SIZE (1)
    0x95.toByte(), 0x08.toByte(),         //   REPORT_COUNT (8)
    0x81.toByte(), 0x02.toByte(),         //   INPUT (Data,Var,Abs) - Modifier byte
    0x95.toByte(), 0x01.toByte(),         //   REPORT_COUNT (1)
    0x75.toByte(), 0x08.toByte(),         //   REPORT_SIZE (8)
    0x81.toByte(), 0x03.toByte(),         //   INPUT (Cnst,Var,Abs) - Reserved byte
    0x95.toByte(), 0x05.toByte(),         //   REPORT_COUNT (5)
    0x75.toByte(), 0x01.toByte(),         //   REPORT_SIZE (1)
    0x05.toByte(), 0x08.toByte(),         //   USAGE_PAGE (LEDs)
    0x19.toByte(), 0x01.toByte(),         //   USAGE_MINIMUM (Num Lock)
    0x29.toByte(), 0x05.toByte(),         //   USAGE_MAXIMUM (Kana)
    0x91.toByte(), 0x02.toByte(),         //   OUTPUT (Data,Var,Abs) - LED report
    0x95.toByte(), 0x01.toByte(),         //   REPORT_COUNT (1)
    0x75.toByte(), 0x03.toByte(),         //   REPORT_SIZE (3)
    0x91.toByte(), 0x03.toByte(),         //   OUTPUT (Cnst,Var,Abs) - LED report padding
    0x95.toByte(), 0x06.toByte(),         //   REPORT_COUNT (6)
    0x75.toByte(), 0x08.toByte(),         //   REPORT_SIZE (8)
    0x15.toByte(), 0x00.toByte(),         //   LOGICAL_MINIMUM (0)
    0x25.toByte(), 0x65.toByte(),         //   LOGICAL_MAXIMUM (101)
    0x05.toByte(), 0x07.toByte(),         //   USAGE_PAGE (Keyboard)
    0x19.toByte(), 0x00.toByte(),         //   USAGE_MINIMUM (Reserved)
    0x29.toByte(), 0x65.toByte(),         //   USAGE_MAXIMUM (Keyboard Application)
    0x81.toByte(), 0x00.toByte(),         //   INPUT (Data,Ary,Abs) - Keycodes (6 bytes)
    0xc0.toByte(),                        // END_COLLECTION

    // Mouse/Trackpad (Report ID 2)
    0x05.toByte(), 0x01.toByte(),         // USAGE_PAGE (Generic Desktop)
    0x09.toByte(), 0x02.toByte(),         // USAGE (Mouse)
    0xa1.toByte(), 0x01.toByte(),         // COLLECTION (Application)
    0x85.toByte(), 0x02.toByte(),         //   REPORT_ID (2)
    0x09.toByte(), 0x01.toByte(),         //   USAGE (Pointer)
    0xa1.toByte(), 0x00.toByte(),         //   COLLECTION (Physical)
    0x05.toByte(), 0x09.toByte(),         //     USAGE_PAGE (Button)
    0x19.toByte(), 0x01.toByte(),         //     USAGE_MINIMUM (Button 1)
    0x29.toByte(), 0x03.toByte(),         //     USAGE_MAXIMUM (Button 3)
    0x15.toByte(), 0x00.toByte(),         //     LOGICAL_MINIMUM (0)
    0x25.toByte(), 0x01.toByte(),         //     LOGICAL_MAXIMUM (1)
    0x95.toByte(), 0x03.toByte(),         //     REPORT_COUNT (3)
    0x75.toByte(), 0x01.toByte(),         //     REPORT_SIZE (1)
    0x81.toByte(), 0x02.toByte(),         //     INPUT (Data,Var,Abs) - L, R, M clicks
    0x95.toByte(), 0x01.toByte(),         //     REPORT_COUNT (1)
    0x75.toByte(), 0x05.toByte(),         //     REPORT_SIZE (5)
    0x81.toByte(), 0x03.toByte(),         //     INPUT (Cnst,Var,Abs) - padding
    0x05.toByte(), 0x01.toByte(),         //     USAGE_PAGE (Generic Desktop)
    0x09.toByte(), 0x30.toByte(),         //     USAGE (X)
    0x09.toByte(), 0x31.toByte(),         //     USAGE (Y)
    0x15.toByte(), 0x81.toByte(),         //     LOGICAL_MINIMUM (-127)
    0x25.toByte(), 0x7f.toByte(),         //     LOGICAL_MAXIMUM (127)
    0x75.toByte(), 0x08.toByte(),         //     REPORT_SIZE (8)
    0x95.toByte(), 0x02.toByte(),         //     REPORT_COUNT (2)
    0x81.toByte(), 0x06.toByte(),         //     INPUT (Data,Var,Rel) - delta X and Y movement
    0x09.toByte(), 0x38.toByte(),         //     USAGE (Wheel)
    0x15.toByte(), 0x81.toByte(),         //     LOGICAL_MINIMUM (-127)
    0x25.toByte(), 0x7f.toByte(),         //     LOGICAL_MAXIMUM (127)
    0x75.toByte(), 0x08.toByte(),         //     REPORT_SIZE (8)
    0x95.toByte(), 0x01.toByte(),         //     REPORT_COUNT (1)
    0x81.toByte(), 0x06.toByte(),         //     INPUT (Data,Var,Rel) - scroll wheel
    0xc0.toByte(),                        //   END_COLLECTION
    0xc0.toByte()                         // END_COLLECTION
)

// All modes advertise the same keyboard and mouse fields, even on cold launch.
// Receivers may cache SDP across reconnects, so mode changes must not alter the descriptor.
@Suppress("UNUSED_PARAMETER")
internal fun hidDescriptorForMode(mode: GamepadDpadOutputMode): ByteArray {
    return SHARED_HID_DESCRIPTOR.copyOf()
}

@Suppress("UNUSED_PARAMETER")
internal fun requiresGamepadDescriptorRestart(
    previous: GamepadDpadOutputMode,
    next: GamepadDpadOutputMode,
): Boolean = false

/** Wait for the latest descriptor choice without cancelling a registration already in flight. */
internal suspend fun registerLatestGamepadDescriptor(
    selectedMode: () -> GamepadDpadOutputMode,
    registeredMode: () -> GamepadDpadOutputMode?,
    register: suspend () -> Boolean,
): Boolean {
    do {
        if (!register()) return false
    } while (registeredMode()?.let {
        requiresGamepadDescriptorRestart(it, selectedMode())
    } != false)
    return true
}


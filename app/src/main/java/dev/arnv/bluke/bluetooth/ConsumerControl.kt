package dev.arnv.bluke.bluetooth

/** Standard usages from the USB HID Consumer usage page (0x0C). */
enum class ConsumerControl(
    val usageId: Int,
    val shortcutLabel: String,
    val actionLabel: String,
) {
    MUTE(0x00E2, "F1", "Mute"),
    VOLUME_DOWN(0x00EA, "F2", "Volume down"),
    VOLUME_UP(0x00E9, "F3", "Volume up"),
    PREVIOUS_TRACK(0x00B6, "F4", "Previous"),
    PLAY_PAUSE(0x00CD, "F5", "Play / pause"),
    NEXT_TRACK(0x00B5, "F6", "Next"),
}

/** Consumer Control report ID declared in [SHARED_HID_DESCRIPTOR]. */
const val CONSUMER_CONTROL_REPORT_ID = 4

/**
 * Usage range declared by the existing Consumer Control collection (Report ID 4) in
 * [SHARED_HID_DESCRIPTOR]: USAGE_MINIMUM 0x0000, USAGE_MAXIMUM 0x03FF, 16-bit report.
 * The descriptor is fixed; a usage outside this range is not declared and must not be sent.
 */
const val CONSUMER_USAGE_DECLARED_MIN = 0x0000
const val CONSUMER_USAGE_DECLARED_MAX = 0x03FF

/** Local-player-only optional usages; they are declared by the descriptor but never default. */
const val CONSUMER_USAGE_REWIND = 0x00B4
const val CONSUMER_USAGE_FAST_FORWARD = 0x00B3

fun isConsumerUsageDeclared(usageId: Int): Boolean =
    usageId in CONSUMER_USAGE_DECLARED_MIN..CONSUMER_USAGE_DECLARED_MAX

fun isLocalPlayerOnlyConsumerUsage(usageId: Int): Boolean =
    usageId == CONSUMER_USAGE_REWIND || usageId == CONSUMER_USAGE_FAST_FORWARD

/** 16-bit little-endian usage report; zero releases the current consumer control. */
fun buildConsumerUsageReport(usageId: Int?): ByteArray {
    val usage = usageId ?: 0
    return byteArrayOf(
        (usage and 0xFF).toByte(),
        ((usage ushr 8) and 0xFF).toByte(),
    )
}

fun buildConsumerControlReport(control: ConsumerControl?): ByteArray =
    buildConsumerUsageReport(control?.usageId)

package dev.arnv.bluke.screencast

data class CastEncodingConfig(
    val width: Int,
    val height: Int,
    val bitrate: Int,
    val frameRate: Int,
)

/** Maps the quality and frame-rate selector indexes to H.264 encoder settings. */
object CastEncoderConfig {
    // Quality order matches the UI: Smooth, Standard, High, Original.
    private val longEdgeByQuality = intArrayOf(640, 960, 1280, 0)
    private val bitsPerPixelByQuality = doubleArrayOf(0.07, 0.09, 0.11, 0.14)
    private val frameRates = intArrayOf(15, 30, 60)

    fun frameRateForIndex(index: Int): Int = frameRates.getOrElse(index) { frameRates[1] }

    fun build(
        sourceWidth: Int,
        sourceHeight: Int,
        qualityIndex: Int,
        frameRateIndex: Int,
    ): CastEncodingConfig {
        val safeWidth = sourceWidth.coerceAtLeast(2)
        val safeHeight = sourceHeight.coerceAtLeast(2)
        val fps = frameRateForIndex(frameRateIndex)
        val quality = qualityIndex.coerceIn(0, bitsPerPixelByQuality.lastIndex)
        val sourceLongEdge = maxOf(safeWidth, safeHeight)
        val targetLongEdge = longEdgeByQuality[quality]
        val scale = if (targetLongEdge > 0 && targetLongEdge < sourceLongEdge) {
            targetLongEdge.toDouble() / sourceLongEdge.toDouble()
        } else {
            1.0
        }
        val width = even(maxOf(2, (safeWidth * scale).toInt()))
        val height = even(maxOf(2, (safeHeight * scale).toInt()))
        val rawBitrate = width.toDouble() * height.toDouble() * fps.toDouble() * bitsPerPixelByQuality[quality]
        val bitrate = rawBitrate.toLong().coerceIn(400_000L, 30_000_000L).toInt()
        return CastEncodingConfig(width, height, bitrate, fps)
    }

    fun iFrameIntervalSeconds(config: CastEncodingConfig): Int = 1

    private fun even(value: Int): Int = (value / 2 * 2).coerceAtLeast(2)
}

package dev.arnv.bluke.screencast

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WebCastProtocolTest {
    @Test
    fun videoMessageRoundTrips() {
        val jpeg = byteArrayOf(1, 2, 3, 4, 5)
        val message = WebCastProtocol.buildVideoMessage(jpeg, 123456L)
        val parsed = WebCastProtocol.parse(message)
        assertTrue(parsed is WebCastProtocol.VideoFrame)
        val frame = parsed as WebCastProtocol.VideoFrame
        assertEquals(WebCastProtocol.VIDEO_FORMAT_JPEG, frame.format)
        assertEquals(123456L, frame.timestampUs)
        assertArrayEquals(jpeg, frame.data)
    }

    @Test
    fun audioMessageRoundTrips() {
        val pcm = byteArrayOf(0, 1, 2, 3, 4, 5)
        val format = ScreenCastAudioFormat(48000, 1, 16)
        val message = WebCastProtocol.buildAudioMessage(format, 98765L, pcm)
        val parsed = WebCastProtocol.parse(message)
        assertTrue(parsed is WebCastProtocol.AudioFrame)
        val frame = parsed as WebCastProtocol.AudioFrame
        assertEquals(format, frame.format)
        assertEquals(98765L, frame.timestampUs)
        assertArrayEquals(pcm, frame.data)
    }
}

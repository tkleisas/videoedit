package com.tkleisas.videoedit.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class PcmFrameTest {

    @Test
    fun multichannel_reads_first_two_channels_and_skips_the_rest() {
        val buffer = ByteBuffer.allocate(6 * 4).order(ByteOrder.nativeOrder())
        listOf(0.1f, 0.2f, 0.3f, 0.4f, 0.5f, 0.6f).forEach(buffer::putFloat)
        buffer.flip()

        val first = PcmFrame.read(buffer, channels = 3, floatEncoding = true)
        assertEquals(0.1f, first.left, 0.0001f)
        assertEquals(0.2f, first.right, 0.0001f)

        // The third channel was consumed, so the next frame starts at 0.4.
        val second = PcmFrame.read(buffer, channels = 3, floatEncoding = true)
        assertEquals(0.4f, second.left, 0.0001f)
        assertEquals(0.5f, second.right, 0.0001f)
    }

    @Test
    fun mono_short_is_duplicated_to_both_channels() {
        val buffer = ByteBuffer.allocate(4).order(ByteOrder.nativeOrder())
        buffer.putShort(1000)
        buffer.putShort(-1000)
        buffer.flip()

        val first = PcmFrame.read(buffer, channels = 1, floatEncoding = false)
        assertEquals(1000f / 32768f, first.left, 0.0001f)
        assertEquals(1000f / 32768f, first.right, 0.0001f)
        val second = PcmFrame.read(buffer, channels = 1, floatEncoding = false)
        assertEquals(-1000f / 32768f, second.left, 0.0001f)
        assertEquals(-1000f / 32768f, second.right, 0.0001f)
    }

    @Test
    fun preroll_and_tail_frames_are_outside_the_clip_range() {
        assertFalse(PcmFrame.inRange(999, 1_000, 2_000))
        assertTrue(PcmFrame.inRange(1_000, 1_000, 2_000))
        assertTrue(PcmFrame.inRange(1_999, 1_000, 2_000))
        assertFalse(PcmFrame.inRange(2_000, 1_000, 2_000))
    }
}

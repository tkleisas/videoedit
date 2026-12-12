package com.tkleisas.videoedit.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class TimeTest {

    @Test
    fun micros_arithmetic_is_exact() {
        assertEquals(Micros(1_500), Micros(1_000) + Micros(500))
        assertEquals(Micros(500), Micros(1_000) - Micros(500))
        assertEquals(Micros(1_000), Micros(1_000) * 1.0)
        assertEquals(Micros(500), Micros(1_000) / 2)
        assertEquals(Micros.ofMillis(2_000), Micros.ofSeconds(2.0))
    }

    @Test
    fun thirty_fps_frame_duration() {
        val fps = Fps(30, 1)
        assertEquals(33_334L, fps.frameDurationMicros)
        assertEquals(Micros(33_334L), fps.framesToMicros(1))
        assertEquals(30L, fps.microsToFrame(1_000_000L))
    }

    @Test
    fun ntsc_frame_duration_uses_rational_rate() {
        val fps = Fps(30_000, 1_001)
        assertEquals(33_367L, fps.frameDurationMicros)
        assertEquals(29L, fps.microsToFrame(1_000_000L))
        assertEquals(Micros(1_001_000L), fps.framesToMicros(30))
        assertEquals("00:00:01:00", fps.timecode(fps.framesToMicros(30).value))
    }

    @Test
    fun frame_start_round_trips_for_ntsc_rates() {
        val fps = Fps(30_000, 1_001)
        for (frame in 0L..10_000L step 97) {
            assertEquals(frame, fps.microsToFrame(fps.framesToMicros(frame).value))
        }
    }

    @Test
    fun timecode_rolls_over_minutes_and_hours() {
        val fps = Fps(25, 1)
        assertEquals("00:00:00:00", fps.timecode(0))
        assertEquals("00:00:01:00", fps.timecode(fps.framesToMicros(25).value))
        assertEquals("00:01:00:00", fps.timecode(fps.framesToMicros(25 * 60).value))
        assertEquals("01:00:00:00", fps.timecode(fps.framesToMicros(25 * 3600).value))
    }

    @Test
    fun invalid_rates_and_canvases_are_rejected() {
        assertThrows(IllegalArgumentException::class.java) { Fps(0, 1) }
        assertThrows(IllegalArgumentException::class.java) { Fps(30, 0) }
        assertThrows(IllegalArgumentException::class.java) { CanvasSpec(0, 1080) }
        assertThrows(IllegalArgumentException::class.java) { CanvasSpec(1920, -1) }
    }
}

package com.tkleisas.videoedit.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackClockTest {

    @Test
    fun advances_within_duration() {
        val tick = PlaybackClock.advance(1_000_000L, 10_000_000L, 16_000L)
        assertEquals(1_016_000L, tick.playheadUs)
        assertTrue(tick.playing)
    }

    @Test
    fun clamps_at_end_and_stops() {
        val tick = PlaybackClock.advance(9_990_000L, 10_000_000L, 50_000L)
        assertEquals(10_000_000L, tick.playheadUs)
        assertFalse(tick.playing)
    }

    @Test
    fun zero_duration_is_stopped() {
        val tick = PlaybackClock.advance(0L, 0L, 16_000L)
        assertEquals(0L, tick.playheadUs)
        assertFalse(tick.playing)
    }

    @Test
    fun play_from_end_restarts_at_zero() {
        assertEquals(0L, PlaybackClock.startPlayhead(10_000_000L, 10_000_000L))
        assertEquals(0L, PlaybackClock.startPlayhead(12_000_000L, 10_000_000L))
    }

    @Test
    fun play_from_middle_keeps_position() {
        assertEquals(4_000_000L, PlaybackClock.startPlayhead(4_000_000L, 10_000_000L))
    }

    @Test(expected = IllegalArgumentException::class)
    fun negative_delta_is_rejected() {
        PlaybackClock.advance(0L, 1_000_000L, -1L)
    }
}

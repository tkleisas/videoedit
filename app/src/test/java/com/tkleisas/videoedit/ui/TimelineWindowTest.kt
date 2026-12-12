package com.tkleisas.videoedit.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class TimelineWindowTest {

    private val total = 12_000_000L

    @Test
    fun zoom_one_shows_the_whole_timeline() {
        val window = TimelineWindowMath.compute(total, 1f, 6_000_000L)
        assertEquals(0L, window.startUs)
        assertEquals(total, window.endUs)
    }

    @Test
    fun zoom_centres_on_playhead() {
        val window = TimelineWindowMath.compute(total, 2f, 6_000_000L)
        assertEquals(3_000_000L, window.startUs)
        assertEquals(9_000_000L, window.endUs)
    }

    @Test
    fun start_is_clamped_at_zero() {
        val window = TimelineWindowMath.compute(total, 3f, 0L)
        assertEquals(0L, window.startUs)
        assertEquals(4_000_000L, window.endUs)
    }

    @Test
    fun end_is_clamped_to_duration() {
        val window = TimelineWindowMath.compute(total, 3f, total)
        assertEquals(8_000_000L, window.startUs)
        assertEquals(total, window.endUs)
    }

    @Test
    fun empty_timeline_still_has_a_drawable_window() {
        val window = TimelineWindowMath.compute(0L, 4f, 0L)
        assertEquals(0L, window.startUs)
        assertEquals(1L, window.endUs)
    }

    @Test
    fun fractions_round_trip() {
        val window = TimelineWindowMath.compute(total, 4f, 6_000_000L)
        val quarter = window.timeAt(0.25f)
        assertEquals(0.25f, window.fractionFor(quarter), 0.002f)
    }

    @Test
    fun zoom_is_clamped() {
        val window = TimelineWindowMath.compute(total, 1000f, 6_000_000L)
        assertEquals(1_000_000L, window.durationUs)
    }
}

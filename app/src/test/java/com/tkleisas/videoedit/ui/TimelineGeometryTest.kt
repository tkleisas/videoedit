package com.tkleisas.videoedit.ui

import com.tkleisas.videoedit.domain.Clip
import com.tkleisas.videoedit.domain.MediaRef
import com.tkleisas.videoedit.domain.Micros
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TimelineGeometryTest {

    private val window = TimelineWindow(0L, 10_000_000L)
    private val left = 50f
    private val width = 500f

    private fun clip(id: String, startSec: Double, endSec: Double) = Clip(
        id = id,
        media = MediaRef(
            uri = "content://$id",
            displayName = id,
            duration = Micros.ofSeconds(30.0),
        ),
        sourceIn = Micros.ZERO,
        sourceOut = Micros.ofSeconds(endSec - startSec),
        start = Micros.ofSeconds(startSec),
    )

    @Test
    fun time_and_pixels_round_trip() {
        val x = TimelineGeometry.xForTime(window, left, width, 3_000_000L)
        assertEquals(200f, x, 0.001f)
        assertEquals(3_000_000L, TimelineGeometry.timeForX(window, left, width, x))
    }

    @Test
    fun pixels_are_clamped_to_the_window() {
        assertEquals(left, TimelineGeometry.xForTime(window, left, width, 0L), 0.001f)
        assertEquals(0L, TimelineGeometry.timeForX(window, left, width, 0f))
        assertEquals(10_000_000L, TimelineGeometry.timeForX(window, left, width, 9999f))
    }

    @Test
    fun hit_testing_returns_trim_handles_and_body() {
        val clip = clip("a", 2.0, 6.0)
        val x1 = TimelineGeometry.xForTime(window, left, width, clip.start.value)
        val x2 = TimelineGeometry.xForTime(window, left, width, clip.end.value)

        assertEquals(TimelinePart.TRIM_IN, TimelineGeometry.hitTest(listOf(clip), window, left, width, x1 + 2f, 16f).part)
        assertEquals(TimelinePart.BODY, TimelineGeometry.hitTest(listOf(clip), window, left, width, (x1 + x2) / 2f, 16f).part)
        assertEquals(TimelinePart.TRIM_OUT, TimelineGeometry.hitTest(listOf(clip), window, left, width, x2 - 2f, 16f).part)
    }

    @Test
    fun gaps_and_outside_areas_have_no_hit() {
        val clip = clip("a", 2.0, 4.0)
        val outside = TimelineGeometry.hitTest(listOf(clip), window, left, width, 60f, 16f)
        assertEquals(TimelinePart.NONE, outside.part)
        assertNull(outside.clip)
    }

    @Test
    fun very_narrow_clips_do_not_turn_into_all_handles() {
        val tiny = clip("a", 2.0, 2.01)
        val x1 = TimelineGeometry.xForTime(window, left, width, tiny.start.value)
        val x2 = TimelineGeometry.xForTime(window, left, width, tiny.end.value)
        val center = TimelineGeometry.hitTest(listOf(tiny), window, left, width, (x1 + x2) / 2f, 16f)
        assertEquals(TimelinePart.BODY, center.part)
    }
}

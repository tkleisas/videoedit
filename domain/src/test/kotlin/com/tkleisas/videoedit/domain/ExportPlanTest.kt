package com.tkleisas.videoedit.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class ExportPlanTest {

    @Test
    fun frame_count_rounds_up() {
        val fps = Fps(30, 1)
        assertEquals(0L, ExportPlan.frameCount(0, fps))
        assertEquals(1L, ExportPlan.frameCount(1, fps))
        assertEquals(30L, ExportPlan.frameCount(1_000_000, fps))
        assertEquals(31L, ExportPlan.frameCount(1_000_001, fps))
        assertEquals(360L, ExportPlan.frameCount(12_000_000, fps))
    }

    @Test
    fun frame_count_handles_ntsc() {
        val fps = Fps(30_000, 1_001)
        assertEquals(30L, ExportPlan.frameCount(1_001_000, fps))
        assertEquals(30L, ExportPlan.frameCount(1_000_000, fps))
    }

    @Test
    fun timestamps_are_rational_and_monotonic() {
        val fps = Fps(30_000, 1_001)
        var previous = -1L
        for (frame in 0L until 300L) {
            val us = ExportPlan.timeUsForFrame(frame, fps)
            assertEquals(us * 1_000L, ExportPlan.presentationTimeNs(frame, fps))
            if (frame > 0) assert(us > previous)
            previous = us
        }
    }

    @Test
    fun last_frame_covers_the_tail() {
        val fps = Fps(30, 1)
        val duration = 4_500_000L
        val count = ExportPlan.frameCount(duration, fps)
        val last = ExportPlan.timeUsForFrame(count - 1, fps)
        assert(last < duration)
        assert(last + fps.frameDurationMicros >= duration)
    }
}

package com.tkleisas.videoedit.media

import org.junit.Assert.assertEquals
import org.junit.Test

class GifTimingTest {

    @Test
    fun one_second_is_ten_frames_at_ten_fps() {
        assertEquals(10, GifTiming.frameCount(1_000_000))
        assertEquals(0, GifTiming.timeUs(0))
        assertEquals(900_000, GifTiming.timeUs(9))
    }

    @Test
    fun partial_frames_round_up() {
        assertEquals(11, GifTiming.frameCount(1_000_001))
        assertEquals(1, GifTiming.frameCount(1))
    }

    @Test
    fun duration_is_independent_of_project_fps() {
        assertEquals(18, GifTiming.frameCount(1_800_000))
        assertEquals(1_700_000, GifTiming.timeUs(17))
    }
}

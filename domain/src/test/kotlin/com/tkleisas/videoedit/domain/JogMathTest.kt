package com.tkleisas.videoedit.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class JogMathTest {

    @Test
    fun slow_turn_is_frame_accurate() {
        assertEquals(1, JogMath.scrubFrames(1, speed = 3f, fine = false))
        assertEquals(-1, JogMath.scrubFrames(-1, speed = 3f, fine = false))
    }

    @Test
    fun medium_and_fast_turns_accelerate() {
        assertEquals(6, JogMath.scrubFrames(2, speed = 18f, fine = false))
        assertEquals(30, JogMath.scrubFrames(3, speed = 40f, fine = false))
    }

    @Test
    fun fine_mode_always_wins() {
        assertEquals(1, JogMath.scrubFrames(1, speed = 100f, fine = true))
        assertEquals(-1, JogMath.scrubFrames(-1, speed = 100f, fine = true))
        assertEquals(1, JogMath.trimFrames(1, speed = 100f, fine = true))
    }

    @Test
    fun trim_has_its_own_acceleration_curve() {
        assertEquals(2, JogMath.trimFrames(1, speed = 18f, fine = false))
        assertEquals(10, JogMath.trimFrames(2, speed = 40f, fine = false))
    }

    @Test
    fun zero_detents_is_always_a_no_op() {
        assertEquals(0, JogMath.scrubFrames(0, 100f, fine = false))
        assertEquals(0, JogMath.trimFrames(0, 100f, fine = true))
        assertEquals(1f, JogMath.applyZoom(1f, 0, fine = false), 0.0001f)
    }

    @Test
    fun zoom_is_multiplicative_and_clamped() {
        val zoomedIn = JogMath.applyZoom(1f, 1, fine = false)
        assertTrue(zoomedIn > 1f)

        val zoomedOut = JogMath.applyZoom(2f, -1, fine = false)
        assertTrue(zoomedOut < 2f)

        assertEquals(JogMath.MIN_ZOOM, JogMath.applyZoom(1f, -100, fine = false), 0.0001f)
        assertEquals(JogMath.MAX_ZOOM, JogMath.applyZoom(12f, 100, fine = false), 0.0001f)
    }

    @Test
    fun zoom_round_trip_is_close_to_identity() {
        val up = JogMath.applyZoom(1f, 5, fine = true)
        val down = JogMath.applyZoom(up, -5, fine = true)
        assertEquals(1f, down, 0.0001f)
    }
}

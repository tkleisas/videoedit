package com.tkleisas.videoedit.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class TransformMathTest {

    @Test
    fun clamps_scale_translation_and_rotation() {
        val clamped = Transform(
            scale = 99f,
            translateX = -5f,
            translateY = 5f,
            rotationDegrees = 999f,
        ).clamped()

        assertEquals(MAX_TRANSFORM_SCALE, clamped.scale, 0.0001f)
        assertEquals(-1f, clamped.translateX, 0.0001f)
        assertEquals(1f, clamped.translateY, 0.0001f)
        assertEquals(180f, clamped.rotationDegrees, 0.0001f)
    }

    @Test
    fun small_scale_is_clamped_up() {
        assertEquals(MIN_TRANSFORM_SCALE, Transform(scale = 0.01f).clamped().scale, 0.0001f)
    }

    @Test
    fun rotation_snap_uses_nearest_right_angle() {
        assertEquals(90f, Transform().rotationSnapped(89f).rotationDegrees, 0.0001f)
        assertEquals(-90f, Transform().rotationSnapped(-91f).rotationDegrees, 0.0001f)
        assertEquals(180f, Transform().rotationSnapped(170f).rotationDegrees, 0.0001f)
    }

    @Test
    fun identity_is_unchanged() {
        assertEquals(Transform(), Transform().clamped())
    }
}

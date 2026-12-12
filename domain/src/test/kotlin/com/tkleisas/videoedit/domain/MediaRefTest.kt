package com.tkleisas.videoedit.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class MediaRefTest {

    private fun media(width: Int, height: Int, rotation: Int) = MediaRef(
        uri = "content://media",
        displayName = "clip",
        duration = Micros.ofSeconds(1.0),
        width = width,
        height = height,
        rotationDegrees = rotation,
    )

    @Test
    fun landscape_aspect() {
        assertEquals(16f / 9f, media(1920, 1080, 0).displayAspectRatio, 0.0001f)
    }

    @Test
    fun portrait_rotation_swaps_aspect() {
        assertEquals(9f / 16f, media(1920, 1080, 90).displayAspectRatio, 0.0001f)
        assertEquals(9f / 16f, media(1920, 1080, 270).displayAspectRatio, 0.0001f)
        assertEquals(16f / 9f, media(1920, 1080, 180).displayAspectRatio, 0.0001f)
    }

    @Test
    fun unknown_dimensions_fall_back_to_sixteen_nine() {
        assertEquals(16f / 9f, media(0, 0, 90).displayAspectRatio, 0.0001f)
    }
}

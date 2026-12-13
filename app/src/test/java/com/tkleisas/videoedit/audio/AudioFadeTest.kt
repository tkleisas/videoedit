package com.tkleisas.videoedit.audio

import org.junit.Assert.assertEquals
import org.junit.Test

class AudioFadeTest {

    private fun gain(
        volume: Float,
        timelineUs: Long,
        startUs: Long,
        endUs: Long,
        fadeInUs: Long,
        fadeOutUs: Long,
    ): Float = AudioGain.at(volume, timelineUs, startUs, endUs, fadeInUs, fadeOutUs)

    @Test
    fun fade_in_ramps_from_zero() {
        assertEquals(0f, gain(1f, 0L, 0L, 10_000L, 1_000L, 0L), 0.0001f)
        assertEquals(0.5f, gain(1f, 500L, 0L, 10_000L, 1_000L, 0L), 0.0001f)
        assertEquals(1f, gain(1f, 1_000L, 0L, 10_000L, 1_000L, 0L), 0.0001f)
    }

    @Test
    fun fade_out_ramps_to_zero() {
        assertEquals(1f, gain(1f, 9_000L, 0L, 10_000L, 0L, 1_000L), 0.0001f)
        assertEquals(0.5f, gain(1f, 9_500L, 0L, 10_000L, 0L, 1_000L), 0.0001f)
        assertEquals(0f, gain(1f, 10_000L, 0L, 10_000L, 0L, 1_000L), 0.0001f)
    }

    @Test
    fun volume_multiplies_fades() {
        assertEquals(0.4f, gain(0.8f, 500L, 0L, 10_000L, 1_000L, 2_000L), 0.0001f)
    }
}

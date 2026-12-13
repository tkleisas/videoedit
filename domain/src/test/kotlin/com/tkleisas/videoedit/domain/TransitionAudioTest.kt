package com.tkleisas.videoedit.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class TransitionAudioTest {

    private val transition = Transition(
        id = "x",
        fromClipId = "out",
        toClipId = "in",
        kind = TransitionKind.CROSSFADE,
        duration = Micros.ofSeconds(1.0),
    )
    private val cut = Micros.ofSeconds(10.0).value

    @Test
    fun outside_the_window_both_clips_keep_full_gain() {
        assertEquals(1f, TransitionAudio.gainAt(transition, cut, "out", cut - 2_000_000), 0f)
        assertEquals(1f, TransitionAudio.gainAt(transition, cut, "in", cut + 2_000_000), 0f)
        assertEquals(1f, TransitionAudio.gainAt(transition, cut, "other", cut), 0f)
    }

    @Test
    fun midpoint_is_half_gain_for_both_sides() {
        assertEquals(0.5f, TransitionAudio.gainAt(transition, cut, "out", cut), 0.0001f)
        assertEquals(0.5f, TransitionAudio.gainAt(transition, cut, "in", cut), 0.0001f)
    }

    @Test
    fun fades_are_linear_across_the_window() {
        val start = cut - 500_000
        val end = cut + 500_000
        assertEquals(1f, TransitionAudio.gainAt(transition, cut, "out", start), 0.0001f)
        assertEquals(0f, TransitionAudio.gainAt(transition, cut, "out", end - 1), 0.001f)
        assertEquals(0f, TransitionAudio.gainAt(transition, cut, "in", start), 0.0001f)
        assertEquals(1f, TransitionAudio.gainAt(transition, cut, "in", end - 1), 0.001f)
        assertEquals(0.75f, TransitionAudio.gainAt(transition, cut, "out", cut - 250_000), 0.0001f)
        assertEquals(0.75f, TransitionAudio.gainAt(transition, cut, "in", cut + 250_000), 0.0001f)
    }

    @Test
    fun tiny_duration_still_follows_the_envelope() {
        val tiny = transition.copy(duration = Micros(1))
        assertEquals(1f, TransitionAudio.gainAt(tiny, cut, "out", cut - 1), 0f)
        assertEquals(0f, TransitionAudio.gainAt(tiny, cut, "in", cut), 0f)
        assertEquals(1f, TransitionAudio.gainAt(tiny, cut, "in", cut + 1), 0f)
    }
}

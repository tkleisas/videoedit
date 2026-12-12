package com.tkleisas.videoedit.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SubtitlePlanTest {

    private fun cue(id: String, start: Double, end: Double) = SubtitleCue(
        id = id,
        start = Micros.ofSeconds(start),
        end = Micros.ofSeconds(end),
        text = id,
    )

    private val cues = listOf(cue("a", 1.0, 3.0), cue("b", 2.5, 5.0))

    @Test
    fun active_cue_uses_half_open_interval() {
        assertNull(SubtitlePlan.activeAt(cues, 0L))
        assertEquals("a", SubtitlePlan.activeAt(cues, Micros.ofSeconds(1.0).value)!!.id)
        assertEquals("a", SubtitlePlan.activeAt(cues, Micros.ofSeconds(2.9).value)!!.id)
        assertEquals("b", SubtitlePlan.activeAt(cues, Micros.ofSeconds(3.0).value)!!.id)
        assertNull(SubtitlePlan.activeAt(cues, Micros.ofSeconds(5.0).value))
    }

    @Test
    fun overlapping_cues_are_all_returned() {
        assertEquals(listOf("a", "b"), SubtitlePlan.activeCues(cues, Micros.ofSeconds(2.7).value).map { it.id })
    }

    @Test
    fun empty_track_has_no_active_cue() {
        assertNull(SubtitlePlan.activeAt(emptyList(), 1_000_000L))
    }
}

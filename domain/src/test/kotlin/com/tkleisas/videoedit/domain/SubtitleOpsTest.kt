package com.tkleisas.videoedit.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SubtitleOpsTest {

    private fun cue(id: String, start: Double, end: Double, text: String = id) = SubtitleCue(
        id = id,
        start = Micros.ofSeconds(start),
        end = Micros.ofSeconds(end),
        text = text,
    )

    private fun project(): Project = Project.empty("subtitles")

    private fun Project.subtitleTrack(): Track = firstTrack(TrackKind.SUBTITLE)!!

    @Test
    fun add_sorts_cues_by_start() {
        val base = project()
        val trackId = base.subtitleTrack().id
        val result = base
            .addSubtitleCue(trackId, cue("late", 5.0, 6.0))
            .addSubtitleCue(trackId, cue("early", 1.0, 2.0))

        assertEquals(listOf("early", "late"), result.subtitleTrack().cues.map { it.id })
    }

    @Test
    fun update_replaces_text_and_timing() {
        val base = project()
        val trackId = base.subtitleTrack().id
        val original = cue("a", 1.0, 2.0, "before")
        val added = base.addSubtitleCue(trackId, original)
        val updated = added.updateSubtitleCue(
            trackId,
            original.copy(
                start = Micros.ofSeconds(2.0),
                end = Micros.ofSeconds(4.0),
                text = "after",
            ),
        )

        val cue = updated.subtitleTrack().cues.single()
        assertEquals("after", cue.text)
        assertEquals(Micros.ofSeconds(2.0), cue.start)
        assertEquals(Micros.ofSeconds(4.0), cue.end)
    }

    @Test
    fun update_unknown_cue_is_a_no_op() {
        val base = project()
        val trackId = base.subtitleTrack().id
        assertEquals(base, base.updateSubtitleCue(trackId, cue("missing", 0.0, 1.0)))
    }

    @Test
    fun remove_deletes_only_the_target_cue() {
        val base = project()
        val trackId = base.subtitleTrack().id
        val added = base
            .addSubtitleCue(trackId, cue("a", 0.0, 1.0))
            .addSubtitleCue(trackId, cue("b", 2.0, 3.0))
        val removed = added.removeSubtitleCue(trackId, "a")
        assertEquals(listOf("b"), removed.subtitleTrack().cues.map { it.id })
    }

    @Test
    fun non_subtitle_track_is_not_modified() {
        val base = project()
        val video = base.firstTrack(TrackKind.VIDEO)!!
        assertEquals(base, base.addSubtitleCue(video.id, cue("a", 0.0, 1.0)))
        assertTrue(base.removeSubtitleCue(video.id, "missing").tracks == base.tracks)
    }
}

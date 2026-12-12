package com.tkleisas.videoedit.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReorderTest {

    private val media = MediaRef(
        uri = "content://reorder",
        displayName = "reorder.mp4",
        duration = Micros.ofSeconds(30.0),
    )

    private fun clip(id: String, startSeconds: Double, seconds: Double) = Clip(
        id = id,
        media = media,
        sourceIn = Micros.ZERO,
        sourceOut = Micros.ofSeconds(seconds),
        start = Micros.ofSeconds(startSeconds),
    )

    private fun project(): Project {
        val base = Project.empty("reorder")
        val video = base.firstTrack(TrackKind.VIDEO)!!
        return base.withTrack(
            video.copy(clips = listOf(
                clip("a", 0.0, 4.0),
                clip("b", 4.0, 4.0),
                clip("c", 8.0, 2.0),
            )),
        )
    }

    private fun Project.ids(): List<String> =
        firstTrack(TrackKind.VIDEO)!!.clips.map { it.id }

    @Test
    fun move_first_clip_to_end() {
        val project = project()
        val trackId = project.firstTrack(TrackKind.VIDEO)!!.id
        val reordered = project.reorderClip(trackId, "a", 2)
        assertEquals(listOf("b", "c", "a"), reordered.ids())
    }

    @Test
    fun move_last_clip_to_start() {
        val project = project()
        val trackId = project.firstTrack(TrackKind.VIDEO)!!.id
        val reordered = project.reorderClip(trackId, "c", 0)
        assertEquals(listOf("c", "a", "b"), reordered.ids())
    }

    @Test
    fun starts_become_contiguous_and_sources_are_preserved() {
        val project = project()
        val trackId = project.firstTrack(TrackKind.VIDEO)!!.id
        val reordered = project.reorderClip(trackId, "c", 0)
        val clips = reordered.firstTrack(TrackKind.VIDEO)!!.clips

        assertEquals(Micros.ZERO, clips[0].start)
        assertEquals(clips[0].end, clips[1].start)
        assertEquals(clips[1].end, clips[2].start)
        assertEquals(Micros.ofSeconds(10.0), reordered.duration())
        assertEquals(Micros.ofSeconds(2.0), clips[0].sourceOut)
        assertEquals(Micros.ofSeconds(4.0), clips[1].sourceOut)
    }

    @Test
    fun no_op_when_target_is_same_slot() {
        val project = project()
        val trackId = project.firstTrack(TrackKind.VIDEO)!!.id
        assertEquals(project, project.reorderClip(trackId, "b", 1))
    }

    @Test
    fun target_index_is_clamped() {
        val project = project()
        val trackId = project.firstTrack(TrackKind.VIDEO)!!.id
        assertEquals(listOf("b", "c", "a"), project.reorderClip(trackId, "a", 99).ids())
        assertEquals(listOf("c", "a", "b"), project.reorderClip(trackId, "c", -99).ids())
    }

    @Test
    fun reorder_by_delta_is_bounded() {
        val project = project()
        val trackId = project.firstTrack(TrackKind.VIDEO)!!.id
        assertEquals(listOf("b", "a", "c"), project.reorderClipBy(trackId, "a", 1).ids())
        assertEquals(listOf("a", "c", "b"), project.reorderClipBy(trackId, "c", -1).ids())
        assertEquals(listOf("c", "a", "b"), project.reorderClipBy(trackId, "c", -99).ids())
    }

    @Test
    fun transitions_that_remain_adjacent_survive_and_broken_ones_are_dropped() {
        val project = project()
        val trackId = project.firstTrack(TrackKind.VIDEO)!!.id
        val withTransitions = project.copy(
            transitions = listOf(
                Transition("ab", "a", "b", TransitionKind.CROSSFADE, Micros.ofMillis(200)),
                Transition("bc", "b", "c", TransitionKind.CROSSFADE, Micros.ofMillis(200)),
            ),
        )
        // Move a to the end: b/c stay adjacent, a/b do not.
        val reordered = withTransitions.reorderClip(trackId, "a", 2)
        assertEquals(listOf("bc"), reordered.transitions.map { it.id })
    }

    @Test
    fun reordering_does_not_touch_other_tracks() {
        val project = project()
        val trackId = project.firstTrack(TrackKind.VIDEO)!!.id
        val reordered = project.reorderClip(trackId, "a", 2)
        assertEquals(project.tracks.size, reordered.tracks.size)
        assertTrue(reordered.tracks.drop(1).all { it.clips.isEmpty() })
    }
}

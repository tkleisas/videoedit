package com.tkleisas.videoedit.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class MoveClipTest {

    private val media = MediaRef(
        uri = "content://move",
        displayName = "move.mp4",
        duration = Micros.ofSeconds(30.0),
    )

    private fun clip(id: String, start: Double, seconds: Double) = Clip(
        id = id,
        media = media,
        sourceIn = Micros.ZERO,
        sourceOut = Micros.ofSeconds(seconds),
        start = Micros.ofSeconds(start),
    )

    private fun project(): Project {
        val base = Project.empty("move")
        val video = base.firstTrack(TrackKind.VIDEO)!!
        return base.withTrack(
            video.copy(clips = listOf(
                clip("a", 0.0, 4.0),
                clip("b", 4.0, 4.0),
                clip("c", 10.0, 2.0),
            )),
        )
    }

    private fun Project.clip(id: String): Clip =
        firstTrack(TrackKind.VIDEO)!!.clips.first { it.id == id }

    @Test
    fun moving_right_preserves_a_gap() {
        val project = project()
        val trackId = project.firstTrack(TrackKind.VIDEO)!!.id
        val moved = project.moveClipTo(trackId, "b", Micros.ofSeconds(6.0))
        val b = moved.clip("b")
        assertEquals(Micros.ofSeconds(6.0), b.start)
        assertEquals(Micros.ofSeconds(10.0), b.end)
        assertEquals(Micros.ofSeconds(10.0), moved.clip("c").start)
    }

    @Test
    fun moving_is_clamped_by_the_next_clip() {
        val project = project()
        val trackId = project.firstTrack(TrackKind.VIDEO)!!.id
        val moved = project.moveClipTo(trackId, "b", Micros.ofSeconds(30.0))
        assertEquals(Micros.ofSeconds(6.0), moved.clip("b").start)
        assertEquals(Micros.ofSeconds(10.0), moved.clip("b").end)
    }

    @Test
    fun moving_is_clamped_by_the_previous_clip() {
        val project = project()
        val trackId = project.firstTrack(TrackKind.VIDEO)!!.id
        val moved = project.moveClipTo(trackId, "b", Micros.ofSeconds(0.0))
        // Already touching a, so this is a no-op.
        assertEquals(project, moved)
    }

    @Test
    fun gap_after_previous_allows_leftward_motion_without_overlap() {
        val project = project()
        val trackId = project.firstTrack(TrackKind.VIDEO)!!.id
        val spaced = project.moveClipTo(trackId, "b", Micros.ofSeconds(5.0))
        val movedBack = spaced.moveClipTo(trackId, "b", Micros.ofSeconds(2.0))
        // Previous end is 4 s, so the minimum start is 4 s.
        assertEquals(Micros.ofSeconds(4.0), movedBack.clip("b").start)
    }

    @Test
    fun source_range_and_duration_are_preserved() {
        val project = project()
        val trackId = project.firstTrack(TrackKind.VIDEO)!!.id
        val moved = project.moveClipTo(trackId, "b", Micros.ofSeconds(6.0))
        val before = project.clip("b")
        val after = moved.clip("b")
        assertEquals(before.sourceIn, after.sourceIn)
        assertEquals(before.sourceOut, after.sourceOut)
        assertEquals(before.duration, after.duration)
    }

    @Test
    fun broken_transition_is_removed() {
        val project = project()
        val trackId = project.firstTrack(TrackKind.VIDEO)!!.id
        val withTransition = project.copy(
            transitions = listOf(
                Transition("ab", "a", "b", TransitionKind.CROSSFADE, Micros.ofMillis(200)),
            ),
        )
        val moved = withTransition.moveClipTo(trackId, "b", Micros.ofSeconds(6.0))
        assertEquals(emptyList<Transition>(), moved.transitions)
    }

    @Test
    fun no_room_is_a_no_op() {
        val base = Project.empty("tight")
        val video = base.firstTrack(TrackKind.VIDEO)!!
        val tight = base.withTrack(
            video.copy(clips = listOf(clip("a", 0.0, 2.0), clip("b", 2.0, 4.0), clip("c", 6.0, 1.0))),
        )
        val trackId = tight.firstTrack(TrackKind.VIDEO)!!.id
        assertEquals(tight, tight.moveClipTo(trackId, "b", Micros.ofSeconds(4.0)))
    }
}

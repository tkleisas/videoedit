package com.tkleisas.videoedit.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TimelineOpsTest {

    private val media = MediaRef(
        uri = "content://demo/1",
        displayName = "demo.mp4",
        duration = Micros.ofSeconds(10.0),
        width = 1920,
        height = 1080,
        fps = Fps(30, 1),
    )

    private fun projectWithClip(
        sourceIn: Micros = Micros.ofSeconds(1.0),
        sourceOut: Micros = Micros.ofSeconds(5.0),
        start: Micros = Micros.ofSeconds(2.0),
    ): Project {
        val base = Project.empty("test")
        val video = base.firstTrack(TrackKind.VIDEO)!!
        val clip = Clip(
            id = "clip-1",
            media = media,
            sourceIn = sourceIn,
            sourceOut = sourceOut,
            start = start,
        )
        return base.withTrack(video.copy(clips = listOf(clip)))
    }

    @Test
    fun split_preserves_timeline_and_source_ranges() {
        val project = projectWithClip()
        val split = project.splitClip(
            trackId = project.firstTrack(TrackKind.VIDEO)!!.id,
            clipId = "clip-1",
            at = Micros.ofSeconds(4.0),
            leftId = "left",
            rightId = "right",
        )

        val clips = split.firstTrack(TrackKind.VIDEO)!!.clips
        assertEquals(2, clips.size)
        val left = clips.first { it.id == "left" }
        val right = clips.first { it.id == "right" }

        assertEquals(Micros.ofSeconds(1.0), left.sourceIn)
        assertEquals(Micros.ofSeconds(3.0), left.sourceOut)
        assertEquals(Micros.ofSeconds(2.0), left.start)
        assertEquals(Micros.ofSeconds(4.0), left.end)

        assertEquals(Micros.ofSeconds(3.0), right.sourceIn)
        assertEquals(Micros.ofSeconds(5.0), right.sourceOut)
        assertEquals(Micros.ofSeconds(4.0), right.start)
        assertEquals(Micros.ofSeconds(6.0), right.end)
    }

    @Test
    fun split_outside_clip_is_a_no_op() {
        val project = projectWithClip()
        val trackId = project.firstTrack(TrackKind.VIDEO)!!.id
        val result = project.splitClip(trackId, "clip-1", Micros.ofSeconds(1.5), "a", "b")
        assertEquals(project, result)
    }

    @Test
    fun trim_out_follows_source_and_clamps_to_media() {
        val project = projectWithClip()
        val trackId = project.firstTrack(TrackKind.VIDEO)!!.id
        val trimmed = project.trimClipOut(trackId, "clip-1", Micros.ofSeconds(5.0))
        val clip = trimmed.firstTrack(TrackKind.VIDEO)!!.clips.single()

        assertEquals(Micros.ofSeconds(2.0), clip.start)
        assertEquals(Micros.ofSeconds(5.0), clip.end)
        assertEquals(Micros.ofSeconds(1.0), clip.sourceIn)
        assertEquals(Micros.ofSeconds(4.0), clip.sourceOut)
    }

    @Test
    fun trim_out_beyond_media_duration_is_clamped() {
        val project = projectWithClip()
        val trackId = project.firstTrack(TrackKind.VIDEO)!!.id
        val trimmed = project.trimClipOut(trackId, "clip-1", Micros.ofSeconds(30.0))
        val clip = trimmed.firstTrack(TrackKind.VIDEO)!!.clips.single()

        // Source range available: 1s..10s => 9s on the timeline, starting at 2s.
        assertEquals(Micros.ofSeconds(11.0), clip.end)
        assertEquals(Micros.ofSeconds(10.0), clip.sourceOut)
    }

    @Test
    fun duration_is_the_end_of_the_last_clip() {
        val project = projectWithClip()
        assertEquals(Micros.ofSeconds(6.0), project.duration())
    }

    @Test
    fun undo_redo_walks_the_snapshot_stack() {
        val stack = UndoStack<String>(limit = 2)
        assertFalse(stack.canUndo)
        stack.record("a")
        stack.record("b")
        assertEquals("b", stack.undo("c"))
        assertEquals("a", stack.undo("b"))
        assertFalse(stack.canUndo)
        assertEquals("b", stack.redo("a"))
        assertEquals("c", stack.redo("b"))
        assertFalse(stack.canRedo)
    }

    @Test
    fun record_clears_redo_branch() {
        val stack = UndoStack<Int>()
        stack.record(1)
        assertEquals(1, stack.undo(2))
        assertTrue(stack.canRedo)
        stack.record(3)
        assertFalse(stack.canRedo)
    }

    private fun clip(
        id: String,
        startSeconds: Double,
        durationSeconds: Double,
        sourceInSeconds: Double = 0.0,
        speed: Double = 1.0,
    ): Clip = Clip(
        id = id,
        media = media,
        sourceIn = Micros.ofSeconds(sourceInSeconds),
        sourceOut = Micros.ofSeconds(sourceInSeconds + durationSeconds * speed),
        start = Micros.ofSeconds(startSeconds),
        speed = speed,
    )

    private fun projectWithClips(vararg clips: Clip): Project {
        val base = Project.empty("multi")
        val video = base.firstTrack(TrackKind.VIDEO)!!
        return base.withTrack(video.copy(clips = clips.toList()))
    }

    @Test
    fun append_clip_starts_after_the_last_clip() {
        val base = projectWithClips(clip("a", 0.0, 4.0))
        val trackId = base.firstTrack(TrackKind.VIDEO)!!.id
        val appended = base.appendClip(trackId, clip("b", 0.0, 2.0))

        val clips = appended.firstTrack(TrackKind.VIDEO)!!.clips
        assertEquals(2, clips.size)
        assertEquals(Micros.ofSeconds(4.0), clips[1].start)
        assertEquals(Micros.ofSeconds(6.0), clips[1].end)
    }

    @Test
    fun append_rejects_media_beyond_source_duration() {
        val base = projectWithClips(clip("a", 0.0, 4.0))
        val trackId = base.firstTrack(TrackKind.VIDEO)!!.id
        val tooLong = clip("b", 0.0, 2.0).copy(sourceOut = Micros.ofSeconds(12.0))
        assertEquals(base, base.appendClip(trackId, tooLong))
    }

    @Test
    fun trim_in_moves_start_and_source_in() {
        val base = projectWithClips(clip("a", 2.0, 4.0, sourceInSeconds = 1.0))
        val trackId = base.firstTrack(TrackKind.VIDEO)!!.id
        val trimmed = base.trimClipIn(trackId, "a", Micros.ofSeconds(3.0))
        val result = trimmed.firstTrack(TrackKind.VIDEO)!!.clips.single()

        assertEquals(Micros.ofSeconds(3.0), result.start)
        assertEquals(Micros.ofSeconds(2.0), result.sourceIn)
        assertEquals(Micros.ofSeconds(6.0), result.end)
    }

    @Test
    fun trim_in_extends_using_head_handles() {
        val base = projectWithClips(clip("a", 2.0, 4.0, sourceInSeconds = 1.0))
        val trackId = base.firstTrack(TrackKind.VIDEO)!!.id
        val trimmed = base.trimClipIn(trackId, "a", Micros.ofSeconds(1.0))
        val result = trimmed.firstTrack(TrackKind.VIDEO)!!.clips.single()

        assertEquals(Micros.ofSeconds(1.0), result.start)
        assertEquals(Micros.ZERO, result.sourceIn)
        assertEquals(Micros.ofSeconds(6.0), result.end)
    }

    @Test
    fun trim_in_is_clamped_by_the_previous_clip() {
        val base = projectWithClips(
            clip("a", 0.0, 1.5),
            clip("b", 2.0, 4.0, sourceInSeconds = 1.0),
        )
        val trackId = base.firstTrack(TrackKind.VIDEO)!!.id
        val trimmed = base.trimClipIn(trackId, "b", Micros.ofSeconds(0.0))
        val result = trimmed.firstTrack(TrackKind.VIDEO)!!.clips.first { it.id == "b" }

        assertEquals(Micros.ofSeconds(1.5), result.start)
        assertEquals(Micros.ofSeconds(0.5), result.sourceIn)
        assertEquals(Micros.ofSeconds(6.0), result.end)
    }

    @Test
    fun trim_out_is_clamped_by_the_next_clip() {
        val base = projectWithClips(
            clip("a", 0.0, 4.0),
            clip("b", 4.0, 2.0),
        )
        val trackId = base.firstTrack(TrackKind.VIDEO)!!.id
        // Move b right to create a gap, then try to extend a into it.
        val spaced = base.updateClip(trackId, "b") { it.copy(start = Micros.ofSeconds(6.0)) }
        val trimmed = spaced.trimClipOut(trackId, "a", Micros.ofSeconds(10.0))
        val result = trimmed.firstTrack(TrackKind.VIDEO)!!.clips.first { it.id == "a" }

        assertEquals(Micros.ofSeconds(6.0), result.end)
        assertEquals(Micros.ofSeconds(6.0), result.sourceOut)
    }

    @Test
    fun removing_a_clip_removes_its_transitions() {
        val base = projectWithClips(
            clip("a", 0.0, 4.0),
            clip("b", 4.0, 4.0),
        )
        val trackId = base.firstTrack(TrackKind.VIDEO)!!.id
        val withTransition = base.copy(
            transitions = listOf(
                Transition(
                    id = "x",
                    fromClipId = "a",
                    toClipId = "b",
                    kind = TransitionKind.CROSSFADE,
                    duration = Micros.ofMillis(500),
                )
            ),
        )
        val removed = withTransition.removeClip(trackId, "a")
        assertTrue(removed.transitions.isEmpty())
    }

    @Test
    fun track_overlap_detects_partial_and_touching_placements() {
        val track = projectWithClip(start = Micros.ofSeconds(2.0))
            .firstTrack(TrackKind.VIDEO)!!
        assertTrue(track.overlaps(Micros.ofSeconds(1.0), Micros.ofSeconds(2.0)))
        assertTrue(track.overlaps(Micros.ofSeconds(5.0), Micros.ofSeconds(2.0)))
        assertFalse(track.overlaps(Micros.ofSeconds(0.0), Micros.ofSeconds(2.0)))
        assertFalse(track.overlaps(Micros.ofSeconds(6.0), Micros.ofSeconds(1.0)))
    }

    @Test
    fun trim_out_maps_timeline_delta_through_speed() {
        val base = projectWithClips(clip("a", 0.0, 5.0, speed = 2.0))
        val trackId = base.firstTrack(TrackKind.VIDEO)!!.id
        val trimmed = base.trimClipOut(trackId, "a", Micros.ofSeconds(3.0))
        val result = trimmed.firstTrack(TrackKind.VIDEO)!!.clips.single()

        assertEquals(Micros.ofSeconds(3.0), result.end)
        assertEquals(Micros.ofSeconds(6.0), result.sourceOut)
    }
}

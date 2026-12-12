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
}

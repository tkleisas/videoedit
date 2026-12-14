package com.tkleisas.videoedit.ui

import com.tkleisas.videoedit.data.DemoProject
import com.tkleisas.videoedit.domain.MediaRef
import com.tkleisas.videoedit.domain.Micros
import com.tkleisas.videoedit.domain.Project
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EditorStateProjectTest {

    @Test
    fun open_project_resets_transient_editor_and_history_state() {
        val initial = DemoProject.create()
        val state = EditorState(initial)
        val track = state.videoTrack!!
        val clip = track.clips.first()
        state.selectClip(track.id, clip.id)
        state.seekTo(500_000L)
        state.togglePlayback()
        state.addMedia(media("extra"))
        state.beginTrimGesture()
        assertTrue(state.canUndo)

        val opened = Project.empty("Opened")
        state.openProject(opened)

        assertEquals(opened, state.project)
        assertEquals(0L, state.playheadUs)
        assertFalse(state.playing)
        assertNull(state.selectedTrackId)
        assertNull(state.selectedClipId)
        assertEquals(JogMode.SCRUB, state.jogMode)
        assertFalse(state.fine)
        assertEquals(1, state.jogMultiplier)
        assertEquals(1f, state.zoom)
        assertFalse(state.canUndo)
        assertFalse(state.canRedo)
        assertNull(state.status)
        state.endTrimGesture()
        assertFalse(state.canUndo)
    }

    @Test
    fun rename_preserves_timeline_position_but_retires_old_history() {
        val state = EditorState(DemoProject.create())
        state.seekTo(250_000L)
        state.addMedia(media("extra"))
        val positionBeforeRename = state.playheadUs
        assertTrue(state.canUndo)

        state.renameProject("Renamed", 1234L)

        assertEquals("Renamed", state.project.name)
        assertEquals(1234L, state.project.modifiedAtEpochMs)
        assertEquals(positionBeforeRename, state.playheadUs)
        assertFalse(state.canUndo)
        assertFalse(state.canRedo)
    }

    private fun media(name: String) = MediaRef(
        uri = "demo://$name",
        displayName = name,
        duration = Micros(2_000_000L),
        hasAudio = false,
    )
}

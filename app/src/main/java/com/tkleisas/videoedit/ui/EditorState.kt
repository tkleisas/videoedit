package com.tkleisas.videoedit.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.tkleisas.videoedit.data.DemoProject
import com.tkleisas.videoedit.domain.Clip
import com.tkleisas.videoedit.domain.JogMath
import com.tkleisas.videoedit.domain.MediaRef
import com.tkleisas.videoedit.domain.Micros
import com.tkleisas.videoedit.domain.Project
import com.tkleisas.videoedit.domain.SubtitleCue
import com.tkleisas.videoedit.domain.SubtitleStyle
import com.tkleisas.videoedit.domain.Track
import com.tkleisas.videoedit.domain.Transform
import com.tkleisas.videoedit.domain.Transition
import com.tkleisas.videoedit.domain.TransitionKind
import com.tkleisas.videoedit.domain.clamped
import com.tkleisas.videoedit.domain.TrackKind
import com.tkleisas.videoedit.domain.UndoStack
import com.tkleisas.videoedit.domain.addSubtitleCue
import com.tkleisas.videoedit.domain.appendClip
import com.tkleisas.videoedit.domain.duration
import com.tkleisas.videoedit.domain.firstTrack
import com.tkleisas.videoedit.domain.moveClipTo
import com.tkleisas.videoedit.domain.overlaps
import com.tkleisas.videoedit.domain.removeClip
import com.tkleisas.videoedit.domain.removeSubtitleCue
import com.tkleisas.videoedit.domain.reorderClipBy
import com.tkleisas.videoedit.domain.splitClip
import com.tkleisas.videoedit.domain.track
import com.tkleisas.videoedit.domain.trimClipIn
import com.tkleisas.videoedit.domain.updateClip
import com.tkleisas.videoedit.domain.trimClipOut
import com.tkleisas.videoedit.domain.updateSubtitleCue
import com.tkleisas.videoedit.domain.withTrack
import java.util.Locale
import java.util.UUID

enum class JogMode(val label: String) {
    SCRUB("SCRUB"),
    TRIM("TRIM"),
    ZOOM("ZOOM"),
    MOVE("MOVE"),
}

/**
 * UI-facing editor state. The project is immutable; every edit goes through
 * [edit], which records an undo snapshot and keeps the playhead in range.
 */
class EditorState(
    initialProject: Project = DemoProject.create(),
) {

    var project by mutableStateOf(initialProject)
        private set

    var playheadUs by mutableLongStateOf(0L)
        private set

    var playing by mutableStateOf(false)
        private set

    var selectedTrackId by mutableStateOf<String?>(null)
        private set

    var selectedClipId by mutableStateOf<String?>(null)
        private set

    var jogMode by mutableStateOf(JogMode.SCRUB)
        private set

    var fine by mutableStateOf(false)
        private set

    var jogMultiplier by mutableIntStateOf(1)
        private set

    var zoom by mutableFloatStateOf(1f)
        private set

    var canUndo by mutableStateOf(false)
        private set

    var canRedo by mutableStateOf(false)
        private set

    var status by mutableStateOf<String?>(null)
        private set

    fun openProject(opened: Project) {
        project = opened
        playheadUs = 0L
        playing = false
        selectedTrackId = null
        selectedClipId = null
        jogMode = JogMode.SCRUB
        fine = false
        jogMultiplier = 1
        zoom = 1f
        gestureBaseline = null
        undoStack.clear()
        canUndo = false
        canRedo = false
        status = null
    }

    fun renameProject(name: String, modifiedAtEpochMs: Long) {
        project = project.copy(name = name, modifiedAtEpochMs = modifiedAtEpochMs)
        gestureBaseline = null
        undoStack.clear()
        canUndo = false
        canRedo = false
    }

    private val undoStack = UndoStack<Project>()
    private var gestureBaseline: Project? = null

    val durationUs: Long
        get() = project.duration().value.coerceAtLeast(1L)

    val videoTrack: Track?
        get() = project.firstTrack(TrackKind.VIDEO)

    /** Second video track, composited above the base track as PiP/overlay. */
    val overlayTrack: Track?
        get() = project.tracks.filter { it.kind == TrackKind.VIDEO }.getOrNull(1)

    val selectedClip: Clip?
        get() {
            val trackId = selectedTrackId ?: return null
            val clipId = selectedClipId ?: return null
            return project.track(trackId)?.clips?.firstOrNull { it.id == clipId }
        }

    val subtitleTrack: Track?
        get() = project.firstTrack(TrackKind.SUBTITLE)

    val subtitleCues: List<SubtitleCue>
        get() = subtitleTrack?.cues.orEmpty()

    fun seekTo(us: Long) {
        playing = false
        playheadUs = us.coerceIn(0L, durationUs)
    }

    fun seekByFrames(frames: Long) {
        val currentFrame = project.fps.microsToFrame(playheadUs)
        seekTo(project.fps.framesToMicros(currentFrame + frames).value)
    }

    fun stepFrame(direction: Int) {
        playing = false
        seekByFrames(direction.toLong())
    }

    fun goToStart() {
        playing = false
        seekTo(0L)
    }

    fun goToEnd() {
        playing = false
        seekTo(durationUs)
    }

    fun togglePlayback() {
        if (!playing) {
            playheadUs = PlaybackClock.startPlayhead(playheadUs, durationUs)
        }
        playing = !playing
    }

    fun pausePlayback() {
        playing = false
    }

    fun advanceBy(deltaUs: Long) {
        if (!playing || deltaUs <= 0L) return
        val tick = PlaybackClock.advance(playheadUs, durationUs, deltaUs)
        playheadUs = tick.playheadUs
        playing = tick.playing
    }

    fun cycleJogMode() {
        val modes = JogMode.entries
        jogMode = modes[(modes.indexOf(jogMode) + 1) % modes.size]
        status = when (jogMode) {
            JogMode.SCRUB -> "SCRUB: rotate to move by frames"
            JogMode.TRIM -> "TRIM: select a clip, then rotate its out point"
            JogMode.ZOOM -> "ZOOM: rotate to scale the timeline"
            JogMode.MOVE -> "MOVE: rotate to reorder the selected clip"
        }
    }

    fun selectJogMode(mode: JogMode) {
        jogMode = mode
    }

    fun toggleFine() {
        fine = !fine
        status = if (fine) "Fine mode on" else "Fine mode off"
    }

    /** Hold-to-boost rates. Fine mode still overrides these to one unit. */
    fun holdJogMultiplier(value: Int) {
        jogMultiplier = when (value) {
            10, 100, 1000 -> value
            else -> 1
        }
    }

    fun onJogDetents(detents: Int, speed: Float) {
        if (detents == 0) return
        playing = false
        when (jogMode) {
            JogMode.SCRUB -> seekByFrames(
                JogMath.scrubFrames(detents, speed, fine, jogMultiplier),
            )

            JogMode.TRIM -> {
                val trackId = selectedTrackId
                val clipId = selectedClipId
                if (trackId == null || clipId == null) {
                    status = "Select a clip first, then use TRIM"
                    return
                }
                val track = project.track(trackId) ?: return
                val clip = track.clips.firstOrNull { it.id == clipId } ?: return
                val frames = JogMath.trimFrames(detents, speed, fine, jogMultiplier)
                val endFrame = project.fps.microsToFrame(clip.end.value) + frames
                val newEnd = Micros(project.fps.framesToMicros(endFrame).value)
                edit { it.trimClipOut(trackId, clipId, newEnd) }
            }

            JogMode.ZOOM -> zoom = JogMath.applyZoom(zoom, detents, fine)

            JogMode.MOVE -> moveSelectedByFrames(
                JogMath.moveFrames(detents, speed, fine, jogMultiplier),
            )
        }
    }

    /** Free movement: preserve gaps, clamp against neighbours, one frame grid. */
    fun moveSelectedByFrames(frames: Long) {
        if (frames == 0L) return
        val trackId = selectedTrackId
        val clipId = selectedClipId
        if (trackId == null || clipId == null) {
            status = "Select a clip to move"
            return
        }
        val clip = project.track(trackId)?.clips?.firstOrNull { it.id == clipId } ?: return
        val startFrame = project.fps.microsToFrame(clip.start.value)
        val newStart = Micros(project.fps.framesToMicros(startFrame + frames).value)
        val before = project
        edit { it.moveClipTo(trackId, clipId, newStart) }
        if (project != before) {
            playing = false
            status = "Moved ${if (frames > 0) "+" else ""}${frames}f"
        }
    }

    /**
     * Move the selected clip one or more slots. Magnetic reorder recomputes
     * contiguous starts and drops transitions that no longer touch.
     */
    fun moveSelectedBy(delta: Int) {
        val trackId = selectedTrackId
        val clipId = selectedClipId
        if (trackId == null || clipId == null) {
            status = "Select a clip to move"
            return
        }
        val before = project
        edit { it.reorderClipBy(trackId, clipId, delta) }
        if (project != before) {
            playing = false
            status = "Clip moved"
        }
    }

    fun changeZoom(value: Float) {
        zoom = value.coerceIn(1f, 12f)
    }

    /** Add a transition between the selected clip and its adjacent next. */
    fun addTransitionToNext(
        kind: TransitionKind = TransitionKind.CROSSFADE,
        requestedDurationUs: Long = 500_000L,
    ) {
        val trackId = selectedTrackId
        val clipId = selectedClipId
        if (trackId == null || clipId == null) {
            status = "Select a clip to add a transition"
            return
        }
        val track = project.track(trackId) ?: return
        if (track.id != videoTrack?.id) {
            status = "Transitions apply to the main video track"
            return
        }
        val ordered = track.clips.sortedBy { it.start.value }
        val index = ordered.indexOfFirst { it.id == clipId }
        if (index < 0 || index + 1 >= ordered.size) {
            status = "Select a clip with an adjacent next clip"
            return
        }
        val from = ordered[index]
        val to = ordered[index + 1]
        if (from.end != to.start) {
            status = "Clips must touch to add a transition"
            return
        }
        val durationUs = minOf(requestedDurationUs, from.duration.value / 2, to.duration.value / 2)
        if (durationUs < 100_000L) {
            status = "Clips are too short for a transition"
            return
        }
        val existing = project.transitions.firstOrNull {
            it.fromClipId == from.id && it.toClipId == to.id
        }
        if (existing != null) {
            edit {
                it.copy(
                    transitions = it.transitions.map { transition ->
                        if (transition.id == existing.id) {
                            transition.copy(kind = kind, duration = Micros(durationUs))
                        } else {
                            transition
                        }
                    },
                )
            }
            status = "Transition updated"
            return
        }
        val transition = Transition(
            id = UUID.randomUUID().toString(),
            fromClipId = from.id,
            toClipId = to.id,
            kind = kind,
            duration = Micros(durationUs),
        )
        edit { it.copy(transitions = it.transitions + transition) }
        status = "${kind.name.lowercase().replace('_', ' ')} added"
    }

    fun updateSelectedTransform(transform: Transform) {
        val trackId = selectedTrackId ?: return
        val clipId = selectedClipId ?: return
        edit {
            it.updateClip(trackId, clipId) { clip ->
                clip.copy(transform = transform.clamped())
            }
        }
        status = "Transform updated"
    }

    fun selectClip(trackId: String, clipId: String) {
        selectedTrackId = trackId
        selectedClipId = clipId
    }

    fun clearSelection() {
        selectedTrackId = null
        selectedClipId = null
    }

    /** Capture one undo snapshot for an entire trim drag. */
    fun beginTrimGesture() {
        if (gestureBaseline == null) {
            playing = false
            gestureBaseline = project
        }
    }

    fun updateTrimIn(newStartUs: Long) {
        val trackId = selectedTrackId ?: return
        val clipId = selectedClipId ?: return
        gestureEdit { it.trimClipIn(trackId, clipId, Micros(newStartUs)) }
    }

    fun updateTrimOut(newEndUs: Long) {
        val trackId = selectedTrackId ?: return
        val clipId = selectedClipId ?: return
        gestureEdit { it.trimClipOut(trackId, clipId, Micros(newEndUs)) }
    }

    fun endTrimGesture() {
        val baseline = gestureBaseline ?: return
        gestureBaseline = null
        if (project == baseline) return

        undoStack.record(baseline)
        project = project.copy(modifiedAtEpochMs = System.currentTimeMillis())
        canUndo = undoStack.canUndo
        canRedo = undoStack.canRedo
        if (playheadUs > durationUs) playheadUs = durationUs
        ensureSelectionExists()
    }

    fun cancelTrimGesture() {
        val baseline = gestureBaseline ?: return
        gestureBaseline = null
        project = baseline
    }

    private fun gestureEdit(block: (Project) -> Project) {
        if (gestureBaseline == null) return
        project = block(project)
        if (playheadUs > durationUs) playheadUs = durationUs
    }

    fun splitAtPlayhead() {
        val at = Micros(playheadUs)
        val pairs = project.tracks
            .asSequence()
            .filter { it.kind == TrackKind.VIDEO }
            .flatMap { track -> track.clips.asSequence().map { track to it } }
            .toList()

        val selected = pairs.firstOrNull {
            it.second.id == selectedClipId && at > it.second.start && at < it.second.end
        }
        val pair = selected
            ?: pairs.firstOrNull { at > it.second.start && at < it.second.end }
            ?: run {
                status = "Move the playhead over a clip to split"
                return
            }

        val leftId = UUID.randomUUID().toString()
        val rightId = UUID.randomUUID().toString()
        edit { it.splitClip(pair.first.id, pair.second.id, at, leftId, rightId) }
        selectedTrackId = pair.first.id
        selectedClipId = rightId
        status = "Split at ${project.fps.timecode(playheadUs)}"
    }

    fun deleteSelected() {
        val trackId = selectedTrackId ?: return
        val clipId = selectedClipId ?: return
        edit { it.removeClip(trackId, clipId) }
        clearSelection()
        status = "Clip removed"
    }

    fun undo() {
        val previous = undoStack.undo(project) ?: return
        project = previous
        afterHistoryChange()
        status = "Undo"
    }

    fun redo() {
        val next = undoStack.redo(project) ?: return
        project = next
        afterHistoryChange()
        status = "Redo"
    }

    /** Append a picked asset to the video track and select it. */
    fun addMedia(media: MediaRef) {
        val track = project.firstTrack(TrackKind.VIDEO)
        if (track == null) {
            status = "No video track"
            return
        }
        if (media.duration <= Micros.ZERO) {
            status = "Media has no duration"
            return
        }

        val clipId = UUID.randomUUID().toString()
        val insertAt = track.end
        val clip = Clip(
            id = clipId,
            media = media,
            sourceIn = Micros.ZERO,
            sourceOut = media.duration,
            start = insertAt,
        )
        edit { it.appendClip(track.id, clip) }

        if (videoTrack?.clips?.any { it.id == clipId } == true) {
            selectedTrackId = track.id
            selectedClipId = clipId
            seekTo(insertAt.value)
            val seconds = String.format(Locale.US, "%.1f", media.duration.value / 1_000_000.0)
            status = buildString {
                append("Added ${media.displayName} (${seconds}s)")
                if (media.isHdr) append(" · ${media.effectiveHdrKind} tone-mapped to SDR")
            }
        } else {
            status = "Could not add ${media.displayName}"
        }
    }

    /**
     * Add a clip on the overlay (PiP) track at the playhead. The default
     * transform places it in the lower-right quadrant; the transform inspector
     * can move or resize it. Creates V2 lazily for older projects.
     */
    fun addOverlay(media: MediaRef) {
        if (media.duration <= Micros.ZERO) {
            status = "Media has no duration"
            return
        }
        val base = videoTrack
        if (base == null) {
            status = "No video track"
            return
        }
        val clipId = UUID.randomUUID().toString()
        val newTrackId = UUID.randomUUID().toString()
        val start = Micros(playheadUs.coerceIn(0L, durationUs))
        if (overlayTrack?.overlaps(start, media.duration) == true) {
            status = "Overlay would overlap an existing V2 clip"
            return
        }
        val clip = Clip(
            id = clipId,
            media = media,
            sourceIn = Micros.ZERO,
            sourceOut = media.duration,
            start = start,
            volume = 0.8f,
            transform = Transform(
                scale = 0.35f,
                translateX = 0.3f,
                translateY = 0.3f,
            ),
        )
        edit { current ->
            val existing = current.tracks
                .filter { it.kind == TrackKind.VIDEO }
                .getOrNull(1)
            val tracks = if (existing == null) {
                val insertAt = current.tracks.indexOfFirst { it.id == base.id } + 1
                current.tracks.toMutableList().apply {
                    add(
                        insertAt.coerceIn(0, size),
                        Track(newTrackId, TrackKind.VIDEO, "V2"),
                    )
                }
            } else {
                current.tracks
            }
            current.copy(
                tracks = tracks.map { track ->
                    if (track.id == (existing?.id ?: newTrackId)) {
                        track.copy(
                            clips = (track.clips + clip).sortedBy { it.start.value },
                        )
                    } else {
                        track
                    }
                },
            )
        }
        selectedTrackId = overlayTrack?.id ?: newTrackId
        selectedClipId = clipId
        val seconds = String.format(Locale.US, "%.1f", media.duration.value / 1_000_000.0)
        status = buildString {
            append("Added PiP ${media.displayName} (${seconds}s)")
            if (media.isHdr) append(" · ${media.effectiveHdrKind} tone-mapped to SDR")
        }
    }

    /**
     * Attach an editing proxy to every clip using [mediaUri]. Proxy availability
     * is cache state, not an undoable edit, so it is not added to history.
     */
    fun attachProxy(mediaUri: String, proxyUri: String) {
        var changed = false
        val tracks = project.tracks.map { track ->
            track.copy(
                clips = track.clips.map { clip ->
                    if (clip.media.uri == mediaUri && clip.media.proxyUri != proxyUri) {
                        changed = true
                        clip.copy(media = clip.media.copy(proxyUri = proxyUri))
                    } else {
                        clip
                    }
                },
            )
        }
        if (changed) {
            project = project.copy(
                tracks = tracks,
                modifiedAtEpochMs = System.currentTimeMillis(),
            )
        }
    }

    /** Append a music/audio asset to the audio track. */
    fun addMusic(media: MediaRef) {
        val track = project.firstTrack(TrackKind.AUDIO)
        if (track == null) {
            status = "No audio track"
            return
        }
        if (media.duration <= Micros.ZERO) {
            status = "Audio has no duration"
            return
        }
        val clip = Clip(
            id = UUID.randomUUID().toString(),
            media = media,
            sourceIn = Micros.ZERO,
            sourceOut = media.duration,
            start = track.end,
            volume = 0.8f,
            fadeIn = Micros.ofMillis(500),
            fadeOut = Micros.ofMillis(500),
        )
        edit { it.appendClip(track.id, clip) }
        val seconds = String.format(Locale.US, "%.1f", media.duration.value / 1_000_000.0)
        status = "Added music ${media.displayName} (${seconds}s)"
    }

    /** Replace the subtitle track with an imported cue list. Undoable. */
    /** Create a two-second cue at the playhead and return its id for editing. */
    fun addSubtitleAtPlayhead(): String? {
        val track = subtitleTrack
        if (track == null) {
            status = "No subtitle track"
            return null
        }
        val start = playheadUs
        val end = start + 2_000_000L
        val cue = SubtitleCue(
            id = UUID.randomUUID().toString(),
            start = Micros(start),
            end = Micros(end),
            text = "New subtitle",
            style = SubtitleStyle(),
        )
        edit { it.addSubtitleCue(track.id, cue) }
        status = "Subtitle added at ${project.fps.timecode(start)}"
        return cue.id
    }

    fun updateSubtitle(cue: SubtitleCue) {
        val track = subtitleTrack ?: return
        if (cue.text.isBlank() || cue.end <= cue.start) {
            status = "Subtitle needs text and a positive duration"
            return
        }
        edit { it.updateSubtitleCue(track.id, cue) }
        status = "Subtitle updated"
    }

    fun deleteSubtitle(cueId: String) {
        val track = subtitleTrack ?: return
        edit { it.removeSubtitleCue(track.id, cueId) }
        status = "Subtitle removed"
    }

    fun addSubtitles(cues: List<SubtitleCue>) {
        if (cues.isEmpty()) {
            status = "No subtitle cues found"
            return
        }
        val track = project.firstTrack(TrackKind.SUBTITLE)
        if (track == null) {
            status = "No subtitle track"
            return
        }
        edit {
            it.withTrack(
                track.copy(cues = cues.sortedBy { cue -> cue.start.value }),
            )
        }
        status = "Imported ${cues.size} subtitle cues"
    }

    fun report(message: String) {
        status = message
    }

    fun clearStatus() {
        status = null
    }

    private fun edit(block: (Project) -> Project) {
        val updated = block(project)
        if (updated == project) return

        undoStack.record(project)
        project = updated.copy(modifiedAtEpochMs = System.currentTimeMillis())
        canUndo = undoStack.canUndo
        canRedo = undoStack.canRedo
        if (playheadUs > durationUs) playheadUs = durationUs
        ensureSelectionExists()
    }

    private fun afterHistoryChange() {
        canUndo = undoStack.canUndo
        canRedo = undoStack.canRedo
        if (playheadUs > durationUs) playheadUs = durationUs
        ensureSelectionExists()
    }

    private fun ensureSelectionExists() {
        val clipId = selectedClipId ?: return
        val exists = project.tracks.any { track -> track.clips.any { it.id == clipId } }
        if (!exists) clearSelection()
    }
}

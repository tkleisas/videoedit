package com.tkleisas.videoedit.domain

fun Project.addSubtitleCue(trackId: String, cue: SubtitleCue): Project {
    val track = track(trackId) ?: return this
    if (track.kind != TrackKind.SUBTITLE) return this
    return withTrack(
        track.copy(cues = (track.cues + cue).sortedBy { it.start.value }),
    )
}

fun Project.updateSubtitleCue(trackId: String, cue: SubtitleCue): Project {
    val track = track(trackId) ?: return this
    if (track.kind != TrackKind.SUBTITLE) return this
    if (track.cues.none { it.id == cue.id }) return this
    return withTrack(
        track.copy(
            cues = track.cues
                .map { if (it.id == cue.id) cue else it }
                .sortedBy { it.start.value },
        ),
    )
}

fun Project.removeSubtitleCue(trackId: String, cueId: String): Project {
    val track = track(trackId) ?: return this
    if (track.kind != TrackKind.SUBTITLE) return this
    return withTrack(track.copy(cues = track.cues.filterNot { it.id == cueId }))
}

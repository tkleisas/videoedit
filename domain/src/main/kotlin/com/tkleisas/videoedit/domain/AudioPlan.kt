package com.tkleisas.videoedit.domain

/**
 * True when export/import should expect an audible track. Video tracks with no
 * embedded audio and muted/hidden tracks do not count.
 */
fun Project.hasAudibleAudio(): Boolean = tracks.any { track ->
    if (track.hidden || track.muted) return@any false
    when (track.kind) {
        TrackKind.AUDIO -> track.clips.isNotEmpty()
        TrackKind.VIDEO -> track.clips.any { it.media.hasAudio }
        TrackKind.SUBTITLE -> false
    }
}

package com.tkleisas.videoedit.domain

/**
 * Free movement of a clip in frames/time. Unlike the magnetic reorder this
 * preserves gaps and never shifts other clips. The new start is clamped between
 * the previous clip's end and the next clip's start minus this clip's duration.
 */
fun Project.moveClipTo(trackId: String, clipId: String, newStart: Micros): Project {
    val track = track(trackId) ?: return this
    val clip = track.clips.firstOrNull { it.id == clipId } ?: return this
    if (newStart == clip.start) return this

    val ordered = track.clips.sortedBy { it.start.value }
    val previousEnd = ordered
        .filter { it.id != clipId && it.end <= clip.start }
        .maxOfOrNull { it.end } ?: Micros.ZERO
    val nextStart = ordered
        .filter { it.id != clipId && it.start >= clip.end }
        .minOfOrNull { it.start }

    val minimumStart = maxOf(Micros.ZERO, previousEnd)
    val maximumStart = nextStart?.let { it - clip.duration } ?: Micros(Long.MAX_VALUE)
    if (maximumStart < minimumStart) return this

    val clamped = newStart.coerceIn(minimumStart, maximumStart)
    if (clamped == clip.start) return this

    val updated = withTrack(
        track.copy(
            clips = track.clips.map { existing ->
                if (existing.id == clipId) existing.copy(start = clamped) else existing
            },
        ),
    )
    return updated.retainAdjacentTransitions()
}

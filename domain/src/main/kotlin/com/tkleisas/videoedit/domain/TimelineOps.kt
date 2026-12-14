package com.tkleisas.videoedit.domain

import java.util.UUID

fun Project.duration(): Micros =
    tracks.maxOfOrNull { it.end } ?: Micros.ZERO

fun Project.track(trackId: String): Track? = tracks.firstOrNull { it.id == trackId }

fun Project.firstTrack(kind: TrackKind): Track? = tracks.firstOrNull { it.kind == kind }

fun Project.withTrack(updated: Track): Project =
    copy(tracks = tracks.map { if (it.id == updated.id) updated else it })

/** True when a clip at [start] with [duration] would overlap this track. */
fun Track.overlaps(start: Micros, duration: Micros): Boolean {
    val end = start + duration
    return clips.any { start < it.end && end > it.start }
}

fun Project.updateClip(trackId: String, clipId: String, transform: (Clip) -> Clip): Project {
    val track = track(trackId) ?: return this
    val existing = track.clips.firstOrNull { it.id == clipId } ?: return this
    val updated = transform(existing)
    return withTrack(track.copy(clips = track.clips.map { if (it.id == clipId) updated else it }))
}

fun Project.removeClip(trackId: String, clipId: String): Project {
    val track = track(trackId) ?: return this
    val withoutClip = track.copy(clips = track.clips.filterNot { it.id == clipId })
    return withTrack(withoutClip).copy(
        transitions = transitions.filterNot {
            it.fromClipId == clipId || it.toClipId == clipId
        },
    )
}

/**
 * Append a clip after the last clip on a track. Used by import and paste. The
 * clip keeps its source range; its timeline start is assigned here.
 */
fun Project.appendClip(trackId: String, clip: Clip): Project {
    val track = track(trackId) ?: return this
    if (clip.sourceOut > clip.media.duration) return this
    val placed = clip.copy(start = track.end)
    return withTrack(
        track.copy(clips = (track.clips + placed).sortedBy { it.start.value }),
    )
}

/**
 * Razor edit. Splits [clipId] at timeline time [at]. The caller owns the new
 * clip ids so that undo snapshots and UI selection stay deterministic.
 */
fun Project.splitClip(
    trackId: String,
    clipId: String,
    at: Micros,
    leftId: String = UUID.randomUUID().toString(),
    rightId: String = UUID.randomUUID().toString(),
): Project {
    val track = track(trackId) ?: return this
    val clip = track.clips.firstOrNull { it.id == clipId } ?: return this
    if (at <= clip.start || at >= clip.end) return this

    val offset = at - clip.start
    val sourceAt = clip.sourceIn + Micros((offset.value * clip.speed).toLong())
    if (sourceAt <= clip.sourceIn || sourceAt >= clip.sourceOut) return this

    val left = clip.copy(
        id = leftId,
        sourceOut = sourceAt,
        fadeOut = Micros.ZERO,
    )
    val right = clip.copy(
        id = rightId,
        sourceIn = sourceAt,
        start = at,
        fadeIn = Micros.ZERO,
    )

    val updated = track.clips
        .flatMap { existing ->
            when (existing.id) {
                clipId -> listOf(left, right)
                else -> listOf(existing)
            }
        }
        .sortedBy { it.start.value }

    return withTrack(track.copy(clips = updated))
}

/**
 * Trim the left edge of a clip. The source in point follows the edge at the
 * clip's speed. Extending uses available source handles but is clamped by the
 * previous clip so tracks cannot silently overlap.
 */
fun Project.trimClipIn(trackId: String, clipId: String, newStart: Micros): Project {
    val track = track(trackId) ?: return this
    val clip = track.clips.firstOrNull { it.id == clipId } ?: return this

    val frame = Micros(fps.frameDurationMicros)
    val previousEnd = track.clips
        .filter { it.id != clipId && it.end <= clip.start }
        .maxOfOrNull { it.end } ?: Micros.ZERO
    val leftHandle = Micros((clip.sourceIn.value / clip.speed).toLong())
    val minimumStart = maxOf(Micros.ZERO, clip.start - leftHandle, previousEnd)
    val maximumStart = clip.end - frame
    if (maximumStart <= minimumStart) return this

    val clampedStart = newStart.coerceIn(minimumStart, maximumStart)
    if (clampedStart == clip.start) return this

    val delta = clampedStart - clip.start
    val newSourceIn = clip.sourceIn + Micros((delta.value * clip.speed).toLong())
    if (newSourceIn < Micros.ZERO || newSourceIn >= clip.sourceOut) return this

    val newDuration = clip.end - clampedStart
    val updated = clip.copy(
        start = clampedStart,
        sourceIn = newSourceIn,
        fadeIn = clip.fadeIn.coerceAtMost(newDuration / 2),
    )
    return withTrack(track.copy(clips = track.clips.map { if (it.id == clipId) updated else it }))
}

/**
 * Trim the right edge of a clip. The source out point follows the timeline
 * edge at the clip's speed. Extending uses available source handles but is
 * clamped by the next clip and the media duration.
 */
fun Project.trimClipOut(trackId: String, clipId: String, newEnd: Micros): Project {
    val track = track(trackId) ?: return this
    val clip = track.clips.firstOrNull { it.id == clipId } ?: return this

    val frame = Micros(fps.frameDurationMicros)
    val minimumEnd = clip.start + frame
    val nextStart = track.clips
        .filter { it.id != clipId && it.start >= clip.end }
        .minOfOrNull { it.start } ?: Micros(Long.MAX_VALUE)
    val mediaEnd = clip.start + mediaDurationAtSpeed(clip)
    val maximumEnd = minOf(mediaEnd, nextStart)
    if (maximumEnd <= minimumEnd) return this

    val clampedEnd = newEnd.coerceIn(minimumEnd, maximumEnd)
    if (clampedEnd == clip.end) return this

    val newDuration = clampedEnd - clip.start
    val newSourceOut = clip.sourceIn + Micros((newDuration.value * clip.speed).toLong())
    if (newSourceOut <= clip.sourceIn || newSourceOut > clip.media.duration) return this

    val updated = clip.copy(
        sourceOut = newSourceOut,
        fadeOut = clip.fadeOut.coerceAtMost(newDuration / 2),
    )
    return withTrack(track.copy(clips = track.clips.map { if (it.id == clipId) updated else it }))
}

private fun mediaDurationAtSpeed(clip: Clip): Micros =
    Micros(((clip.media.duration.value - clip.sourceIn.value) / clip.speed).toLong())

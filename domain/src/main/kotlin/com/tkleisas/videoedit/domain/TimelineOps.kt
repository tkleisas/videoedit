package com.tkleisas.videoedit.domain

import java.util.UUID

fun Project.duration(): Micros =
    tracks.maxOfOrNull { it.end } ?: Micros.ZERO

fun Project.track(trackId: String): Track? = tracks.firstOrNull { it.id == trackId }

fun Project.firstTrack(kind: TrackKind): Track? = tracks.firstOrNull { it.kind == kind }

fun Project.withTrack(updated: Track): Project =
    copy(tracks = tracks.map { if (it.id == updated.id) updated else it })

fun Project.updateClip(trackId: String, clipId: String, transform: (Clip) -> Clip): Project {
    val track = track(trackId) ?: return this
    val existing = track.clips.firstOrNull { it.id == clipId } ?: return this
    val updated = transform(existing)
    return withTrack(track.copy(clips = track.clips.map { if (it.id == clipId) updated else it }))
}

fun Project.removeClip(trackId: String, clipId: String): Project {
    val track = track(trackId) ?: return this
    return withTrack(track.copy(clips = track.clips.filterNot { it.id == clipId }))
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
 * Trim the right edge of a clip. The source out point follows the timeline
 * edge at the clip's speed. The edit is rejected if it would collapse the clip
 * or run past the media's available duration.
 */
fun Project.trimClipOut(trackId: String, clipId: String, newEnd: Micros): Project {
    val track = track(trackId) ?: return this
    val clip = track.clips.firstOrNull { it.id == clipId } ?: return this

    val frame = fps.frameDurationMicros
    val minimumEnd = clip.start + Micros(frame)
    val maximumEnd = clip.start + mediaDurationAtSpeed(clip)
    if (maximumEnd <= minimumEnd) return this
    val clampedEnd = newEnd.coerceIn(minimumEnd, maximumEnd)
    if (clampedEnd == clip.end) return this

    val newDuration = clampedEnd - clip.start
    val newSourceOut = clip.sourceIn + Micros((newDuration.value * clip.speed).toLong())
    if (newSourceOut <= clip.sourceIn || newSourceOut > clip.media.duration) return this

    val updated = clip.copy(sourceOut = newSourceOut, fadeOut = clip.fadeOut.coerceAtMost(newDuration / 2))
    return withTrack(track.copy(clips = track.clips.map { if (it.id == clipId) updated else it }))
}

private fun mediaDurationAtSpeed(clip: Clip): Micros =
    Micros(((clip.media.duration.value - clip.sourceIn.value) / clip.speed).toLong())

package com.tkleisas.videoedit.domain

/**
 * Reorder a clip within its track. The track becomes magnetic: starts are
 * recomputed contiguously from zero, source ranges are preserved, and
 * transitions that no longer connect adjacent clips are dropped.
 *
 * [targetIndex] is the insertion index after the clip has been removed.
 */
fun Project.reorderClip(trackId: String, clipId: String, targetIndex: Int): Project {
    val track = track(trackId) ?: return this
    val ordered = track.clips.sortedBy { it.start.value }
    val fromIndex = ordered.indexOfFirst { it.id == clipId }
    if (fromIndex < 0) return this

    val without = ordered.toMutableList().apply { removeAt(fromIndex) }
    val target = targetIndex.coerceIn(0, without.size)
    if (target == fromIndex) return this

    val reordered = without.toMutableList().apply { add(target, ordered[fromIndex]) }
    var cursor = Micros.ZERO
    val placed = reordered.map { clip ->
        val moved = clip.copy(start = cursor)
        cursor = moved.end
        moved
    }

    val updated = withTrack(track.copy(clips = placed))
    return updated.retainAdjacentTransitions()
}

/** Remove transitions whose clips no longer touch after a movement edit. */
internal fun Project.retainAdjacentTransitions(): Project = copy(
    transitions = transitions.filter { transition ->
        transitionStillAdjacent(this, transition)
    },
)

fun Project.reorderClipBy(trackId: String, clipId: String, delta: Int): Project {
    val track = track(trackId) ?: return this
    val ordered = track.clips.sortedBy { it.start.value }
    val index = ordered.indexOfFirst { it.id == clipId }
    if (index < 0) return this
    return reorderClip(trackId, clipId, index + delta)
}

private fun transitionStillAdjacent(project: Project, transition: Transition): Boolean {
    val fromTrack = project.tracks.firstOrNull { track ->
        track.clips.any { it.id == transition.fromClipId }
    } ?: return false
    val toTrack = project.tracks.firstOrNull { track ->
        track.clips.any { it.id == transition.toClipId }
    } ?: return false
    if (fromTrack.id != toTrack.id) return false
    val from = fromTrack.clips.first { it.id == transition.fromClipId }
    val to = toTrack.clips.first { it.id == transition.toClipId }
    return from.end == to.start
}

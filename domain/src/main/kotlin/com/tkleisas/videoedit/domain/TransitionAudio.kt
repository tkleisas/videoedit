package com.tkleisas.videoedit.domain

/**
 * Gain envelope for the audio of video clips that meet at a transition. The
 * visual transition is centred on the cut; the outgoing clip fades out and the
 * incoming clip fades in over the same window. Outside the window the clip's
 * normal volume/fade envelope applies.
 */
object TransitionAudio {

    fun gainAt(
        transition: Transition,
        cutUs: Long,
        clipId: String,
        timelineUs: Long,
    ): Float {
        val isFrom = transition.fromClipId == clipId
        val isTo = transition.toClipId == clipId
        if (!isFrom && !isTo) return 1f
        val duration = transition.duration.value
        if (duration <= 0L) return 1f

        val half = duration / 2L
        val start = cutUs - half
        val end = start + duration
        if (timelineUs < start || timelineUs >= end) return 1f

        val progress = ((timelineUs - start).toFloat() / duration.toFloat())
            .coerceIn(0f, 1f)
        return if (isFrom) 1f - progress else progress
    }
}

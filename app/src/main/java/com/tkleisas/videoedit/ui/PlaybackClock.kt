package com.tkleisas.videoedit.ui

/** Result of advancing playback by a frame delta. */
data class PlaybackTick(
    val playheadUs: Long,
    val playing: Boolean,
)

/**
 * Pure playback arithmetic. The Compose loop only supplies frame deltas; all
 * clamping and end-of-timeline behaviour is tested here.
 */
object PlaybackClock {

    fun startPlayhead(playheadUs: Long, durationUs: Long): Long =
        if (durationUs <= 0L || playheadUs >= durationUs) 0L else playheadUs.coerceAtLeast(0L)

    fun advance(playheadUs: Long, durationUs: Long, deltaUs: Long): PlaybackTick {
        require(deltaUs >= 0L) { "delta must be non-negative" }
        if (durationUs <= 0L) return PlaybackTick(0L, playing = false)

        val next = (playheadUs.coerceAtLeast(0L) + deltaUs).coerceAtMost(durationUs)
        return PlaybackTick(next, playing = next < durationUs)
    }
}

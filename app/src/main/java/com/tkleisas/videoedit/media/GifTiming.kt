package com.tkleisas.videoedit.media

/** GIF timing is fixed at 10 fps so 24/25/30 fps timelines stay consistent. */
object GifTiming {
    const val FPS = 10
    const val FRAME_INTERVAL_US = 100_000L
    const val DELAY_CS = 10

    fun frameCount(durationUs: Long): Long =
        ((durationUs + FRAME_INTERVAL_US - 1L) / FRAME_INTERVAL_US).coerceAtLeast(1L)

    fun timeUs(frame: Long): Long = frame * FRAME_INTERVAL_US
}

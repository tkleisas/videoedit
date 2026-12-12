package com.tkleisas.videoedit.domain

/**
 * Frame schedule for export. Pure so the encoder loop and tests share exactly
 * the same frame count and timestamps.
 */
object ExportPlan {

    /** Number of project frames needed to cover [durationUs], rounded up. */
    fun frameCount(durationUs: Long, fps: Fps): Long {
        if (durationUs <= 0L) return 0L
        val numerator = durationUs * fps.num
        val denominator = 1_000_000L * fps.den
        return (numerator + denominator - 1L) / denominator
    }

    fun timeUsForFrame(frame: Long, fps: Fps): Long =
        fps.framesToMicros(frame).value

    fun presentationTimeNs(frame: Long, fps: Fps): Long =
        timeUsForFrame(frame, fps) * 1_000L
}

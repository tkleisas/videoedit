package com.tkleisas.videoedit.ui

/** Visible time range of the timeline in microseconds. */
data class TimelineWindow(
    val startUs: Long,
    val endUs: Long,
) {
    val durationUs: Long get() = (endUs - startUs).coerceAtLeast(1L)

    fun fractionFor(us: Long): Float =
        ((us - startUs).toFloat() / durationUs.toFloat()).coerceIn(0f, 1f)

    fun timeAt(fraction: Float): Long =
        startUs + (fraction.coerceIn(0f, 1f) * durationUs).toLong()
}

/**
 * Pure zoom/scroll window. The playhead stays centred when possible, then the
 * window clamps to the timeline ends. This is testable without Compose.
 */
object TimelineWindowMath {

    fun compute(totalUs: Long, zoom: Float, playheadUs: Long): TimelineWindow {
        val total = totalUs.coerceAtLeast(0L)
        if (total == 0L) return TimelineWindow(0L, 1L)

        val clampedZoom = zoom.coerceIn(1f, 12f)
        val visible = (total.toDouble() / clampedZoom).toLong().coerceAtLeast(1L)
        val maxStart = (total - visible).coerceAtLeast(0L)
        val start = (playheadUs - visible / 2).coerceIn(0L, maxStart)
        return TimelineWindow(start, start + visible)
    }
}

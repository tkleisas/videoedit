package com.tkleisas.videoedit.ui

import com.tkleisas.videoedit.domain.Clip

enum class TimelinePart { NONE, BODY, TRIM_IN, TRIM_OUT }

data class TimelineHit(
    val clip: Clip?,
    val part: TimelinePart,
)

/**
 * Pure pixel/time mapping and trim-handle hit testing for the timeline. The
 * canvas and pointer code share this so gestures can be tested without Compose.
 */
object TimelineGeometry {

    fun xForTime(
        window: TimelineWindow,
        contentLeft: Float,
        contentWidth: Float,
        timeUs: Long,
    ): Float = contentLeft + window.fractionFor(timeUs) * contentWidth

    fun timeForX(
        window: TimelineWindow,
        contentLeft: Float,
        contentWidth: Float,
        x: Float,
    ): Long {
        val fraction = ((x - contentLeft) / contentWidth.coerceAtLeast(1f)).coerceIn(0f, 1f)
        return window.timeAt(fraction)
    }

    fun hitTest(
        clips: List<Clip>,
        window: TimelineWindow,
        contentLeft: Float,
        contentWidth: Float,
        x: Float,
        handleWidthPx: Float,
    ): TimelineHit {
        for (clip in clips) {
            if (clip.end.value <= window.startUs || clip.start.value >= window.endUs) continue
            val x1 = xForTime(window, contentLeft, contentWidth, clip.start.value)
            val x2 = xForTime(window, contentLeft, contentWidth, clip.end.value)
            if (x < x1 || x > x2) continue

            val width = (x2 - x1).coerceAtLeast(0f)
            val handle = minOf(handleWidthPx, width / 3f)
            val part = when {
                x <= x1 + handle -> TimelinePart.TRIM_IN
                x >= x2 - handle -> TimelinePart.TRIM_OUT
                else -> TimelinePart.BODY
            }
            return TimelineHit(clip, part)
        }
        return TimelineHit(null, TimelinePart.NONE)
    }
}

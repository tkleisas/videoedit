package com.tkleisas.videoedit.ui

import com.tkleisas.videoedit.domain.Clip
import com.tkleisas.videoedit.domain.MediaRef
import com.tkleisas.videoedit.domain.Micros
import org.junit.Assert.assertEquals
import org.junit.Test

class TimelineReorderGeometryTest {

    private val media = MediaRef(
        uri = "content://reorder",
        displayName = "reorder",
        duration = Micros.ofSeconds(30.0),
    )

    private fun clip(id: String, start: Int, end: Int) = Clip(
        id = id,
        media = media,
        sourceIn = Micros.ZERO,
        sourceOut = Micros.ofSeconds((end - start).toDouble()),
        start = Micros.ofSeconds(start.toDouble()),
    )

    private val clips = listOf(
        clip("a", 0, 4),
        clip("b", 4, 8),
        clip("c", 8, 12),
    )

    @Test
    fun drag_before_first_center_targets_zero() {
        assertEquals(0, TimelineReorderGeometry.targetIndex(clips, "b", 1_000_000L))
    }

    @Test
    fun drag_between_centers_targets_middle() {
        // Drag b to 7 s: after a's center (2 s), before c's center (10 s).
        assertEquals(1, TimelineReorderGeometry.targetIndex(clips, "b", 7_000_000L))
    }

    @Test
    fun drag_after_last_center_targets_end() {
        assertEquals(2, TimelineReorderGeometry.targetIndex(clips, "b", 30_000_000L))
    }

    @Test
    fun self_is_ignored() {
        assertEquals(2, TimelineReorderGeometry.targetIndex(clips, "a", 30_000_000L))
        assertEquals(0, TimelineReorderGeometry.targetIndex(clips, "c", 0L))
    }

    @Test
    fun overlapping_centers_use_sorted_order() {
        val overlapping = listOf(clip("a", 0, 6), clip("b", 2, 8), clip("c", 4, 10))
        // Dragging b to 7 s: a center=3, c center=7 (strictly greater check keeps c after).
        assertEquals(1, TimelineReorderGeometry.targetIndex(overlapping, "b", 7_000_000L))
    }
}

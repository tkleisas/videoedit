package com.tkleisas.videoedit.ui

import com.tkleisas.videoedit.domain.Clip

/** Pure target-slot calculation for long-press clip reordering. */
object TimelineReorderGeometry {

    fun targetIndex(
        clips: List<Clip>,
        draggedClipId: String,
        dragTimeUs: Long,
    ): Int {
        val others = clips
            .filter { it.id != draggedClipId }
            .sortedBy { it.start.value }
        var index = 0
        for (clip in others) {
            val centerUs = (clip.start.value + clip.end.value) / 2L
            if (dragTimeUs > centerUs) index++ else break
        }
        return index.coerceIn(0, others.size)
    }
}

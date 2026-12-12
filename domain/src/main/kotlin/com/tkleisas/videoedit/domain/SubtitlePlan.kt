package com.tkleisas.videoedit.domain

/** Frame-time selection for subtitle burn-in and preview overlays. */
object SubtitlePlan {

    fun activeAt(cues: List<SubtitleCue>, timeUs: Long): SubtitleCue? =
        cues.firstOrNull { timeUs >= it.start.value && timeUs < it.end.value }

    fun activeCues(cues: List<SubtitleCue>, timeUs: Long): List<SubtitleCue> =
        cues.filter { timeUs >= it.start.value && timeUs < it.end.value }
}

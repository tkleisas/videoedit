package com.tkleisas.videoedit.audio

/** Pure gain envelope shared by the mixdown and its tests. */
object AudioGain {

    fun at(
        volume: Float,
        timelineUs: Long,
        startUs: Long,
        endUs: Long,
        fadeInUs: Long,
        fadeOutUs: Long,
    ): Float {
        val fadeIn = if (fadeInUs > 0L) {
            ((timelineUs - startUs).toFloat() / fadeInUs).coerceIn(0f, 1f)
        } else {
            1f
        }
        val fadeOut = if (fadeOutUs > 0L) {
            ((endUs - timelineUs).toFloat() / fadeOutUs).coerceIn(0f, 1f)
        } else {
            1f
        }
        return volume * fadeIn * fadeOut
    }
}

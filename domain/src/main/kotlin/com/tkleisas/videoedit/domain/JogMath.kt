package com.tkleisas.videoedit.domain

import kotlin.math.pow

/**
 * Pure mapping from jog detents to edit deltas. Kept free of Compose and
 * Android so it can be exhaustively unit-tested and reused by a desktop
 * frontend later.
 *
 * [speed] is detents per second. Slow turns resolve one frame; fast spins
 * accelerate. [fine] always wins.
 */
object JogMath {

    const val MIN_ZOOM = 1f
    const val MAX_ZOOM = 12f

    fun scrubFrames(
        detents: Int,
        speed: Float,
        fine: Boolean,
        multiplier: Int = 1,
    ): Long = detents.toLong() *
        framesPerDetent(speed, fine, fineStep = 1, mediumStep = 3, fastStep = 10) *
        effectiveMultiplier(fine, multiplier)

    fun trimFrames(
        detents: Int,
        speed: Float,
        fine: Boolean,
        multiplier: Int = 1,
    ): Long = detents.toLong() *
        framesPerDetent(speed, fine, fineStep = 1, mediumStep = 2, fastStep = 5) *
        effectiveMultiplier(fine, multiplier)

    fun moveFrames(
        detents: Int,
        speed: Float,
        fine: Boolean,
        multiplier: Int = 1,
    ): Long = scrubFrames(detents, speed, fine, multiplier)

    fun zoomFactor(detents: Int, fine: Boolean): Float {
        val base = if (fine) 0.03 else 0.10
        return (1.0 + base).pow(detents).toFloat()
    }

    fun applyZoom(current: Float, detents: Int, fine: Boolean): Float =
        (current.coerceIn(MIN_ZOOM, MAX_ZOOM) * zoomFactor(detents, fine))
            .coerceIn(MIN_ZOOM, MAX_ZOOM)

    private fun framesPerDetent(
        speed: Float,
        fine: Boolean,
        fineStep: Int,
        mediumStep: Int,
        fastStep: Int,
    ): Int = when {
        fine -> fineStep
        speed > 25f -> fastStep
        speed > 12f -> mediumStep
        else -> fineStep
    }

    private fun effectiveMultiplier(fine: Boolean, multiplier: Int): Int =
        if (fine) 1 else multiplier.coerceAtLeast(1)
}

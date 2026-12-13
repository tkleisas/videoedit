package com.tkleisas.videoedit.domain

import kotlin.math.roundToInt

/** Normalized layer transform limits shared by the inspector and renderer. */
const val MIN_TRANSFORM_SCALE = 0.25f
const val MAX_TRANSFORM_SCALE = 4f

fun Transform.clamped(): Transform = copy(
    scale = scale.coerceIn(MIN_TRANSFORM_SCALE, MAX_TRANSFORM_SCALE),
    translateX = translateX.coerceIn(-1f, 1f),
    translateY = translateY.coerceIn(-1f, 1f),
    rotationDegrees = rotationDegrees.coerceIn(-180f, 180f),
)

fun Transform.rotationSnapped(degrees: Float): Transform =
    copy(rotationDegrees = (degrees / 90f).roundToInt() * 90f)

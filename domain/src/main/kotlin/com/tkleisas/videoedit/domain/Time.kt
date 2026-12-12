package com.tkleisas.videoedit.domain

import kotlinx.serialization.Serializable
import java.util.Locale
import kotlin.math.roundToLong

/**
 * Timeline time in integer microseconds.
 *
 * The editor never uses floating-point seconds for edit decisions. Video is
 * quantised to frames at the project rate, audio to sample blocks at 48 kHz.
 */
@Serializable
@JvmInline
value class Micros(val value: Long) : Comparable<Micros> {

    operator fun plus(other: Micros): Micros = Micros(value + other.value)

    operator fun minus(other: Micros): Micros = Micros(value - other.value)

    operator fun times(factor: Double): Micros = Micros((value * factor).roundToLong())

    operator fun div(factor: Int): Micros = Micros(value / factor)

    override fun compareTo(other: Micros): Int = value.compareTo(other.value)

    fun coerceIn(minimum: Micros, maximum: Micros): Micros =
        Micros(value.coerceIn(minimum.value, maximum.value))

    fun coerceAtLeast(minimum: Micros): Micros = Micros(value.coerceAtLeast(minimum.value))

    fun coerceAtMost(maximum: Micros): Micros = Micros(value.coerceAtMost(maximum.value))

    fun millis(): Long = value / 1_000

    companion object {
        val ZERO = Micros(0)

        fun ofMillis(milliseconds: Long): Micros = Micros(milliseconds * 1_000)

        fun ofSeconds(seconds: Double): Micros = Micros((seconds * 1_000_000.0).roundToLong())
    }
}

/** A rational frame rate, e.g. 30000/1001 for 29.97 fps. */
@Serializable
data class Fps(val num: Int = 30, val den: Int = 1) {

    init {
        require(num > 0 && den > 0) { "FPS must be positive" }
    }

    /**
     * Frame start is rounded *up* to the next microsecond so it never lands
     * inside the previous frame. Exact rational conversion avoids drift.
     */
    val frameDurationMicros: Long
        get() = (1_000_000L * den + num - 1) / num

    fun framesToMicros(frames: Long): Micros =
        Micros((frames * 1_000_000L * den + num - 1) / num)

    fun microsToFrame(us: Long): Long = us * num / (1_000_000L * den)

    /** Frame-accurate timecode: HH:MM:SS:FF. */
    fun timecode(us: Long): String {
        val totalFrames = microsToFrame(us)
        val fpsRounded = (num.toDouble() / den).roundToLong().coerceAtLeast(1)
        val frames = totalFrames % fpsRounded
        val totalSeconds = totalFrames / fpsRounded
        val seconds = totalSeconds % 60
        val minutes = (totalSeconds / 60) % 60
        val hours = totalSeconds / 3600
        return String.format(Locale.US, "%02d:%02d:%02d:%02d", hours, minutes, seconds, frames)
    }
}

/** A rectangular output canvas. The project canvas is independent of device rotation. */
@Serializable
data class CanvasSpec(
    val width: Int = 1920,
    val height: Int = 1080,
) {
    init {
        require(width > 0 && height > 0) { "Canvas must have a positive size" }
    }

    val aspectRatio: Float get() = width.toFloat() / height.toFloat()

    companion object {
        val Landscape1080p = CanvasSpec(1920, 1080)
        val Portrait1080p = CanvasSpec(1080, 1920)
        val Square1080 = CanvasSpec(1080, 1080)
        val Portrait4x5 = CanvasSpec(1080, 1350)
    }
}

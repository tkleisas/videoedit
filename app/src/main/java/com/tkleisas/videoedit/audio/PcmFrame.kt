package com.tkleisas.videoedit.audio

import java.nio.ByteBuffer

/** Pure PCM frame reader used by the audio mixdown and unit tests. */
object PcmFrame {

    data class Frame(val left: Float, val right: Float)

    /**
     * Reads one interleaved source frame and consumes every source channel.
     * Extra channels beyond the first two are skipped so the next frame stays
     * aligned; mono is duplicated to both sides.
     */
    fun read(
        buffer: ByteBuffer,
        channels: Int,
        floatEncoding: Boolean,
    ): Frame {
        require(channels > 0) { "PCM must have at least one channel" }
        val readOne: () -> Float = if (floatEncoding) {
            { buffer.getFloat() }
        } else {
            { buffer.getShort() / 32768f }
        }
        val left = readOne()
        val right = if (channels > 1) readOne() else left
        repeat((channels - 2).coerceAtLeast(0)) { readOne() }
        return Frame(left, right)
    }

    fun inRange(timelineSourceUs: Long, sourceInUs: Long, sourceOutUs: Long): Boolean =
        timelineSourceUs >= sourceInUs && timelineSourceUs < sourceOutUs
}

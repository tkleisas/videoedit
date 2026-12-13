package com.tkleisas.videoedit.media

import java.io.ByteArrayOutputStream

/**
 * Minimal GIF89a encoder with a fixed 256-colour 3-3-2 palette. Frames are
 * streamed in, so a long export never holds raw ARGB frames in memory.
 *
 * The palette and 8-bit LZW keep the implementation small and portable; it is
 * intended for short previews, not archival quality.
 */
class GifEncoder(
    private val width: Int,
    private val height: Int,
    private val loop: Boolean = true,
) {
    init {
        require(width in 1..65_535 && height in 1..65_535) { "Invalid GIF size" }
    }

    private val output = ByteArrayOutputStream()
    private val pixels = ByteArray(width * height)

    var frameCount: Int = 0
        private set

    init {
        writeHeader()
    }

    fun addFrame(argb: IntArray, delayCs: Int) {
        require(argb.size >= width * height) { "Frame is smaller than the canvas" }
        require(delayCs in 1..65_535) { "Invalid frame delay" }
        quantize(argb)

        // Graphic control extension: disposal = do not dispose, no transparency.
        output.write(0x21)
        output.write(0xF9)
        output.write(0x04)
        output.write(0x04)
        writeShort(delayCs)
        output.write(0x00)
        output.write(0x00)

        // Image descriptor, global palette, no local palette, not interlaced.
        output.write(0x2C)
        writeShort(0)
        writeShort(0)
        writeShort(width)
        writeShort(height)
        output.write(0x00)

        writeLzw()
        frameCount++
    }

    fun finish(): ByteArray {
        output.write(0x3B)
        return output.toByteArray()
    }

    private fun writeHeader() {
        output.write("GIF89a".toByteArray(Charsets.US_ASCII))
        writeShort(width)
        writeShort(height)
        output.write(0xF7) // global table, 8-bit colour resolution, 256 entries
        output.write(0x00)
        output.write(0x00)
        for (index in 0 until 256) {
            output.write((index shr 5) * 255 / 7)
            output.write(((index shr 2) and 7) * 255 / 7)
            output.write((index and 3) * 255 / 3)
        }
        if (loop) {
            output.write(0x21)
            output.write(0xFF)
            output.write(0x0B)
            output.write("NETSCAPE2.0".toByteArray(Charsets.US_ASCII))
            output.write(0x03)
            output.write(0x01)
            writeShort(0)
            output.write(0x00)
        }
    }

    private fun quantize(argb: IntArray) {
        for (i in 0 until width * height) {
            val color = argb[i]
            val r = (color shr 16) and 0xFF
            val g = (color shr 8) and 0xFF
            val b = color and 0xFF
            pixels[i] = (((r shr 5) shl 5) or ((g shr 5) shl 2) or (b shr 6)).toByte()
        }
    }

    private fun writeLzw() {
        output.write(8) // minimum code size
        val clear = 256
        val end = 257
        var codeSize = 9
        var next = 258
        val dictionary = HashMap<Int, Int>(8192)
        val bits = BitWriter()
        var prefix = pixels[0].toInt() and 0xFF
        bits.write(clear, codeSize)

        for (i in 1 until pixels.size) {
            val suffix = pixels[i].toInt() and 0xFF
            val key = (prefix shl 8) or suffix
            val code = dictionary[key]
            if (code != null) {
                prefix = code
                continue
            }
            bits.write(prefix, codeSize)
            if (next < 4096) {
                dictionary[key] = next++
                if (next == (1 shl codeSize) + 1 && codeSize < 12) codeSize++
            } else {
                bits.write(clear, codeSize)
                dictionary.clear()
                codeSize = 9
                next = 258
            }
            prefix = suffix
        }
        bits.write(prefix, codeSize)
        bits.write(end, codeSize)
        bits.flush()

        val data = bits.bytes()
        var offset = 0
        while (offset < data.size) {
            val size = minOf(255, data.size - offset)
            output.write(size)
            output.write(data, offset, size)
            offset += size
        }
        output.write(0)
    }

    private fun writeShort(value: Int) {
        output.write(value and 0xFF)
        output.write((value shr 8) and 0xFF)
    }

    private class BitWriter {
        private val out = ByteArrayOutputStream()
        private var bits = 0L
        private var count = 0

        fun write(code: Int, size: Int) {
            bits = bits or (code.toLong() shl count)
            count += size
            while (count >= 8) {
                out.write((bits and 0xFF).toInt())
                bits = bits ushr 8
                count -= 8
            }
        }

        fun flush() {
            if (count > 0) {
                out.write((bits and 0xFF).toInt())
                bits = 0
                count = 0
            }
        }

        fun bytes(): ByteArray = out.toByteArray()
    }
}

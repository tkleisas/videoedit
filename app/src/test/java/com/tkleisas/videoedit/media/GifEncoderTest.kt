package com.tkleisas.videoedit.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GifEncoderTest {

    private fun frame(width: Int, height: Int, colors: IntArray): IntArray {
        val out = IntArray(width * height)
        for (i in out.indices) out[i] = colors[i % colors.size]
        return out
    }

    @Test
    fun header_and_palette_are_valid_gif89a() {
        val encoder = GifEncoder(4, 4)
        encoder.addFrame(frame(4, 4, intArrayOf(0xFFFF0000.toInt())), delayCs = 10)
        val bytes = encoder.finish()
        assertEquals("GIF89a", String(bytes.copyOfRange(0, 6), Charsets.US_ASCII))
        assertEquals(4, bytes[6].toInt() and 0xFF)
        assertEquals(4, bytes[8].toInt() and 0xFF)
        assertEquals(0x3B, bytes.last().toInt() and 0xFF)
        assertTrue(String(bytes, Charsets.ISO_8859_1).contains("NETSCAPE2.0"))
    }

    @Test
    fun decoder_reads_quantized_pixels_and_frame_count() {
        val encoder = GifEncoder(2, 2)
        val red = frame(2, 2, intArrayOf(0xFFFF0000.toInt()))
        val green = frame(2, 2, intArrayOf(0xFF00FF00.toInt()))
        encoder.addFrame(red, delayCs = 5)
        encoder.addFrame(green, delayCs = 5)
        val bytes = encoder.finish()
        val decoded = decode(bytes)
        assertEquals(2, encoder.frameCount)
        assertEquals(2, decoded.frames.size)
        assertEquals(2, decoded.width)
        assertEquals(2, decoded.height)
        val first = decoded.frames[0]
        assertTrue("red channel", (first[0] shr 16) and 0xFF >= 250)
        assertTrue("green channel", (first[0] shr 8) and 0xFF <= 5)
        val second = decoded.frames[1]
        assertTrue("second green", (second[0] shr 8) and 0xFF >= 250)
    }

    @Test
    fun one_pixel_frame_is_encodable() {
        val encoder = GifEncoder(1, 1)
        encoder.addFrame(intArrayOf(0xFFFFFFFF.toInt()), delayCs = 100)
        val decoded = decode(encoder.finish())
        assertEquals(1, decoded.frames.size)
        assertEquals(0xFFFFFFFF.toInt(), decoded.frames[0][0])
    }

    @Test
    fun large_frame_exercises_lzw_code_size_growth() {
        val width = 96
        val height = 96
        val pixels = IntArray(width * height) { i ->
            val r = (i * 37) and 0xFF
            val g = (i * 73) and 0xFF
            val b = (i * 11) and 0xFF
            (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
        val encoder = GifEncoder(width, height)
        encoder.addFrame(pixels, delayCs = 10)
        val bytes = encoder.finish()
        val decoded = decode(bytes)
        assertEquals(1, decoded.frames.size)
        // The fixed palette quantizes each channel; the center pixel must match
        // the same quantization used by the encoder.
        val index = (height / 2) * width + width / 2
        val expected = quantize(pixels[index])
        assertEquals(expected, quantize(decoded.frames[0][index]))
    }

    private fun quantize(color: Int): Int {
        val r = (color shr 16) and 0xFF
        val g = (color shr 8) and 0xFF
        val b = color and 0xFF
        return (((r shr 5) shl 5) or ((g shr 5) shl 2) or (b shr 6)) and 0xFF
    }

    private data class Decoded(
        val width: Int,
        val height: Int,
        val frames: List<IntArray>,
    )

    /** Small GIF89a reader used only by these tests. */
    private fun decode(bytes: ByteArray): Decoded {
        assertEquals("GIF89a", String(bytes.copyOfRange(0, 6), Charsets.US_ASCII))
        val width = le16(bytes, 6)
        val height = le16(bytes, 8)
        val packed = bytes[10].toInt() and 0xFF
        var pos = 13
        val globalPalette = if (packed and 0x80 != 0) {
            val entries = 1 shl ((packed and 7) + 1)
            val palette = bytes.copyOfRange(pos, pos + entries * 3)
            pos += entries * 3
            palette
        } else {
            null
        }
        val frames = mutableListOf<IntArray>()
        while (pos < bytes.size) {
            when (val marker = bytes[pos].toInt() and 0xFF) {
                0x21 -> {
                    pos += 2
                    pos = skipSubBlocks(bytes, pos)
                }

                0x2C -> {
                    val frameWidth = le16(bytes, pos + 5)
                    val frameHeight = le16(bytes, pos + 7)
                    val imagePacked = bytes[pos + 9].toInt() and 0xFF
                    pos += 10
                    val localPalette = if (imagePacked and 0x80 != 0) {
                        val entries = 1 shl ((imagePacked and 7) + 1)
                        val palette = bytes.copyOfRange(pos, pos + entries * 3)
                        pos += entries * 3
                        palette
                    } else {
                        null
                    }
                    val palette = localPalette ?: globalPalette
                        ?: error("missing palette")
                    val minCodeSize = bytes[pos].toInt() and 0xFF
                    pos++
                    val data = readSubBlocks(bytes, pos)
                    pos = data.second
                    val indices = decodeLzw(data.first, minCodeSize, frameWidth * frameHeight)
                    val argb = IntArray(frameWidth * frameHeight) { i ->
                        val index = indices[i]
                        val base = index * 3
                        (0xFF shl 24) or
                            ((palette[base].toInt() and 0xFF) shl 16) or
                            ((palette[base + 1].toInt() and 0xFF) shl 8) or
                            (palette[base + 2].toInt() and 0xFF)
                    }
                    frames += argb
                    assertEquals(width, frameWidth)
                    assertEquals(height, frameHeight)
                }

                0x3B -> return Decoded(width, height, frames)
                else -> error("unexpected GIF marker 0x${marker.toString(16)} at $pos")
            }
        }
        return Decoded(width, height, frames)
    }

    private fun skipSubBlocks(bytes: ByteArray, start: Int): Int {
        var pos = start
        while (true) {
            val size = bytes[pos].toInt() and 0xFF
            pos++
            if (size == 0) return pos
            pos += size
        }
    }

    private fun readSubBlocks(bytes: ByteArray, start: Int): Pair<ByteArray, Int> {
        val out = java.io.ByteArrayOutputStream()
        var pos = start
        while (true) {
            val size = bytes[pos].toInt() and 0xFF
            pos++
            if (size == 0) return out.toByteArray() to pos
            out.write(bytes, pos, size)
            pos += size
        }
    }

    private fun decodeLzw(data: ByteArray, minCodeSize: Int, pixelCount: Int): IntArray {
        val clear = 1 shl minCodeSize
        val end = clear + 1
        val prefix = IntArray(4096)
        val suffix = IntArray(4096)
        val first = IntArray(4096)
        for (i in 0 until clear) {
            prefix[i] = -1
            suffix[i] = i
            first[i] = i
        }
        var codeSize = minCodeSize + 1
        var next = end + 1
        var old = -1
        var bitBuffer = 0L
        var bitCount = 0
        var bytePos = 0
        val out = IntArray(pixelCount)
        var outPos = 0

        fun readCode(): Int? {
            while (bitCount < codeSize) {
                if (bytePos >= data.size) return null
                bitBuffer = bitBuffer or
                    ((data[bytePos].toLong() and 0xFF) shl bitCount)
                bytePos++
                bitCount += 8
            }
            val code = (bitBuffer and ((1L shl codeSize) - 1)).toInt()
            bitBuffer = bitBuffer ushr codeSize
            bitCount -= codeSize
            return code
        }

        while (outPos < pixelCount) {
            val code = readCode() ?: break
            if (code == clear) {
                codeSize = minCodeSize + 1
                next = end + 1
                old = -1
                continue
            }
            if (code == end) break
            val inCode = if (code < next) code else old
            require(inCode >= 0) { "invalid first LZW code" }
            val stack = IntArray(4096)
            var depth = 0
            var current = inCode
            while (current >= clear) {
                stack[depth++] = suffix[current]
                current = prefix[current]
            }
            stack[depth++] = current
            for (i in depth - 1 downTo 0) {
                if (outPos < pixelCount) out[outPos++] = stack[i]
            }
            if (code >= next) {
                if (outPos < pixelCount) out[outPos++] = stack[depth - 1]
            }
            if (old >= 0 && next < 4096) {
                prefix[next] = old
                suffix[next] = stack[depth - 1]
                first[next] = first[old]
                next++
                if (next == (1 shl codeSize) && codeSize < 12) codeSize++
            }
            old = code
        }
        return out
    }

    private fun le16(bytes: ByteArray, pos: Int): Int =
        (bytes[pos].toInt() and 0xFF) or ((bytes[pos + 1].toInt() and 0xFF) shl 8)
}

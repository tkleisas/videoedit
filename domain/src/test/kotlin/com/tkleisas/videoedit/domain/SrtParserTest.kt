package com.tkleisas.videoedit.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SrtParserTest {

    @Test
    fun parses_standard_srt() {
        val text = """
            1
            00:00:01,000 --> 00:00:03,500
            First line

            2
            00:00:04,250 --> 00:00:06,000
            Second line
        """.trimIndent()

        val cues = SrtParser.parse(text)
        assertEquals(2, cues.size)
        assertEquals(Micros.ofSeconds(1.0), cues[0].start)
        assertEquals(Micros.ofSeconds(3.5), cues[0].end)
        assertEquals("First line", cues[0].text)
        assertEquals(Micros.ofMillis(4_250), cues[1].start)
        assertEquals("Second line", cues[1].text)
    }

    @Test
    fun handles_bom_crlf_and_dot_milliseconds() {
        val text = "\uFEFF1\r\n00:00:00.250 --> 00:00:01.000\r\nHello\r\n"
        val cue = SrtParser.parse(text).single()
        assertEquals(Micros.ofMillis(250), cue.start)
        assertEquals(Micros.ofSeconds(1.0), cue.end)
        assertEquals("Hello", cue.text)
    }

    @Test
    fun preserves_multiline_text() {
        val text = """
            1
            00:00:00,000 --> 00:00:02,000
            First
            Second
        """.trimIndent()
        assertEquals("First\nSecond", SrtParser.parse(text).single().text)
    }

    @Test
    fun skips_malformed_blocks() {
        val text = """
            nope

            2
            00:00:01,000 --> 00:00:00,500
            backwards

            3
            00:00:02,000 --> 00:00:03,000
            valid
        """.trimIndent()

        val cues = SrtParser.parse(text)
        assertEquals(1, cues.size)
        assertEquals("valid", cues[0].text)
    }

    @Test
    fun returns_empty_for_garbage() {
        assertTrue(SrtParser.parse("not an srt at all").isEmpty())
    }

    @Test
    fun output_is_sorted_by_start() {
        val text = """
            1
            00:00:05,000 --> 00:00:06,000
            later

            2
            00:00:01,000 --> 00:00:02,000
            earlier
        """.trimIndent()
        val cues = SrtParser.parse(text)
        assertEquals(listOf("earlier", "later"), cues.map { it.text })
    }
}

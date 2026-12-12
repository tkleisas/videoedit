package com.tkleisas.videoedit.domain

import java.util.UUID

/**
 * Small, dependency-free SRT parser. Malformed blocks are skipped rather than
 * failing the whole import; callers can report the valid cue count.
 */
object SrtParser {

    private data class Block(val startUs: Long, val endUs: Long, val text: String)

    private val timingLine = Regex(
        """^\s*(\d{1,3}):(\d{2}):(\d{2})[,.](\d{1,3})\s*-->\s*(\d{1,3}):(\d{2}):(\d{2})[,.](\d{1,3}).*$""",
    )

    fun parse(text: String, style: SubtitleStyle = SubtitleStyle()): List<SubtitleCue> {
        val normalized = text
            .removePrefix("\uFEFF")
            .replace("\r\n", "\n")
            .replace('\r', '\n')
        val cues = mutableListOf<SubtitleCue>()

        for (rawBlock in normalized.split(Regex("\n\\s*\n"))) {
            val lines = rawBlock.lines().dropWhile { it.isBlank() }
            if (lines.isEmpty()) continue

            val timingIndex = lines.indexOfFirst { timingLine.matches(it) }
            if (timingIndex < 0) continue

            val match = timingLine.matchEntire(lines[timingIndex].trim()) ?: continue
            val startUs = toMicros(match, 1)
            val endUs = toMicros(match, 5)
            if (startUs < 0 || endUs <= startUs) continue

            val textLines = lines.drop(timingIndex + 1).dropLastWhile { it.isBlank() }
            val cueText = textLines.joinToString("\n").trim()
            if (cueText.isBlank()) continue

            cues += SubtitleCue(
                id = UUID.randomUUID().toString(),
                start = Micros(startUs),
                end = Micros(endUs),
                text = cueText,
                style = style,
            )
        }

        return cues.sortedBy { it.start.value }
    }

    private fun toMicros(match: MatchResult, firstGroup: Int): Long {
        val hours = match.groupValues[firstGroup].toLongOrNull() ?: return -1L
        val minutes = match.groupValues[firstGroup + 1].toLongOrNull() ?: return -1L
        val seconds = match.groupValues[firstGroup + 2].toLongOrNull() ?: return -1L
        val millisRaw = match.groupValues[firstGroup + 3]
        val millis = millisRaw.padEnd(3, '0').take(3).toLongOrNull() ?: return -1L
        if (hours > 999 || minutes > 59 || seconds > 59) return -1L
        return ((hours * 60 + minutes) * 60 + seconds) * 1_000_000L + millis * 1_000L
    }
}

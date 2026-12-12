package com.tkleisas.videoedit.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/**
 * Seeded property tests for the razor/trim invariants. No external property
 * framework: deterministic seeds, explicit invariants, fast on CI.
 */
class TimelinePropertyTest {

    private val media = MediaRef(
        uri = "content://demo/property",
        displayName = "property.mp4",
        duration = Micros.ofSeconds(60.0),
        width = 1920,
        height = 1080,
    )

    private fun project(): Project {
        val base = Project.empty("property")
        val video = base.firstTrack(TrackKind.VIDEO)!!
        val clip = Clip(
            id = "clip",
            media = media,
            sourceIn = Micros.ZERO,
            sourceOut = Micros.ofSeconds(10.0),
            start = Micros.ZERO,
        )
        return base.withTrack(video.copy(clips = listOf(clip)))
    }

    @Test
    fun every_split_preserves_duration_contiguity_and_source_mapping() {
        val random = Random(0xC0FFEE)
        repeat(250) {
            val base = project()
            val trackId = base.firstTrack(TrackKind.VIDEO)!!.id
            val at = Micros(random.nextLong(1L, 9_999_999L))
            val split = base.splitClip(trackId, "clip", at, "left", "right")
            val clips = split.firstTrack(TrackKind.VIDEO)!!.clips

            assertEquals(2, clips.size)
            val left = clips[0]
            val right = clips[1]
            assertEquals(10_000_000L, left.duration.value + right.duration.value)
            assertEquals(left.end, right.start)
            assertEquals(left.sourceOut, right.sourceIn)
            assertEquals(base.duration(), split.duration())
            assertTrue(left.sourceIn < left.sourceOut)
            assertTrue(right.sourceIn < right.sourceOut)
        }
    }

    @Test
    fun every_trim_is_within_source_and_timeline_bounds() {
        val random = Random(0xBEEF)
        repeat(250) {
            val base = project()
            val trackId = base.firstTrack(TrackKind.VIDEO)!!.id
            val end = Micros(random.nextLong(1L, 20_000_000L))
            val trimmed = base.trimClipOut(trackId, "clip", end)
            val clip = trimmed.firstTrack(TrackKind.VIDEO)!!.clips.single()

            assertTrue(clip.sourceOut > clip.sourceIn)
            assertTrue(clip.sourceOut <= media.duration)
            assertEquals(clip.end, clip.start + Micros(clip.end.value - clip.start.value))
            assertEquals(clip.start, Micros.ZERO)
            // Trim can use material beyond the original out point, up to the
            // full media duration.
            assertTrue(clip.end <= media.duration)
            assertTrue(clip.end >= Micros(base.fps.frameDurationMicros))
        }
    }
}

package com.tkleisas.videoedit.media

import com.tkleisas.videoedit.domain.HdrKind
import com.tkleisas.videoedit.domain.Micros
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MediaRefMapperTest {

    private fun imported(
        durationUs: Long = 4_500_000L,
        rotation: Int = 90,
        fps: Double? = 29.97,
        name: String = "clip.mp4",
        width: Int = 1920,
        height: Int = 1080,
        hasAudio: Boolean = true,
        isHdr: Boolean = false,
        hdrKind: HdrKind = HdrKind.SDR,
    ) = ImportedMedia(
        uri = "content://media/1",
        displayName = name,
        durationUs = durationUs,
        width = width,
        height = height,
        rotationDegrees = rotation,
        frameRate = fps,
        hasAudio = hasAudio,
        isHdr = isHdr,
        hdrKind = hdrKind,
    )

    @Test
    fun maps_metadata_to_media_ref() {
        val ref = MediaRefMapper.toMediaRef(imported())!!
        assertEquals("content://media/1", ref.uri)
        assertEquals("clip.mp4", ref.displayName)
        assertEquals(Micros(4_500_000L), ref.duration)
        assertEquals(1920, ref.width)
        assertEquals(1080, ref.height)
        assertEquals(90, ref.rotationDegrees)
        assertEquals(29_970, ref.fps!!.num)
        assertEquals(1_000, ref.fps!!.den)
        assertEquals(true, ref.hasAudio)
    }

    @Test
    fun zero_or_negative_duration_is_rejected() {
        assertNull(MediaRefMapper.toMediaRef(imported(durationUs = 0L)))
        assertNull(MediaRefMapper.toMediaRef(imported(durationUs = -1L)))
    }

    @Test
    fun rotation_is_wrapped_and_snapped_to_right_angles() {
        assertEquals(0, MediaRefMapper.normalizeRotation(0))
        assertEquals(90, MediaRefMapper.normalizeRotation(89))
        assertEquals(90, MediaRefMapper.normalizeRotation(450))
        assertEquals(270, MediaRefMapper.normalizeRotation(-90))
        assertEquals(180, MediaRefMapper.normalizeRotation(179))
        assertEquals(0, MediaRefMapper.normalizeRotation(360))
    }

    @Test
    fun invalid_frame_rate_is_dropped() {
        assertNull(MediaRefMapper.toMediaRef(imported(fps = 0.0))!!.fps)
        assertNull(MediaRefMapper.toMediaRef(imported(fps = Double.NaN))!!.fps)
        assertNull(MediaRefMapper.toMediaRef(imported(fps = null))!!.fps)
    }

    @Test
    fun blank_name_and_negative_dimensions_are_normalised() {
        val ref = MediaRefMapper.toMediaRef(
            imported(name = "  ", width = -1, height = -2),
        )!!
        assertEquals("Imported clip", ref.displayName)
        assertEquals(0, ref.width)
        assertEquals(0, ref.height)
    }

    @Test
    fun no_audio_is_preserved() {
        val ref = MediaRefMapper.toMediaRef(imported(hasAudio = false))!!
        assertEquals(false, ref.hasAudio)
    }

    @Test
    fun hdr_flag_is_preserved() {
        val ref = MediaRefMapper.toMediaRef(imported(isHdr = true))!!
        assertEquals(true, ref.isHdr)
        assertEquals(HdrKind.PQ, ref.effectiveHdrKind)
    }

    @Test
    fun hdr_kind_is_preserved() {
        val ref = MediaRefMapper.toMediaRef(
            imported(isHdr = true, hdrKind = HdrKind.HLG),
        )!!
        assertEquals(HdrKind.HLG, ref.hdrKind)
        assertEquals(HdrKind.HLG, ref.effectiveHdrKind)
    }
}

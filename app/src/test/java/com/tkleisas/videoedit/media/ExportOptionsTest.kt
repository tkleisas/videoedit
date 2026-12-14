package com.tkleisas.videoedit.media

import com.tkleisas.videoedit.domain.CanvasSpec
import com.tkleisas.videoedit.domain.Fps
import com.tkleisas.videoedit.domain.Project
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExportOptionsTest {

    private fun project(canvas: CanvasSpec): Project =
        Project.empty("export").copy(canvas = canvas)

    @Test
    fun landscape_1080_keeps_sixteen_nine() {
        val options = ExportOptions.forProject(
            project(CanvasSpec.Landscape1080p),
            shortSide = 1080,
            codec = ExportCodec.H264,
        )
        assertEquals(1920, options.width)
        assertEquals(1080, options.height)
    }

    @Test
    fun landscape_720_keeps_sixteen_nine() {
        val options = ExportOptions.forProject(
            project(CanvasSpec.Landscape1080p),
            shortSide = 720,
            codec = ExportCodec.H264,
        )
        assertEquals(1280, options.width)
        assertEquals(720, options.height)
    }

    @Test
    fun portrait_720_uses_short_side_as_width() {
        val options = ExportOptions.forProject(
            project(CanvasSpec.Portrait1080p),
            shortSide = 720,
            codec = ExportCodec.HEVC,
        )
        assertEquals(720, options.width)
        assertEquals(1280, options.height)
    }

    @Test
    fun portrait_preset_swaps_dimensions() {
        val options = ExportOptions.forProject(
            project(CanvasSpec.Landscape1080p),
            shortSide = 1080,
            codec = ExportCodec.H264,
            exportAspect = ExportAspect.PORTRAIT,
        )
        assertEquals(1080, options.width)
        assertEquals(1920, options.height)
    }

    @Test
    fun four_five_preset() {
        val options = ExportOptions.forProject(
            project(CanvasSpec.Landscape1080p),
            shortSide = 1080,
            codec = ExportCodec.H264,
            exportAspect = ExportAspect.PORTRAIT_4_5,
        )
        assertEquals(1080, options.width)
        assertEquals(1350, options.height)
    }

    @Test
    fun webm_uses_vp8_and_audio() {
        val options = ExportOptions.forProject(
            project(CanvasSpec.Landscape1080p),
            shortSide = 720,
            codec = ExportCodec.HEVC,
            format = ExportFormat.WEBM,
        )
        assertEquals("video/x-vnd.on2.vp8", options.videoMime)
        assertEquals("webm", options.format.extension)
        assertTrue(options.hasAudio)
    }

    @Test
    fun mp4_keeps_the_selected_codec_and_audio() {
        val options = ExportOptions.forProject(
            project(CanvasSpec.Landscape1080p),
            shortSide = 720,
            codec = ExportCodec.HEVC,
        )
        assertEquals("video/hevc", options.videoMime)
        assertTrue(options.hasAudio)
    }

    @Test
    fun frame_rate_override_is_preserved() {
        val options = ExportOptions.forProject(
            project(CanvasSpec.Landscape1080p),
            shortSide = 720,
            codec = ExportCodec.H264,
            fps = Fps(24, 1),
        )
        val fps = options.fps!!
        assertEquals(24, fps.num)
        assertEquals(1, fps.den)
    }

    @Test
    fun gif_caps_the_short_side_at_480() {
        val options = ExportOptions.forProject(
            project(CanvasSpec.Landscape1080p),
            shortSide = 1080,
            codec = ExportCodec.H264,
            format = ExportFormat.GIF,
        )
        assertEquals(854, options.width)
        assertEquals(480, options.height)
        assertEquals("gif", options.format.extension)
        assertFalse(options.hasAudio)
    }

    @Test
    fun square_stays_square() {
        val options = ExportOptions.forProject(
            project(CanvasSpec.Square1080),
            shortSide = 720,
            codec = ExportCodec.H264,
        )
        assertEquals(720, options.width)
        assertEquals(720, options.height)
    }
}

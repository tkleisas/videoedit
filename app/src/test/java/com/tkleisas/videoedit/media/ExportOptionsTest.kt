package com.tkleisas.videoedit.media

import com.tkleisas.videoedit.domain.CanvasSpec
import com.tkleisas.videoedit.domain.Project
import org.junit.Assert.assertEquals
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

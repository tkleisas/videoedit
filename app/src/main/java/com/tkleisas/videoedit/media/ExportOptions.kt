package com.tkleisas.videoedit.media

import com.tkleisas.videoedit.domain.Project
import kotlin.math.roundToInt

enum class ExportCodec(val mimeType: String, val label: String) {
    H264("video/avc", "H.264"),
    HEVC("video/hevc", "HEVC"),
}

/** Output dimensions and codec; project canvas aspect is preserved. */
data class ExportOptions(
    val width: Int,
    val height: Int,
    val codec: ExportCodec,
) {
    companion object {
        fun forProject(project: Project, shortSide: Int, codec: ExportCodec): ExportOptions {
            val aspect = project.canvas.aspectRatio
            val even = { value: Int -> (value and 1.inv()).coerceAtLeast(2) }
            val width: Int
            val height: Int
            if (aspect >= 1f) {
                height = even(shortSide)
                width = even((shortSide * aspect).roundToInt())
            } else {
                width = even(shortSide)
                height = even((shortSide / aspect).roundToInt())
            }
            return ExportOptions(width, height, codec)
        }
    }
}

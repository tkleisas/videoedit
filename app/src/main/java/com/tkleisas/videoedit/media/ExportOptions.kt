package com.tkleisas.videoedit.media

import com.tkleisas.videoedit.domain.Fps
import com.tkleisas.videoedit.domain.Project
import kotlin.math.roundToInt

enum class ExportCodec(val mimeType: String, val label: String) {
    H264("video/avc", "H.264"),
    HEVC("video/hevc", "HEVC"),
}

enum class ExportFormat(
    val label: String,
    val extension: String,
    val videoMime: String,
    val hasAudio: Boolean,
) {
    MP4("MP4", "mp4", "", true),
    WEBM("WEBM", "webm", "video/x-vnd.on2.vp8", true),
    GIF("GIF", "gif", "", false),
}

enum class ExportAspect(val label: String, val ratio: Float?) {
    PROJECT("PROJECT", null),
    LANDSCAPE("16:9", 16f / 9f),
    PORTRAIT("9:16", 9f / 16f),
    SQUARE("1:1", 1f),
    PORTRAIT_4_5("4:5", 4f / 5f),
}

/** Output dimensions and codec; aspect defaults to the project canvas. */
data class ExportOptions(
    val width: Int,
    val height: Int,
    val codec: ExportCodec,
    val format: ExportFormat = ExportFormat.MP4,
    /** Null keeps the project/timeline fps. */
    val fps: Fps? = null,
) {
    /** MP4 follows the codec picker; WebM uses VP8 + Opus. */
    val videoMime: String
        get() = if (format == ExportFormat.WEBM) format.videoMime else codec.mimeType

    val hasAudio: Boolean get() = format.hasAudio

    companion object {
        fun forProject(
            project: Project,
            shortSide: Int,
            codec: ExportCodec,
            exportAspect: ExportAspect = ExportAspect.PROJECT,
            format: ExportFormat = ExportFormat.MP4,
            fps: Fps? = null,
        ): ExportOptions {
            val aspect = exportAspect.ratio ?: project.canvas.aspectRatio
            val targetShortSide = if (format == ExportFormat.GIF) {
                shortSide.coerceAtMost(480)
            } else {
                shortSide
            }
            val even = { value: Int -> (((value + 1) / 2) * 2).coerceAtLeast(2) }
            val width: Int
            val height: Int
            if (aspect >= 1f) {
                height = even(targetShortSide)
                width = even((targetShortSide * aspect).roundToInt())
            } else {
                width = even(targetShortSide)
                height = even((targetShortSide / aspect).roundToInt())
            }
            return ExportOptions(width, height, codec, format, fps)
        }
    }
}

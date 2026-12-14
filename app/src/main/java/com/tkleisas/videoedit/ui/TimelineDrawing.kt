package com.tkleisas.videoedit.ui

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tkleisas.videoedit.domain.Clip
import java.util.Locale
import kotlin.math.abs
import kotlin.math.sin

internal val ClipPalette = listOf(
    Color(0xFF2A6F6A),
    Color(0xFF6D5A2B),
    Color(0xFF2B4D6D),
    Color(0xFF5A3A6D),
)

internal typealias TimelineText = (String, Float, Float, Color, Float, Boolean) -> Unit

internal fun DrawScope.drawVideoClip(
    clip: Clip,
    index: Int,
    selected: Boolean,
    top: Float,
    height: Float,
    window: TimelineWindow,
    contentLeft: Float,
    contentWidth: Float,
    colors: ColorScheme,
    drawText: TimelineText,
    thumbnail: ImageBitmap? = null,
) {
    if (clip.end.value <= window.startUs || clip.start.value >= window.endUs) return

    val x1 = contentLeft + window.fractionFor(clip.start.value) * contentWidth
    val x2 = contentLeft + window.fractionFor(clip.end.value) * contentWidth
    val width = (x2 - x1).coerceAtLeast(2.dp.toPx())
    val palette = ClipPalette[index % ClipPalette.size]

    drawRoundRect(
        color = palette.copy(alpha = 0.72f),
        topLeft = Offset(x1, top + 3.dp.toPx()),
        size = Size(width, height - 6.dp.toPx()),
        cornerRadius = CornerRadius(4.dp.toPx()),
    )
    drawRoundRect(
        color = if (selected) colors.primary else palette.copy(alpha = 0.95f),
        topLeft = Offset(x1, top + 3.dp.toPx()),
        size = Size(width, height - 6.dp.toPx()),
        cornerRadius = CornerRadius(4.dp.toPx()),
        style = Stroke(if (selected) 2.dp.toPx() else 1.dp.toPx()),
    )

    if (selected) {
        val gripWidth = 3.dp.toPx()
        val gripTop = top + 9.dp.toPx()
        val gripHeight = (height - 18.dp.toPx()).coerceAtLeast(4.dp.toPx())
        drawRoundRect(
            color = colors.primary,
            topLeft = Offset(x1 + 2.dp.toPx(), gripTop),
            size = Size(gripWidth, gripHeight),
            cornerRadius = CornerRadius(2.dp.toPx()),
        )
        drawRoundRect(
            color = colors.primary,
            topLeft = Offset(x2 - gripWidth - 2.dp.toPx(), gripTop),
            size = Size(gripWidth, gripHeight),
            cornerRadius = CornerRadius(2.dp.toPx()),
        )
    }

    var textRight = x2 - 3.dp.toPx()
    if (thumbnail != null && thumbnail.height > 0 && width > 48.dp.toPx()) {
        val thumbHeight = (height - 6.dp.toPx()).coerceAtLeast(1f)
        val thumbWidth = minOf(
            thumbHeight * thumbnail.width / thumbnail.height,
            width * 0.35f,
        )
        if (thumbWidth >= 28.dp.toPx()) {
            val thumbX = x2 - thumbWidth - 3.dp.toPx()
            textRight = minOf(textRight, thumbX - 4.dp.toPx())
            clipRect(
                left = x1 + 2.dp.toPx(),
                top = top + 3.dp.toPx(),
                right = x2 - 2.dp.toPx(),
                bottom = top + height - 3.dp.toPx(),
            ) {
                drawImage(
                    image = thumbnail,
                    dstOffset = IntOffset(
                        thumbX.toInt(),
                        (top + 3.dp.toPx()).toInt(),
                    ),
                    dstSize = IntSize(
                        thumbWidth.toInt().coerceAtLeast(1),
                        thumbHeight.toInt().coerceAtLeast(1),
                    ),
                )
            }
        }
    }

    if (width > 30.dp.toPx()) {
        clipRect(x1 + 5.dp.toPx(), top, textRight, top + height) {
            drawText(
                clip.media.displayName,
                x1 + 7.dp.toPx(),
                top + 17.dp.toPx(),
                Color(0xFFF1F7FA),
                10.sp.toPx(),
                true,
            )
            val duration = clip.duration.value.let {
                "${it / 1_000_000}.${(it / 100_000) % 10}s"
            }
            drawText(
                if (clip.media.isHdr) "$duration · HDR" else duration,
                x1 + 7.dp.toPx(),
                top + 31.dp.toPx(),
                Color.White.copy(alpha = 0.68f),
                8.sp.toPx(),
                false,
            )
        }
    }
}

internal fun DrawScope.drawAudioClip(
    clip: Clip,
    top: Float,
    height: Float,
    window: TimelineWindow,
    contentLeft: Float,
    contentWidth: Float,
    accent: Color,
    drawText: TimelineText,
) {
    if (clip.end.value <= window.startUs || clip.start.value >= window.endUs) return

    val x1 = contentLeft + window.fractionFor(clip.start.value) * contentWidth
    val x2 = contentLeft + window.fractionFor(clip.end.value) * contentWidth
    val width = (x2 - x1).coerceAtLeast(2.dp.toPx())

    drawRoundRect(
        color = accent.copy(alpha = 0.20f),
        topLeft = Offset(x1, top + 3.dp.toPx()),
        size = Size(width, height - 6.dp.toPx()),
        cornerRadius = CornerRadius(4.dp.toPx()),
    )
    drawRoundRect(
        color = accent.copy(alpha = 0.65f),
        topLeft = Offset(x1, top + 3.dp.toPx()),
        size = Size(width, height - 6.dp.toPx()),
        cornerRadius = CornerRadius(4.dp.toPx()),
        style = Stroke(1.dp.toPx()),
    )

    val centerY = top + height / 2f
    var x = x1 + 4.dp.toPx()
    var i = 0
    while (x < x2 - 2.dp.toPx()) {
        val amplitude = (height * 0.30f) *
            (0.25f + 0.75f * abs(sin(i * 0.61f + clip.start.value * 0.00001f)))
        drawLine(
            color = accent.copy(alpha = 0.55f),
            start = Offset(x, centerY - amplitude),
            end = Offset(x, centerY + amplitude),
            strokeWidth = 1.dp.toPx(),
        )
        x += 3.dp.toPx()
        i++
    }

    if (width > 40.dp.toPx()) {
        clipRect(x1 + 5.dp.toPx(), top, x2 - 3.dp.toPx(), top + height) {
            drawText(
                clip.media.displayName,
                x1 + 7.dp.toPx(),
                top + 13.dp.toPx(),
                Color.White,
                9.sp.toPx(),
                true,
            )
            drawCircle(
                accent,
                2.dp.toPx(),
                Offset(x1 + 4.dp.toPx(), top + 10.dp.toPx()),
            )
        }
    }
}

internal fun rulerStep(visibleUs: Long): Long {
    val steps = listOf(
        500_000L,
        1_000_000L,
        2_000_000L,
        5_000_000L,
        10_000_000L,
        30_000_000L,
        60_000_000L,
    )
    return steps.firstOrNull { visibleUs / it <= 8 } ?: 60_000_000L
}

internal fun rulerLabel(us: Long, stepUs: Long): String {
    val totalSeconds = us / 1_000_000L
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    return if (stepUs < 1_000_000L) {
        String.format(Locale.US, "%d:%02d.%d", minutes, seconds, (us % 1_000_000L) / 100_000L)
    } else {
        String.format(Locale.US, "%d:%02d", minutes, seconds)
    }
}

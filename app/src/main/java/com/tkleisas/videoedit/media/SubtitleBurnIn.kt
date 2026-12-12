package com.tkleisas.videoedit.media

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import com.tkleisas.videoedit.domain.SubtitleCue
import kotlin.math.max
import kotlin.math.min

/**
 * Rasterizes one cue at the project canvas size. The export engine uploads this
 * as a GL texture and composites it over the frame. Keeping this in Kotlin
 * avoids a font/text stack in the native renderer for the MVP.
 */
object SubtitleBurnIn {

    fun render(cue: SubtitleCue, width: Int, height: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val style = cue.style
        val baseSize = min(width, height) * 0.045f
        val textSize = baseSize * (style.fontSizeSp / 28f).coerceIn(0.5f, 2.5f)
        val lineHeight = textSize * 1.22f
        val lines = cue.text.split('\n')
        val marginBottom = height * 0.075f
        val centerX = width / 2f
        val lastBaseline = height - marginBottom
        val firstBaseline = lastBaseline - (lines.size - 1) * lineHeight

        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(style.fontFamily, Typeface.NORMAL)
            this.textSize = textSize
            textAlign = Paint.Align.CENTER
            color = style.colorArgb.toInt()
        }
        val stroke = Paint(fill).apply {
            this.style = Paint.Style.STROKE
            strokeWidth = max(1f, textSize * 0.07f)
            strokeJoin = Paint.Join.ROUND
            color = style.outlineColorArgb.toInt()
        }

        if ((style.backgroundColorArgb ushr 24) != 0L) {
            val background = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = style.backgroundColorArgb.toInt()
            }
            var widest = 0f
            lines.forEach { widest = max(widest, fill.measureText(it)) }
            val padding = textSize * 0.5f
            val top = firstBaseline - textSize
            val bottom = lastBaseline + textSize * 0.25f
            canvas.drawRoundRect(
                RectF(
                    centerX - widest / 2f - padding,
                    top,
                    centerX + widest / 2f + padding,
                    bottom,
                ),
                textSize * 0.25f,
                textSize * 0.25f,
                background,
            )
        }

        lines.forEachIndexed { index, line ->
            val baseline = firstBaseline + index * lineHeight
            canvas.drawText(line, centerX, baseline, stroke)
            canvas.drawText(line, centerX, baseline, fill)
        }
        return bitmap
    }
}

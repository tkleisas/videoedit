package com.tkleisas.videoedit.ui

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tkleisas.videoedit.domain.Track
import com.tkleisas.videoedit.domain.TrackKind
import java.util.Locale

private val GutterWidth = 56.dp

/**
 * Timeline canvas. Rendering is split into small draw helpers; hit-testing and
 * window math are pure so they can be tested without Compose. Drag/trim
 * gestures are intentionally next: tap selects a clip and seeks.
 */
@Composable
fun TimelinePanel(
    state: EditorState,
    onOpenSubtitles: () -> Unit,
    onOpenTransform: () -> Unit,
    onOpenTransition: () -> Unit,
    thumbnails: Map<String, ImageBitmap> = emptyMap(),
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val window = TimelineWindowMath.compute(
        totalUs = state.durationUs,
        zoom = state.zoom,
        playheadUs = state.playheadUs,
    )

    val windowState = rememberUpdatedState(window)
    val gutterPx = with(density) { GutterWidth.toPx() }
    val padPx = with(density) { 8.dp.toPx() }
    val trimHandlePx = with(density) { 18.dp.toPx() }
    val transformState = rememberTransformableState { zoomChange, _, _ ->
        state.changeZoom(state.zoom * zoomChange)
    }

    val paint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            isSubpixelText = true
            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        }
    }
    val normalTypeface = remember { Typeface.create("sans-serif", Typeface.NORMAL) }
    val boldTypeface = remember { Typeface.create("sans-serif-medium", Typeface.BOLD) }

    Column(modifier.background(colors.surface)) {
        TimelineHeader(state, colors, onOpenSubtitles, onOpenTransform, onOpenTransition)
        Box(Modifier.fillMaxWidth().height(1.dp).background(colors.outline.copy(alpha = 0.4f)))
        Canvas(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .transformable(transformState)
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val sizePx = size
                        val contentWidth = (sizePx.width - gutterPx - padPx).coerceAtLeast(1f)
                        val dragWindow = windowState.value
                        val inGutter = down.position.x < gutterPx
                        val overlayTrack = state.overlayTrack
                        val lanes = timelineLanes(
                            heightPx = sizePx.height.toFloat(),
                            rulerPx = with(density) { 26.dp.toPx() },
                            gapPx = with(density) { 4.dp.toPx() },
                            padPx = padPx,
                            hasOverlay = overlayTrack != null,
                        )
                        val track = when {
                            down.position.y in lanes.videoTop..lanes.videoBottom ->
                                state.videoTrack

                            overlayTrack != null &&
                                down.position.y in lanes.overlayTop..lanes.overlayBottom ->
                                overlayTrack

                            else -> null
                        }
                        val hit = if (!inGutter && track != null) {
                            TimelineGeometry.hitTest(
                                clips = track.clips,
                                window = dragWindow,
                                contentLeft = gutterPx,
                                contentWidth = contentWidth,
                                x = down.position.x,
                                handleWidthPx = trimHandlePx,
                            )
                        } else {
                            TimelineHit(null, TimelinePart.NONE)
                        }
                        val trimPart = hit.part.takeIf {
                            it == TimelinePart.TRIM_IN || it == TimelinePart.TRIM_OUT
                        }

                        fun timeAt(x: Float): Long {
                            val fraction = ((x - gutterPx) / contentWidth).coerceIn(0f, 1f)
                            return dragWindow.timeAt(fraction)
                        }

                        if (hit.clip != null && track != null) {
                            state.selectClip(track.id, hit.clip.id)
                        }

                        var dragStarted = false
                        var trimGesture = false
                        var completed = false
                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) {
                                    completed = true
                                    break
                                }

                                val moved = kotlin.math.abs(change.position.x - down.position.x)
                                if (!dragStarted && moved > viewConfiguration.touchSlop) {
                                    dragStarted = true
                                    state.pausePlayback()
                                    if (trimPart != null) {
                                        state.beginTrimGesture()
                                        trimGesture = true
                                    }
                                }

                                if (dragStarted && !inGutter) {
                                    val timeUs = timeAt(change.position.x)
                                    when (trimPart) {
                                        TimelinePart.TRIM_IN -> state.updateTrimIn(timeUs)
                                        TimelinePart.TRIM_OUT -> state.updateTrimOut(timeUs)
                                        else -> state.seekTo(timeUs)
                                    }
                                    change.consume()
                                }
                            }
                        } finally {
                            if (trimGesture) {
                                if (completed) state.endTrimGesture() else state.cancelTrimGesture()
                            }
                            if (!dragStarted && completed && !inGutter) {
                                if (hit.clip != null && track != null) {
                                    state.selectClip(track.id, hit.clip.id)
                                } else {
                                    state.clearSelection()
                                }
                                state.seekTo(timeAt(down.position.x))
                            }
                        }
                    }
                },
        ) {
            val gutter = GutterWidth.toPx()
            val pad = 8.dp.toPx()
            val rulerHeight = 26.dp.toPx()
            val contentLeft = gutter
            val contentWidth = (size.width - gutter - pad).coerceAtLeast(1f)

            // Ruler.
            drawRect(
                color = colors.surfaceVariant.copy(alpha = 0.35f),
                size = Size(size.width, rulerHeight),
            )

            val rowGap = 4.dp.toPx()
            val overlayTrack = state.project.tracks
                .filter { it.kind == TrackKind.VIDEO }
                .getOrNull(1)
            val lanes = timelineLanes(
                heightPx = size.height,
                rulerPx = rulerHeight,
                gapPx = rowGap,
                padPx = 8.dp.toPx(),
                hasOverlay = overlayTrack != null,
            )

            fun drawText(
                text: String,
                x: Float,
                y: Float,
                color: Color,
                textSizePx: Float,
                bold: Boolean = false,
            ) {
                paint.color = color.toArgb()
                paint.textSize = textSizePx
                paint.typeface = if (bold) boldTypeface else normalTypeface
                drawContext.canvas.nativeCanvas.drawText(text, x, y, paint)
            }

            fun drawTrack(
                track: Track?,
                top: Float,
                height: Float,
                fallbackName: String,
            ) {
                drawRoundRect(
                    color = colors.surfaceVariant.copy(alpha = 0.38f),
                    topLeft = Offset(0f, top),
                    size = Size(size.width, height),
                    cornerRadius = CornerRadius(6.dp.toPx()),
                )
                drawText(
                    text = track?.name ?: fallbackName,
                    x = 10.dp.toPx(),
                    y = top + height / 2f + 4.dp.toPx(),
                    color = colors.onSurface,
                    textSizePx = 11.sp.toPx(),
                    bold = true,
                )
            }

            val videoTrack = state.project.tracks.firstOrNull { it.kind == TrackKind.VIDEO }
            val audioTrack = state.project.tracks.firstOrNull { it.kind == TrackKind.AUDIO }
            val subtitleTrack = state.project.tracks.firstOrNull { it.kind == TrackKind.SUBTITLE }

            drawTrack(videoTrack, lanes.videoTop, lanes.videoHeight, "V1")
            if (overlayTrack != null) {
                drawTrack(overlayTrack, lanes.overlayTop, lanes.overlayHeight, "V2")
            }
            drawTrack(audioTrack, lanes.audioTop, lanes.audioHeight, "A1")
            drawTrack(subtitleTrack, lanes.subtitleTop, lanes.subtitleHeight, "S1")

            // Clip lanes.
            listOf(
                videoTrack to (lanes.videoTop to lanes.videoHeight),
                overlayTrack to (lanes.overlayTop to lanes.overlayHeight),
            ).forEach { (track, lane) ->
                if (track == null || lane.second <= 0f) return@forEach
                track.clips.forEachIndexed { index, clip ->
                    drawVideoClip(
                        clip = clip,
                        index = index,
                        selected = clip.id == state.selectedClipId,
                        top = lane.first,
                        height = lane.second,
                        window = window,
                        contentLeft = contentLeft,
                        contentWidth = contentWidth,
                        colors = colors,
                        drawText = ::drawText,
                        thumbnail = thumbnails[clip.media.uri],
                    )
                }
            }

            audioTrack?.clips?.forEach { clip ->
                drawAudioClip(
                    clip = clip,
                    top = lanes.audioTop,
                    height = lanes.audioHeight,
                    window = window,
                    contentLeft = contentLeft,
                    contentWidth = contentWidth,
                    accent = colors.primary,
                    drawText = ::drawText,
                )
            }

            // Transition markers at the cut point.
            state.project.transitions.forEach { transition ->
                val to = videoTrack?.clips?.firstOrNull { it.id == transition.toClipId }
                    ?: return@forEach
                val cutUs = to.start.value
                if (cutUs < window.startUs || cutUs > window.endUs) return@forEach
                val markerX = contentLeft + window.fractionFor(cutUs) * contentWidth
                val markerY = lanes.videoTop + 5.dp.toPx()
                val half = 4.dp.toPx()
                val diamond = Path().apply {
                    moveTo(markerX, markerY - half)
                    lineTo(markerX + half, markerY)
                    lineTo(markerX, markerY + half)
                    lineTo(markerX - half, markerY)
                    close()
                }
                drawPath(diamond, colors.secondary)
                drawPath(diamond, colors.surface, style = Stroke(1.dp.toPx()))
            }

            subtitleTrack?.cues?.forEach { cue ->
                if (cue.end.value > window.startUs && cue.start.value < window.endUs) {
                    val x1 = contentLeft + window.fractionFor(cue.start.value) * contentWidth
                    val x2 = contentLeft + window.fractionFor(cue.end.value) * contentWidth
                    val width = (x2 - x1).coerceAtLeast(2.dp.toPx())
                    drawRoundRect(
                        color = colors.secondary.copy(alpha = 0.35f),
                        topLeft = Offset(x1, lanes.subtitleTop + 3.dp.toPx()),
                        size = Size(width, lanes.subtitleHeight - 6.dp.toPx()),
                        cornerRadius = CornerRadius(3.dp.toPx()),
                    )
                    if (width > 24.dp.toPx()) {
                        clipRect(
                            x1 + 4.dp.toPx(),
                            lanes.subtitleTop,
                            x2 - 2.dp.toPx(),
                            lanes.subtitleTop + lanes.subtitleHeight,
                        ) {
                            drawText(
                                text = cue.text,
                                x = x1 + 5.dp.toPx(),
                                y = lanes.subtitleTop + lanes.subtitleHeight / 2f + 3.dp.toPx(),
                                color = colors.onSurface,
                                textSizePx = 9.sp.toPx(),
                            )
                        }
                    }
                }
            }

            // Ruler ticks and grid.
            val stepUs = rulerStep(window.durationUs)
            var tick = ((window.startUs + stepUs - 1L) / stepUs) * stepUs
            while (tick <= window.endUs) {
                val x = contentLeft + window.fractionFor(tick) * contentWidth
                drawLine(
                    color = colors.outline.copy(alpha = 0.22f),
                    start = Offset(x, rulerHeight),
                    end = Offset(x, size.height),
                    strokeWidth = 1.dp.toPx(),
                )
                drawLine(
                    color = colors.outline.copy(alpha = 0.9f),
                    start = Offset(x, rulerHeight - 6.dp.toPx()),
                    end = Offset(x, rulerHeight),
                    strokeWidth = 1.dp.toPx(),
                )
                drawText(
                    text = rulerLabel(tick, stepUs),
                    x = x + 3.dp.toPx(),
                    y = 13.dp.toPx(),
                    color = colors.onSurfaceVariant,
                    textSizePx = 9.sp.toPx(),
                )
                tick += stepUs
            }

            // Gutter separator.
            drawLine(
                color = colors.outline.copy(alpha = 0.55f),
                start = Offset(gutter, 0f),
                end = Offset(gutter, size.height),
                strokeWidth = 1.dp.toPx(),
            )

            // Playhead.
            val playheadX = contentLeft + window.fractionFor(state.playheadUs) * contentWidth
            drawLine(
                color = colors.primary,
                start = Offset(playheadX, 0f),
                end = Offset(playheadX, size.height),
                strokeWidth = 1.5.dp.toPx(),
            )
            val handle = Path().apply {
                moveTo(playheadX - 5.dp.toPx(), 0f)
                lineTo(playheadX + 5.dp.toPx(), 0f)
                lineTo(playheadX, 8.dp.toPx())
                close()
            }
            drawPath(handle, colors.primary)
        }
    }
}

private data class TimelineLanes(
    val videoTop: Float,
    val videoHeight: Float,
    val overlayTop: Float,
    val overlayHeight: Float,
    val audioTop: Float,
    val audioHeight: Float,
    val subtitleTop: Float,
    val subtitleHeight: Float,
) {
    val videoBottom: Float get() = videoTop + videoHeight
    val overlayBottom: Float get() = overlayTop + overlayHeight
}

/** Lane geometry shared by the canvas and pointer hit testing. */
private fun timelineLanes(
    heightPx: Float,
    rulerPx: Float,
    gapPx: Float,
    padPx: Float,
    hasOverlay: Boolean,
): TimelineLanes {
    val trackTop = rulerPx + gapPx
    val available = (heightPx - trackTop - gapPx * 3 - padPx).coerceAtLeast(1f)
    val videoHeight: Float
    val overlayHeight: Float
    val audioHeight: Float
    val subtitleHeight: Float
    if (hasOverlay) {
        videoHeight = available * 0.30f
        overlayHeight = available * 0.22f
        audioHeight = available * 0.28f
        subtitleHeight = available * 0.16f
    } else {
        videoHeight = available * 0.48f
        overlayHeight = 0f
        audioHeight = available * 0.30f
        subtitleHeight = available * 0.18f
    }
    val overlayTop = trackTop + videoHeight + gapPx
    val audioTop = if (hasOverlay) overlayTop + overlayHeight + gapPx else overlayTop
    val subtitleTop = audioTop + audioHeight + gapPx
    return TimelineLanes(
        videoTop = trackTop,
        videoHeight = videoHeight,
        overlayTop = overlayTop,
        overlayHeight = overlayHeight,
        audioTop = audioTop,
        audioHeight = audioHeight,
        subtitleTop = subtitleTop,
        subtitleHeight = subtitleHeight,
    )
}

@Composable
private fun HeaderAction(
    label: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .height(24.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(
                if (enabled) colors.surfaceVariant.copy(alpha = 0.45f)
                else Color.Transparent,
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (enabled) colors.onSurfaceVariant else colors.outline,
            fontSize = 9.sp,
            fontFamily = FontFamily.Monospace,
            maxLines = 1,
        )
    }
}

@Composable
private fun TimelineHeader(
    state: EditorState,
    colors: androidx.compose.material3.ColorScheme,
    onOpenSubtitles: () -> Unit,
    onOpenTransform: () -> Unit,
    onOpenTransition: () -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val compact = maxWidth < 600.dp
        if (compact) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(34.dp)
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TimelineTitle(colors)
                    Spacer(Modifier.weight(1f))
                    HeaderAction("CC", onClick = onOpenSubtitles)
                    ZoomControls(state)
                    Spacer(Modifier.width(4.dp))
                    HeaderTimecode(state)
                }
                if (state.selectedClipId != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(28.dp)
                            .padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SelectionActions(state, onOpenTransform, onOpenTransition)
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(36.dp)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TimelineTitle(colors)
                Spacer(Modifier.width(10.dp))
                Text(
                    text = "TAP: SEEK / SELECT  ·  DRAG EDGE: TRIM  ·  RING: MODE",
                    color = colors.onSurfaceVariant,
                    fontSize = 9.sp,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (state.selectedClipId != null) {
                    SelectionActions(state, onOpenTransform, onOpenTransition)
                    Spacer(Modifier.width(2.dp))
                }
                HeaderAction("CC", onClick = onOpenSubtitles)
                Spacer(Modifier.width(2.dp))
                ZoomControls(state)
                Spacer(Modifier.width(8.dp))
                HeaderTimecode(state)
            }
        }
    }
}

@Composable
private fun TimelineTitle(colors: androidx.compose.material3.ColorScheme) {
    Text(
        text = "TIMELINE",
        color = colors.primary,
        fontSize = 10.sp,
        letterSpacing = 1.6.sp,
        fontWeight = FontWeight.Bold,
        fontFamily = FontFamily.Monospace,
    )
}

@Composable
private fun SelectionActions(
    state: EditorState,
    onOpenTransform: () -> Unit,
    onOpenTransition: () -> Unit,
) {
    HeaderAction("◀ MOVE") { state.moveSelectedBy(-1) }
    HeaderAction("MOVE ▶") { state.moveSelectedBy(1) }
    HeaderAction("XF", onClick = onOpenTransform)
    HeaderAction("TR", onClick = onOpenTransition)
}

@Composable
private fun ZoomControls(state: EditorState) {
    HeaderAction(
        label = "−",
        enabled = state.zoom > 1f,
        onClick = { state.changeZoom(state.zoom / 1.5f) },
    )
    Text(
        text = String.format(Locale.US, "%.1f×", state.zoom),
        color = EditorAmber,
        fontSize = 10.sp,
        fontFamily = FontFamily.Monospace,
    )
    HeaderAction(
        label = "+",
        enabled = state.zoom < 12f,
        onClick = { state.changeZoom(state.zoom * 1.5f) },
    )
}

@Composable
private fun HeaderTimecode(state: EditorState) {
    Text(
        text = state.project.fps.timecode(state.playheadUs),
        color = MaterialTheme.colorScheme.onSurface,
        fontSize = 11.sp,
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        softWrap = false,
    )
}


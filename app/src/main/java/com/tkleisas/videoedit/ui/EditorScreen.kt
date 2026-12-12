package com.tkleisas.videoedit.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tkleisas.videoedit.engine.PreviewEngine
import kotlinx.coroutines.delay

@Composable
fun EditorScreen(state: EditorState) {
    val engine = remember { PreviewEngine() }
    DisposableEffect(engine) {
        onDispose { engine.release() }
    }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        uri?.let { state.onMediaPicked(it.toString()) }
    }

    LaunchedEffect(state.playheadUs) {
        engine.setPlayheadMicros(state.playheadUs)
    }
    LaunchedEffect(state.durationUs) {
        engine.setDurationMicros(state.durationUs)
    }
    LaunchedEffect(state.playing) {
        engine.setPlaying(state.playing)
    }
    LaunchedEffect(state.project.canvas) {
        engine.setProjectAspect(state.project.canvas.aspectRatio)
    }

    LaunchedEffect(state.playing) {
        if (!state.playing) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (state.playing) {
            withFrameNanos { now ->
                val deltaUs = ((now - last) / 1_000L).coerceIn(0L, 100_000L)
                last = now
                state.advanceBy(deltaUs)
            }
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .safeDrawingPadding(),
    ) {
        val wide = maxWidth >= 600.dp && maxWidth > maxHeight
        val compactControls = !wide || maxHeight < 520.dp

        Column(Modifier.fillMaxSize()) {
            EditorHeader(
                onImport = {
                    picker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly),
                    )
                },
                onExport = state::exportRequested,
            )

            if (wide) {
                WideEditor(
                    state = state,
                    engine = engine,
                    compactControls = compactControls,
                    modifier = Modifier.weight(1f),
                )
            } else {
                PortraitEditor(
                    state = state,
                    engine = engine,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        state.status?.let { message ->
            LaunchedEffect(message) {
                delay(4_000)
                state.clearStatus()
            }
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(8.dp),
                tonalElevation = 4.dp,
            ) {
                Text(
                    text = message,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun WideEditor(
    state: EditorState,
    engine: PreviewEngine,
    compactControls: Boolean,
    modifier: Modifier,
) {
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.weight(0.47f).fillMaxWidth()) {
            PreviewPanel(
                engine = engine,
                project = state.project,
                playheadUs = state.playheadUs,
                playing = state.playing,
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
            ControlPanel(
                state = state,
                compact = compactControls,
                modifier = Modifier.width(300.dp).fillMaxHeight(),
            )
        }
        TimelinePanel(
            state = state,
            modifier = Modifier.weight(0.53f).fillMaxWidth(),
        )
    }
}

@Composable
private fun PortraitEditor(
    state: EditorState,
    engine: PreviewEngine,
    modifier: Modifier,
) {
    Column(modifier.fillMaxWidth()) {
        PreviewPanel(
            engine = engine,
            project = state.project,
            playheadUs = state.playheadUs,
            playing = state.playing,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(state.project.canvas.aspectRatio),
        )
        ControlPanel(
            state = state,
            compact = true,
            modifier = Modifier.fillMaxWidth(),
        )
        TimelinePanel(
            state = state,
            modifier = Modifier.weight(1f).fillMaxWidth(),
        )
    }
}

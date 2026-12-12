package com.tkleisas.videoedit.ui

import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.activity.compose.rememberLauncherForActivityResult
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tkleisas.videoedit.domain.ProjectStore
import com.tkleisas.videoedit.domain.RenderPlanBuilder
import com.tkleisas.videoedit.domain.SrtParser
import com.tkleisas.videoedit.engine.PreviewEngine
import com.tkleisas.videoedit.media.AndroidMediaImporter
import com.tkleisas.videoedit.media.MediaFdOpener
import com.tkleisas.videoedit.media.MediaRefMapper
import com.tkleisas.videoedit.media.VideoExporter
import com.tkleisas.videoedit.media.persistReadPermission
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun EditorScreen(state: EditorState, projectStore: ProjectStore) {
    val engine = remember { PreviewEngine() }
    val context = LocalContext.current
    val importer = remember(context) { AndroidMediaImporter(context) }
    val fdOpener = remember(context) { MediaFdOpener(context) }
    val scope = rememberCoroutineScope()
    var exporting by remember { mutableStateOf(false) }
    var subtitleEditorOpen by remember { mutableStateOf(false) }

    DisposableEffect(engine) {
        onDispose { engine.release() }
    }

    LaunchedEffect(state.project) {
        delay(700)
        val result = withContext(Dispatchers.IO) {
            runCatching { projectStore.save(state.project) }
        }
        result.exceptionOrNull()?.let { error ->
            state.report("Save failed: ${error.message}")
        }
    }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            persistReadPermission(context, uri)
            state.report("Reading media metadata…")
            scope.launch {
                val imported = importer.read(uri)
                val media = imported?.let(MediaRefMapper::toMediaRef)
                if (media == null) {
                    state.report("Could not read that video")
                } else {
                    state.addMedia(media)
                }
            }
        }
    }

    val audioPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            persistReadPermission(context, uri)
            state.report("Reading audio metadata…")
            scope.launch {
                val imported = importer.read(uri)
                val media = imported?.let(MediaRefMapper::toMediaRef)
                if (media == null) {
                    state.report("Could not read that audio file")
                } else {
                    state.addMusic(media)
                }
            }
        }
    }

    val subtitlePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            persistReadPermission(context, uri)
            state.report("Reading subtitles…")
            scope.launch {
                val text = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openInputStream(uri)
                            ?.bufferedReader()
                            ?.use { it.readText() }
                    }.getOrNull()
                }
                if (text.isNullOrBlank()) {
                    state.report("Could not read that subtitle file")
                } else {
                    state.addSubtitles(SrtParser.parse(text))
                }
            }
        }
    }

    val exportPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("video/mp4"),
    ) { destination ->
        if (destination != null && !exporting) {
            exporting = true
            val snapshot = state.project
            scope.launch {
                state.report("Exporting video…")
                val handler = Handler(Looper.getMainLooper())
                val result = withContext(Dispatchers.IO) {
                    VideoExporter(context).export(snapshot, destination) { percent ->
                        handler.post {
                            state.report("Exporting video… $percent%")
                        }
                    }
                }
                exporting = false
                result.fold(
                    onSuccess = {
                        state.report(
                            "Exported ${destination.lastPathSegment ?: "video"} (video only)",
                        )
                    },
                    onFailure = { error ->
                        state.report("Export failed: ${error.message}")
                    },
                )
            }
        }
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

    val renderPlan = RenderPlanBuilder.at(state.project, state.playheadUs)
    val activeVideo = renderPlan.videoLayers.lastOrNull()
    val activeVideoUri = activeVideo?.media?.uri
    val decodedVideoName = activeVideo?.media?.displayName?.takeIf {
        activeVideoUri?.startsWith("content://") == true ||
            activeVideoUri?.startsWith("file://") == true
    }

    LaunchedEffect(activeVideo?.clipId, activeVideo?.media?.uri) {
        val layer = activeVideo
        if (layer == null) {
            engine.clearVideoSource()
            return@LaunchedEffect
        }
        val uri = layer.media.uri
        if (!uri.startsWith("content://") && !uri.startsWith("file://")) {
            engine.clearVideoSource()
            return@LaunchedEffect
        }

        val opened = withContext(Dispatchers.IO + NonCancellable) {
            fdOpener.open(Uri.parse(uri))
        }
        if (opened == null) {
            engine.clearVideoSource()
            state.report("Could not open ${layer.media.displayName}")
            return@LaunchedEffect
        }

        engine.setVideoSource(
            fd = opened.fd,
            offset = opened.offset,
            length = opened.length,
            aspect = layer.media.displayAspectRatio,
            sourceTimeUs = layer.sourceUs,
        )
    }

    LaunchedEffect(activeVideo?.sourceUs) {
        activeVideo?.let { engine.setSourceTimeMicros(it.sourceUs) }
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
                onImportVideo = { picker.launch(arrayOf("video/*")) },
                onImportAudio = { audioPicker.launch(arrayOf("audio/*")) },
                onImportSubtitles = {
                    subtitlePicker.launch(
                        arrayOf("application/x-subrip", "text/plain", "text/*"),
                    )
                },
                onExport = {
                    exportPicker.launch("videoedit-${System.currentTimeMillis()}.mp4")
                },
                enabled = !exporting,
            )

            if (wide) {
                WideEditor(
                    state = state,
                    engine = engine,
                    compactControls = compactControls,
                    videoSourceName = decodedVideoName,
                    subtitles = renderPlan.subtitles,
                    onOpenSubtitles = { subtitleEditorOpen = true },
                    modifier = Modifier.weight(1f),
                )
            } else {
                PortraitEditor(
                    state = state,
                    engine = engine,
                    videoSourceName = decodedVideoName,
                    subtitles = renderPlan.subtitles,
                    onOpenSubtitles = { subtitleEditorOpen = true },
                    modifier = Modifier.weight(1f),
                )
            }
        }

        if (subtitleEditorOpen) {
            SubtitleEditorDialog(
                state = state,
                onDismiss = { subtitleEditorOpen = false },
            )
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
    videoSourceName: String?,
    subtitles: List<com.tkleisas.videoedit.domain.SubtitleLayer>,
    onOpenSubtitles: () -> Unit,
    modifier: Modifier,
) {
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.weight(0.47f).fillMaxWidth()) {
            PreviewPanel(
                engine = engine,
                project = state.project,
                playheadUs = state.playheadUs,
                playing = state.playing,
                videoSourceName = videoSourceName,
                subtitles = subtitles,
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
            onOpenSubtitles = onOpenSubtitles,
            modifier = Modifier.weight(0.53f).fillMaxWidth(),
        )
    }
}

@Composable
private fun PortraitEditor(
    state: EditorState,
    engine: PreviewEngine,
    videoSourceName: String?,
    subtitles: List<com.tkleisas.videoedit.domain.SubtitleLayer>,
    onOpenSubtitles: () -> Unit,
    modifier: Modifier,
) {
    Column(modifier.fillMaxWidth()) {
        PreviewPanel(
            engine = engine,
            project = state.project,
            playheadUs = state.playheadUs,
            playing = state.playing,
            videoSourceName = videoSourceName,
            subtitles = subtitles,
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
            onOpenSubtitles = onOpenSubtitles,
            modifier = Modifier.weight(1f).fillMaxWidth(),
        )
    }
}

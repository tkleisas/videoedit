package com.tkleisas.videoedit.ui

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.tkleisas.videoedit.audio.PreviewAudioEngine
import com.tkleisas.videoedit.audio.PreviewVideoBinder
import com.tkleisas.videoedit.domain.Project
import com.tkleisas.videoedit.domain.ProjectStore
import com.tkleisas.videoedit.domain.ProjectSummary
import com.tkleisas.videoedit.domain.RenderPlanBuilder
import com.tkleisas.videoedit.domain.SrtParser
import com.tkleisas.videoedit.engine.PreviewEngine
import com.tkleisas.videoedit.media.AndroidMediaImporter
import com.tkleisas.videoedit.media.MediaAvailability
import com.tkleisas.videoedit.media.ExportController
import com.tkleisas.videoedit.media.ExportOptions
import com.tkleisas.videoedit.media.ExportService
import com.tkleisas.videoedit.media.MediaRefMapper
import com.tkleisas.videoedit.media.ProxyCache
import com.tkleisas.videoedit.media.ProxyGenerator
import com.tkleisas.videoedit.media.ThumbnailStore
import com.tkleisas.videoedit.media.persistReadPermission
import com.tkleisas.videoedit.settings.EditorSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

@Composable
fun EditorScreen(
    state: EditorState,
    projectStore: ProjectStore,
    settings: EditorSettings,
    onSettingsChange: (EditorSettings) -> Unit,
) {
    val engine = remember { PreviewEngine() }
    val context = LocalContext.current
    val audioEngine = remember { PreviewAudioEngine(context) }
    val videoBinder = remember(context) { PreviewVideoBinder(context) }
    val thumbnailStore = remember(context) { ThumbnailStore(context) }
    var thumbnails by remember { mutableStateOf<Map<String, ImageBitmap>>(emptyMap()) }
    val view = LocalView.current
    val activity = context as? Activity
    val importer = remember(context) { AndroidMediaImporter(context) }
    val scope = rememberCoroutineScope()
    val exportState by ExportController.state.collectAsState()
    val exporting = exportState.running
    var subtitleEditorOpen by remember { mutableStateOf(false) }
    var transformDialogOpen by remember { mutableStateOf(false) }
    var transitionDialogOpen by remember { mutableStateOf(false) }
    var settingsOpen by remember { mutableStateOf(false) }
    var projectsOpen by remember { mutableStateOf(false) }
    var projectSummaries by remember { mutableStateOf<List<ProjectSummary>>(emptyList()) }
    var projectsBusy by remember { mutableStateOf(false) }
    var exportDialogOpen by remember { mutableStateOf(false) }
    var pendingExportOptions by remember { mutableStateOf<ExportOptions?>(null) }

    LaunchedEffect(settings.fullScreen) {
        val window = activity?.window ?: return@LaunchedEffect
        WindowCompat.setDecorFitsSystemWindows(window, !settings.fullScreen)
        val controller = WindowCompat.getInsetsController(window, view)
        if (settings.fullScreen) {
            controller.hide(WindowInsetsCompat.Type.systemBars())
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }
    DisposableEffect(settings.keepScreenOn) {
        view.keepScreenOn = settings.keepScreenOn
        onDispose { view.keepScreenOn = false }
    }

    DisposableEffect(engine, audioEngine, videoBinder) {
        onDispose {
            videoBinder.clear(engine)
            audioEngine.release()
            engine.release()
        }
    }

    suspend fun saveCurrentProject(): Boolean {
        val result = withContext(Dispatchers.IO) {
            runCatching { projectStore.save(state.project) }
        }
        result.exceptionOrNull()?.let { error ->
            state.report("Save failed: ${error.message}")
        }
        return result.isSuccess
    }

    suspend fun refreshProjects() {
        val result = withContext(Dispatchers.IO) {
            runCatching { projectStore.list() }
        }
        result.onSuccess { projectSummaries = it }
            .onFailure { state.report("Could not list projects: ${it.message}") }
    }

    fun runProjectAction(action: suspend () -> Unit) {
        if (projectsBusy) return
        scope.launch {
            projectsBusy = true
            try {
                action()
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                state.report("Project operation failed: ${error.message}")
            } finally {
                refreshProjects()
                projectsBusy = false
            }
        }
    }

    LaunchedEffect(projectsOpen) {
        if (projectsOpen) refreshProjects()
    }

    LaunchedEffect(state.project) {
        delay(700)
        saveCurrentProject()
    }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            ProxyCache.evict(java.io.File(context.cacheDir, "proxies"))
        }
    }

    val thumbnailMedia = state.project.tracks
        .flatMap { it.clips }
        .map { it.media }
        .distinctBy { it.uri }
    LaunchedEffect(thumbnailMedia.map { it.uri }) {
        val loaded = withContext(Dispatchers.IO) {
            thumbnailMedia.mapNotNull { media ->
                val file = thumbnailStore.ensure(media) ?: return@mapNotNull null
                val bitmap = thumbnailStore.load(file) ?: return@mapNotNull null
                media.uri to bitmap.asImageBitmap()
            }.toMap()
        }
        thumbnails = loaded
    }

    LaunchedEffect(exportState.message) {
        val message = exportState.message ?: return@LaunchedEffect
        state.report(message)
        if (!exportState.running) ExportController.clearMessage()
    }

    suspend fun importVideo(uri: Uri, overlay: Boolean) {
        persistReadPermission(context, uri)
        state.report("Reading media metadata…")
        val imported = importer.read(uri)
        val media = imported?.let(MediaRefMapper::toMediaRef)
        if (media == null) {
            state.report("Could not read that video")
            return
        }
        if (overlay) state.addOverlay(media) else state.addMedia(media)

        if (maxOf(media.width, media.height) > 1280) {
            state.report("Generating 720p proxy…")
            ProxyGenerator(context)
                .generate(
                    Uri.parse(media.uri),
                    java.io.File(context.cacheDir, "proxies"),
                )
                .onSuccess { proxy ->
                    state.attachProxy(
                        media.uri,
                        Uri.fromFile(proxy).toString(),
                    )
                    withContext(Dispatchers.IO) {
                        ProxyCache.evict(java.io.File(context.cacheDir, "proxies"))
                    }
                    state.report("720p proxy ready")
                }
                .onFailure { error ->
                    state.report("Proxy failed: ${error.message}")
                }
        }
    }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            scope.launch { importVideo(uri, overlay = false) }
        }
    }

    val overlayPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            scope.launch { importVideo(uri, overlay = true) }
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

    val notificationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { }

    val exportPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("*/*"),
    ) { destination ->
        if (destination != null && !exporting) {
            val options = pendingExportOptions
            pendingExportOptions = null
            ExportController.start(
                context = context,
                project = state.project,
                destination = destination,
                options = options,
            )
        } else if (destination == null) {
            pendingExportOptions = null
            ExportService.stop(context)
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
    val previewLayers = renderPlan.videoLayers.take(2)
    val activeVideoUri = activeVideo?.media?.uri
    val decodedVideoName = activeVideo?.media?.displayName?.takeIf {
        activeVideoUri?.startsWith("content://") == true ||
            activeVideoUri?.startsWith("file://") == true
    }
    val transition = renderPlan.activeTransition
    val layerKeys = previewLayers.map {
        "${it.clipId}|${it.media.proxyUri ?: it.media.uri}"
    } + "transition:${transition?.fromClipId}:${transition?.toClipId}"
    val opacities = if (transition != null && previewLayers.size > 1) {
        when (transition.kind) {
            com.tkleisas.videoedit.domain.TransitionKind.DIP_TO_BLACK,
            com.tkleisas.videoedit.domain.TransitionKind.DIP_TO_WHITE,
            -> if (transition.progress < 0.5f) {
                listOf(1f - 2f * transition.progress, 0f)
            } else {
                listOf(0f, 2f * transition.progress - 1f)
            }

            com.tkleisas.videoedit.domain.TransitionKind.WIPE_LEFT,
            com.tkleisas.videoedit.domain.TransitionKind.WIPE_RIGHT,
            com.tkleisas.videoedit.domain.TransitionKind.SLIDE_LEFT,
            com.tkleisas.videoedit.domain.TransitionKind.SLIDE_RIGHT,
            -> listOf(1f, 1f)

            else -> listOf(1f, transition.progress)
        }
    } else {
        List(previewLayers.size) { 1f }
    }

    LaunchedEffect(layerKeys) {
        withContext(NonCancellable) {
            videoBinder.bind(engine, previewLayers)
        }
    }
    LaunchedEffect(
        previewLayers.map { it.sourceUs },
        previewLayers.map { it.transform },
        previewLayers.map { it.media.effectiveHdrKind },
        opacities,
        transition?.kind,
        transition?.progress,
    ) {
        videoBinder.update(engine, previewLayers, opacities)
        if (transition != null && previewLayers.size > 1) {
            engine.setVideoEffectB(transition.kind.ordinal, transition.progress)
        } else {
            engine.setVideoEffectB(0, 0f)
        }
        engine.setWhiteBackground(
            transition?.kind == com.tkleisas.videoedit.domain.TransitionKind.DIP_TO_WHITE,
        )
    }

    val audioLayerIds = renderPlan.audioLayers.map { it.clipId }
    LaunchedEffect(audioLayerIds, state.playing) {
        audioEngine.sync(
            layers = renderPlan.audioLayers,
            playing = state.playing,
            forceSeek = true,
        )
    }
    LaunchedEffect(state.playheadUs, state.playing) {
        audioEngine.sync(
            layers = renderPlan.audioLayers,
            playing = state.playing,
            forceSeek = !state.playing,
        )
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
                onImportOverlay = { overlayPicker.launch(arrayOf("video/*")) },
                onImportAudio = { audioPicker.launch(arrayOf("audio/*")) },
                onImportSubtitles = {
                    subtitlePicker.launch(
                        arrayOf("application/x-subrip", "text/plain", "text/*"),
                    )
                },
                onExport = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.POST_NOTIFICATIONS,
                        ) != PackageManager.PERMISSION_GRANTED
                    ) {
                        notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                    exportDialogOpen = true
                },
                onOpenSettings = { settingsOpen = true },
                onOpenProjects = { projectsOpen = true },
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
                    onOpenTransform = { transformDialogOpen = true },
                    onOpenTransition = { transitionDialogOpen = true },
                    haptics = settings.haptics,
                    safeAreaGuides = settings.safeAreaGuides,
                    thumbnails = thumbnails,
                    modifier = Modifier.weight(1f),
                )
            } else {
                PortraitEditor(
                    state = state,
                    engine = engine,
                    videoSourceName = decodedVideoName,
                    subtitles = renderPlan.subtitles,
                    onOpenSubtitles = { subtitleEditorOpen = true },
                    onOpenTransform = { transformDialogOpen = true },
                    onOpenTransition = { transitionDialogOpen = true },
                    haptics = settings.haptics,
                    safeAreaGuides = settings.safeAreaGuides,
                    thumbnails = thumbnails,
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
        if (transformDialogOpen) {
            TransformDialog(
                state = state,
                onDismiss = { transformDialogOpen = false },
            )
        }
        if (transitionDialogOpen) {
            TransitionDialog(
                state = state,
                onDismiss = { transitionDialogOpen = false },
            )
        }
        if (exportDialogOpen) {
            ExportDialog(
                project = state.project,
                onDismiss = { exportDialogOpen = false },
                onExport = { options ->
                    pendingExportOptions = options
                    exportDialogOpen = false
                    // Establish the foreground service while the activity is
                    // still resumed, before the save picker takes over.
                    ExportService.start(context)
                    exportPicker.launch(
                        "videoedit-${System.currentTimeMillis()}.${options.format.extension}",
                    )
                },
            )
        }
        if (projectsOpen) {
            ProjectsDialog(
                projects = projectSummaries,
                activeProjectId = state.project.id,
                busy = projectsBusy,
                initialCanvas = state.project.canvas,
                initialFps = state.project.fps,
                onDismiss = { projectsOpen = false },
                onCreate = { name, canvas, fps ->
                    runProjectAction {
                        if (!saveCurrentProject()) return@runProjectAction
                        val created = Project.empty(name).copy(
                            canvas = canvas,
                            fps = fps,
                            modifiedAtEpochMs = System.currentTimeMillis(),
                        )
                        withContext(Dispatchers.IO) { projectStore.save(created) }
                        state.openProject(created)
                        projectsOpen = false
                        state.report("Project created")
                    }
                },
                onOpen = { id ->
                    runProjectAction {
                        if (!saveCurrentProject()) return@runProjectAction
                        val opened = withContext(Dispatchers.IO) { projectStore.load(id) }
                        if (opened == null) {
                            state.report("Project could not be opened")
                            return@runProjectAction
                        }
                        state.openProject(opened)
                        projectsOpen = false
                        val missing = withContext(Dispatchers.IO) {
                            MediaAvailability.missingOriginalCount(context, opened)
                        }
                        state.report(
                            if (missing > 0) {
                                val suffix = if (missing == 1) "item" else "items"
                                "Opened ${opened.name} · $missing missing media $suffix"
                            } else {
                                "Opened ${opened.name}"
                            },
                        )
                    }
                },
                onRename = { summary, name ->
                    runProjectAction {
                        if (summary.id == state.project.id && !saveCurrentProject()) {
                            return@runProjectAction
                        }
                        val renamed = withContext(Dispatchers.IO) {
                            projectStore.rename(
                                id = summary.id,
                                name = name,
                                modifiedAtEpochMs = System.currentTimeMillis(),
                            )
                        }
                        if (renamed == null) {
                            state.report("Project could not be renamed")
                        } else {
                            if (renamed.id == state.project.id) {
                                state.renameProject(name, renamed.modifiedAtEpochMs)
                            }
                            state.report("Project renamed")
                        }
                    }
                },
                onDuplicate = { summary ->
                    runProjectAction {
                        if (summary.id == state.project.id && !saveCurrentProject()) {
                            return@runProjectAction
                        }
                        val duplicated = withContext(Dispatchers.IO) {
                            projectStore.duplicate(
                                id = summary.id,
                                name = "${summary.name} copy",
                                newId = UUID.randomUUID().toString(),
                                modifiedAtEpochMs = System.currentTimeMillis(),
                            )
                        }
                        state.report(
                            if (duplicated == null) {
                                "Project could not be duplicated"
                            } else {
                                "Created ${duplicated.name}"
                            },
                        )
                    }
                },
                onDelete = { summary ->
                    runProjectAction {
                        val deleted = withContext(Dispatchers.IO) {
                            projectStore.delete(summary.id)
                        }
                        if (!deleted) {
                            state.report("Project could not be deleted")
                            return@runProjectAction
                        }
                        if (summary.id == state.project.id) {
                            val replacement = withContext(Dispatchers.IO) {
                                projectStore.loadMostRecent()
                            } ?: Project.empty("Untitled project").copy(
                                modifiedAtEpochMs = System.currentTimeMillis(),
                            )
                            withContext(Dispatchers.IO) { projectStore.save(replacement) }
                            state.openProject(replacement)
                            state.report("Project deleted · opened ${replacement.name}")
                        } else {
                            state.report("Project deleted")
                        }
                    }
                },
            )
        }
        if (settingsOpen) {
            SettingsDialog(
                settings = settings,
                onChange = onSettingsChange,
                onDismiss = { settingsOpen = false },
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = message,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                    if (exporting) {
                        Spacer(Modifier.width(8.dp))
                        TextButton(onClick = { ExportController.cancel(context) }) {
                            Text("CANCEL", fontSize = 9.sp)
                        }
                    }
                }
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
    onOpenTransform: () -> Unit,
    onOpenTransition: () -> Unit,
    haptics: Boolean,
    safeAreaGuides: Boolean,
    thumbnails: Map<String, ImageBitmap>,
    modifier: Modifier,
) {
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.weight(0.48f).fillMaxWidth()) {
            PreviewPanel(
                engine = engine,
                project = state.project,
                playheadUs = state.playheadUs,
                playing = state.playing,
                videoSourceName = videoSourceName,
                subtitles = subtitles,
                safeAreaGuides = safeAreaGuides,
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
            ControlPanel(
                state = state,
                compact = compactControls,
                haptics = haptics,
                modifier = Modifier.width(300.dp).fillMaxHeight(),
            )
        }
        TimelinePanel(
            state = state,
            onOpenSubtitles = onOpenSubtitles,
            onOpenTransform = onOpenTransform,
            onOpenTransition = onOpenTransition,
            thumbnails = thumbnails,
            modifier = Modifier.weight(0.52f).fillMaxWidth(),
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
    onOpenTransform: () -> Unit,
    onOpenTransition: () -> Unit,
    haptics: Boolean,
    safeAreaGuides: Boolean,
    thumbnails: Map<String, ImageBitmap>,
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
            safeAreaGuides = safeAreaGuides,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(state.project.canvas.aspectRatio),
        )
        ControlPanel(
            state = state,
            compact = true,
            haptics = haptics,
            modifier = Modifier.fillMaxWidth(),
        )
        TimelinePanel(
            state = state,
            onOpenSubtitles = onOpenSubtitles,
            onOpenTransform = onOpenTransform,
            onOpenTransition = onOpenTransition,
            thumbnails = thumbnails,
            modifier = Modifier.weight(1f).fillMaxWidth(),
        )
    }
}

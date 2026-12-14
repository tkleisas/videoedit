package com.tkleisas.videoedit.media

import android.content.Context
import android.net.Uri
import android.util.Log
import com.tkleisas.videoedit.domain.Project
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Application-level export owner. Keeping the job and progress outside the
 * Compose tree lets an export continue while the activity is backgrounded or
 * recreated; [ExportService] holds the process in the foreground meanwhile.
 */
object ExportController {

    data class State(
        val running: Boolean = false,
        val percent: Int = 0,
        val message: String? = null,
        val ticket: Long = 0L,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val busy = AtomicBoolean(false)
    private var job: Job? = null

    fun start(
        context: Context,
        project: Project,
        destination: Uri,
        options: ExportOptions?,
    ) {
        if (!busy.compareAndSet(false, true)) return
        val appContext = context.applicationContext
        val name = destination.lastPathSegment ?: "video"
        Log.i("VideoEditExport", "controller start format=${options?.format} target=$name")
        _state.value = State(running = true, percent = 0, message = "Exporting… 0%")
        runCatching { ExportService.start(appContext) }

        job = scope.launch {
            val result = runCatching {
                val onProgress: (Int) -> Unit = { percent ->
                    _state.update {
                        if (it.running) {
                            it.copy(percent = percent, message = "Exporting… $percent%")
                        } else {
                            it
                        }
                    }
                    ExportNotifier.update(appContext, percent)
                }
                if (options?.format == ExportFormat.GIF) {
                    GifExporter(appContext).export(
                        project = project,
                        destination = destination,
                        options = options,
                        onProgress = onProgress,
                    ).getOrThrow()
                } else {
                    VideoExporter(appContext).export(
                        project = project,
                        destination = destination,
                        options = options,
                        onProgress = onProgress,
                    ).getOrThrow()
                }
            }
            if (_state.value.running) {
                _state.value = if (result.isSuccess) {
                    State(
                        running = false,
                        percent = 100,
                        message = "Exported $name",
                        ticket = System.nanoTime(),
                    )
                } else {
                    State(
                        running = false,
                        message = "Export failed: ${result.exceptionOrNull()?.message}",
                        ticket = System.nanoTime(),
                    )
                }
            }
            job = null
            ExportNotifier.cancel(appContext)
            runCatching { ExportService.stop(appContext) }
            busy.set(false)
        }
    }

    /** Cancel the running job and remove the foreground notification. */
    fun cancel(context: Context) {
        if (!busy.get()) return
        val appContext = context.applicationContext
        job?.cancel()
        // Keep busy=true until the cancelled job reaches its finally block and
        // finishes encoder/muxer cleanup; a rapid restart must not race it.
        if (_state.value.running) {
            _state.value = State(
                running = false,
                message = "Export cancelled",
                ticket = System.nanoTime(),
            )
        }
        ExportNotifier.cancel(appContext)
        runCatching { ExportService.stop(appContext) }
    }

    /** Clear a completed status once the UI has shown it. */
    fun clearMessage() {
        _state.update { if (it.running) it else it.copy(message = null) }
    }
}

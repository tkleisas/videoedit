package com.tkleisas.videoedit.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.tkleisas.videoedit.domain.CanvasSpec
import com.tkleisas.videoedit.domain.Fps
import com.tkleisas.videoedit.domain.ProjectSummary
import java.text.DateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ProjectsDialog(
    projects: List<ProjectSummary>,
    activeProjectId: String,
    busy: Boolean,
    initialCanvas: CanvasSpec,
    initialFps: Fps,
    onDismiss: () -> Unit,
    onCreate: (String, CanvasSpec, Fps) -> Unit,
    onOpen: (String) -> Unit,
    onRename: (ProjectSummary, String) -> Unit,
    onDuplicate: (ProjectSummary) -> Unit,
    onDelete: (ProjectSummary) -> Unit,
) {
    var newProjectOpen by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<ProjectSummary?>(null) }
    var deleteTarget by remember { mutableStateOf<ProjectSummary?>(null) }

    Dialog(
        onDismissRequest = { if (!busy) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.9f)
                .fillMaxHeight(0.85f)
                .widthIn(max = 720.dp)
                .padding(16.dp),
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(12.dp),
            tonalElevation = 8.dp,
        ) {
            Column(Modifier.padding(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "PROJECTS",
                        color = MaterialTheme.colorScheme.primary,
                        fontSize = 12.sp,
                        letterSpacing = 1.8.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                    )
                    Spacer(Modifier.weight(1f))
                    Button(
                        onClick = { newProjectOpen = true },
                        enabled = !busy,
                        modifier = Modifier.height(32.dp),
                    ) {
                        Text("NEW PROJECT", fontSize = 9.sp, fontFamily = FontFamily.Monospace)
                    }
                    TextButton(onClick = onDismiss, enabled = !busy) {
                        Text("CLOSE", fontSize = 9.sp)
                    }
                }
                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 8.dp),
                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
                )
                if (busy) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
                if (projects.isEmpty()) {
                    Text(
                        text = "No saved projects yet.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(24.dp),
                    )
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(projects, key = ProjectSummary::id) { summary ->
                            ProjectRow(
                                summary = summary,
                                active = summary.id == activeProjectId,
                                busy = busy,
                                onOpen = { onOpen(summary.id) },
                                onRename = { renameTarget = summary },
                                onDuplicate = { onDuplicate(summary) },
                                onDelete = { deleteTarget = summary },
                            )
                        }
                    }
                }
            }
        }
    }

    if (newProjectOpen) {
        NewProjectDialog(
            initialCanvas = initialCanvas,
            initialFps = initialFps,
            busy = busy,
            onDismiss = { if (!busy) newProjectOpen = false },
            onCreate = onCreate,
        )
    }
    renameTarget?.let { summary ->
        RenameProjectDialog(
            initialName = summary.name,
            busy = busy,
            onDismiss = { if (!busy) renameTarget = null },
            onRename = { name ->
                onRename(summary, name)
                renameTarget = null
            },
        )
    }
    deleteTarget?.let { summary ->
        AlertDialog(
            onDismissRequest = { if (!busy) deleteTarget = null },
            title = { Text("Delete project?") },
            text = {
                Text("“${summary.name}” will be removed from VideoEdit. Source media is not deleted.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDelete(summary)
                        deleteTarget = null
                    },
                    enabled = !busy,
                ) {
                    Text("DELETE", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }, enabled = !busy) {
                    Text("CANCEL")
                }
            },
        )
    }
}

@Composable
private fun ProjectRow(
    summary: ProjectSummary,
    active: Boolean,
    busy: Boolean,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
) {
    Surface(
        color = if (active) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
        },
        shape = RoundedCornerShape(8.dp),
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = summary.name,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                    )
                    Text(
                        text = projectMetadata(summary),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 9.sp,
                    )
                }
                if (active) {
                    Text(
                        text = "CURRENT",
                        color = MaterialTheme.colorScheme.primary,
                        fontSize = 9.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                } else {
                    TextButton(onClick = onOpen, enabled = !busy) {
                        Text("OPEN", fontSize = 9.sp)
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onRename, enabled = !busy) {
                    Text("RENAME", fontSize = 8.sp)
                }
                TextButton(onClick = onDuplicate, enabled = !busy) {
                    Text("DUPLICATE", fontSize = 8.sp)
                }
                TextButton(onClick = onDelete, enabled = !busy) {
                    Text("DELETE", fontSize = 8.sp, color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

@Composable
private fun NewProjectDialog(
    initialCanvas: CanvasSpec,
    initialFps: Fps,
    busy: Boolean,
    onDismiss: () -> Unit,
    onCreate: (String, CanvasSpec, Fps) -> Unit,
) {
    var name by remember { mutableStateOf("Untitled project") }
    var canvas by remember { mutableStateOf(initialCanvas) }
    var fps by remember { mutableStateOf(initialFps) }
    val canvases = listOf(
        CanvasSpec.Landscape1080p to "16:9",
        CanvasSpec.Portrait1080p to "9:16",
        CanvasSpec.Square1080 to "1:1",
        CanvasSpec.Portrait4x5 to "4:5",
    )
    val frameRates = listOf(
        Fps(24, 1) to "24",
        Fps(25, 1) to "25",
        Fps(30, 1) to "30",
        Fps(30000, 1001) to "29.97",
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("NEW PROJECT", fontFamily = FontFamily.Monospace) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Project name") },
                    singleLine = true,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(14.dp))
                Text("CANVAS", fontSize = 9.sp, fontFamily = FontFamily.Monospace)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    canvases.forEach { (candidate, label) ->
                        FilterChip(
                            selected = canvas == candidate,
                            onClick = { canvas = candidate },
                            enabled = !busy,
                            label = { Text(label, fontSize = 8.sp) },
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text("FRAME RATE", fontSize = 9.sp, fontFamily = FontFamily.Monospace)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    frameRates.forEach { (candidate, label) ->
                        FilterChip(
                            selected = fps == candidate,
                            onClick = { fps = candidate },
                            enabled = !busy,
                            label = { Text(label, fontSize = 8.sp) },
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onCreate(name.trim(), canvas, fps) },
                enabled = !busy && name.isNotBlank(),
            ) {
                Text("CREATE")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy) { Text("CANCEL") }
        },
    )
}

@Composable
private fun RenameProjectDialog(
    initialName: String,
    busy: Boolean,
    onDismiss: () -> Unit,
    onRename: (String) -> Unit,
) {
    var name by remember(initialName) { mutableStateOf(initialName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Rename project") },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            Button(
                onClick = { onRename(name.trim()) },
                enabled = !busy && name.isNotBlank(),
            ) {
                Text("RENAME")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy) { Text("CANCEL") }
        },
    )
}

private fun projectMetadata(summary: ProjectSummary): String {
    val totalSeconds = summary.duration.value / 1_000_000L
    val duration = "%d:%02d".format(Locale.US, totalSeconds / 60L, totalSeconds % 60L)
    val modified = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
        .format(Date(summary.modifiedAtEpochMs))
    return "$duration  ·  ${summary.clipCount} clips  ·  $modified"
}

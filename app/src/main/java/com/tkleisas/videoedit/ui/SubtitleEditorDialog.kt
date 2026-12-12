package com.tkleisas.videoedit.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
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
import com.tkleisas.videoedit.domain.Fps
import com.tkleisas.videoedit.domain.Micros
import com.tkleisas.videoedit.domain.SubtitleCue
import com.tkleisas.videoedit.domain.SubtitleStyle
import kotlin.math.max

@Composable
fun SubtitleEditorDialog(
    state: EditorState,
    onDismiss: () -> Unit,
) {
    var editingId by remember { mutableStateOf<String?>(null) }
    val cues = state.subtitleCues
    val editing = cues.firstOrNull { it.id == editingId }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .fillMaxHeight(0.88f),
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(12.dp),
            tonalElevation = 8.dp,
        ) {
            Column(Modifier.padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "SUBTITLES",
                        color = MaterialTheme.colorScheme.primary,
                        fontSize = 12.sp,
                        letterSpacing = 1.8.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "${cues.size} CUES",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 9.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                    Spacer(Modifier.weight(1f))
                    TextButton(
                        onClick = {
                            val id = state.addSubtitleAtPlayhead()
                            if (id != null) editingId = id
                        },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    ) {
                        Text("+ ADD @ PLAYHEAD", fontSize = 9.sp)
                    }
                    TextButton(onClick = onDismiss) {
                        Text("CLOSE", fontSize = 9.sp)
                    }
                }
                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 8.dp),
                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
                )

                if (editing != null) {
                    CueEditor(
                        state = state,
                        cue = editing,
                        onDone = { editingId = null },
                    )
                } else if (cues.isEmpty()) {
                    Text(
                        text = "No cues yet. Move the playhead and tap ADD.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(16.dp),
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().fillMaxHeight(),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        items(cues, key = { it.id }) { cue ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(
                                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                        RoundedCornerShape(4.dp),
                                    )
                                    .clickable {
                                        state.seekTo(cue.start.value)
                                        editingId = cue.id
                                    }
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "${state.project.fps.timecode(cue.start.value)}  " +
                                        state.project.fps.timecode(cue.end.value),
                                    color = MaterialTheme.colorScheme.primary,
                                    fontSize = 9.sp,
                                    fontFamily = FontFamily.Monospace,
                                    modifier = Modifier.width(150.dp),
                                )
                                Text(
                                    text = cue.text.replace('\n', ' '),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontSize = 12.sp,
                                    maxLines = 2,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CueEditor(
    state: EditorState,
    cue: SubtitleCue,
    onDone: () -> Unit,
) {
    var text by remember(cue.id) { mutableStateOf(cue.text) }
    var startUs by remember(cue.id) { mutableLongStateOf(cue.start.value) }
    var endUs by remember(cue.id) { mutableLongStateOf(cue.end.value) }
    var style by remember(cue.id) { mutableStateOf(cue.style) }
    val fps = state.project.fps
    val valid = text.isNotBlank() && endUs > startUs

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
    ) {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            label = { Text("Cue text") },
            minLines = 3,
            maxLines = 6,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(10.dp))

        TimeRow(
            label = "IN",
            valueUs = startUs,
            fps = fps,
            onDelta = { delta ->
                startUs = (startUs + delta).coerceAtLeast(0L)
                if (endUs <= startUs) endUs = startUs + 1_000_000L
            },
        )
        TimeRow(
            label = "OUT",
            valueUs = endUs,
            fps = fps,
            onDelta = { delta ->
                endUs = max(1_000L, endUs + delta)
                if (endUs <= startUs) startUs = max(0L, endUs - 1_000L)
            },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(
                onClick = {
                    startUs = state.playheadUs
                    if (endUs <= startUs) endUs = startUs + 1_000_000L
                },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                modifier = Modifier.height(30.dp),
            ) { Text("IN = PLAYHEAD", fontSize = 8.sp) }
            OutlinedButton(
                onClick = {
                    endUs = max(state.playheadUs, startUs + 1_000L)
                },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                modifier = Modifier.height(30.dp),
            ) { Text("OUT = PLAYHEAD", fontSize = 8.sp) }
        }

        Spacer(Modifier.height(14.dp))
        Text(
            text = "STYLE",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 9.sp,
            letterSpacing = 1.2.sp,
            fontFamily = FontFamily.Monospace,
        )
        Text(
            text = "Font size ${style.fontSizeSp.toInt()}",
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace,
        )
        Slider(
            value = style.fontSizeSp,
            onValueChange = { style = style.copy(fontSizeSp = it) },
            valueRange = 16f..72f,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            ColorChip("WHITE", 0xFFFFFFFF, style) { style = style.copy(colorArgb = it) }
            ColorChip("YELLOW", 0xFFFFFF00, style) { style = style.copy(colorArgb = it) }
            ColorChip("CYAN", 0xFF62E6D2, style) { style = style.copy(colorArgb = it) }
            FilterChip(
                selected = (style.backgroundColorArgb ushr 24) != 0L,
                onClick = {
                    style = style.copy(
                        backgroundColorArgb = if ((style.backgroundColorArgb ushr 24) != 0L) {
                            0L
                        } else {
                            0x99000000L
                        },
                    )
                },
                label = { Text("BG", fontSize = 8.sp) },
                modifier = Modifier.height(30.dp),
            )
        }

        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                enabled = valid,
                onClick = {
                    state.updateSubtitle(
                        cue.copy(
                            text = text.trim(),
                            start = Micros(startUs),
                            end = Micros(endUs),
                            style = style,
                        ),
                    )
                    onDone()
                },
            ) { Text("SAVE", fontSize = 10.sp) }
            OutlinedButton(onClick = onDone) { Text("CANCEL", fontSize = 10.sp) }
            Spacer(Modifier.weight(1f))
            TextButton(
                onClick = {
                    state.deleteSubtitle(cue.id)
                    onDone()
                },
            ) { Text("DELETE", fontSize = 10.sp, color = MaterialTheme.colorScheme.error) }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun TimeRow(
    label: String,
    valueUs: Long,
    fps: Fps,
    onDelta: (Long) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 9.sp,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.width(30.dp),
        )
        Text(
            text = fps.timecode(valueUs),
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.width(110.dp),
        )
        Spacer(Modifier.weight(1f))
        listOf(
            "-1s" to -1_000_000L,
            "-100" to -100_000L,
            "+100" to 100_000L,
            "+1s" to 1_000_000L,
        ).forEach { (text, delta) ->
            TextButton(
                onClick = { onDelta(delta) },
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                modifier = Modifier.height(28.dp),
            ) {
                Text(text, fontSize = 8.sp, fontFamily = FontFamily.Monospace)
            }
        }
    }
}

@Composable
private fun ColorChip(
    label: String,
    color: Long,
    style: SubtitleStyle,
    onColor: (Long) -> Unit,
) {
    FilterChip(
        selected = style.colorArgb == color,
        onClick = { onColor(color) },
        label = { Text(label, fontSize = 8.sp) },
        modifier = Modifier.height(30.dp),
    )
}

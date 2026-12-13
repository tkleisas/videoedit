package com.tkleisas.videoedit.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tkleisas.videoedit.domain.TransitionKind

@Composable
fun TransitionDialog(
    state: EditorState,
    onDismiss: () -> Unit,
) {
    var kind by remember { mutableStateOf(TransitionKind.CROSSFADE) }
    var durationUs by remember { mutableLongStateOf(500_000L) }
    val trackId = state.selectedTrackId
    val clipId = state.selectedClipId
    val track = state.project.tracks.firstOrNull { it.id == trackId }
    val ordered = track?.clips?.sortedBy { it.start.value }.orEmpty()
    val index = ordered.indexOfFirst { it.id == clipId }
    val from = ordered.getOrNull(index)
    val to = ordered.getOrNull(index + 1)
    val valid = from != null && to != null && from.end == to.start

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "TRANSITION",
                color = MaterialTheme.colorScheme.primary,
                fontSize = 13.sp,
                letterSpacing = 1.4.sp,
                fontFamily = FontFamily.Monospace,
            )
        },
        text = {
            Column {
                Text(
                    text = if (valid) {
                        "${from.media.displayName}  →  ${to.media.displayName}"
                    } else {
                        "Select a clip that touches its next clip"
                    },
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "KIND",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 9.sp,
                    fontFamily = FontFamily.Monospace,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = kind == TransitionKind.CROSSFADE,
                        onClick = { kind = TransitionKind.CROSSFADE },
                        label = { Text("CROSSFADE", fontSize = 8.sp) },
                    )
                    FilterChip(
                        selected = kind == TransitionKind.DIP_TO_BLACK,
                        onClick = { kind = TransitionKind.DIP_TO_BLACK },
                        label = { Text("DIP BLACK", fontSize = 8.sp) },
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = kind == TransitionKind.WIPE_LEFT,
                        onClick = { kind = TransitionKind.WIPE_LEFT },
                        label = { Text("WIPE LEFT", fontSize = 8.sp) },
                    )
                    FilterChip(
                        selected = kind == TransitionKind.WIPE_RIGHT,
                        onClick = { kind = TransitionKind.WIPE_RIGHT },
                        label = { Text("WIPE RIGHT", fontSize = 8.sp) },
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "DURATION",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 9.sp,
                    fontFamily = FontFamily.Monospace,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(300_000L to "0.3s", 500_000L to "0.5s", 1_000_000L to "1.0s")
                        .forEach { (value, label) ->
                            FilterChip(
                                selected = durationUs == value,
                                onClick = { durationUs = value },
                                label = { Text(label, fontSize = 8.sp) },
                            )
                        }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = valid,
                onClick = {
                    state.addTransitionToNext(kind, durationUs)
                    onDismiss()
                },
            ) { Text("ADD", fontSize = 10.sp) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("CANCEL", fontSize = 10.sp) }
        },
    )
}

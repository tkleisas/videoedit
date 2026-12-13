package com.tkleisas.videoedit.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tkleisas.videoedit.domain.Project
import com.tkleisas.videoedit.media.ExportAspect
import com.tkleisas.videoedit.media.ExportCodec
import com.tkleisas.videoedit.media.ExportOptions

@Composable
fun ExportDialog(
    project: Project,
    onDismiss: () -> Unit,
    onExport: (ExportOptions) -> Unit,
) {
    var shortSide by remember { mutableStateOf(1080) }
    var codec by remember { mutableStateOf(ExportCodec.H264) }
    var aspect by remember { mutableStateOf(ExportAspect.PROJECT) }
    val options = ExportOptions.forProject(project, shortSide, codec, aspect)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "EXPORT",
                color = MaterialTheme.colorScheme.primary,
                fontSize = 13.sp,
                letterSpacing = 1.4.sp,
                fontFamily = FontFamily.Monospace,
            )
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    text = "RESOLUTION",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 9.sp,
                    letterSpacing = 1.2.sp,
                    fontFamily = FontFamily.Monospace,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = shortSide == 1080,
                        onClick = { shortSide = 1080 },
                        label = { Text("1080p", fontSize = 8.sp) },
                    )
                    FilterChip(
                        selected = shortSide == 720,
                        onClick = { shortSide = 720 },
                        label = { Text("720p", fontSize = 8.sp) },
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "CANVAS",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 9.sp,
                    letterSpacing = 1.2.sp,
                    fontFamily = FontFamily.Monospace,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    ExportAspect.entries.forEach { candidate ->
                        FilterChip(
                            selected = aspect == candidate,
                            onClick = { aspect = candidate },
                            label = { Text(candidate.label, fontSize = 8.sp) },
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "CODEC",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 9.sp,
                    letterSpacing = 1.2.sp,
                    fontFamily = FontFamily.Monospace,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ExportCodec.entries.forEach { candidate ->
                        FilterChip(
                            selected = codec == candidate,
                            onClick = { codec = candidate },
                            label = { Text(candidate.label, fontSize = 8.sp) },
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "OUTPUT  ${options.width} × ${options.height}  ·  48 kHz AAC",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 9.sp,
                    fontFamily = FontFamily.Monospace,
                )
            }
        },
        confirmButton = {
            Button(onClick = { onExport(options) }) {
                Text("EXPORT MP4", fontSize = 10.sp)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("CANCEL", fontSize = 10.sp) }
        },
    )
}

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
import com.tkleisas.videoedit.domain.Fps
import com.tkleisas.videoedit.domain.Project
import com.tkleisas.videoedit.domain.hasAudibleAudio
import com.tkleisas.videoedit.media.ExportAspect
import com.tkleisas.videoedit.media.ExportCapabilities
import com.tkleisas.videoedit.media.ExportCodec
import com.tkleisas.videoedit.media.ExportFormat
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
    var format by remember { mutableStateOf(ExportFormat.MP4) }
    var fps by remember { mutableStateOf<Fps?>(null) }
    val needsAudio = remember(project) { project.hasAudibleAudio() }
    val webmSupported = remember(needsAudio) {
        ExportCapabilities.supportsWebm(needsAudio)
    }
    val options = ExportOptions.forProject(project, shortSide, codec, aspect, format, fps)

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
                    text = "FORMAT",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 9.sp,
                    letterSpacing = 1.2.sp,
                    fontFamily = FontFamily.Monospace,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ExportFormat.entries.forEach { candidate ->
                        FilterChip(
                            selected = format == candidate,
                            enabled = candidate != ExportFormat.WEBM || webmSupported,
                            onClick = { format = candidate },
                            label = { Text(candidate.label, fontSize = 8.sp) },
                        )
                    }
                }
                if (!webmSupported) {
                    Text(
                        text = if (needsAudio) {
                            "WebM needs VP8 + Opus encoders; unavailable here"
                        } else {
                            "WebM needs a VP8 encoder; unavailable here"
                        },
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 8.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "RESOLUTION",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 9.sp,
                    letterSpacing = 1.2.sp,
                    fontFamily = FontFamily.Monospace,
                )
                if (format == ExportFormat.GIF) {
                    Text(
                        text = "480p max · 15 s max · 10 fps",
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 9.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                } else {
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
                when (format) {
                    ExportFormat.WEBM -> Text(
                        text = "VP8 + Opus 48 kHz",
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 9.sp,
                        fontFamily = FontFamily.Monospace,
                    )

                    ExportFormat.GIF -> Text(
                        text = "GIF  ·  fixed 256 colours  ·  silent",
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 9.sp,
                        fontFamily = FontFamily.Monospace,
                    )

                    ExportFormat.MP4 -> Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ExportCodec.entries.forEach { candidate ->
                            FilterChip(
                                selected = codec == candidate,
                                onClick = { codec = candidate },
                                label = { Text(candidate.label, fontSize = 8.sp) },
                            )
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "FRAME RATE",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 9.sp,
                    letterSpacing = 1.2.sp,
                    fontFamily = FontFamily.Monospace,
                )
                if (format == ExportFormat.GIF) {
                    Text(
                        text = "10 fps (fixed for GIF)",
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 9.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        val choices = listOf(
                            "PROJECT" to null,
                            "24" to Fps(24, 1),
                            "25" to Fps(25, 1),
                            "30" to Fps(30, 1),
                        )
                        choices.forEach { (label, candidate) ->
                            FilterChip(
                                selected = fps == candidate,
                                onClick = { fps = candidate },
                                label = { Text(label, fontSize = 8.sp) },
                            )
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    text = when {
                        format == ExportFormat.GIF ->
                            "OUTPUT  ${options.width} × ${options.height}  ·  10 fps"

                        format == ExportFormat.WEBM ->
                            "OUTPUT  ${options.width} × ${options.height}  ·  VP8 + Opus"

                        options.hasAudio ->
                            "OUTPUT  ${options.width} × ${options.height}  ·  48 kHz AAC"

                        else ->
                            "OUTPUT  ${options.width} × ${options.height}  ·  ${options.codec.label}"
                    },
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 9.sp,
                    fontFamily = FontFamily.Monospace,
                )
            }
        },
        confirmButton = {
            Button(onClick = { onExport(options) }) {
                Text("EXPORT ${format.label}", fontSize = 10.sp)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("CANCEL", fontSize = 10.sp) }
        },
    )
}

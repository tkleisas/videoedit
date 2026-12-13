package com.tkleisas.videoedit.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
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
import com.tkleisas.videoedit.domain.Project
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
    val options = ExportOptions.forProject(project, shortSide, codec)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.9f)
                .widthIn(max = 520.dp)
                .padding(12.dp),
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(12.dp),
            tonalElevation = 8.dp,
        ) {
            Column(Modifier.padding(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "EXPORT",
                        color = MaterialTheme.colorScheme.primary,
                        fontSize = 12.sp,
                        letterSpacing = 1.8.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                    )
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onDismiss) { Text("CLOSE", fontSize = 9.sp) }
                }
                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 8.dp),
                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
                )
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
                        label = { Text("1080p", fontSize = 9.sp) },
                    )
                    FilterChip(
                        selected = shortSide == 720,
                        onClick = { shortSide = 720 },
                        label = { Text("720p", fontSize = 9.sp) },
                    )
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
                            label = { Text(candidate.label, fontSize = 9.sp) },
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
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { onExport(options) }) {
                        Text("EXPORT MP4", fontSize = 10.sp)
                    }
                    TextButton(onClick = onDismiss) { Text("CANCEL", fontSize = 10.sp) }
                }
            }
        }
    }
}

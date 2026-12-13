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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import com.tkleisas.videoedit.domain.MAX_TRANSFORM_SCALE
import com.tkleisas.videoedit.domain.MIN_TRANSFORM_SCALE
import com.tkleisas.videoedit.domain.Transform
import java.util.Locale

@Composable
fun TransformDialog(
    state: EditorState,
    onDismiss: () -> Unit,
) {
    val clip = state.videoTrack?.clips?.firstOrNull { it.id == state.selectedClipId }
    if (clip == null) {
        Dialog(onDismissRequest = onDismiss) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(10.dp),
            ) {
                Column(Modifier.padding(18.dp)) {
                    Text("Select a video clip first", color = MaterialTheme.colorScheme.onSurface)
                    Spacer(Modifier.height(8.dp))
                    TextButton(onClick = onDismiss) { Text("CLOSE") }
                }
            }
        }
        return
    }

    var scale by remember(clip.id) { mutableFloatStateOf(clip.transform.scale) }
    var rotation by remember(clip.id) { mutableFloatStateOf(clip.transform.rotationDegrees) }
    var translateX by remember(clip.id) { mutableFloatStateOf(clip.transform.translateX) }
    var translateY by remember(clip.id) { mutableFloatStateOf(clip.transform.translateY) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.8f)
                .fillMaxHeight(0.85f)
                .widthIn(max = 560.dp)
                .padding(16.dp),
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(12.dp),
            tonalElevation = 8.dp,
        ) {
            Column(
                Modifier
                    .padding(18.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "TRANSFORM",
                        color = MaterialTheme.colorScheme.primary,
                        fontSize = 12.sp,
                        letterSpacing = 1.8.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                    )
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onDismiss) { Text("CLOSE", fontSize = 9.sp) }
                }
                Text(
                    text = clip.media.displayName,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                )
                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 10.dp),
                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
                )

                ValueRow("SCALE", String.format(Locale.US, "%.0f%%", scale * 100f))
                Slider(
                    value = scale,
                    onValueChange = { scale = it },
                    valueRange = MIN_TRANSFORM_SCALE..MAX_TRANSFORM_SCALE,
                )

                ValueRow("ROTATION", String.format(Locale.US, "%.0f°", rotation))
                Slider(
                    value = rotation,
                    onValueChange = { rotation = it },
                    valueRange = -180f..180f,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(
                        onClick = { rotation = (rotation - 90f).coerceIn(-180f, 180f) },
                        modifier = Modifier.height(28.dp),
                    ) {
                        Text("-90°", fontSize = 8.sp)
                    }
                    OutlinedButton(onClick = { rotation = 0f }, modifier = Modifier.height(28.dp)) {
                        Text("0°", fontSize = 8.sp)
                    }
                    OutlinedButton(
                        onClick = { rotation = (rotation + 90f).coerceIn(-180f, 180f) },
                        modifier = Modifier.height(28.dp),
                    ) {
                        Text("+90°", fontSize = 8.sp)
                    }
                }

                ValueRow("POSITION X", String.format(Locale.US, "%.0f%%", translateX * 100f))
                Slider(
                    value = translateX,
                    onValueChange = { translateX = it },
                    valueRange = -1f..1f,
                )
                ValueRow("POSITION Y", String.format(Locale.US, "%.0f%%", translateY * 100f))
                Slider(
                    value = translateY,
                    onValueChange = { translateY = it },
                    valueRange = -1f..1f,
                )

                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            state.updateSelectedTransform(
                                Transform(
                                    scale = scale,
                                    translateX = translateX,
                                    translateY = translateY,
                                    rotationDegrees = rotation,
                                ),
                            )
                            onDismiss()
                        },
                    ) { Text("SAVE", fontSize = 10.sp) }
                    OutlinedButton(
                        onClick = {
                            scale = 1f
                            rotation = 0f
                            translateX = 0f
                            translateY = 0f
                        },
                    ) { Text("RESET", fontSize = 10.sp) }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onDismiss) { Text("CANCEL", fontSize = 10.sp) }
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun ValueRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Text(
            text = label,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 9.sp,
            fontFamily = FontFamily.Monospace,
        )
        Spacer(Modifier.weight(1f))
        Text(
            text = value,
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
        )
    }
}

package com.tkleisas.videoedit.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import com.tkleisas.videoedit.BuildConfig

@Composable
fun EditorHeader(
    onImportVideo: () -> Unit,
    onImportAudio: () -> Unit,
    onImportSubtitles: () -> Unit,
    onExport: () -> Unit,
    enabled: Boolean = true,
) {
    val colors = MaterialTheme.colorScheme
    var importMenuOpen by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "VIDEOEDIT",
            color = colors.primary,
            fontSize = 13.sp,
            fontWeight = FontWeight.Black,
            letterSpacing = 2.2.sp,
            fontFamily = FontFamily.Monospace,
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = "v${BuildConfig.VERSION_NAME}",
            color = colors.onSurfaceVariant,
            fontSize = 9.sp,
            fontFamily = FontFamily.Monospace,
        )
        Spacer(Modifier.weight(1f))
        Box {
            TextButton(
                onClick = { importMenuOpen = true },
                enabled = enabled,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                modifier = Modifier.height(32.dp),
            ) {
                Text("IMPORT", fontSize = 10.sp, fontFamily = FontFamily.Monospace)
            }
            DropdownMenu(
                expanded = importMenuOpen,
                onDismissRequest = { importMenuOpen = false },
            ) {
                DropdownMenuItem(
                    text = { Text("Video clip") },
                    onClick = {
                        importMenuOpen = false
                        onImportVideo()
                    },
                )
                DropdownMenuItem(
                    text = { Text("Music / audio") },
                    onClick = {
                        importMenuOpen = false
                        onImportAudio()
                    },
                )
                DropdownMenuItem(
                    text = { Text("Subtitles (.srt)") },
                    onClick = {
                        importMenuOpen = false
                        onImportSubtitles()
                    },
                )
            }
        }
        Spacer(Modifier.width(4.dp))
        Button(
            onClick = onExport,
            enabled = enabled,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
            modifier = Modifier.height(32.dp),
        ) {
            Text(
                "EXPORT",
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
            )
        }
    }
}

/**
 * Transport and jog. [compact] packs the jog beside the buttons for phone
 * portrait and low-height landscape windows; the roomy variant stacks them.
 */
@Composable
fun ControlPanel(
    state: EditorState,
    compact: Boolean,
    modifier: Modifier = Modifier,
) {
    if (compact) {
        CompactControls(state, modifier)
    } else {
        FullControls(state, modifier)
    }
}

@Composable
private fun CompactControls(state: EditorState, modifier: Modifier) {
    Row(
        modifier = modifier.padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        JogDial(
            mode = state.jogMode,
            fine = state.fine,
            playing = state.playing,
            onDetent = state::onJogDetents,
            onRingTap = state::cycleJogMode,
            onRingHold = state::toggleFine,
            onHubTap = state::togglePlayback,
            onHubLongPress = state::goToStart,
            modifier = Modifier.size(128.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            ModeChips(state)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                SmallButton("START", Modifier.weight(1f)) { state.goToStart() }
                SmallButton("-1", Modifier.weight(1f)) { state.stepFrame(-1) }
                SmallButton("+1", Modifier.weight(1f)) { state.stepFrame(1) }
                SmallButton("END", Modifier.weight(1f)) { state.goToEnd() }
            }
            PrimaryTransportButton(state, Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                SmallButton("SPLIT", Modifier.weight(1f)) { state.splitAtPlayhead() }
                SmallButton("DEL", Modifier.weight(1f), state.selectedClipId != null) {
                    state.deleteSelected()
                }
                SmallButton("UNDO", Modifier.weight(1f), state.canUndo) { state.undo() }
                SmallButton("REDO", Modifier.weight(1f), state.canRedo) { state.redo() }
            }
        }
    }
}

@Composable
private fun FullControls(state: EditorState, modifier: Modifier) {
    Column(
        modifier = modifier.padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        JogDial(
            mode = state.jogMode,
            fine = state.fine,
            playing = state.playing,
            onDetent = state::onJogDetents,
            onRingTap = state::cycleJogMode,
            onRingHold = state::toggleFine,
            onHubTap = state::togglePlayback,
            onHubLongPress = state::goToStart,
            modifier = Modifier.size(176.dp),
        )
        Spacer(Modifier.height(6.dp))
        ModeChips(state)
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            SmallButton("START") { state.goToStart() }
            SmallButton("-1") { state.stepFrame(-1) }
            PrimaryTransportButton(state, Modifier.width(86.dp))
            SmallButton("+1") { state.stepFrame(1) }
            SmallButton("END") { state.goToEnd() }
        }
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            SmallButton("SPLIT") { state.splitAtPlayhead() }
            SmallButton("DEL", enabled = state.selectedClipId != null) {
                state.deleteSelected()
            }
            SmallButton("UNDO", enabled = state.canUndo) { state.undo() }
            SmallButton("REDO", enabled = state.canRedo) { state.redo() }
        }
        Spacer(Modifier.height(7.dp))
        Text(
            text = "RING TAP: MODE · HOLD: FINE · HUB: PLAY",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 8.sp,
            letterSpacing = 0.8.sp,
            fontFamily = FontFamily.Monospace,
        )
    }
}

@Composable
private fun ModeChips(state: EditorState) {
    Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        JogMode.entries.forEach { mode ->
            FilterChip(
                selected = state.jogMode == mode,
                onClick = { state.selectJogMode(mode) },
                label = {
                    Text(
                        text = mode.label,
                        fontSize = 9.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                },
                modifier = Modifier.height(30.dp),
            )
        }
    }
}

@Composable
private fun PrimaryTransportButton(state: EditorState, modifier: Modifier) {
    Button(
        onClick = state::togglePlayback,
        modifier = modifier.height(32.dp),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
    ) {
        Text(
            text = if (state.playing) "PAUSE" else "PLAY",
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
        )
    }
}

@Composable
private fun SmallButton(
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(30.dp),
        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
    ) {
        Text(
            text = label,
            fontSize = 9.sp,
            maxLines = 1,
            fontFamily = FontFamily.Monospace,
        )
    }
}

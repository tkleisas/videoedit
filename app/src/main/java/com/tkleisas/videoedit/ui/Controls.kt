package com.tkleisas.videoedit.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tkleisas.videoedit.BuildConfig

@Composable
fun EditorHeader(
    onImportVideo: () -> Unit,
    onImportOverlay: () -> Unit,
    onImportAudio: () -> Unit,
    onImportSubtitles: () -> Unit,
    onExport: () -> Unit,
    onOpenProjects: () -> Unit,
    onOpenSettings: () -> Unit,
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
        TextButton(
            onClick = onOpenProjects,
            enabled = enabled,
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
            modifier = Modifier.height(32.dp),
        ) {
            Text("PROJECTS", fontSize = 9.sp, fontFamily = FontFamily.Monospace)
        }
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
                    text = { Text("Overlay / PiP clip") },
                    onClick = {
                        importMenuOpen = false
                        onImportOverlay()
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
        Spacer(Modifier.width(2.dp))
        TextButton(
            onClick = onOpenSettings,
            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
            modifier = Modifier.height(32.dp),
        ) {
            Text("SET", fontSize = 9.sp, fontFamily = FontFamily.Monospace)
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
    haptics: Boolean,
    modifier: Modifier = Modifier,
) {
    if (compact) {
        CompactControls(state, haptics, modifier)
    } else {
        FullControls(state, haptics, modifier)
    }
}

@Composable
private fun CompactControls(
    state: EditorState,
    haptics: Boolean,
    modifier: Modifier,
) {
    Row(
        modifier = modifier.padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        JogDial(
            mode = state.jogMode,
            fine = state.fine,
            playing = state.playing,
            haptics = haptics,
            onDetent = state::onJogDetents,
            onRingTap = state::cycleJogMode,
            onRingHold = state::toggleFine,
            onHubTap = state::togglePlayback,
            onHubLongPress = state::goToStart,
            modifier = Modifier.size(112.dp),
        )
        Spacer(Modifier.width(10.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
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
            RateModifiers(state)
        }
    }
}

@Composable
private fun FullControls(
    state: EditorState,
    haptics: Boolean,
    modifier: Modifier,
) {
    Column(
        modifier = modifier.padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        JogDial(
            mode = state.jogMode,
            fine = state.fine,
            playing = state.playing,
            haptics = haptics,
            onDetent = state::onJogDetents,
            onRingTap = state::cycleJogMode,
            onRingHold = state::toggleFine,
            onHubTap = state::togglePlayback,
            onHubLongPress = state::goToStart,
            modifier = Modifier.size(176.dp),
        )
        Spacer(Modifier.height(6.dp))
        ModeChips(state)
        Spacer(Modifier.height(6.dp))
        RateModifiers(state)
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
private fun RateModifiers(state: EditorState) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "HOLD",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 8.sp,
            fontFamily = FontFamily.Monospace,
        )
        listOf(10, 100, 1000).forEach { rate ->
            HoldRateButton(
                label = "×$rate",
                value = rate,
                active = state.jogMultiplier == rate,
                onHold = state::holdJogMultiplier,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun HoldRateButton(
    label: String,
    value: Int,
    active: Boolean,
    onHold: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(4.dp)
    val colors = MaterialTheme.colorScheme
    Box(
        modifier = modifier
            .height(23.dp)
            .clip(shape)
            .background(
                if (active) colors.primary.copy(alpha = 0.22f) else colors.surfaceVariant.copy(alpha = 0.35f),
            )
            .border(
                1.dp,
                if (active) colors.primary else colors.outline.copy(alpha = 0.6f),
                shape,
            )
            .pointerInput(value) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    onHold(value)
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                            change.consume()
                        }
                    } finally {
                        onHold(1)
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (active) colors.primary else colors.onSurfaceVariant,
            fontSize = 8.sp,
            fontFamily = FontFamily.Monospace,
        )
    }
}

@Composable
private fun PrimaryTransportButton(state: EditorState, modifier: Modifier) {
    Button(
        onClick = state::togglePlayback,
        modifier = modifier.height(28.dp),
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

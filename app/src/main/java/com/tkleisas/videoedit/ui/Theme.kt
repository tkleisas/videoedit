package com.tkleisas.videoedit.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val EditorAccent = Color(0xFF62E6D2)
val EditorAmber = Color(0xFFFFC46B)
val EditorBackground = Color(0xFF0B0F14)
val EditorSurface = Color(0xFF121821)
val EditorSurfaceRaised = Color(0xFF1A2330)
val EditorOutline = Color(0xFF344155)
val EditorMuted = Color(0xFF8DA0B4)

private val ColorScheme = darkColorScheme(
    primary = EditorAccent,
    onPrimary = Color(0xFF04221F),
    secondary = EditorAmber,
    onSecondary = Color(0xFF241802),
    background = EditorBackground,
    onBackground = Color(0xFFE6EDF3),
    surface = EditorSurface,
    onSurface = Color(0xFFE6EDF3),
    surfaceVariant = EditorSurfaceRaised,
    onSurfaceVariant = EditorMuted,
    outline = EditorOutline,
    error = Color(0xFFFF7A7A),
)

@Composable
fun VideoEditTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = ColorScheme,
        content = content,
    )
}

package com.tkleisas.videoedit.ui

import android.graphics.SurfaceTexture
import android.view.Surface
import android.view.TextureView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface as MaterialSurface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.tkleisas.videoedit.domain.Project
import com.tkleisas.videoedit.domain.SubtitleLayer
import com.tkleisas.videoedit.engine.PreviewEngine

/**
 * Preview surface. TextureView is composited into the Compose window instead of
 * punching a separate SurfaceView hole, which keeps the overlays and background
 * behaviour predictable across devices.
 *
 * The GL canvas is exactly the project aspect ratio; the surrounding panel is
 * black pillar/letterbox space. [videoSourceName] is non-null when a decoded
 * source is under the playhead.
 */
@Composable
fun PreviewPanel(
    engine: PreviewEngine,
    project: Project,
    playheadUs: Long,
    playing: Boolean,
    videoSourceName: String?,
    subtitles: List<SubtitleLayer>,
    safeAreaGuides: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val textureView = remember(context) { TextureView(context) }

    DisposableEffect(textureView, engine) {
        var surface: Surface? = null
        val listener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(
                surfaceTexture: SurfaceTexture,
                width: Int,
                height: Int,
            ) {
                surface?.release()
                surface = Surface(surfaceTexture)
                engine.attach(surface)
            }

            override fun onSurfaceTextureSizeChanged(
                surfaceTexture: SurfaceTexture,
                width: Int,
                height: Int,
            ) = Unit

            override fun onSurfaceTextureDestroyed(surfaceTexture: SurfaceTexture): Boolean {
                engine.attach(null)
                surface?.release()
                surface = null
                return true
            }

            override fun onSurfaceTextureUpdated(surfaceTexture: SurfaceTexture) = Unit
        }

        textureView.surfaceTextureListener = listener
        onDispose {
            textureView.surfaceTextureListener = null
            engine.attach(null)
            surface?.release()
            surface = null
        }
    }

    Box(
        modifier = modifier
            .background(Color.Black)
            .padding(1.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .aspectRatio(project.canvas.aspectRatio),
        ) {
            AndroidView(
                factory = { textureView },
                modifier = Modifier.fillMaxSize(),
            )

            if (safeAreaGuides) {
                Box(
                    modifier = Modifier
                        .fillMaxSize(0.9f)
                        .align(Alignment.Center)
                        .border(
                            width = 1.dp,
                            color = Color(0xFF42E8D0).copy(alpha = 0.55f),
                        ),
                )
            }

            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Badge("PREVIEW")
                Badge("NATIVE GL")
                Badge(if (videoSourceName != null) "DECODE" else "TEST")
                if (videoSourceName != null) {
                    MaterialSurface(
                        color = Color.Black.copy(alpha = 0.5f),
                        shape = RoundedCornerShape(3.dp),
                    ) {
                        Text(
                            text = videoSourceName,
                            color = Color(0xFFD8E3EC),
                            fontSize = 9.sp,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .widthIn(max = 220.dp)
                                .padding(horizontal = 6.dp, vertical = 3.dp),
                        )
                    }
                }
            }

            MaterialSurface(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(10.dp),
                color = Color.Black.copy(alpha = 0.55f),
                shape = RoundedCornerShape(4.dp),
            ) {
                Text(
                    text = project.fps.timecode(playheadUs) +
                        if (playing) "  ·  PLAY" else "  ·  PAUSE",
                    color = Color(0xFFD8E3EC),
                    fontSize = 9.sp,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                )
            }

            if (subtitles.isNotEmpty()) {
                val style = subtitles.first().style
                Text(
                    text = subtitles.joinToString("\n") { it.text },
                    color = Color(style.colorArgb.toInt()),
                    fontSize = 18.sp,
                    lineHeight = 22.sp,
                    textAlign = TextAlign.Center,
                    style = TextStyle(
                        shadow = Shadow(
                            color = Color.Black,
                            blurRadius = 4f,
                        ),
                    ),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(start = 24.dp, end = 24.dp, bottom = 46.dp),
                )
            }
        }
    }
}

@Composable
private fun Badge(text: String) {
    MaterialSurface(
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
        shape = RoundedCornerShape(3.dp),
    ) {
        Text(
            text = text,
            color = MaterialTheme.colorScheme.primary,
            fontSize = 9.sp,
            letterSpacing = 1.sp,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
        )
    }
}

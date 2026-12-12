package com.tkleisas.videoedit.ui

import android.graphics.PixelFormat
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.tkleisas.videoedit.domain.Project
import com.tkleisas.videoedit.engine.PreviewEngine

/**
 * Native preview surface. Decode currently renders the engine test pattern;
 * the EGL surface and playhead path are the same ones the clip compositor will
 * use, so the UI and JNI contract stay stable while the renderer grows.
 */
@Composable
fun PreviewPanel(
    engine: PreviewEngine,
    project: Project,
    playheadUs: Long,
    playing: Boolean,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val surfaceView = remember(context) {
        SurfaceView(context).apply {
            holder.setFormat(PixelFormat.RGBA_8888)
            setBackgroundColor(android.graphics.Color.BLACK)
        }
    }

    DisposableEffect(surfaceView, engine) {
        val callback = object : SurfaceHolder.Callback {
            override fun surfaceCreated(holder: SurfaceHolder) {
                engine.attach(holder.surface)
            }

            override fun surfaceChanged(
                holder: SurfaceHolder,
                format: Int,
                width: Int,
                height: Int,
            ) {
                engine.attach(holder.surface)
            }

            override fun surfaceDestroyed(holder: SurfaceHolder) {
                engine.attach(null)
            }
        }
        surfaceView.holder.addCallback(callback)
        onDispose {
            surfaceView.holder.removeCallback(callback)
            engine.attach(null)
        }
    }

    Box(
        modifier = modifier
            .background(Color.Black)
            .padding(1.dp),
    ) {
        AndroidView(
            factory = { surfaceView },
            modifier = Modifier.fillMaxSize(),
        )

        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Badge("PREVIEW")
            Badge("NATIVE GL")
        }

        Surface(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(10.dp),
            color = Color.Black.copy(alpha = 0.55f),
            shape = RoundedCornerShape(4.dp),
        ) {
            Text(
                text = project.fps.timecode(playheadUs) +
                    "  ·  ${project.canvas.width}×${project.canvas.height}" +
                    "  ·  ${project.fps.num / project.fps.den} fps" +
                    if (playing) "  ·  PLAY" else "  ·  PAUSE",
                color = Color(0xFFD8E3EC),
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
            )
        }

        Text(
            text = "TEST PATTERN  /  DECODE PIPELINE NEXT",
            color = Color.White.copy(alpha = 0.45f),
            fontSize = 9.sp,
            letterSpacing = 1.2.sp,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.align(Alignment.BottomStart).padding(12.dp),
        )
    }
}

@Composable
private fun Badge(text: String) {
    Surface(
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

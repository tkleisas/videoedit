package com.tkleisas.videoedit.ui

import android.os.SystemClock
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

private const val TICKS_PER_REV = 24

private enum class Zone { HUB, RING }

/**
 * Context encoder for the editor.
 *
 * - Ring rotation: scrub / trim / zoom, with velocity acceleration.
 * - Ring tap: cycle mode. Ring hold: toggle fine.
 * - Hub tap: play/pause. Hub hold: go to start.
 *
 * Gesture handling and rendering are deliberately local; all edit semantics
 * arrive through callbacks, which keeps this component reusable and testable
 * around a pure mapping layer ([com.tkleisas.videoedit.domain.JogMath]).
 */
@Composable
fun JogDial(
    mode: JogMode,
    fine: Boolean,
    playing: Boolean,
    haptics: Boolean,
    onDetent: (detents: Int, speed: Float) -> Unit,
    onRingTap: () -> Unit,
    onRingHold: () -> Unit,
    onHubTap: () -> Unit,
    onHubLongPress: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var rotation by remember { mutableFloatStateOf(0f) }
    var active by remember { mutableStateOf(false) }
    val view = LocalView.current
    val detent = (2.0 * PI / TICKS_PER_REV).toFloat()

    val detentCb by rememberUpdatedState(onDetent)
    val ringTapCb by rememberUpdatedState(onRingTap)
    val ringHoldCb by rememberUpdatedState(onRingHold)
    val hubTapCb by rememberUpdatedState(onHubTap)
    val hubLongCb by rememberUpdatedState(onHubLongPress)

    val colors = MaterialTheme.colorScheme
    val accent = EditorAccent
    val knobTop = Color(0xFF27313D)
    val knobBottom = Color(0xFF0A0D11)
    val hubColor = Color(0xFF151B23)

    Box(
        modifier = modifier.pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val center = Offset(size.width / 2f, size.height / 2f)
                val radius = min(size.width, size.height) / 2f
                val zone = if (
                    (down.position - center).getDistance() <= radius * 0.42f
                ) Zone.HUB else Zone.RING

                var last = atan2(
                    down.position.y - center.y,
                    down.position.x - center.x,
                )
                var accumulated = 0f
                var totalTurn = 0f
                var lastDetentAt = down.uptimeMillis

                active = true
                try {
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break

                        if (zone == Zone.RING) {
                            val angle = atan2(
                                change.position.y - center.y,
                                change.position.x - center.x,
                            )
                            var delta = angle - last
                            if (delta > PI.toFloat()) delta -= (2 * PI).toFloat()
                            if (delta < -PI.toFloat()) delta += (2 * PI).toFloat()
                            last = angle

                            accumulated += delta
                            totalTurn += abs(delta)
                            rotation += delta

                            val clicks = (accumulated / detent).toInt()
                            if (clicks != 0) {
                                accumulated -= clicks * detent
                                val now = change.uptimeMillis
                                val dt = (now - lastDetentAt).coerceAtLeast(1L)
                                lastDetentAt = now
                                val speed = 1000f / dt * abs(clicks)
                                detentCb(clicks, speed)
                                if (haptics) {
                                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                }
                            }
                        }
                        change.consume()
                    }
                } finally {
                    active = false
                    val held = SystemClock.uptimeMillis() - down.uptimeMillis
                    when {
                        zone == Zone.HUB && held > 500L -> hubLongCb()
                        zone == Zone.HUB -> hubTapCb()
                        totalTurn < 0.03f && held > 500L -> ringHoldCb()
                        totalTurn < 0.03f -> ringTapCb()
                    }
                }
            }
        },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.matchParentSize()) {
            val c = Offset(size.width / 2f, size.height / 2f)
            val r = min(size.width, size.height) / 2f - 2.dp.toPx()
            val hair = 1.dp.toPx()

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(knobTop, knobBottom),
                    center = c,
                    radius = r,
                ),
                radius = r,
                center = c,
            )
            drawCircle(Color.Black, r, c, style = Stroke(1.5.dp.toPx()))
            drawCircle(
                color = if (active || fine) accent else colors.outline,
                radius = r,
                center = c,
                style = Stroke(if (fine) 2.dp.toPx() else 1.dp.toPx()),
            )

            for (i in 0 until TICKS_PER_REV) {
                val angle = (i.toFloat() / TICKS_PER_REV) * (2 * PI).toFloat() +
                    rotation - (PI / 2).toFloat()
                val major = i % 6 == 0
                val inner = if (major) r * 0.80f else r * 0.87f
                drawLine(
                    color = if (major) accent.copy(alpha = 0.75f) else colors.outline,
                    start = Offset(c.x + cos(angle) * inner, c.y + sin(angle) * inner),
                    end = Offset(c.x + cos(angle) * r * 0.95f, c.y + sin(angle) * r * 0.95f),
                    strokeWidth = if (major) 2.dp.toPx() else hair,
                    cap = StrokeCap.Butt,
                )
            }

            val modes = JogMode.entries
            for (i in modes.indices) {
                val angle = (PI * (0.22 + 0.56 * i / (modes.size - 1).coerceAtLeast(1))).toFloat()
                val lit = modes[i] == mode
                drawCircle(
                    color = if (lit) accent else colors.outline.copy(alpha = 0.7f),
                    radius = if (lit) 2.5.dp.toPx() else 1.5.dp.toPx(),
                    center = Offset(
                        c.x + cos(angle) * r * 0.62f,
                        c.y + sin(angle) * r * 0.62f,
                    ),
                )
            }

            drawCircle(hubColor, r * 0.46f, c)
            drawCircle(
                color = if (fine) accent else colors.outline,
                radius = r * 0.46f,
                center = c,
                style = Stroke(if (fine) 2.dp.toPx() else hair),
            )

            val notch = rotation - (PI / 2).toFloat()
            drawLine(
                color = accent,
                start = Offset(c.x + cos(notch) * r * 0.14f, c.y + sin(notch) * r * 0.14f),
                end = Offset(c.x + cos(notch) * r * 0.42f, c.y + sin(notch) * r * 0.42f),
                strokeWidth = 2.dp.toPx(),
                cap = StrokeCap.Round,
            )
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = mode.label,
                color = accent,
                fontSize = 9.sp,
                letterSpacing = 1.5.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = if (playing) "PAUSE" else "PLAY",
                color = colors.onSurface,
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
            )
            if (fine) {
                Text(
                    text = "FINE",
                    color = accent,
                    fontSize = 8.sp,
                    fontFamily = FontFamily.Monospace,
                )
            }
        }
    }
}

package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.ui.theme.NeuralAmber
import com.example.ui.theme.NeuralCoral
import com.example.ui.theme.NeuralCyan
import com.example.ui.theme.NeuralEmerald
import com.example.ui.theme.NeuralViolet
import com.example.viewmodel.MayaCoreState
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun MayaNeuralOrb(
    state: MayaCoreState,
    rmsLevel: Float,
    orbSize: Dp = 248.dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val targetColor = when (state) {
        MayaCoreState.IDLE -> NeuralCyan
        MayaCoreState.LISTENING -> NeuralCyan
        MayaCoreState.THINKING -> NeuralViolet
        MayaCoreState.SPEAKING -> NeuralEmerald
        MayaCoreState.EXECUTING -> NeuralAmber
        MayaCoreState.ERROR -> NeuralCoral
    }
    val secondaryColor = when (state) {
        MayaCoreState.IDLE -> NeuralViolet
        MayaCoreState.LISTENING -> NeuralEmerald
        MayaCoreState.THINKING -> NeuralCyan
        MayaCoreState.SPEAKING -> NeuralCyan
        MayaCoreState.EXECUTING -> NeuralViolet
        MayaCoreState.ERROR -> NeuralAmber
    }

    val primaryGlow by animateColorAsState(
        targetValue = targetColor,
        animationSpec = tween(durationMillis = 360),
        label = "orb_primary_color"
    )
    val accentGlow by animateColorAsState(
        targetValue = secondaryColor,
        animationSpec = tween(durationMillis = 360),
        label = "orb_accent_color"
    )

    val infinite = rememberInfiniteTransition(label = "maya_orb_motion")
    val outerAngle by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (state == MayaCoreState.THINKING) 5200 else 16000, easing = LinearEasing)
        ),
        label = "outer_angle"
    )
    val innerAngle by infinite.animateFloat(
        initialValue = 360f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (state == MayaCoreState.THINKING) 3600 else 11000, easing = LinearEasing)
        ),
        label = "inner_angle"
    )
    val breathe by infinite.animateFloat(
        initialValue = 0.96f,
        targetValue = 1.04f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (state) {
                    MayaCoreState.LISTENING -> 650
                    MayaCoreState.SPEAKING -> 520
                    MayaCoreState.THINKING -> 820
                    else -> 2200
                },
                easing = FastOutSlowInEasing
            ),
            repeatMode = RepeatMode.Reverse
        ),
        label = "breathe"
    )
    val wavePhase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1600, easing = LinearEasing)
        ),
        label = "wave_phase"
    )

    val activeEnergy = when (state) {
        MayaCoreState.LISTENING -> (0.45f + rmsLevel * 0.55f).coerceIn(0.45f, 1f)
        MayaCoreState.SPEAKING -> 0.72f
        MayaCoreState.THINKING -> 0.55f
        MayaCoreState.EXECUTING -> 0.8f
        MayaCoreState.ERROR -> 0.35f
        MayaCoreState.IDLE -> 0.2f
    }

    val coreScale = breathe + if (state == MayaCoreState.LISTENING) rmsLevel * 0.08f else 0f
    val previewPainter = if (LocalInspectionMode.current) {
        painterResource(R.drawable.img_maya_avatar_1798206646223)
    } else {
        null
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(orbSize)
            .clip(CircleShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = true, color = primaryGlow),
                onClick = onClick
            )
            .testTag("maya_neural_orb")
    ) {
        // Outer glow & rotating orbital JARVIS HUD rings
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val radius = size.minDimension / 2f

            // Ambient radial halo
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primaryGlow.copy(alpha = 0.28f + activeEnergy * 0.16f),
                        accentGlow.copy(alpha = 0.12f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = radius
                ),
                radius = radius,
                center = center
            )

            // Outer telemetry tick marks (48 radial ticks)
            val tickOuter = radius * 0.96f
            val tickCount = 48
            for (i in 0 until tickCount) {
                val deg = i * (360f / tickCount)
                val rad = deg * (PI / 180.0)
                val isMajor = i % 6 == 0
                val waveBoost = (sin(rad * 4.0 + wavePhase) * 0.5 + 0.5).toFloat()
                val tickLen = if (isMajor) {
                    radius * (0.065f + activeEnergy * 0.028f)
                } else {
                    radius * (0.025f + waveBoost * activeEnergy * 0.048f)
                }
                val start = Offset(
                    x = center.x + cos(rad).toFloat() * (tickOuter - tickLen),
                    y = center.y + sin(rad).toFloat() * (tickOuter - tickLen)
                )
                val end = Offset(
                    x = center.x + cos(rad).toFloat() * tickOuter,
                    y = center.y + sin(rad).toFloat() * tickOuter
                )
                drawLine(
                    color = if (isMajor) primaryGlow.copy(alpha = 0.85f) else accentGlow.copy(alpha = 0.3f + activeEnergy * 0.35f),
                    start = start,
                    end = end,
                    strokeWidth = if (isMajor) 3f else 1.8f,
                    cap = StrokeCap.Round
                )
            }

            // Outer segmented rotating arcs
            rotate(degrees = outerAngle, pivot = center) {
                val arcRadius = radius * 0.83f
                val arcRect = Size(arcRadius * 2f, arcRadius * 2f)
                val topLeft = Offset(center.x - arcRadius, center.y - arcRadius)
                val stroke = Stroke(width = 3.5f, cap = StrokeCap.Round)

                drawArc(
                    color = primaryGlow.copy(alpha = 0.85f),
                    startAngle = 0f,
                    sweepAngle = 72f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcRect,
                    style = stroke
                )
                drawArc(
                    color = accentGlow.copy(alpha = 0.65f),
                    startAngle = 115f,
                    sweepAngle = 86f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcRect,
                    style = stroke
                )
                drawArc(
                    color = primaryGlow.copy(alpha = 0.45f),
                    startAngle = 240f,
                    sweepAngle = 90f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcRect,
                    style = stroke
                )
            }

            // Counter-rotating inner orbital ring
            rotate(degrees = innerAngle, pivot = center) {
                val innerR = radius * 0.72f
                val innerRect = Size(innerR * 2f, innerR * 2f)
                val innerTopLeft = Offset(center.x - innerR, center.y - innerR)
                val stroke = Stroke(width = 2.6f, cap = StrokeCap.Round)

                drawArc(
                    color = accentGlow.copy(alpha = 0.8f),
                    startAngle = 20f,
                    sweepAngle = 110f,
                    useCenter = false,
                    topLeft = innerTopLeft,
                    size = innerRect,
                    style = stroke
                )
                drawArc(
                    color = primaryGlow.copy(alpha = 0.7f),
                    startAngle = 190f,
                    sweepAngle = 120f,
                    useCenter = false,
                    topLeft = innerTopLeft,
                    size = innerRect,
                    style = stroke
                )
            }
        }

        // Crystalline holographic core avatar
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(orbSize * 0.60f)
                .scale(coreScale)
                .clip(CircleShape)
        ) {
            AsyncImage(
                model = R.drawable.img_maya_avatar_1798206646223,
                contentDescription = stringResource(R.string.cd_maya_avatar),
                placeholder = previewPainter,
                error = previewPainter,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            // Subtle state-tinted energy rim overlay
            val rimColor = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.35f)
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawCircle(
                    color = primaryGlow.copy(alpha = 0.14f + activeEnergy * 0.14f),
                    radius = size.minDimension / 2f
                )
                drawCircle(
                    color = rimColor,
                    radius = size.minDimension / 2f - 1.5f,
                    style = Stroke(width = 2.5f)
                )
            }
        }
    }
}

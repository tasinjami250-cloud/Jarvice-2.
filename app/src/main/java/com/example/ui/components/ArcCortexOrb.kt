package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ai.OrbState
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun ArcCortexOrb(
    orbState: OrbState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 152.dp,
    statusOverride: String = ""
) {
    val primary = MaterialTheme.colorScheme.primary
    val gold = MaterialTheme.colorScheme.secondary
    val crimson = MaterialTheme.colorScheme.error
    val emerald = MaterialTheme.colorScheme.tertiary
    val surfaceObsidian = MaterialTheme.colorScheme.surface
    val cardDeep = MaterialTheme.colorScheme.surfaceContainerLowest
    val borderColor = MaterialTheme.colorScheme.outlineVariant

    val targetColor = when (orbState) {
        OrbState.IDLE -> primary
        OrbState.LISTENING -> emerald
        OrbState.THINKING -> primary
        OrbState.EXECUTING -> gold
        OrbState.SPEAKING -> primary
        OrbState.AWAITING_CONFIRM -> gold
        OrbState.ALERT -> crimson
    }

    val coreColor by animateColorAsState(
        targetValue = targetColor,
        animationSpec = tween(320),
        label = "orb_color"
    )

    val secondaryAccent by animateColorAsState(
        targetValue = if (orbState == OrbState.ALERT) crimson else gold,
        animationSpec = tween(360),
        label = "orb_secondary_color"
    )

    val speedFactor = when (orbState) {
        OrbState.IDLE -> 1f
        OrbState.LISTENING -> 2.1f
        OrbState.THINKING -> 3.0f
        OrbState.EXECUTING -> 3.6f
        OrbState.SPEAKING -> 2.4f
        OrbState.AWAITING_CONFIRM -> 1.4f
        OrbState.ALERT -> 4.0f
    }

    val infinite = rememberInfiniteTransition(label = "arc_orb")
    val outerAngle by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween((16000 / speedFactor).toInt().coerceAtLeast(2800), easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "outer_angle"
    )
    val innerAngle by infinite.animateFloat(
        initialValue = 360f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween((10500 / speedFactor).toInt().coerceAtLeast(2000), easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "inner_angle"
    )
    val pulse by infinite.animateFloat(
        initialValue = 0.90f,
        targetValue = if (orbState == OrbState.IDLE) 1.0f else 1.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(if (orbState == OrbState.IDLE) 2400 else 680, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )

    val statusText = statusOverride.ifBlank {
        when (orbState) {
            OrbState.IDLE -> stringResource(R.string.orb_idle)
            OrbState.LISTENING -> stringResource(R.string.orb_listening)
            OrbState.THINKING -> stringResource(R.string.orb_thinking)
            OrbState.EXECUTING -> stringResource(R.string.orb_executing)
            OrbState.SPEAKING -> stringResource(R.string.orb_speaking)
            OrbState.AWAITING_CONFIRM -> stringResource(R.string.orb_confirm)
            OrbState.ALERT -> stringResource(R.string.orb_alert)
        }
    }

    val orbCd = stringResource(R.string.cd_jarvis_orb)

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .testTag("jarvis_orb_button")
                .semantics { contentDescription = orbCd }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = ripple(bounded = true, color = coreColor),
                    onClick = onClick
                ),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.size(size)) {
                val cx = this.size.width / 2f
                val cy = this.size.height / 2f
                val maxR = minOf(cx, cy)

                // Deep aurora ambient bloom
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            coreColor.copy(alpha = 0.30f * pulse),
                            secondaryAccent.copy(alpha = 0.08f * pulse),
                            coreColor.copy(alpha = 0.04f),
                            Color.Transparent
                        ),
                        center = Offset(cx, cy),
                        radius = maxR
                    ),
                    radius = maxR,
                    center = Offset(cx, cy)
                )

                // Machined titanium outer housing disc
                val housingR = maxR * 0.80f
                drawCircle(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.22f),
                            borderColor.copy(alpha = 0.70f),
                            cardDeep.copy(alpha = 0.95f),
                            Color.White.copy(alpha = 0.14f)
                        ),
                        start = Offset(cx - housingR, cy - housingR),
                        end = Offset(cx + housingR, cy + housingR)
                    ),
                    radius = housingR,
                    center = Offset(cx, cy)
                )

                // Obsidian inner recess
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            surfaceObsidian.copy(alpha = 0.98f),
                            cardDeep
                        ),
                        center = Offset(cx, cy),
                        radius = housingR * 0.92f
                    ),
                    radius = housingR * 0.92f,
                    center = Offset(cx, cy)
                )

                // Chronograph micro-calibration bezel ticks
                rotate(degrees = outerAngle * 0.18f, pivot = Offset(cx, cy)) {
                    val tickR = maxR * 0.88f
                    for (i in 0 until 36) {
                        val angleRad = (i * 10.0) * (PI / 180.0)
                        val isMajor = i % 9 == 0
                        val isMid = i % 3 == 0
                        val innerTick = when {
                            isMajor -> tickR * 0.91f
                            isMid -> tickR * 0.94f
                            else -> tickR * 0.965f
                        }
                        drawLine(
                            color = when {
                                isMajor -> secondaryAccent.copy(alpha = 0.78f)
                                isMid -> coreColor.copy(alpha = 0.42f)
                                else -> Color.White.copy(alpha = 0.15f)
                            },
                            start = Offset(
                                cx + (cos(angleRad) * innerTick).toFloat(),
                                cy + (sin(angleRad) * innerTick).toFloat()
                            ),
                            end = Offset(
                                cx + (cos(angleRad) * tickR).toFloat(),
                                cy + (sin(angleRad) * tickR).toFloat()
                            ),
                            strokeWidth = if (isMajor) 2.6f else if (isMid) 1.6f else 1.0f,
                            cap = StrokeCap.Round
                        )
                    }
                }

                // Liquid sweep-gradient primary sapphire ring
                rotate(degrees = outerAngle, pivot = Offset(cx, cy)) {
                    val r = maxR * 0.67f
                    val arcSize = Size(r * 2f, r * 2f)
                    val topLeft = Offset(cx - r, cy - r)
                    drawCircle(
                        brush = Brush.sweepGradient(
                            colors = listOf(
                                coreColor.copy(alpha = 0.15f),
                                coreColor.copy(alpha = 0.95f),
                                Color.White.copy(alpha = 0.90f),
                                coreColor.copy(alpha = 0.30f),
                                coreColor.copy(alpha = 0.15f)
                            ),
                            center = Offset(cx, cy)
                        ),
                        radius = r,
                        center = Offset(cx, cy),
                        style = Stroke(width = maxR * 0.048f)
                    )
                    // Subtle luminous trailing highlight arc
                    drawArc(
                        color = coreColor.copy(alpha = 0.95f),
                        startAngle = 0f,
                        sweepAngle = 72f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = maxR * 0.06f, cap = StrokeCap.Round)
                    )
                }

                // Counter-rotating champagne-gold precision filament
                rotate(degrees = innerAngle, pivot = Offset(cx, cy)) {
                    val r = maxR * 0.54f
                    val arcSize = Size(r * 2f, r * 2f)
                    val topLeft = Offset(cx - r, cy - r)
                    drawCircle(
                        color = secondaryAccent.copy(alpha = 0.24f),
                        radius = r,
                        center = Offset(cx, cy),
                        style = Stroke(width = maxR * 0.016f)
                    )
                    for (seg in 0 until 2) {
                        drawArc(
                            color = secondaryAccent.copy(alpha = 0.85f),
                            startAngle = seg * 180f + 24f,
                            sweepAngle = 112f,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = maxR * 0.022f, cap = StrokeCap.Round)
                        )
                    }
                }

                // Optical glass lens aperture core
                val lensR = maxR * 0.40f * pulse
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            coreColor.copy(alpha = 0.42f),
                            coreColor.copy(alpha = 0.12f),
                            surfaceObsidian.copy(alpha = 0.92f)
                        ),
                        center = Offset(cx - lensR * 0.18f, cy - lensR * 0.18f),
                        radius = lensR * 1.15f
                    ),
                    radius = lensR,
                    center = Offset(cx, cy)
                )
                drawCircle(
                    color = coreColor.copy(alpha = 0.72f),
                    radius = lensR,
                    center = Offset(cx, cy),
                    style = Stroke(width = 1.8f)
                )

                // Crisp specular glass reflection arc (top-left)
                drawArc(
                    color = Color.White.copy(alpha = 0.52f),
                    startAngle = 205f,
                    sweepAngle = 72f,
                    useCenter = false,
                    topLeft = Offset(cx - lensR * 0.76f, cy - lensR * 0.76f),
                    size = Size(lensR * 1.52f, lensR * 1.52f),
                    style = Stroke(width = maxR * 0.024f, cap = StrokeCap.Round)
                )

                // Inner iris jewel core
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.95f),
                            coreColor,
                            coreColor.copy(alpha = 0.25f)
                        ),
                        center = Offset(cx, cy),
                        radius = maxR * 0.14f * pulse
                    ),
                    radius = maxR * 0.125f * pulse,
                    center = Offset(cx, cy)
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Refined translucent status pill with live indicator dot
        Surface(
            color = coreColor.copy(alpha = 0.10f),
            border = BorderStroke(1.dp, coreColor.copy(alpha = 0.32f)),
            shape = CircleShape
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(coreColor)
                )
                Text(
                    text = statusText.uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = coreColor
                )
            }
        }
    }
}

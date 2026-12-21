package cfd.teddynunyah.pulse.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import cfd.teddynunyah.pulse.ui.theme.PulsePrimary
import cfd.teddynunyah.pulse.ui.theme.PulseSecondary
import cfd.teddynunyah.pulse.ui.theme.PulseSurfaceVariant

@Composable
fun PowerButton(
    isRunning: Boolean,
    intensity: Float,
    speed: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cycleMs = ((1350 / speed.coerceIn(0.5f, 2.5f)).toInt()).coerceIn(450, 2200)
    val infiniteTransition = rememberInfiniteTransition(label = "pulseRings")

    val ringOne by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = cycleMs, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "ringOne"
    )
    val ringTwo by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = cycleMs, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
            initialStartOffset = androidx.compose.animation.core.StartOffset(cycleMs / 2)
        ),
        label = "ringTwo"
    )
    val breathe by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.055f + (intensity * 0.025f),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = cycleMs / 2, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "breathe"
    )

    val buttonScale by animateFloatAsState(
        targetValue = if (isRunning) breathe else 1f,
        label = "buttonScale"
    )
    val iconTint by animateColorAsState(
        targetValue = if (isRunning) Color.White else PulsePrimary,
        label = "iconTint"
    )

    Box(
        modifier = modifier.size(210.dp),
        contentAlignment = Alignment.Center
    ) {
        // Animated expanding ripple rings while active
        Canvas(modifier = Modifier.size(210.dp)) {
            if (isRunning) {
                val baseRadius = size.minDimension * 0.28f
                val maxExpand = size.minDimension * 0.22f
                listOf(ringOne, ringTwo).forEach { progress ->
                    val alpha = (1f - progress) * (0.45f + intensity * 0.25f)
                    val radius = baseRadius + (maxExpand * progress)
                    drawCircle(
                        color = PulsePrimary.copy(alpha = alpha.coerceIn(0f, 1f)),
                        radius = radius
                    )
                }
            } else {
                drawCircle(
                    color = PulseSecondary.copy(alpha = 0.09f),
                    radius = size.minDimension * 0.36f
                )
            }
        }

        // Core circular power button
        Box(
            modifier = Modifier
                .size(124.dp)
                .scale(buttonScale)
                .clip(CircleShape)
                .background(
                    brush = if (isRunning) {
                        Brush.linearGradient(listOf(PulsePrimary, PulseSecondary))
                    } else {
                        Brush.linearGradient(listOf(PulseSurfaceVariant, Color(0xFF1F172A)))
                    }
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onClick
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.PowerSettingsNew,
                contentDescription = if (isRunning) "Stop" else "Start",
                tint = iconTint,
                modifier = Modifier.size(54.dp)
            )
        }
    }
}

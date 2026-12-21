package cfd.teddynunyah.pulse.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cfd.teddynunyah.pulse.data.VibrationPattern
import cfd.teddynunyah.pulse.ui.theme.PulseOutline
import cfd.teddynunyah.pulse.ui.theme.PulsePrimary
import cfd.teddynunyah.pulse.ui.theme.PulseSecondary
import cfd.teddynunyah.pulse.ui.theme.PulseSurface
import cfd.teddynunyah.pulse.ui.theme.PulseSurfaceVariant
import cfd.teddynunyah.pulse.ui.theme.PulseTextPrimary
import cfd.teddynunyah.pulse.ui.theme.PulseTextSecondary

@Composable
fun PatternCard(
    pattern: VibrationPattern,
    isSelected: Boolean,
    onClick: () -> Unit,
    onDelete: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val borderColor by animateColorAsState(
        targetValue = if (isSelected) PulsePrimary else PulseOutline.copy(alpha = 0.6f),
        label = "patternBorder"
    )
    val bgColor by animateColorAsState(
        targetValue = if (isSelected) PulseSurfaceVariant else PulseSurface,
        label = "patternBg"
    )

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        color = bgColor,
        border = BorderStroke(if (isSelected) 1.5.dp else 1.dp, borderColor)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = pattern.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                        color = if (isSelected) PulsePrimary else PulseTextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = pattern.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = PulseTextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (pattern.isCustom && onDelete != null) {
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Delete pattern",
                            tint = PulseTextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Mini waveform visualizer bars
            val bars = pattern.previewBars.take(16)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(22.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                bars.forEach { level ->
                    val barHeight = (4f + level * 18f).dp
                    val barModifier = Modifier
                        .weight(1f)
                        .height(barHeight)
                        .clip(RoundedCornerShape(3.dp))
                    Box(
                        modifier = if (isSelected) {
                            barModifier.background(
                                Brush.verticalGradient(listOf(PulsePrimary, PulseSecondary))
                            )
                        } else {
                            barModifier.background(
                                PulseTextSecondary.copy(alpha = if (level < 0.05f) 0.14f else 0.4f)
                            )
                        }
                    )
                }
            }
        }
    }
}

package cfd.teddynunyah.pulse.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import cfd.teddynunyah.pulse.ui.theme.PulseOutline
import cfd.teddynunyah.pulse.ui.theme.PulsePrimary
import cfd.teddynunyah.pulse.ui.theme.PulseSecondary
import cfd.teddynunyah.pulse.ui.theme.PulseSurface
import cfd.teddynunyah.pulse.ui.theme.PulseSurfaceVariant
import cfd.teddynunyah.pulse.ui.theme.PulseTextPrimary
import cfd.teddynunyah.pulse.ui.theme.PulseTextSecondary

private data class RecordedStep(
    val durationMs: Long,
    val amplitude: Int
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomPatternSheet(
    onDismiss: () -> Unit,
    onPreviewBuzz: (durationMs: Long, amplitude: Int) -> Unit,
    onStopPreview: () -> Unit,
    onSave: (name: String, timings: LongArray, amplitudes: IntArray) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var patternName by remember { mutableStateOf("") }
    var isHolding by remember { mutableStateOf(false) }
    var pressStartMs by remember { mutableLongStateOf(0L) }
    var lastReleaseMs by remember { mutableLongStateOf(0L) }
    val steps = remember { mutableStateListOf<RecordedStep>() }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = PulseSurface,
        contentColor = PulseTextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "Create Custom Pattern",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Tap or hold the pad below to record your rhythm. Pauses between taps are saved automatically.",
                style = MaterialTheme.typography.bodySmall,
                color = PulseTextSecondary
            )

            OutlinedTextField(
                value = patternName,
                onValueChange = { patternName = it.take(24) },
                label = { Text("Pattern name") },
                placeholder = { Text("e.g. Slow Tease") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = PulsePrimary,
                    unfocusedBorderColor = PulseOutline,
                    focusedLabelColor = PulsePrimary,
                    unfocusedLabelColor = PulseTextSecondary,
                    focusedTextColor = PulseTextPrimary,
                    unfocusedTextColor = PulseTextPrimary
                )
            )

            // Interactive tap-and-hold recording pad
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(140.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(
                        brush = if (isHolding) {
                            Brush.linearGradient(listOf(PulsePrimary, PulseSecondary))
                        } else {
                            Brush.linearGradient(listOf(PulseSurfaceVariant, Color(0xFF1F172A)))
                        }
                    )
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onPress = {
                                val downTime = System.currentTimeMillis()
                                if (steps.isNotEmpty() && lastReleaseMs > 0L) {
                                    val gap = (downTime - lastReleaseMs).coerceIn(40L, 1200L)
                                    steps.add(RecordedStep(gap, 0))
                                }
                                pressStartMs = downTime
                                isHolding = true
                                onPreviewBuzz(2500L, 225)
                                tryAwaitRelease()
                                val upTime = System.currentTimeMillis()
                                isHolding = false
                                lastReleaseMs = upTime
                                val holdDuration = (upTime - pressStartMs).coerceIn(60L, 1800L)
                                steps.add(RecordedStep(holdDuration, 240))
                                onStopPreview()
                            }
                        )
                    },
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = if (isHolding) "Recording…" else "Tap or Hold to Record",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (isHolding) Color.White else PulsePrimary
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "${steps.count { it.amplitude > 0 }} beats recorded",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isHolding) Color.White.copy(alpha = 0.85f) else PulseTextSecondary
                    )
                }
            }

            // Recorded step preview strip
            if (steps.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(28.dp),
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    verticalAlignment = Alignment.Bottom
                ) {
                    steps.takeLast(24).forEach { step ->
                        Box(
                            modifier = Modifier
                                .weight((step.durationMs / 100f).coerceIn(0.4f, 3f))
                                .height(if (step.amplitude > 0) 24.dp else 6.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(
                                    if (step.amplitude > 0) PulsePrimary
                                    else PulseOutline
                                )
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        steps.clear()
                        lastReleaseMs = 0L
                    },
                    modifier = Modifier.weight(1f),
                    enabled = steps.isNotEmpty()
                ) {
                    Text("Clear")
                }
                Button(
                    onClick = {
                        val finalSteps = if (steps.last().amplitude > 0) {
                            steps + RecordedStep(180L, 0)
                        } else {
                            steps.toList()
                        }
                        onSave(
                            patternName.ifBlank { "My Pattern" },
                            LongArray(finalSteps.size) { i -> finalSteps[i].durationMs },
                            IntArray(finalSteps.size) { i -> finalSteps[i].amplitude }
                        )
                    },
                    modifier = Modifier.weight(1.5f),
                    enabled = steps.any { it.amplitude > 0 },
                    colors = ButtonDefaults.buttonColors(containerColor = PulsePrimary)
                ) {
                    Text("Save Pattern", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

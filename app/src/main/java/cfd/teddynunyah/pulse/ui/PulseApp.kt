package cfd.teddynunyah.pulse.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import cfd.teddynunyah.pulse.data.VibrationPattern
import cfd.teddynunyah.pulse.service.OutputTarget
import cfd.teddynunyah.pulse.ui.components.CustomPatternSheet
import cfd.teddynunyah.pulse.ui.components.LockOverlay
import cfd.teddynunyah.pulse.ui.components.PatternCard
import cfd.teddynunyah.pulse.ui.components.PowerButton
import cfd.teddynunyah.pulse.ui.theme.PulseBackground
import cfd.teddynunyah.pulse.ui.theme.PulseOutline
import cfd.teddynunyah.pulse.ui.theme.PulsePrimary
import cfd.teddynunyah.pulse.ui.theme.PulseSecondary
import cfd.teddynunyah.pulse.ui.theme.PulseSurface
import cfd.teddynunyah.pulse.ui.theme.PulseSurfaceVariant
import cfd.teddynunyah.pulse.ui.theme.PulseTextPrimary
import cfd.teddynunyah.pulse.ui.theme.PulseTextSecondary
import kotlin.math.roundToInt

@Composable
fun PulseApp(
    state: PulseUiState,
    onTogglePower: () -> Unit,
    onSelectPattern: (VibrationPattern) -> Unit,
    onIntensityChange: (Float) -> Unit,
    onSpeedChange: (Float) -> Unit,
    onCycleTimer: () -> Unit,
    onToggleKeepScreenOn: () -> Unit,
    onLockScreen: () -> Unit,
    onUnlockScreen: () -> Unit,
    onOpenCustomBuilder: () -> Unit,
    onDismissCustomBuilder: () -> Unit,
    onPreviewBuzz: (Long, Int) -> Unit,
    onStopPreview: () -> Unit,
    onSaveCustomPattern: (String, LongArray, IntArray) -> Unit,
    onDeleteCustomPattern: (VibrationPattern) -> Unit,
    onSelectOutputTarget: (OutputTarget) -> Unit,
    onTestController: () -> Unit,
    onRequestUsbPermission: () -> Unit,
    onRefreshControllers: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        PulseBackground,
                        PulseBackground,
                        PulseSurface.copy(alpha = 0.7f)
                    )
                )
            )
    ) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Top bar
            item(span = { GridItemSpan(2) }) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "PULSE",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.ExtraBold,
                            color = PulseTextPrimary
                        )
                        Text(
                            text = state.selectedPattern?.let {
                                if (state.isRunning) "Playing · ${it.name}" else "Ready · ${it.name}"
                            } ?: "Ready",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (state.isRunning) PulsePrimary else PulseTextSecondary
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        IconButton(onClick = onToggleKeepScreenOn) {
                            Icon(
                                imageVector = Icons.Rounded.WbSunny,
                                contentDescription = "Keep screen on",
                                tint = if (state.keepScreenOn) PulsePrimary else PulseTextSecondary
                            )
                        }
                        IconButton(onClick = onLockScreen) {
                            Icon(
                                imageVector = Icons.Rounded.LockOpen,
                                contentDescription = "Lock screen",
                                tint = PulseTextPrimary
                            )
                        }
                    }
                }
            }

            // Hardware status banner if needed
            if (!state.hasVibrator || !state.hasAmplitudeControl) {
                item(span = { GridItemSpan(2) }) {
                    Surface(
                        color = PulseSurfaceVariant,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Vibration,
                                contentDescription = null,
                                tint = PulseSecondary,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = if (!state.hasVibrator) {
                                    "No vibration motor detected on this device (emulator mode)."
                                } else {
                                    "Basic motor detected — intensity uses pulse-width smoothing."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = PulseTextSecondary
                            )
                        }
                    }
                }
            }

            // Power button centerpiece
            item(span = { GridItemSpan(2) }) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    PowerButton(
                        isRunning = state.isRunning,
                        intensity = state.intensity,
                        speed = state.speed,
                        onClick = onTogglePower
                    )

                    if (state.isRunning && state.remainingSeconds > 0) {
                        Text(
                            text = "Auto-stop in ${formatDuration(state.remainingSeconds)}",
                            style = MaterialTheme.typography.labelLarge,
                            color = PulsePrimary
                        )
                    } else {
                        Text(
                            text = if (state.isRunning) "Tap to stop" else "Tap to start",
                            style = MaterialTheme.typography.labelMedium,
                            color = PulseTextSecondary
                        )
                    }
                }
            }

            // Intensity & Speed controls
            item(span = { GridItemSpan(2) }) {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = PulseSurface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // Intensity slider
                        ControlSliderRow(
                            icon = Icons.Rounded.Bolt,
                            label = "Intensity",
                            valueText = "${(state.intensity * 100).roundToInt()}%",
                            value = state.intensity,
                            valueRange = 0.05f..1.0f,
                            onValueChange = onIntensityChange
                        )

                        // Speed slider
                        ControlSliderRow(
                            icon = Icons.Rounded.Speed,
                            label = "Speed",
                            valueText = String.format("%.1fx", state.speed),
                            value = state.speed,
                            valueRange = 0.5f..2.5f,
                            onValueChange = onSpeedChange
                        )

                        // Quick utility chips
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChip(
                                selected = state.timerMinutes > 0,
                                onClick = onCycleTimer,
                                label = {
                                    Text(
                                        if (state.timerMinutes == 0) "Timer: Off"
                                        else "Timer: ${state.timerMinutes}m"
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.Timer,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = PulsePrimary.copy(alpha = 0.2f),
                                    selectedLabelColor = PulsePrimary,
                                    selectedLeadingIconColor = PulsePrimary
                                )
                            )

                            AssistChip(
                                onClick = onOpenCustomBuilder,
                                label = { Text("New Pattern") },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.Add,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                colors = AssistChipDefaults.assistChipColors(
                                    labelColor = PulseTextPrimary,
                                    leadingIconContentColor = PulseSecondary
                                )
                            )
                        }
                    }
                }
            }

            // Controller connection & output target card
            item(span = { GridItemSpan(2) }) {
                ControllerStatusCard(
                    state = state,
                    onSelectTarget = onSelectOutputTarget,
                    onTestController = onTestController,
                    onRequestUsbPermission = onRequestUsbPermission,
                    onRefresh = onRefreshControllers
                )
            }

            // Section header
            item(span = { GridItemSpan(2) }) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "PATTERNS",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = PulseTextSecondary,
                    modifier = Modifier.padding(start = 4.dp)
                )
            }

            // Custom patterns first (if any)
            items(state.customPatterns, key = { it.id }) { pattern ->
                PatternCard(
                    pattern = pattern,
                    isSelected = state.selectedPattern?.id == pattern.id,
                    onClick = { onSelectPattern(pattern) },
                    onDelete = { onDeleteCustomPattern(pattern) }
                )
            }

            // Built-in patterns
            items(state.builtInPatterns, key = { it.id }) { pattern ->
                PatternCard(
                    pattern = pattern,
                    isSelected = state.selectedPattern?.id == pattern.id,
                    onClick = { onSelectPattern(pattern) }
                )
            }

            item(span = { GridItemSpan(2) }) {
                Spacer(modifier = Modifier.height(12.dp))
            }
        }

        // Touch-guard lock overlay
        AnimatedVisibility(
            visible = state.isScreenLocked,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            LockOverlay(onUnlock = onUnlockScreen)
        }

        // Custom pattern recorder sheet
        if (state.showCustomBuilder) {
            CustomPatternSheet(
                onDismiss = {
                    onStopPreview()
                    onDismissCustomBuilder()
                },
                onPreviewBuzz = onPreviewBuzz,
                onStopPreview = onStopPreview,
                onSave = onSaveCustomPattern
            )
        }
    }
}

@Composable
private fun ControlSliderRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = PulsePrimary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = PulseTextPrimary
                )
            }
            Text(
                text = valueText,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
                color = PulsePrimary
            )
        }

        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            colors = SliderDefaults.colors(
                thumbColor = PulsePrimary,
                activeTrackColor = PulsePrimary,
                inactiveTrackColor = PulseOutline
            )
        )
    }
}

@Composable
private fun ControllerStatusCard(
    state: PulseUiState,
    onSelectTarget: (OutputTarget) -> Unit,
    onTestController: () -> Unit,
    onRequestUsbPermission: () -> Unit,
    onRefresh: () -> Unit
) {
    val controllers = state.controllers
    val isConnected = controllers.isNotEmpty()
    val primary = controllers.firstOrNull()
    val needsPermission = primary?.needsPermission == true
    val bluetoothFallback = state.bluetoothFallbackName

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = PulseSurface,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SportsEsports,
                        contentDescription = null,
                        tint = if (isConnected) PulsePrimary else PulseTextSecondary,
                        modifier = Modifier.size(22.dp)
                    )
                    Column {
                        Text(
                            text = when {
                                primary != null -> primary.name
                                bluetoothFallback != null -> bluetoothFallback
                                else -> "No Controller Connected"
                            },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = PulseTextPrimary
                        )
                        Text(
                            text = when {
                                primary != null && needsPermission -> "USB-C detected · Tap Grant USB to enable motors"
                                primary != null -> {
                                    val mode = if (primary.isUsbDirect) "USB-C" else "OS Haptics"
                                    val countSuffix = if (controllers.size > 1) " (+${controllers.size - 1} more)" else ""
                                    "$mode · ${primary.motorCount} rumble motor${if (primary.motorCount == 1) "" else "s"} ready$countSuffix"
                                }
                                bluetoothFallback != null -> "Connected over Bluetooth (Android doesn't expose rumble — plug in via USB-C)"
                                else -> "Plug in Xbox controller via USB-C (or pair via Bluetooth)"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isConnected) PulsePrimary else PulseTextSecondary
                        )
                    }
                }

                when {
                    needsPermission -> {
                        TextButton(onClick = onRequestUsbPermission) {
                            Text("Grant USB", color = PulsePrimary, fontWeight = FontWeight.Bold)
                        }
                    }
                    isConnected -> {
                        TextButton(onClick = onTestController) {
                            Text("Test", color = PulsePrimary, fontWeight = FontWeight.Bold)
                        }
                    }
                    else -> {
                        IconButton(onClick = onRefresh) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Scan for controllers",
                                tint = PulseTextSecondary
                            )
                        }
                    }
                }
            }

            if (isConnected) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutputTarget.entries.forEach { target ->
                        val selected = state.outputTarget == target
                        FilterChip(
                            selected = selected,
                            onClick = { onSelectTarget(target) },
                            label = { Text(target.label) },
                            modifier = Modifier.weight(1f),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = PulsePrimary.copy(alpha = 0.2f),
                                selectedLabelColor = PulsePrimary
                            )
                        )
                    }
                }
            }
        }
    }
}

private fun formatDuration(totalSeconds: Int): String {
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return String.format("%d:%02d", minutes, seconds)
}

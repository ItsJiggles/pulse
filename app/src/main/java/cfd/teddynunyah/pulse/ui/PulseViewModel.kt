package cfd.teddynunyah.pulse.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import cfd.teddynunyah.pulse.data.PatternRepository
import cfd.teddynunyah.pulse.data.VibrationPattern
import cfd.teddynunyah.pulse.service.ConnectedController
import cfd.teddynunyah.pulse.service.OutputTarget
import cfd.teddynunyah.pulse.service.VibrationEngine
import cfd.teddynunyah.pulse.service.VibrationService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PulseUiState(
    val builtInPatterns: List<VibrationPattern> = emptyList(),
    val customPatterns: List<VibrationPattern> = emptyList(),
    val selectedPattern: VibrationPattern? = null,
    val isRunning: Boolean = false,
    val intensity: Float = 0.85f,
    val speed: Float = 1.0f,
    val timerMinutes: Int = 0, // 0 = off
    val remainingSeconds: Int = 0,
    val isScreenLocked: Boolean = false,
    val keepScreenOn: Boolean = true,
    val hasVibrator: Boolean = true,
    val hasAmplitudeControl: Boolean = true,
    val showCustomBuilder: Boolean = false,
    val controllers: List<ConnectedController> = emptyList(),
    val bluetoothFallbackName: String? = null,
    val outputTarget: OutputTarget = OutputTarget.PHONE
) {
    val allPatterns: List<VibrationPattern>
        get() = builtInPatterns + customPatterns
}

class PulseViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = PatternRepository(application)
    private val engine = VibrationEngine(application)

    private val _uiState = MutableStateFlow(
        PulseUiState(
            builtInPatterns = repository.builtInPatterns,
            customPatterns = repository.loadCustomPatterns(),
            selectedPattern = repository.builtInPatterns.first(),
            hasVibrator = engine.hasVibrator,
            hasAmplitudeControl = engine.hasAmplitudeControl,
            controllers = engine.controllerManager.controllers.value,
            outputTarget = if (engine.controllerManager.controllers.value.isNotEmpty()) {
                OutputTarget.BOTH
            } else {
                OutputTarget.PHONE
            }
        )
    )
    val uiState: StateFlow<PulseUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            engine.controllerManager.controllers.collect { list ->
                val prevTarget = _uiState.value.outputTarget
                val hadControllers = _uiState.value.controllers.isNotEmpty()
                val nextTarget = when {
                    list.isEmpty() -> OutputTarget.PHONE
                    !hadControllers && prevTarget == OutputTarget.PHONE -> OutputTarget.BOTH
                    else -> prevTarget
                }
                _uiState.update { it.copy(controllers = list, outputTarget = nextTarget) }
                if (_uiState.value.isRunning && nextTarget != prevTarget) {
                    VibrationService.update(getApplication(), target = nextTarget)
                }
            }
        }
        viewModelScope.launch {
            engine.controllerManager.bluetoothFallbackName.collect { name ->
                _uiState.update { it.copy(bluetoothFallbackName = name) }
            }
        }
        viewModelScope.launch {
            VibrationService.isRunning.collect { running ->
                _uiState.update { it.copy(isRunning = running) }
            }
        }
        viewModelScope.launch {
            VibrationService.remainingSeconds.collect { remaining ->
                _uiState.update { it.copy(remainingSeconds = remaining) }
            }
        }
        viewModelScope.launch {
            VibrationService.activePatternId.collect { id ->
                if (id != null) {
                    _uiState.update { state ->
                        val found = state.allPatterns.firstOrNull { it.id == id }
                        if (found != null) state.copy(selectedPattern = found) else state
                    }
                }
            }
        }
    }

    fun togglePower() {
        val state = _uiState.value
        val ctx = getApplication<Application>()
        if (state.isRunning) {
            VibrationService.stop(ctx)
        } else {
            val pattern = state.selectedPattern ?: return
            VibrationService.start(
                context = ctx,
                pattern = pattern,
                intensity = state.intensity,
                speed = state.speed,
                timerSeconds = state.timerMinutes * 60,
                target = state.outputTarget
            )
        }
    }

    fun selectPattern(pattern: VibrationPattern) {
        val state = _uiState.value
        _uiState.update { it.copy(selectedPattern = pattern) }
        if (state.isRunning) {
            VibrationService.update(getApplication(), pattern = pattern)
        }
    }

    fun setIntensity(value: Float) {
        val clamped = value.coerceIn(0.05f, 1.0f)
        _uiState.update { it.copy(intensity = clamped) }
        if (_uiState.value.isRunning) {
            VibrationService.update(getApplication(), intensity = clamped)
        }
    }

    fun setSpeed(value: Float) {
        val clamped = value.coerceIn(0.5f, 2.5f)
        _uiState.update { it.copy(speed = clamped) }
        if (_uiState.value.isRunning) {
            VibrationService.update(getApplication(), speed = clamped)
        }
    }

    fun setOutputTarget(target: OutputTarget) {
        if (target != OutputTarget.PHONE && _uiState.value.controllers.isEmpty()) return
        _uiState.update { it.copy(outputTarget = target) }
        if (_uiState.value.isRunning) {
            VibrationService.update(getApplication(), target = target)
        }
    }

    fun testController() {
        engine.controllerManager.pulseOnce(350L, 255)
    }

    fun requestUsbPermission() {
        engine.controllerManager.requestUsbPermission()
    }

    fun refreshControllers() {
        engine.controllerManager.refresh()
    }

    fun cycleTimer() {
        val options = listOf(0, 5, 10, 15, 30)
        val current = _uiState.value.timerMinutes
        val next = options[(options.indexOf(current) + 1) % options.size]
        _uiState.update { it.copy(timerMinutes = next) }
        if (_uiState.value.isRunning) {
            VibrationService.updateTimer(getApplication(), next * 60)
        }
    }

    fun setScreenLocked(locked: Boolean) {
        _uiState.update { it.copy(isScreenLocked = locked) }
    }

    fun toggleKeepScreenOn() {
        _uiState.update { it.copy(keepScreenOn = !it.keepScreenOn) }
    }

    fun setShowCustomBuilder(show: Boolean) {
        _uiState.update { it.copy(showCustomBuilder = show) }
    }

    fun previewCustomBuzz(durationMs: Long, amplitude: Int = 220) {
        engine.pulseOnce(durationMs, amplitude)
    }

    fun stopPreview() {
        engine.stop()
    }

    fun saveCustomPattern(name: String, timings: LongArray, amplitudes: IntArray) {
        val saved = repository.saveCustomPattern(name, timings, amplitudes)
        _uiState.update { state ->
            state.copy(
                customPatterns = state.customPatterns + saved,
                selectedPattern = saved,
                showCustomBuilder = false
            )
        }
        if (_uiState.value.isRunning) {
            VibrationService.update(getApplication(), pattern = saved)
        }
    }

    fun deleteCustomPattern(pattern: VibrationPattern) {
        repository.deleteCustomPattern(pattern.id)
        _uiState.update { state ->
            val remaining = state.customPatterns.filterNot { it.id == pattern.id }
            val newSelected = if (state.selectedPattern?.id == pattern.id) {
                state.builtInPatterns.first()
            } else {
                state.selectedPattern
            }
            state.copy(customPatterns = remaining, selectedPattern = newSelected)
        }
        if (_uiState.value.isRunning && _uiState.value.selectedPattern != null) {
            VibrationService.update(getApplication(), pattern = _uiState.value.selectedPattern)
        }
    }

    override fun onCleared() {
        engine.release()
        super.onCleared()
    }
}

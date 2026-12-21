package cfd.teddynunyah.pulse.service

import android.content.Context
import android.hardware.input.InputManager
import android.os.Build
import android.os.CombinedVibration
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.view.InputDevice
import cfd.teddynunyah.pulse.data.VibrationPattern
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class ConnectedController(
    val id: String,
    val name: String,
    val motorCount: Int,
    val hasAmplitudeControl: Boolean,
    val isUsbDirect: Boolean = false,
    val needsPermission: Boolean = false
)

/**
 * Discovers connected game controllers via both [InputManager] (Bluetooth / HID)
 * and [UsbXboxController] (direct USB-C GIP protocol for Xbox One / Series S|X).
 */
class ControllerManager(context: Context) {

    private val inputManager = context.getSystemService(Context.INPUT_SERVICE) as InputManager
    private val usbXbox = UsbXboxController(context)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _controllers = MutableStateFlow<List<ConnectedController>>(emptyList())
    val controllers: StateFlow<List<ConnectedController>> = _controllers.asStateFlow()

    private val _bluetoothFallbackName = MutableStateFlow<String?>(null)
    val bluetoothFallbackName: StateFlow<String?> = _bluetoothFallbackName.asStateFlow()

    private val deviceListener = object : InputManager.InputDeviceListener {
        override fun onInputDeviceAdded(deviceId: Int) = refresh()
        override fun onInputDeviceRemoved(deviceId: Int) = refresh()
        override fun onInputDeviceChanged(deviceId: Int) = refresh()
    }

    init {
        scope.launch {
            usbXbox.state.collect {
                rebuildList()
            }
        }
        refresh()
        inputManager.registerInputDeviceListener(
            deviceListener,
            Handler(Looper.getMainLooper())
        )
    }

    fun release() {
        inputManager.unregisterInputDeviceListener(deviceListener)
        usbXbox.release()
        scope.cancel()
    }

    fun refresh() {
        usbXbox.refresh()
        rebuildList()
    }

    fun requestUsbPermission() {
        usbXbox.requestPermission()
    }

    private fun rebuildList() {
        val list = mutableListOf<ConnectedController>()

        // 1. Direct USB-C Xbox GIP controller (works on Pixel even when InputDevice has 0 motors)
        val usb = usbXbox.state.value
        if (usb.device != null) {
            list.add(
                ConnectedController(
                    id = "usb_${usb.device.deviceId}",
                    name = usb.name,
                    motorCount = 4,
                    hasAmplitudeControl = true,
                    isUsbDirect = true,
                    needsPermission = !usb.hasPermission
                )
            )
        }

        // 2. Standard Android InputDevice.vibratorManager controllers
        var fallbackGamepadName: String? = null
        inputManager.inputDeviceIds.toList().forEach { id ->
            val device = InputDevice.getDevice(id) ?: return@forEach
            if (!isGameInput(device)) return@forEach

            val (motorCount, ampControl) = inspectMotors(device)
            if (motorCount > 0) {
                list.add(
                    ConnectedController(
                        id = "input_${device.id}",
                        name = device.name.ifBlank { "Game Controller" },
                        motorCount = motorCount,
                        hasAmplitudeControl = ampControl,
                        isUsbDirect = false,
                        needsPermission = false
                    )
                )
            } else if (usb.device == null && fallbackGamepadName == null) {
                fallbackGamepadName = device.name.ifBlank { "Game Controller" }
            }
        }

        _controllers.value = list
        _bluetoothFallbackName.value = if (list.isEmpty()) fallbackGamepadName else null
    }

    fun startPattern(
        pattern: VibrationPattern,
        intensity: Float,
        speed: Float,
        buildEffect: (hasAmplitudeControl: Boolean) -> VibrationEffect
    ) {
        val usb = usbXbox.state.value
        if (usb.device != null && usb.hasPermission) {
            usbXbox.startPattern(pattern, intensity, speed)
        }

        inputManager.inputDeviceIds.toList().forEach { id ->
            val device = InputDevice.getDevice(id) ?: return@forEach
            if (!isGameInput(device)) return@forEach
            val (motorCount, ampControl) = inspectMotors(device)
            if (motorCount == 0) return@forEach

            val effect = buildEffect(ampControl)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                device.vibratorManager.vibrate(CombinedVibration.createParallel(effect))
            } else {
                @Suppress("DEPRECATION")
                device.vibrator.vibrate(effect)
            }
        }
    }

    fun pulseOnce(durationMs: Long, amplitude: Int) {
        val usb = usbXbox.state.value
        if (usb.device != null) {
            usbXbox.pulseOnce(durationMs, amplitude)
        }

        val safeDuration = durationMs.coerceIn(30L, 2000L)
        val safeAmp = amplitude.coerceIn(1, 255)
        inputManager.inputDeviceIds.toList().forEach { id ->
            val device = InputDevice.getDevice(id) ?: return@forEach
            if (!isGameInput(device)) return@forEach
            val (motorCount, ampControl) = inspectMotors(device)
            if (motorCount == 0) return@forEach

            val effect = if (ampControl) {
                VibrationEffect.createOneShot(safeDuration, safeAmp)
            } else {
                VibrationEffect.createOneShot(safeDuration, VibrationEffect.DEFAULT_AMPLITUDE)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                device.vibratorManager.vibrate(CombinedVibration.createParallel(effect))
            } else {
                @Suppress("DEPRECATION")
                device.vibrator.vibrate(effect)
            }
        }
    }

    fun stopAll() {
        usbXbox.stop()
        inputManager.inputDeviceIds.forEach { id ->
            val device = InputDevice.getDevice(id) ?: return@forEach
            if (!isGameInput(device)) return@forEach
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                device.vibratorManager.cancel()
            } else {
                @Suppress("DEPRECATION")
                device.vibrator.cancel()
            }
        }
    }

    private fun isGameInput(device: InputDevice): Boolean {
        if (device.isVirtual) return false
        val sources = device.sources
        val isGamepad = (sources and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD
        val isJoystick = (sources and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
        return isGamepad || isJoystick
    }

    private fun inspectMotors(device: InputDevice): Pair<Int, Boolean> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = device.vibratorManager
            val ids = vm.vibratorIds
            if (ids.isNotEmpty()) {
                val amp = ids.any { vm.getVibrator(it).hasAmplitudeControl() }
                ids.size to amp
            } else if (vm.defaultVibrator.hasVibrator()) {
                1 to vm.defaultVibrator.hasAmplitudeControl()
            } else {
                0 to false
            }
        } else {
            @Suppress("DEPRECATION")
            val vib = device.vibrator
            if (vib.hasVibrator()) 1 to vib.hasAmplitudeControl() else 0 to false
        }
    }
}

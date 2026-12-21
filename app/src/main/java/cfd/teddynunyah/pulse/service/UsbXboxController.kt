package cfd.teddynunyah.pulse.service

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import android.os.Build
import androidx.core.content.ContextCompat
import cfd.teddynunyah.pulse.data.PatternRepository
import cfd.teddynunyah.pulse.data.VibrationPattern
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

data class UsbXboxState(
    val device: UsbDevice? = null,
    val name: String = "",
    val hasPermission: Boolean = false
)

/**
 * Direct USB Host (GIP) driver for Microsoft Xbox One / Xbox Series S|X controllers
 * connected over USB-C. Sends raw 13-byte GIP rumble packets to all 4 motors
 * (left grip, right grip, left trigger, right trigger) when Android's InputDevice
 * driver does not expose a VibratorManager.
 */
class UsbXboxController(private val context: Context) {

    private val usbManager = context.getSystemService(Context.USB_SERVICE) as UsbManager
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow(UsbXboxState())
    val state: StateFlow<UsbXboxState> = _state.asStateFlow()

    private var connection: UsbDeviceConnection? = null
    private var claimedInterface: UsbInterface? = null
    private var outEndpoint: UsbEndpoint? = null
    private var sequence: Byte = 0
    private var patternJob: Job? = null

    private val usbReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) {
            when (intent.action) {
                ACTION_USB_PERMISSION,
                UsbManager.ACTION_USB_DEVICE_ATTACHED,
                UsbManager.ACTION_USB_DEVICE_DETACHED -> {
                    refresh()
                }
            }
        }
    }

    init {
        val filter = IntentFilter().apply {
            addAction(ACTION_USB_PERMISSION)
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
        }
        ContextCompat.registerReceiver(
            context,
            usbReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        refresh()
    }

    fun release() {
        stop()
        closeConnection()
        runCatching { context.unregisterReceiver(usbReceiver) }
        scope.cancel()
    }

    fun refresh() {
        val xboxDevice = findXboxUsbDevice()
        if (xboxDevice == null) {
            closeConnection()
            _state.value = UsbXboxState()
            return
        }

        val permitted = usbManager.hasPermission(xboxDevice)
        if (!permitted) {
            closeConnection()
        }
        val label = listOfNotNull(
            xboxDevice.manufacturerName?.takeIf { it.isNotBlank() },
            xboxDevice.productName?.takeIf { it.isNotBlank() }
        ).joinToString(" ").ifBlank { "Xbox USB Controller" }

        _state.value = UsbXboxState(
            device = xboxDevice,
            name = label,
            hasPermission = permitted
        )
    }

    fun requestPermission() {
        val device = _state.value.device ?: findXboxUsbDevice() ?: return
        if (usbManager.hasPermission(device)) {
            refresh()
            return
        }
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        val intent = Intent(ACTION_USB_PERMISSION).setPackage(context.packageName)
        val pendingIntent = PendingIntent.getBroadcast(context, 0, intent, flags)
        usbManager.requestPermission(device, pendingIntent)
    }

    fun startPattern(pattern: VibrationPattern, intensity: Float, speed: Float) {
        patternJob?.cancel()
        val current = _state.value
        val device = current.device ?: return
        if (!usbManager.hasPermission(device)) return
        if (!ensureOpen(device)) return

        val clampedIntensity = intensity.coerceIn(0.05f, 1f)
        val clampedSpeed = speed.coerceIn(0.4f, 2.5f)

        patternJob = scope.launch {
            while (isActive) {
                val (rawTimings, rawAmps) = if (pattern.isRandom) {
                    PatternRepository.generateRandomWaveform()
                } else {
                    pattern.timings to pattern.amplitudes
                }

                for (i in rawTimings.indices) {
                    if (!isActive) break
                    val durationMs = (rawTimings[i] / clampedSpeed).roundToInt().coerceAtLeast(20).toLong()
                    val amp = rawAmps[i]
                    val level = if (amp <= 0) 0 else ((amp / 255f) * clampedIntensity * 100f).roundToInt().coerceIn(1, 100)
                    sendRumble(
                        strong = level,
                        weak = level,
                        leftTrigger = (level * 0.7f).roundToInt(),
                        rightTrigger = (level * 0.7f).roundToInt()
                    )
                    delay(durationMs)
                }
            }
        }
    }

    fun pulseOnce(durationMs: Long, amplitude: Int) {
        patternJob?.cancel()
        val device = _state.value.device ?: return
        if (!usbManager.hasPermission(device)) {
            requestPermission()
            return
        }
        if (!ensureOpen(device)) return

        val level = ((amplitude.coerceIn(1, 255) / 255f) * 100f).roundToInt().coerceIn(1, 100)
        patternJob = scope.launch {
            sendRumble(strong = level, weak = level, leftTrigger = level, rightTrigger = level)
            delay(durationMs.coerceIn(40L, 2000L))
            sendRumble(0, 0, 0, 0)
        }
    }

    fun stop() {
        patternJob?.cancel()
        patternJob = null
        sendRumble(0, 0, 0, 0)
    }

    private fun findXboxUsbDevice(): UsbDevice? {
        return usbManager.deviceList.values.firstOrNull { device ->
            if (device.vendorId != MICROSOFT_VENDOR_ID) return@firstOrNull false
            findGipInterfaceAndEndpoint(device) != null
        }
    }

    private fun findGipInterfaceAndEndpoint(device: UsbDevice): Pair<UsbInterface, UsbEndpoint>? {
        for (i in 0 until device.interfaceCount) {
            val iface = device.getInterface(i)
            val isGip = iface.interfaceClass == UsbConstants.USB_CLASS_VENDOR_SPEC &&
                iface.interfaceSubclass == 71 &&
                iface.interfaceProtocol == 208
            if (!isGip) continue

            for (e in 0 until iface.endpointCount) {
                val ep = iface.getEndpoint(e)
                if (ep.direction == UsbConstants.USB_DIR_OUT) {
                    return iface to ep
                }
            }
        }
        return null
    }

    @Synchronized
    private fun ensureOpen(device: UsbDevice): Boolean {
        if (connection != null && outEndpoint != null) return true
        val pair = findGipInterfaceAndEndpoint(device) ?: return false
        val conn = usbManager.openDevice(device) ?: return false
        if (!conn.claimInterface(pair.first, true)) {
            conn.close()
            return false
        }
        connection = conn
        claimedInterface = pair.first
        outEndpoint = pair.second
        return true
    }

    @Synchronized
    private fun closeConnection() {
        runCatching {
            claimedInterface?.let { iface -> connection?.releaseInterface(iface) }
        }
        runCatching { connection?.close() }
        connection = null
        claimedInterface = null
        outEndpoint = null
    }

    @Synchronized
    private fun sendRumble(strong: Int, weak: Int, leftTrigger: Int, rightTrigger: Int) {
        val conn = connection ?: return
        val ep = outEndpoint ?: return
        val seq = sequence++
        val packet = byteArrayOf(
            0x09, // GIP_CMD_RUMBLE
            0x00,
            seq,
            0x09, // Payload length
            0x00, // Sub-command
            0x0F, // Motor mask: all 4 motors
            leftTrigger.coerceIn(0, 100).toByte(),
            rightTrigger.coerceIn(0, 100).toByte(),
            strong.coerceIn(0, 100).toByte(),
            weak.coerceIn(0, 100).toByte(),
            0xFF.toByte(), // Duration (~2.55s)
            0x00,          // Off period
            0xEB.toByte()  // Repeat count
        )
        conn.bulkTransfer(ep, packet, packet.size, 100)
    }

    companion object {
        private const val MICROSOFT_VENDOR_ID = 0x045E
        private const val ACTION_USB_PERMISSION = "cfd.teddynunyah.pulse.USB_PERMISSION"
    }
}

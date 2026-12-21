package cfd.teddynunyah.pulse.service

import android.content.Context
import android.media.AudioAttributes
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import cfd.teddynunyah.pulse.data.PatternRepository
import cfd.teddynunyah.pulse.data.VibrationPattern
import kotlin.math.roundToInt

enum class OutputTarget(val label: String) {
    PHONE("Phone"),
    CONTROLLER("Controller"),
    BOTH("Both")
}

class VibrationEngine(context: Context) {

    val controllerManager = ControllerManager(context)

    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
        manager?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

    val hasVibrator: Boolean
        get() = vibrator?.hasVibrator() == true

    val hasAmplitudeControl: Boolean
        get() = hasVibrator && vibrator?.hasAmplitudeControl() == true

    fun start(
        pattern: VibrationPattern,
        intensity: Float,
        speed: Float,
        target: OutputTarget = OutputTarget.PHONE
    ) {
        val clampedIntensity = intensity.coerceIn(0.05f, 1f)
        val clampedSpeed = speed.coerceIn(0.4f, 2.5f)

        val (rawTimings, rawAmps) = if (pattern.isRandom) {
            PatternRepository.generateRandomWaveform()
        } else {
            pattern.timings to pattern.amplitudes
        }

        val scaledTimings = LongArray(rawTimings.size) { i ->
            (rawTimings[i] / clampedSpeed).roundToInt().coerceAtLeast(18).toLong()
        }

        val usePhone = target == OutputTarget.PHONE || target == OutputTarget.BOTH
        val useController = target == OutputTarget.CONTROLLER || target == OutputTarget.BOTH

        if (usePhone) {
            val vib = vibrator
            if (vib != null && vib.hasVibrator()) {
                val effect = buildEffect(scaledTimings, rawAmps, clampedIntensity, vib.hasAmplitudeControl())
                vibrateWithAttributes(vib, effect)
            }
        } else {
            vibrator?.cancel()
        }

        if (useController) {
            controllerManager.startPattern(pattern, clampedIntensity, clampedSpeed) { hasAmp ->
                buildEffect(scaledTimings, rawAmps, clampedIntensity, hasAmp)
            }
        } else {
            controllerManager.stopAll()
        }
    }

    /**
     * Plays a brief single buzz on the phone (used while tapping the live composer pad).
     */
    fun pulseOnce(durationMs: Long, amplitude: Int) {
        val vib = vibrator ?: return
        if (!vib.hasVibrator()) return
        val safeDuration = durationMs.coerceIn(20L, 4000L)
        val effect = if (vib.hasAmplitudeControl()) {
            VibrationEffect.createOneShot(safeDuration, amplitude.coerceIn(1, 255))
        } else {
            VibrationEffect.createOneShot(safeDuration, VibrationEffect.DEFAULT_AMPLITUDE)
        }
        vibrateWithAttributes(vib, effect)
    }

    fun stop() {
        vibrator?.cancel()
        controllerManager.stopAll()
    }

    fun release() {
        controllerManager.release()
    }

    private fun buildEffect(
        scaledTimings: LongArray,
        rawAmps: IntArray,
        intensity: Float,
        supportsAmplitude: Boolean
    ): VibrationEffect {
        return if (supportsAmplitude) {
            val scaledAmps = IntArray(rawAmps.size) { i ->
                val a = rawAmps[i]
                if (a <= 0) 0 else (a * intensity).roundToInt().coerceIn(1, 255)
            }
            VibrationEffect.createWaveform(scaledTimings, scaledAmps, 0)
        } else {
            val (pwmTimings, _) = buildPwmFallback(scaledTimings, rawAmps, intensity)
            val withDelay = LongArray(pwmTimings.size + 1)
            withDelay[0] = 0L
            System.arraycopy(pwmTimings, 0, withDelay, 1, pwmTimings.size)
            @Suppress("DEPRECATION")
            VibrationEffect.createWaveform(withDelay, 1)
        }
    }

    private fun vibrateWithAttributes(vib: Vibrator, effect: VibrationEffect) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val attrs = VibrationAttributes.Builder()
                .setUsage(VibrationAttributes.USAGE_ALARM)
                .build()
            vib.vibrate(effect, attrs)
        } else {
            @Suppress("DEPRECATION")
            val audioAttrs = AudioAttributes.Builder()
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .setUsage(AudioAttributes.USAGE_ALARM)
                .build()
            @Suppress("DEPRECATION")
            vib.vibrate(effect, audioAttrs)
        }
    }

    /**
     * Converts variable-amplitude segments into alternating ON/OFF durations
     * so motors without amplitude control can still feel softer vs. stronger settings.
     */
    private fun buildPwmFallback(
        timings: LongArray,
        amps: IntArray,
        intensity: Float
    ): Pair<LongArray, IntArray> {
        val out = mutableListOf<Long>()
        val ampOut = mutableListOf<Int>()
        val cycleMs = 50L

        for (i in timings.indices) {
            val dur = timings[i]
            val duty = (amps[i] / 255f) * intensity
            if (duty <= 0.05f) {
                appendDuration(out, ampOut, dur, false)
            } else if (duty >= 0.90f) {
                appendDuration(out, ampOut, dur, true)
            } else {
                var remaining = dur
                while (remaining > 0L) {
                    val slice = minOf(remaining, cycleMs)
                    val onMs = (slice * duty).roundToInt().coerceAtLeast(10).toLong()
                    val offMs = (slice - onMs).coerceAtLeast(0L)
                    appendDuration(out, ampOut, onMs, true)
                    if (offMs > 0L) {
                        appendDuration(out, ampOut, offMs, false)
                    }
                    remaining -= slice
                }
            }
        }

        return out.toLongArray() to ampOut.toIntArray()
    }

    private fun appendDuration(
        timings: MutableList<Long>,
        amps: MutableList<Int>,
        duration: Long,
        on: Boolean
    ) {
        if (duration <= 0L) return
        val valAmp = if (on) 255 else 0
        if (amps.isNotEmpty() && amps.last() == valAmp) {
            timings[timings.lastIndex] = timings.last() + duration
        } else {
            timings.add(duration)
            amps.add(valAmp)
        }
    }
}

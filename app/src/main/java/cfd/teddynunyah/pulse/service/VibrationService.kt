package cfd.teddynunyah.pulse.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import cfd.teddynunyah.pulse.MainActivity
import cfd.teddynunyah.pulse.R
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
import kotlinx.coroutines.launch

class VibrationService : Service() {

    private lateinit var engine: VibrationEngine
    private var wakeLock: PowerManager.WakeLock? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var timerJob: Job? = null
    private var randomRefreshJob: Job? = null

    private var currentPattern: VibrationPattern? = null
    private var currentIntensity: Float = 0.85f
    private var currentSpeed: Float = 1.0f
    private var currentTarget: OutputTarget = OutputTarget.PHONE

    override fun onCreate() {
        super.onCreate()
        engine = VibrationEngine(this)
        createNotificationChannel()
        val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = powerManager.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "Pulse::VibrationWakeLock"
        ).apply {
            setReferenceCounted(false)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val pattern = pendingPattern ?: return START_NOT_STICKY
                val intensity = intent.getFloatExtra(EXTRA_INTENSITY, 0.85f)
                val speed = intent.getFloatExtra(EXTRA_SPEED, 1.0f)
                val timerSeconds = intent.getIntExtra(EXTRA_TIMER_SECONDS, 0)
                val targetName = intent.getStringExtra(EXTRA_TARGET)
                val target = targetName?.let { runCatching { OutputTarget.valueOf(it) }.getOrNull() }
                    ?: OutputTarget.PHONE

                currentPattern = pattern
                currentIntensity = intensity
                currentSpeed = speed
                currentTarget = target

                startForegroundCompat(pattern.name)
                acquireWakeLock()
                restartVibrationLoop()
                startOrResetTimer(timerSeconds)

                _isRunning.value = true
                _activePatternId.value = pattern.id
            }

            ACTION_UPDATE -> {
                if (!_isRunning.value) return START_NOT_STICKY
                pendingPattern?.let { currentPattern = it }
                if (intent.hasExtra(EXTRA_INTENSITY)) {
                    currentIntensity = intent.getFloatExtra(EXTRA_INTENSITY, currentIntensity)
                }
                if (intent.hasExtra(EXTRA_SPEED)) {
                    currentSpeed = intent.getFloatExtra(EXTRA_SPEED, currentSpeed)
                }
                if (intent.hasExtra(EXTRA_TARGET)) {
                    intent.getStringExtra(EXTRA_TARGET)?.let { name ->
                        runCatching { OutputTarget.valueOf(name) }.getOrNull()?.let {
                            currentTarget = it
                        }
                    }
                }
                currentPattern?.let {
                    updateNotification(it.name)
                    _activePatternId.value = it.id
                }
                restartVibrationLoop()
            }

            ACTION_UPDATE_TIMER -> {
                if (_isRunning.value) {
                    val timerSeconds = intent.getIntExtra(EXTRA_TIMER_SECONDS, 0)
                    startOrResetTimer(timerSeconds)
                }
            }

            ACTION_STOP -> {
                stopPlayback()
            }
        }
        return START_NOT_STICKY
    }

    private fun restartVibrationLoop() {
        randomRefreshJob?.cancel()
        val pattern = currentPattern ?: return
        engine.start(pattern, currentIntensity, currentSpeed, currentTarget)

        // If "Wild" (random) pattern is active, regenerate the waveform periodically
        // so it stays genuinely unpredictable.
        if (pattern.isRandom) {
            randomRefreshJob = serviceScope.launch {
                while (_isRunning.value && currentPattern?.isRandom == true) {
                    delay(2800L)
                    currentPattern?.let {
                        engine.start(it, currentIntensity, currentSpeed, currentTarget)
                    }
                }
            }
        }
    }

    private fun startOrResetTimer(totalSeconds: Int) {
        timerJob?.cancel()
        if (totalSeconds <= 0) {
            _remainingSeconds.value = 0
            return
        }
        _remainingSeconds.value = totalSeconds
        timerJob = serviceScope.launch {
            var left = totalSeconds
            while (left > 0 && _isRunning.value) {
                delay(1000L)
                left -= 1
                _remainingSeconds.value = left
            }
            if (left <= 0 && _isRunning.value) {
                stopPlayback()
            }
        }
    }

    private fun stopPlayback() {
        randomRefreshJob?.cancel()
        timerJob?.cancel()
        engine.stop()
        releaseWakeLock()
        _isRunning.value = false
        _remainingSeconds.value = 0
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun acquireWakeLock() {
        wakeLock?.let {
            if (!it.isHeld) {
                it.acquire(60 * 60 * 1000L) // Safety cap: 60 minutes max
            }
        }
    }

    private fun releaseWakeLock() {
        wakeLock?.let {
            if (it.isHeld) {
                it.release()
            }
        }
    }

    private fun startForegroundCompat(patternName: String) {
        val notification = buildNotification(patternName)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun updateNotification(patternName: String) {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFICATION_ID, buildNotification(patternName))
    }

    private fun buildNotification(patternName: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, VibrationService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.notification_title))
            .setContentText("Pattern: $patternName")
            .setSmallIcon(R.drawable.ic_notification)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .addAction(0, getString(R.string.notification_stop), stopIntent)
            .build()
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.notification_channel_desc)
            setShowBadge(false)
            enableVibration(false)
            setSound(null, null)
        }
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(channel)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        engine.stop()
        engine.release()
        releaseWakeLock()
        _isRunning.value = false
        _remainingSeconds.value = 0
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "pulse_active_channel"
        private const val NOTIFICATION_ID = 1001

        const val ACTION_START = "cfd.teddynunyah.pulse.action.START"
        const val ACTION_UPDATE = "cfd.teddynunyah.pulse.action.UPDATE"
        const val ACTION_UPDATE_TIMER = "cfd.teddynunyah.pulse.action.UPDATE_TIMER"
        const val ACTION_STOP = "cfd.teddynunyah.pulse.action.STOP"

        const val EXTRA_INTENSITY = "extra_intensity"
        const val EXTRA_SPEED = "extra_speed"
        const val EXTRA_TIMER_SECONDS = "extra_timer_seconds"
        const val EXTRA_TARGET = "extra_target"

        @Volatile
        private var pendingPattern: VibrationPattern? = null

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        private val _activePatternId = MutableStateFlow<String?>(null)
        val activePatternId: StateFlow<String?> = _activePatternId.asStateFlow()

        private val _remainingSeconds = MutableStateFlow(0)
        val remainingSeconds: StateFlow<Int> = _remainingSeconds.asStateFlow()

        fun start(
            context: Context,
            pattern: VibrationPattern,
            intensity: Float,
            speed: Float,
            timerSeconds: Int,
            target: OutputTarget = OutputTarget.PHONE
        ) {
            pendingPattern = pattern
            val intent = Intent(context, VibrationService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_INTENSITY, intensity)
                putExtra(EXTRA_SPEED, speed)
                putExtra(EXTRA_TIMER_SECONDS, timerSeconds)
                putExtra(EXTRA_TARGET, target.name)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun update(
            context: Context,
            pattern: VibrationPattern? = null,
            intensity: Float? = null,
            speed: Float? = null,
            target: OutputTarget? = null
        ) {
            if (pattern != null) {
                pendingPattern = pattern
            }
            val intent = Intent(context, VibrationService::class.java).apply {
                action = ACTION_UPDATE
                intensity?.let { putExtra(EXTRA_INTENSITY, it) }
                speed?.let { putExtra(EXTRA_SPEED, it) }
                target?.let { putExtra(EXTRA_TARGET, it.name) }
            }
            context.startService(intent)
        }

        fun updateTimer(context: Context, timerSeconds: Int) {
            val intent = Intent(context, VibrationService::class.java).apply {
                action = ACTION_UPDATE_TIMER
                putExtra(EXTRA_TIMER_SECONDS, timerSeconds)
            }
            context.startService(intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, VibrationService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }
}

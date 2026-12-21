package cfd.teddynunyah.pulse

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cfd.teddynunyah.pulse.ui.PulseApp
import cfd.teddynunyah.pulse.ui.PulseViewModel
import cfd.teddynunyah.pulse.ui.theme.PulseTheme

class MainActivity : ComponentActivity() {

    private val viewModel: PulseViewModel by viewModels()

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* Service still runs cleanly even if notification permission is declined */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        requestNotificationPermissionIfNeeded()

        setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()

            LaunchedEffect(state.keepScreenOn, state.isRunning) {
                if (state.keepScreenOn && state.isRunning) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }

            PulseTheme {
                PulseApp(
                    state = state,
                    onTogglePower = viewModel::togglePower,
                    onSelectPattern = viewModel::selectPattern,
                    onIntensityChange = viewModel::setIntensity,
                    onSpeedChange = viewModel::setSpeed,
                    onCycleTimer = viewModel::cycleTimer,
                    onToggleKeepScreenOn = viewModel::toggleKeepScreenOn,
                    onLockScreen = { viewModel.setScreenLocked(true) },
                    onUnlockScreen = { viewModel.setScreenLocked(false) },
                    onOpenCustomBuilder = { viewModel.setShowCustomBuilder(true) },
                    onDismissCustomBuilder = { viewModel.setShowCustomBuilder(false) },
                    onPreviewBuzz = { dur, amp -> viewModel.previewCustomBuzz(dur, amp) },
                    onStopPreview = viewModel::stopPreview,
                    onSaveCustomPattern = viewModel::saveCustomPattern,
                    onDeleteCustomPattern = viewModel::deleteCustomPattern,
                    onSelectOutputTarget = viewModel::setOutputTarget,
                    onTestController = viewModel::testController,
                    onRequestUsbPermission = viewModel::requestUsbPermission,
                    onRefreshControllers = viewModel::refreshControllers
                )
            }
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
}

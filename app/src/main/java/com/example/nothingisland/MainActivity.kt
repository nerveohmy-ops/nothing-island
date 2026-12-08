package com.example.nothingisland

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.view.ViewCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.example.nothingisland.data.IslandRepository
import com.example.nothingisland.data.sources.AudioVisualizerMonitor
import com.example.nothingisland.overlay.CutoutGeometry
import com.example.nothingisland.settings.SettingsRepository
import com.example.nothingisland.ui.screens.MainScreen
import com.example.nothingisland.ui.screens.PermissionStatusState
import com.example.nothingisland.ui.theme.NothingIslandTheme
import com.example.nothingisland.util.PermissionHelper

class MainActivity : ComponentActivity() {

    companion object {
        const val EXTRA_FOCUS_NOTE = "focus_pinned_note"
    }

    private var focusNoteSignal = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        SettingsRepository.init(this)

        if (intent?.getBooleanExtra(EXTRA_FOCUS_NOTE, false) == true) {
            focusNoteSignal.intValue++
        }

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.BLACK),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.BLACK)
        )

        IslandRepository.updateCutoutMetrics(CutoutGeometry.readFromContext(this))
        ViewCompat.setOnApplyWindowInsetsListener(window.decorView) { _, insets ->
            val hardwareCutout = CutoutGeometry.fromWindowInsets(this, insets)
            IslandRepository.updateCutoutMetrics(hardwareCutout)
            insets
        }

        if (SettingsRepository.settings.value.enabled && PermissionHelper.hasOverlayPermission(this)) {
            PermissionHelper.startOverlayServiceIfPermitted(this)
        }

        setContent {
            NothingIslandTheme {
                val uiState by IslandRepository.uiState.collectAsState()
                val settings by SettingsRepository.settings.collectAsState()
                var permissions by remember { mutableStateOf(readPermissions()) }

                val postNotifLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission()
                ) {
                    permissions = readPermissions()
                }

                val bluetoothLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission()
                ) {
                    permissions = readPermissions()
                }

                val recordAudioLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission()
                ) {
                    permissions = readPermissions()
                    AudioVisualizerMonitor.onPermissionChanged()
                }

                DisposableEffect(this@MainActivity) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_RESUME) {
                            val updated = readPermissions()
                            permissions = updated
                            if (SettingsRepository.settings.value.enabled && updated.overlayGranted) {
                                PermissionHelper.startOverlayServiceIfPermitted(this@MainActivity)
                            }
                        }
                    }
                    this@MainActivity.lifecycle.addObserver(observer)
                    onDispose { this@MainActivity.lifecycle.removeObserver(observer) }
                }

                MainScreen(
                    uiState = uiState,
                    settings = settings,
                    permissions = permissions,
                    focusNoteSignal = focusNoteSignal.intValue,
                    onToggleService = { enable ->
                        SettingsRepository.update { it.copy(enabled = enable) }
                        if (enable) {
                            if (PermissionHelper.hasOverlayPermission(this)) {
                                if (IslandRepository.uiState.value.isServiceRunning) {
                                    PermissionHelper.stopOverlayService(this)
                                }
                                PermissionHelper.startOverlayServiceIfPermitted(this)
                            } else {
                                PermissionHelper.openOverlaySettings(this)
                            }
                        } else {
                            PermissionHelper.stopOverlayService(this)
                        }
                    },
                    onRequestAccessibility = { PermissionHelper.openAccessibilitySettings(this) },
                    onOpenAppInfo = { PermissionHelper.openAppInfoSettings(this) },
                    onRequestOverlay = { PermissionHelper.openOverlaySettings(this) },
                    onRequestNotificationListener = { PermissionHelper.openNotificationListenerSettings(this) },
                    onRequestPostNotifications = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            postNotifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    },
                    onRequestBluetooth = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            bluetoothLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
                        }
                    },
                    onRequestBatteryUnrestricted = { PermissionHelper.openBatteryOptimizationSettings(this) },
                    onRequestWriteSettings = { PermissionHelper.openWriteSettings(this) },
                    onRequestRecordAudio = {
                        recordAudioLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(EXTRA_FOCUS_NOTE, false)) {
            focusNoteSignal.intValue++
        }
    }

    private fun readPermissions(): PermissionStatusState = PermissionStatusState(
        accessibilityOverlayGranted = PermissionHelper.hasAccessibilityOverlayPermission(this),
        overlayGranted = PermissionHelper.hasOverlayPermission(this),
        notificationListenerGranted = PermissionHelper.hasNotificationListenerPermission(this),
        postNotificationsGranted = PermissionHelper.hasPostNotificationsPermission(this),
        bluetoothConnectGranted = PermissionHelper.hasBluetoothConnectPermission(this),
        batteryUnrestricted = PermissionHelper.isIgnoringBatteryOptimizations(this),
        writeSettingsGranted = PermissionHelper.hasWriteSettingsPermission(this),
        recordAudioGranted = PermissionHelper.hasRecordAudioPermission(this)
    )
}

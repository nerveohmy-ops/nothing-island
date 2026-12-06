package com.example.nothingisland.overlay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.os.Build
import android.os.IBinder
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import com.example.nothingisland.MainActivity
import com.example.nothingisland.R
import com.example.nothingisland.data.IslandRepository
import com.example.nothingisland.data.sources.SystemEventsMonitor
import com.example.nothingisland.glyph.GlyphMatrixController
import com.example.nothingisland.settings.SettingsRepository
import com.example.nothingisland.util.PermissionHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.launch

class IslandOverlayService : Service() {

    companion object {
        private const val CHANNEL_ID = "nothing_island_overlay"
        private const val NOTIFICATION_ID = 1001
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var syncJob: Job? = null
    private var overlayHost: OverlayHostController? = null
    private var monitorAcquired = false

    override fun onCreate() {
        super.onCreate()
        SettingsRepository.init(this)
        startForegroundNotification()

        val hasOverlay = PermissionHelper.hasOverlayPermission(this)
        val hasAccessibility = IslandRepository.uiState.value.isAccessibilityOverlayActive
        if (!hasOverlay && !hasAccessibility) {
            stopSelf()
            return
        }

        SystemEventsMonitor.acquire(this)
        GlyphMatrixController.acquire(this)
        IslandRepository.syncDeviceAudioMode(this)
        IslandRepository.setLandscape(
            resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        )
        monitorAcquired = true

        val windowType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
        val host = OverlayHostController(context = this, windowType = windowType)
        overlayHost = host

        syncJob = serviceScope.launch {
            combine(
                SettingsRepository.settings,
                IslandRepository.uiState
            ) { settings, uiState ->
                OverlaySyncSnapshot(
                    settings = settings,
                    content = uiState.content,
                    expansion = uiState.expansion,
                    accessibilityActive = uiState.isAccessibilityOverlayActive,
                    isLandscape = uiState.isLandscape
                )
            }.distinctUntilChangedBy { snap ->
                listOf(
                    snap.settings,
                    IslandDimensions.layoutSignature(snap.content),
                    snap.expansion,
                    snap.accessibilityActive,
                    snap.isLandscape
                )
            }.collectLatest { snap ->
                if (!snap.accessibilityActive &&
                    snap.settings.enabled &&
                    PermissionHelper.hasOverlayPermission(this@IslandOverlayService)
                ) {
                    val isHidden = snap.isLandscape && snap.settings.hideInLandscape
                    host.attach(snap.settings, snap.content, snap.expansion, isHidden = isHidden)
                } else {
                    host.detach()
                }
            }
        }

        IslandRepository.setServiceRunning(true)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        IslandRepository.setLandscape(newConfig.orientation == Configuration.ORIENTATION_LANDSCAPE)
        IslandRepository.updateCutoutMetrics(CutoutGeometry.readFromContext(this))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        IslandRepository.setServiceRunning(false)
        syncJob?.cancel()
        syncJob = null
        overlayHost?.destroyScope()
        overlayHost = null
        if (monitorAcquired) {
            GlyphMatrixController.release()
            SystemEventsMonitor.release()
            monitorAcquired = false
        }
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun startForegroundNotification() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.foreground_service_channel_name),
                NotificationManager.IMPORTANCE_MIN
            ).apply {
                setShowBadge(false)
            }
            nm.createNotificationChannel(channel)
        }

        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(getString(R.string.foreground_service_title))
            .setContentText(getString(R.string.foreground_service_text))
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setContentIntent(openIntent)
            .build()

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
}

package com.example.nothingisland.overlay

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.content.res.Configuration
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import com.example.nothingisland.data.IslandRepository
import com.example.nothingisland.data.sources.SystemEventsMonitor
import com.example.nothingisland.glyph.GlyphMatrixController
import com.example.nothingisland.settings.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.launch

/**
 * Optional top-layer Accessibility overlay host using [WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY]
 * so Nothing Island floats above the status bar, VPN icon, and notification shade without reading screen content.
 */
class IslandAccessibilityService : AccessibilityService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var syncJob: Job? = null
    private var overlayHost: OverlayHostController? = null
    private var monitorAcquired = false

    override fun onServiceConnected() {
        super.onServiceConnected()
        SettingsRepository.init(this)
        SystemEventsMonitor.acquire(this)
        GlyphMatrixController.acquire(this)
        IslandRepository.syncDeviceAudioMode(this)
        IslandRepository.setLandscape(
            resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        )
        monitorAcquired = true

        val host = OverlayHostController(
            context = this,
            windowType = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
        )
        overlayHost = host

        val initialSettings = SettingsRepository.settings.value
        val initialState = IslandRepository.uiState.value
        val attached = if (initialSettings.enabled) {
            host.attach(
                settings = initialSettings,
                content = initialState.content,
                expansion = initialState.expansion,
                isHidden = initialState.isLandscape && initialSettings.hideInLandscape
            )
        } else {
            false
        }
        IslandRepository.setAccessibilityOverlayActive(attached)

        syncJob?.cancel()
        syncJob = scope.launch {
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
                    snap.isLandscape
                )
            }.collectLatest { snap ->
                if (snap.settings.enabled) {
                    val isHidden = snap.isLandscape && snap.settings.hideInLandscape
                    val ok = host.attach(snap.settings, snap.content, snap.expansion, isHidden = isHidden)
                    IslandRepository.setAccessibilityOverlayActive(ok)
                } else {
                    host.detach()
                    IslandRepository.setAccessibilityOverlayActive(false)
                }
            }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        IslandRepository.setLandscape(newConfig.orientation == Configuration.ORIENTATION_LANDSCAPE)
        IslandRepository.updateCutoutMetrics(CutoutGeometry.readFromContext(this))
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString()?.takeIf { it.isNotBlank() } ?: return
        val cls = event.className?.toString().orEmpty()
        val isLauncherPkg = pkg.contains("launcher", ignoreCase = true) ||
            pkg.contains("trebuchet", ignoreCase = true) ||
            pkg.contains("quickstep", ignoreCase = true)
        if (!event.isFullScreen && !isLauncherPkg) return
        if (cls.contains("Dialog", ignoreCase = true) ||
            cls.contains("Popup", ignoreCase = true) ||
            cls.contains("Toast", ignoreCase = true) ||
            cls.contains("InputMethod", ignoreCase = true) ||
            cls.contains("BottomSheet", ignoreCase = true)
        ) {
            return
        }
        IslandRepository.onForegroundAppChanged(pkg, isFullscreen = event.isFullScreen && !isLauncherPkg)
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        teardown()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        teardown()
        scope.cancel()
        super.onDestroy()
    }

    private fun teardown() {
        syncJob?.cancel()
        syncJob = null
        overlayHost?.destroyScope()
        overlayHost = null
        IslandRepository.setAccessibilityOverlayActive(false)
        if (monitorAcquired) {
            GlyphMatrixController.release()
            SystemEventsMonitor.release()
            monitorAcquired = false
        }
    }
}

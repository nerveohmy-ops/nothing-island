package com.example.nothingisland.model

import android.graphics.Bitmap

enum class IslandStyle {
    PURE_BLACK,
    FROSTED_GLASS
}

enum class IslandSwipeAction {
    DISMISS_OR_SKIP,
    EXPAND_COLLAPSE,
    QUICK_HUB,
    DISABLED
}

enum class GlyphMatrixStatus {
    UNAVAILABLE,
    CONNECTING,
    CONNECTED,
    DISABLED
}

data class CutoutMetrics(
    val screenWidthPx: Int = 1260,
    val screenHeightPx: Int = 2800,
    val density: Float = 2.8125f, // ~450 ppi on Nothing Phone (4a) Pro
    val cutoutCenterXOffsetDp: Float = 0f,
    val cutoutTopDp: Float = 10f,
    val cutoutWidthDp: Float = 28f,
    val cutoutHeightDp: Float = 28f,
    val safeInsetTopDp: Float = 44f,
    val safeInsetLeftDp: Float = 0f,
    val safeInsetRightDp: Float = 0f,
    val isDetectedFromHardware: Boolean = false
)

data class IslandSettings(
    val enabled: Boolean = true,
    val islandStyle: IslandStyle = IslandStyle.PURE_BLACK,
    val offsetXdp: Float = 0f,
    val offsetYdp: Float = 6f,
    val cutoutGapDp: Float = 42f,
    val scale: Float = 1.0f,
    val idleWidthDp: Float = 112f,
    val idleHeightDp: Float = 32f,
    val cornerRadiusDp: Float = 24f,
    val showWhenIdle: Boolean = true,
    val useRedAccent: Boolean = true,
    val enableMedia: Boolean = true,
    val enableNotifications: Boolean = true,
    val enableTimers: Boolean = true,
    val enableCharging: Boolean = true,
    val enableBluetooth: Boolean = true,
    val enableCalls: Boolean = true,
    val enableRinger: Boolean = true,
    val enableVolume: Boolean = true,
    val enableNavigation: Boolean = true,
    val enablePrivacyIndicators: Boolean = true,
    val enableDownloads: Boolean = true,
    val enableOtpDetection: Boolean = true,
    val enableGlyphMatrix: Boolean = true,
    val enableAudioVisualizer: Boolean = true,
    val enableNetworkSpeed: Boolean = true,
    val glyphMatrixBrightness: Int = 100,
    val glyphNightModeEnabled: Boolean = false,
    val glyphNightStartHour: Int = 23,
    val glyphNightEndHour: Int = 7,
    val smartHandoff: Boolean = true,
    val smartTouchGuard: Boolean = true,
    val dynamicAlbumTint: Boolean = true,
    val musicContourGlow: Boolean = true,
    val rimProgressEnabled: Boolean = true,
    val startOnBoot: Boolean = true,
    val hideInLandscape: Boolean = true,
    val ecoMode: Boolean = false,
    val autoCollapseSeconds: Int = 5,
    val swipeHorizontalAction: IslandSwipeAction = IslandSwipeAction.DISMISS_OR_SKIP,
    val swipeUpAction: IslandSwipeAction = IslandSwipeAction.DISMISS_OR_SKIP,
    val blockedNotificationPackages: Set<String> = emptySet(),
    val touchGuardPackages: Set<String> = emptySet(),
    val pinnedNote: String? = null
)

enum class IslandExpansion {
    IDLE,
    COMPACT,
    EXPANDED
}

data class NotificationActionItem(
    val title: String,
    val actionIndex: Int
)

sealed interface IslandContent {
    data object Idle : IslandContent

    data class CriticalAlert(
        val key: String,
        val title: String,
        val message: String,
        val badge: String = "ALERT",
        val timestampMs: Long = System.currentTimeMillis(),
        val isSandbox: Boolean = false
    ) : IslandContent

    data class ActiveCall(
        val key: String,
        val caller: String,
        val statusLabel: String,
        val packageName: String,
        val startTimeMs: Long = System.currentTimeMillis(),
        val isSandbox: Boolean = false
    ) : IslandContent

    data class TimerEvent(
        val key: String,
        val label: String,
        val totalMs: Long,
        val remainingMs: Long,
        val isRunning: Boolean,
        val isStopwatch: Boolean = false,
        val packageName: String = "",
        val isSandbox: Boolean = false
    ) : IslandContent

    data class NotificationAlert(
        val key: String,
        val appName: String,
        val title: String,
        val text: String,
        val packageName: String,
        val appIcon: Bitmap? = null,
        val timestampMs: Long = System.currentTimeMillis(),
        val actions: List<NotificationActionItem> = emptyList(),
        val stackCount: Int = 1,
        val stackIndex: Int = 1,
        val otpCode: String? = null,
        val hasQuickReply: Boolean = false,
        val isSandbox: Boolean = false
    ) : IslandContent

    data class DownloadProgress(
        val key: String,
        val appName: String,
        val title: String,
        val progress: Int,
        val max: Int,
        val isIndeterminate: Boolean = false,
        val isCompleted: Boolean = false,
        val speedBytesPerSec: Long? = null,
        val packageName: String = "",
        val appIcon: Bitmap? = null,
        val isSandbox: Boolean = false
    ) : IslandContent

    data class NavigationEvent(
        val key: String,
        val appName: String,
        val maneuver: String,
        val distance: String,
        val streetOrEta: String,
        val packageName: String,
        val isSandbox: Boolean = false
    ) : IslandContent

    data class PrivacyEvent(
        val key: String = "sys_privacy",
        val micActive: Boolean = false,
        val cameraActive: Boolean = false,
        val micStartTimeMs: Long? = null,
        val isSandbox: Boolean = false
    ) : IslandContent

    data class MediaPlayback(
        val title: String,
        val artist: String,
        val packageName: String,
        val isPlaying: Boolean,
        val positionMs: Long,
        val durationMs: Long,
        val albumArt: Bitmap? = null,
        val albumAccentArgb: Int? = null,
        val isSandbox: Boolean = false
    ) : IslandContent

    data class ChargingEvent(
        val percent: Int,
        val isCharging: Boolean,
        val isFastCharging: Boolean,
        val watts: Float? = null,
        val currentMa: Int? = null,
        val temperatureC: Float? = null,
        val chargeEtaMinutes: Int? = null
    ) : IslandContent

    data class BluetoothEvent(
        val deviceName: String,
        val batteryPercent: Int?,
        val isConnected: Boolean
    ) : IslandContent

    data class RingerEvent(
        val modeLabel: String
    ) : IslandContent

    data class VolumeEvent(
        val streamLabel: String,
        val levelPercent: Int,
        val isMuted: Boolean
    ) : IslandContent

    data class PinnedNote(
        val note: String
    ) : IslandContent

    data class QuickGlance(
        val torchOn: Boolean = false,
        val soundModeLabel: String = "RING",
        val mediaVolumePercent: Int = 50,
        val brightnessPercent: Int = 50,
        val canWriteBrightness: Boolean = false,
        val pinnedNote: String? = null,
        val touchGuardLocked: Boolean = false
    ) : IslandContent
}

data class IslandUiState(
    val content: IslandContent = IslandContent.Idle,
    val expansion: IslandExpansion = IslandExpansion.IDLE,
    val secondaryMedia: IslandContent.MediaPlayback? = null,
    val foregroundPackage: String? = null,
    val batteryPercent: Int = 100,
    val isCharging: Boolean = false,
    val isTorchOn: Boolean = false,
    val isServiceRunning: Boolean = false,
    val isAccessibilityOverlayActive: Boolean = false,
    val isNotificationListenerConnected: Boolean = false,
    val isScreenInteractive: Boolean = true,
    val isPowerSaveActive: Boolean = false,
    val isLandscape: Boolean = false,
    val isFullscreenApp: Boolean = false,
    val manualTouchGuard: Boolean = false,
    val isTouchGuardActive: Boolean = false,
    val glyphStatus: GlyphMatrixStatus = GlyphMatrixStatus.UNAVAILABLE,
    val glyphDiagnostic: String = "",
    val spectrumBands: List<Float> = emptyList(),
    val bassLevel: Float = 0f,
    val isLiveAudioFft: Boolean = false,
    val pinnedNote: String? = null,
    val cutoutMetrics: CutoutMetrics = CutoutMetrics()
)

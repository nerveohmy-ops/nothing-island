package com.example.nothingisland.testlab

import com.example.nothingisland.data.IslandRepository
import com.example.nothingisland.model.IslandContent
import com.example.nothingisland.model.NotificationActionItem

/**
 * Provides deterministic one-tap simulation scenarios for testing Nothing Island
 * on Nothing Phone (4a) Pro or inside the in-app Live Stage.
 */
object TestLabController {

    fun triggerMedia() {
        IslandRepository.clearHigherOverridesForTransientDemo()
        IslandRepository.startSandboxMediaLoop()
    }

    fun triggerTimer() {
        IslandRepository.startSandboxTimerLoop()
    }

    fun triggerPomodoro() {
        IslandRepository.startPomodoro()
    }

    fun triggerNotification() {
        IslandRepository.postNotification(
            IslandContent.NotificationAlert(
                key = "sandbox_notif_${System.currentTimeMillis()}",
                appName = "TELEGRAM",
                title = "Carl Pei",
                text = "Nothing Phone (4a) Pro island looks razor sharp at 144 Hz.",
                packageName = "com.example.nothingisland",
                actions = listOf(
                    NotificationActionItem("READ", 0),
                    NotificationActionItem("MUTE", 1)
                ),
                hasQuickReply = true,
                isSandbox = true
            )
        )
    }

    fun triggerOtp() {
        IslandRepository.postNotification(
            IslandContent.NotificationAlert(
                key = "sandbox_otp_${System.currentTimeMillis()}",
                appName = "BANK",
                title = "Nothing Pay",
                text = "Код подтверждения входа: 482910. Никому не сообщайте.",
                packageName = "com.example.nothingisland",
                otpCode = "482910",
                isSandbox = true
            )
        )
    }

    fun triggerDownload() {
        IslandRepository.clearHigherOverridesForTransientDemo()
        IslandRepository.startSandboxDownloadDemo()
    }

    fun triggerNavigation() {
        IslandRepository.updateNavigation(
            IslandContent.NavigationEvent(
                key = "sandbox_nav",
                appName = "MAPS",
                maneuver = "Turn right onto Shibuya Ave",
                distance = "250M",
                streetOrEta = "ETA 12:48 • 3.4 km left",
                packageName = "com.example.nothingisland",
                isSandbox = true
            )
        )
    }

    fun triggerPrivacy() {
        val active = IslandRepository.uiState.value.content is IslandContent.PrivacyEvent
        IslandRepository.updatePrivacyStatus(
            micActive = !active,
            cameraActive = !active,
            micStartTimeMs = if (!active) System.currentTimeMillis() else null,
            isSandbox = true
        )
    }

    fun triggerBluetooth() {
        IslandRepository.clearHigherOverridesForTransientDemo()
        IslandRepository.postBluetoothEvent(
            deviceName = "Nothing Ear (a)",
            batteryPercent = 92,
            isConnected = true
        )
    }

    fun triggerCharging() {
        IslandRepository.clearHigherOverridesForTransientDemo()
        IslandRepository.postChargingEvent(
            percent = 87,
            isCharging = true,
            isFastCharging = true,
            watts = 44.6f,
            currentMa = 9820,
            temperatureC = 34.4f,
            chargeEtaMinutes = 24
        )
    }

    fun triggerVolume() {
        IslandRepository.clearHigherOverridesForTransientDemo()
        IslandRepository.postVolumeEvent(
            streamLabel = "MEDIA",
            percent = 74,
            isMuted = false
        )
    }

    fun triggerHandoff() {
        IslandRepository.simulateAppHandoffDemo()
    }

    fun triggerTouchGuard() {
        IslandRepository.toggleManualTouchGuard()
    }

    fun triggerCriticalAlert() {
        IslandRepository.postCriticalAlert(
            IslandContent.CriticalAlert(
                key = "sandbox_critical_${System.currentTimeMillis()}",
                title = "MIC ACTIVE / REC",
                message = "Voice recorder & critical Glyph attention signal active.",
                badge = "REC",
                isSandbox = true
            ),
            autoDismissMs = 8000L
        )
    }

    fun resetToIdle() {
        IslandRepository.clearAllSandboxAndReset()
    }
}

package com.example.nothingisland.model

/**
 * Pure priority resolver and state reducer for the Dynamic Island.
 *
 * Priority order:
 * 1. CriticalAlert (red emergency / missed-call / active attention signal)
 * 2. ActiveCall
 * 3. PrivacyEvent (active mic / camera tally)
 * 4. TimerEvent (running timer / stopwatch / Pomodoro)
 * 5. NavigationEvent (ongoing route guidance)
 * 6. NotificationAlert (fresh incoming notification / OTP one-tap copy)
 * 7. DownloadProgress (active download / DONE completion state)
 * 8. Transient system events (Charging / Bluetooth / Ringer / Volume)
 * 9. MediaPlayback (persistent background player)
 * 10. PinnedNote (user sticky note pinned to island)
 * 11. QuickGlance (user-tapped Idle quick hub)
 * 12. Idle
 */
class IslandStateMachine {
    var criticalAlert: IslandContent.CriticalAlert? = null
        private set
    var activeCall: IslandContent.ActiveCall? = null
        private set
    var activePrivacy: IslandContent.PrivacyEvent? = null
        private set
    var activeTimer: IslandContent.TimerEvent? = null
        private set
    var activeNavigation: IslandContent.NavigationEvent? = null
        private set
    private val notificationQueue = mutableListOf<IslandContent.NotificationAlert>()
    private var activeNotifIndex: Int = 0
    val activeNotification: IslandContent.NotificationAlert?
        get() = notificationQueue.getOrNull(activeNotifIndex)?.copy(
            stackCount = notificationQueue.size,
            stackIndex = activeNotifIndex + 1
        )
    var activeDownload: IslandContent.DownloadProgress? = null
        private set
    var transientSystem: IslandContent? = null
        private set
    var activeMedia: IslandContent.MediaPlayback? = null
        private set
    var activePinnedNote: IslandContent.PinnedNote? = null
        private set
    var quickGlance: IslandContent.QuickGlance? = null
        private set
    var userExpanded: Boolean = false
        private set
    private var mediaFocused: Boolean = false
    private var quickGlanceForced: Boolean = false

    fun resolveContent(): IslandContent {
        if (quickGlanceForced && quickGlance != null) {
            return quickGlance!!
        }
        if (mediaFocused && activeMedia != null) {
            return activeMedia!!
        }
        return criticalAlert
            ?: activeCall
            ?: activePrivacy
            ?: activeTimer
            ?: activeNavigation
            ?: activeNotification
            ?: activeDownload
            ?: transientSystem
            ?: activeMedia
            ?: activePinnedNote
            ?: quickGlance
            ?: IslandContent.Idle
    }

    fun resolveExpansion(content: IslandContent = resolveContent()): IslandExpansion {
        return when {
            content is IslandContent.Idle -> IslandExpansion.IDLE
            content is IslandContent.QuickGlance -> IslandExpansion.EXPANDED
            userExpanded -> IslandExpansion.EXPANDED
            else -> IslandExpansion.COMPACT
        }
    }

    fun resolveSecondaryMedia(primaryContent: IslandContent = resolveContent()): IslandContent.MediaPlayback? {
        val media = activeMedia ?: return null
        return if (primaryContent !is IslandContent.Idle &&
            primaryContent !is IslandContent.MediaPlayback &&
            primaryContent !is IslandContent.QuickGlance
        ) {
            media
        } else {
            null
        }
    }

    fun setCriticalAlert(alert: IslandContent.CriticalAlert?) {
        criticalAlert = alert
        if (alert != null) {
            quickGlance = null
            quickGlanceForced = false
            mediaFocused = false
            userExpanded = false
        }
    }

    fun setActiveCall(call: IslandContent.ActiveCall?) {
        activeCall = call
        if (call != null) {
            quickGlance = null
            quickGlanceForced = false
        }
    }

    fun setPrivacyEvent(event: IslandContent.PrivacyEvent?) {
        activePrivacy = event
        if (event != null) {
            quickGlance = null
            quickGlanceForced = false
        }
    }

    fun setActiveTimer(timer: IslandContent.TimerEvent?) {
        activeTimer = timer
        if (timer != null) {
            quickGlance = null
            quickGlanceForced = false
        }
    }

    fun setNavigation(nav: IslandContent.NavigationEvent?) {
        activeNavigation = nav
        if (nav != null) {
            quickGlance = null
            quickGlanceForced = false
        }
    }

    fun setDownload(download: IslandContent.DownloadProgress?) {
        activeDownload = download
        if (download != null) {
            quickGlance = null
            quickGlanceForced = false
        }
    }

    fun setPinnedNote(note: String?) {
        val trimmed = note?.trim()?.takeIf { it.isNotEmpty() }
        activePinnedNote = trimmed?.let { IslandContent.PinnedNote(it) }
    }

    fun setNotification(alert: IslandContent.NotificationAlert?) {
        if (alert == null) {
            notificationQueue.clear()
            activeNotifIndex = 0
            return
        }
        val existingIdx = notificationQueue.indexOfFirst { it.key == alert.key }
        if (existingIdx >= 0) {
            notificationQueue[existingIdx] = alert
            activeNotifIndex = existingIdx
        } else {
            if (notificationQueue.size >= 5) {
                notificationQueue.removeAt(0)
            }
            notificationQueue.add(alert)
            activeNotifIndex = notificationQueue.lastIndex
        }
        quickGlance = null
        quickGlanceForced = false
        mediaFocused = false
        // Auto-expand OTP alerts so One-Tap Code Copy is immediately accessible
        userExpanded = alert.otpCode != null
    }

    fun dismissNotificationByKey(key: String): Boolean {
        val idx = notificationQueue.indexOfFirst { it.key == key }
        if (idx < 0) return false
        notificationQueue.removeAt(idx)
        activeNotifIndex = if (notificationQueue.isEmpty()) 0 else activeNotifIndex.coerceIn(0, notificationQueue.lastIndex)
        return true
    }

    fun cycleNotification(delta: Int): Boolean {
        if (notificationQueue.size <= 1) return false
        val size = notificationQueue.size
        activeNotifIndex = ((activeNotifIndex + delta) % size + size) % size
        return true
    }

    fun setTransientSystem(event: IslandContent?) {
        transientSystem = event
        if (event != null) {
            quickGlance = null
            quickGlanceForced = false
            mediaFocused = false
            userExpanded = false
        }
    }

    fun setMedia(media: IslandContent.MediaPlayback?) {
        activeMedia = media
        if (media != null && media.isPlaying) {
            quickGlance = null
            quickGlanceForced = false
        }
        if (media == null) {
            mediaFocused = false
            if (resolveContent() is IslandContent.Idle) {
                userExpanded = false
            }
        }
    }

    fun openQuickGlance(
        torchOn: Boolean,
        soundModeLabel: String,
        mediaVolumePercent: Int = 50,
        brightnessPercent: Int = 50,
        canWriteBrightness: Boolean = false,
        pinnedNote: String? = null,
        touchGuardLocked: Boolean = false,
        allowOverActive: Boolean = false
    ) {
        if (allowOverActive || resolveContent() is IslandContent.Idle || resolveContent() is IslandContent.PinnedNote) {
            quickGlance = IslandContent.QuickGlance(
                torchOn = torchOn,
                soundModeLabel = soundModeLabel,
                mediaVolumePercent = mediaVolumePercent,
                brightnessPercent = brightnessPercent,
                canWriteBrightness = canWriteBrightness,
                pinnedNote = pinnedNote,
                touchGuardLocked = touchGuardLocked
            )
            quickGlanceForced = allowOverActive
            userExpanded = true
        }
    }

    fun updateQuickGlance(
        torchOn: Boolean? = null,
        soundModeLabel: String? = null,
        mediaVolumePercent: Int? = null,
        brightnessPercent: Int? = null,
        canWriteBrightness: Boolean? = null,
        pinnedNote: String? = quickGlance?.pinnedNote,
        touchGuardLocked: Boolean? = null
    ) {
        val current = quickGlance ?: return
        quickGlance = current.copy(
            torchOn = torchOn ?: current.torchOn,
            soundModeLabel = soundModeLabel ?: current.soundModeLabel,
            mediaVolumePercent = mediaVolumePercent ?: current.mediaVolumePercent,
            brightnessPercent = brightnessPercent ?: current.brightnessPercent,
            canWriteBrightness = canWriteBrightness ?: current.canWriteBrightness,
            pinnedNote = pinnedNote,
            touchGuardLocked = touchGuardLocked ?: current.touchGuardLocked
        )
    }

    fun focusMediaFromSatellite() {
        if (activeMedia == null) return
        criticalAlert = null
        notificationQueue.clear()
        activeNotifIndex = 0
        transientSystem = null
        quickGlance = null
        quickGlanceForced = false
        mediaFocused = true
        userExpanded = true
    }

    fun removeByKey(key: String): Boolean {
        var changed = false
        if (criticalAlert?.key == key) {
            criticalAlert = null
            changed = true
        }
        if (activeCall?.key == key) {
            activeCall = null
            changed = true
        }
        if (activePrivacy?.key == key) {
            activePrivacy = null
            changed = true
        }
        if (activeTimer?.key == key) {
            activeTimer = null
            changed = true
        }
        if (activeNavigation?.key == key) {
            activeNavigation = null
            changed = true
        }
        if (activeDownload?.key == key) {
            activeDownload = null
            changed = true
        }
        if (dismissNotificationByKey(key)) {
            changed = true
        }
        if (changed && resolveContent() is IslandContent.Idle) {
            userExpanded = false
        }
        return changed
    }

    fun expandForHandoff(): Boolean {
        val current = resolveContent()
        if (current is IslandContent.MediaPlayback || current is IslandContent.TimerEvent) {
            userExpanded = true
            return true
        }
        return false
    }

    fun toggleExpanded(): Boolean {
        val current = resolveContent()
        if (current is IslandContent.Idle) return false
        if (current is IslandContent.QuickGlance) {
            quickGlance = null
            quickGlanceForced = false
            mediaFocused = false
            userExpanded = false
            return true
        }
        if (userExpanded && mediaFocused) {
            mediaFocused = false
        }
        userExpanded = !userExpanded
        return true
    }

    fun collapseOnly(): Boolean {
        if (quickGlance != null) {
            quickGlance = null
            quickGlanceForced = false
            mediaFocused = false
            userExpanded = false
            return true
        }
        if (!userExpanded && !mediaFocused) return false
        mediaFocused = false
        userExpanded = false
        return true
    }

    fun collapseOrDismiss(): String? {
        if (quickGlance != null) {
            quickGlance = null
            quickGlanceForced = false
            mediaFocused = false
            userExpanded = false
            return null
        }
        if (userExpanded) {
            mediaFocused = false
            userExpanded = false
            return null
        }
        return when (val current = resolveContent()) {
            is IslandContent.CriticalAlert -> {
                criticalAlert = null
                null
            }
            is IslandContent.NotificationAlert -> {
                dismissNotificationByKey(current.key)
                if (!current.isSandbox) current.key else null
            }
            is IslandContent.DownloadProgress -> {
                activeDownload = null
                null
            }
            is IslandContent.NavigationEvent -> {
                activeNavigation = null
                if (!current.isSandbox) current.key else null
            }
            is IslandContent.PrivacyEvent -> {
                if (current.isSandbox) activePrivacy = null
                null
            }
            is IslandContent.ChargingEvent,
            is IslandContent.BluetoothEvent,
            is IslandContent.RingerEvent,
            is IslandContent.VolumeEvent -> {
                transientSystem = null
                null
            }
            is IslandContent.TimerEvent -> {
                activeTimer = null
                if (!current.isSandbox) current.key else null
            }
            is IslandContent.PinnedNote -> {
                activePinnedNote = null
                null
            }
            is IslandContent.ActiveCall -> {
                if (current.isSandbox) activeCall = null
                null
            }
            is IslandContent.MediaPlayback -> {
                if (current.isSandbox) activeMedia = null
                null
            }
            is IslandContent.QuickGlance,
            IslandContent.Idle -> null
        }
    }

    fun clearAll() {
        criticalAlert = null
        activeCall = null
        activePrivacy = null
        activeTimer = null
        activeNavigation = null
        notificationQueue.clear()
        activeNotifIndex = 0
        activeDownload = null
        transientSystem = null
        activeMedia = null
        activePinnedNote = null
        quickGlance = null
        quickGlanceForced = false
        mediaFocused = false
        userExpanded = false
    }
}

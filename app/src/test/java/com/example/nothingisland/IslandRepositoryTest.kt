package com.example.nothingisland

import com.example.nothingisland.data.IslandRepository
import com.example.nothingisland.model.IslandContent
import com.example.nothingisland.model.IslandExpansion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class IslandRepositoryTest {

    @Before
    fun setUp() {
        com.example.nothingisland.settings.SettingsRepository.update {
            com.example.nothingisland.model.IslandSettings()
        }
        IslandRepository.clearAllSandboxAndReset()
    }

    @Test
    fun idleState_isDefault() {
        val state = IslandRepository.uiState.value
        assertTrue(state.content is IslandContent.Idle)
        assertEquals(IslandExpansion.IDLE, state.expansion)
    }

    @Test
    fun notificationTakesPriorityOverMedia_andDismissRestoresMedia() {
        IslandRepository.updateMedia(
            IslandContent.MediaPlayback(
                title = "Nothing Track",
                artist = "Artist",
                packageName = "com.music",
                isPlaying = true,
                positionMs = 1000L,
                durationMs = 60_000L,
                isSandbox = true
            )
        )
        assertTrue(IslandRepository.uiState.value.content is IslandContent.MediaPlayback)
        assertEquals(IslandExpansion.COMPACT, IslandRepository.uiState.value.expansion)

        IslandRepository.postNotification(
            IslandContent.NotificationAlert(
                key = "notif-1",
                appName = "Chat",
                title = "Carl",
                text = "Hey there",
                packageName = "com.chat",
                isSandbox = true
            )
        )
        assertTrue(IslandRepository.uiState.value.content is IslandContent.NotificationAlert)
        assertEquals(IslandExpansion.COMPACT, IslandRepository.uiState.value.expansion)

        IslandRepository.collapseOrDismiss()
        assertTrue(IslandRepository.uiState.value.content is IslandContent.MediaPlayback)
    }

    @Test
    fun toggleExpansion_switchesCompactAndExpanded() {
        IslandRepository.updateCall(
            IslandContent.ActiveCall(
                key = "c1",
                caller = "Carl Pei",
                statusLabel = "CALL",
                packageName = "com.dialer",
                isSandbox = true
            )
        )
        assertEquals(IslandExpansion.COMPACT, IslandRepository.uiState.value.expansion)

        IslandRepository.toggleExpansion()
        assertEquals(IslandExpansion.EXPANDED, IslandRepository.uiState.value.expansion)

        IslandRepository.collapseOnly()
        assertEquals(IslandExpansion.COMPACT, IslandRepository.uiState.value.expansion)
    }

    @Test
    fun screenInteractiveFlag_updatesState() {
        IslandRepository.setScreenInteractive(false)
        assertTrue(!IslandRepository.uiState.value.isScreenInteractive)

        IslandRepository.setScreenInteractive(true)
        assertTrue(IslandRepository.uiState.value.isScreenInteractive)
    }

    @Test
    fun accessibilityOverlayFlag_updatesState() {
        IslandRepository.setAccessibilityOverlayActive(true)
        assertTrue(IslandRepository.uiState.value.isAccessibilityOverlayActive)

        IslandRepository.setAccessibilityOverlayActive(false)
        assertTrue(!IslandRepository.uiState.value.isAccessibilityOverlayActive)
    }

    @Test
    fun applySettingsFilter_clearsDisabledActiveModules() {
        IslandRepository.updateMedia(
            IslandContent.MediaPlayback(
                title = "Track",
                artist = "Artist",
                packageName = "com.music",
                isPlaying = true,
                positionMs = 1000L,
                durationMs = 60_000L,
                isSandbox = true
            )
        )
        assertTrue(IslandRepository.uiState.value.content is IslandContent.MediaPlayback)

        IslandRepository.applySettingsFilter(
            com.example.nothingisland.model.IslandSettings(enableMedia = false)
        )
        assertTrue(IslandRepository.uiState.value.content is IslandContent.Idle)
        assertEquals(IslandExpansion.IDLE, IslandRepository.uiState.value.expansion)
    }

    @Test
    fun screenOff_collapsesExpandedIsland_andLandscapeFlagUpdates() {
        IslandRepository.setScreenInteractive(true)
        IslandRepository.updateCall(
            IslandContent.ActiveCall(
                key = "c1",
                caller = "Carl",
                statusLabel = "CALL",
                packageName = "com.dialer",
                isSandbox = true
            )
        )
        IslandRepository.toggleExpansion()
        assertEquals(IslandExpansion.EXPANDED, IslandRepository.uiState.value.expansion)

        IslandRepository.setScreenInteractive(false)
        assertEquals(IslandExpansion.COMPACT, IslandRepository.uiState.value.expansion)

        IslandRepository.setLandscape(true)
        assertTrue(IslandRepository.uiState.value.isLandscape)
        IslandRepository.setLandscape(false)
        assertTrue(!IslandRepository.uiState.value.isLandscape)
    }

    @Test
    fun smartHandoff_collapsesInsideMediaApp_andExpandsWhenMinimizing() {
        IslandRepository.updateMedia(
            IslandContent.MediaPlayback(
                title = "Track",
                artist = "Artist",
                packageName = "com.spotify.music",
                isPlaying = true,
                positionMs = 1000L,
                durationMs = 60_000L,
                isSandbox = true
            )
        )
        // Entering Spotify -> stays Compact
        IslandRepository.onForegroundAppChanged("com.spotify.music")
        assertEquals(IslandExpansion.COMPACT, IslandRepository.uiState.value.expansion)

        // Leaving Spotify to Launcher -> Smart Handoff auto-expands
        IslandRepository.onForegroundAppChanged("com.nothing.launcher")
        assertEquals(IslandExpansion.EXPANDED, IslandRepository.uiState.value.expansion)

        // Returning to Spotify -> auto-collapses out of the way
        IslandRepository.onForegroundAppChanged("com.spotify.music")
        assertEquals(IslandExpansion.COMPACT, IslandRepository.uiState.value.expansion)
    }

    @Test
    fun yandexMusic_transientOverlaysDoNotTriggerFalseHandoff_onlyRealLeaveDoes() {
        IslandRepository.updateMedia(
            IslandContent.MediaPlayback(
                title = "Yandex Track",
                artist = "Artist",
                packageName = "ru.yandex.music",
                isPlaying = true,
                positionMs = 1000L,
                durationMs = 120_000L,
                isSandbox = false
            )
        )
        IslandRepository.onForegroundAppChanged("ru.yandex.music")
        assertEquals(IslandExpansion.COMPACT, IslandRepository.uiState.value.expansion)

        // Keyboard / GMS / permission overlays inside Yandex Music must keep Compact mode
        IslandRepository.onForegroundAppChanged("com.google.android.inputmethod.latin")
        assertEquals(IslandExpansion.COMPACT, IslandRepository.uiState.value.expansion)
        IslandRepository.onForegroundAppChanged("com.google.android.gms")
        assertEquals(IslandExpansion.COMPACT, IslandRepository.uiState.value.expansion)

        // Minimizing Yandex Music to Launcher triggers Handoff expand cleanly
        IslandRepository.onForegroundAppChanged("com.nothing.launcher")
        assertEquals(IslandExpansion.EXPANDED, IslandRepository.uiState.value.expansion)
    }

    @Test
    fun pausedMedia_autoReturnsToIdleAfterDelay_andResumesOnPlay() {
        val prevDelay = IslandRepository.pausedMediaIdleDelayMs
        try {
            IslandRepository.pausedMediaIdleDelayMs = 80L
            val playingTrack = IslandContent.MediaPlayback(
                title = "Night Drive",
                artist = "Nothing",
                packageName = "ru.yandex.music",
                isPlaying = true,
                positionMs = 10_000L,
                durationMs = 180_000L,
                isSandbox = false
            )
            IslandRepository.updateMedia(playingTrack)
            assertTrue(IslandRepository.uiState.value.content is IslandContent.MediaPlayback)

            // Pausing triggers delayed auto-return to Idle
            val pausedTrack = playingTrack.copy(isPlaying = false)
            IslandRepository.updateMedia(pausedTrack)
            assertTrue(IslandRepository.uiState.value.content is IslandContent.MediaPlayback)

            Thread.sleep(200L)
            assertTrue(IslandRepository.uiState.value.content is IslandContent.Idle)
            assertEquals(IslandExpansion.IDLE, IslandRepository.uiState.value.expansion)

            // Duplicate paused update for the same timed-out track must not resurrect it
            IslandRepository.updateMedia(pausedTrack)
            assertTrue(IslandRepository.uiState.value.content is IslandContent.Idle)

            // Resuming playback immediately restores the island
            IslandRepository.updateMedia(playingTrack)
            assertTrue(IslandRepository.uiState.value.content is IslandContent.MediaPlayback)
        } finally {
            IslandRepository.pausedMediaIdleDelayMs = prevDelay
        }
    }

    @Test
    fun volumeEvent_displaysInTransient_andStopwatchStartsCleanly() {
        IslandRepository.postVolumeEvent("MEDIA", percent = 65, isMuted = false)
        val vol = IslandRepository.uiState.value.content
        assertTrue(vol is IslandContent.VolumeEvent)
        assertEquals(65, (vol as IslandContent.VolumeEvent).levelPercent)

        IslandRepository.clearAllSandboxAndReset()
        IslandRepository.startQuickStopwatch()
        val sw = IslandRepository.uiState.value.content
        assertTrue(sw is IslandContent.TimerEvent)
        assertTrue((sw as IslandContent.TimerEvent).isStopwatch)
    }

    @Test
    fun powerSaveMode_updatesUiStateCleanly() {
        IslandRepository.setPowerSaveActive(true)
        assertTrue(IslandRepository.uiState.value.isPowerSaveActive)

        IslandRepository.setPowerSaveActive(false)
        assertFalse(IslandRepository.uiState.value.isPowerSaveActive)
    }

    @Test
    fun downloadProgress_completesToDone_andSurvivesSystemNotificationRemoval() {
        IslandRepository.updateDownload(
            IslandContent.DownloadProgress(
                key = "dl-1",
                appName = "Chrome",
                title = "firmware.zip",
                progress = 60,
                max = 100,
                isSandbox = false
            )
        )
        val active = IslandRepository.uiState.value.content as IslandContent.DownloadProgress
        assertFalse(active.isCompleted)

        IslandRepository.completeDownload("dl-1")
        val done = IslandRepository.uiState.value.content as IslandContent.DownloadProgress
        assertTrue(done.isCompleted)
        assertEquals(100, done.progress)

        // System removing the notification right after completion shouldn't hide the DONE state immediately
        IslandRepository.removeNotification("dl-1")
        assertTrue(IslandRepository.uiState.value.content is IslandContent.DownloadProgress)
    }

    @Test
    fun chargingTelemetry_pomodoro_andPinnedNote_workCleanly() {
        IslandRepository.postChargingEvent(
            percent = 82,
            isCharging = true,
            isFastCharging = true,
            watts = 44.5f,
            currentMa = 9800,
            temperatureC = 34.1f
        )
        val chg = IslandRepository.uiState.value.content as IslandContent.ChargingEvent
        assertEquals(44.5f, chg.watts)
        assertEquals(9800, chg.currentMa)
        assertEquals(34.1f, chg.temperatureC)

        IslandRepository.clearAllSandboxAndReset()
        IslandRepository.startPomodoro(focusMinutes = 25, breakMinutes = 5)
        val pomo = IslandRepository.uiState.value.content as IslandContent.TimerEvent
        assertEquals("POMO FOCUS", pomo.label)
        assertEquals(25 * 60_000L, pomo.totalMs)

        IslandRepository.clearAllSandboxAndReset()
        IslandRepository.pinNote("Gate B12")
        val note = IslandRepository.uiState.value.content as IslandContent.PinnedNote
        assertEquals("Gate B12", note.note)
    }

    @Test
    fun v21Features_audioFft_andQuickReply() {
        IslandRepository.updateAudioSpectrum(listOf(0.8f, 0.5f, 0.3f), bassLevel = 0.72f, isLiveFft = true)
        assertTrue(IslandRepository.uiState.value.isLiveAudioFft)
        assertEquals(0.72f, IslandRepository.uiState.value.bassLevel)
        assertEquals(3, IslandRepository.uiState.value.spectrumBands.size)

        var sentKey: String? = null
        var sentText: String? = null
        val prevDelegate = IslandRepository.notificationDelegate
        try {
            IslandRepository.notificationDelegate = object : com.example.nothingisland.data.NotificationActionDelegate {
                override fun openNotification(key: String, packageName: String) = Unit
                override fun dismissNotification(key: String) = Unit
                override fun triggerNotificationAction(key: String, actionIndex: Int) = Unit
                override fun sendQuickReply(key: String, replyText: String) {
                    sentKey = key
                    sentText = replyText
                }
            }
            IslandRepository.postNotification(
                IslandContent.NotificationAlert(
                    key = "tg-1",
                    appName = "TG",
                    title = "Alice",
                    text = "Where are you?",
                    packageName = "org.telegram.messenger",
                    hasQuickReply = true,
                    isSandbox = false
                )
            )
            IslandRepository.sendNotificationQuickReply("В ПУТИ")
            assertEquals("tg-1", sentKey)
            assertEquals("В ПУТИ", sentText)
        } finally {
            IslandRepository.notificationDelegate = prevDelegate
        }
    }

    @Test
    fun clockTimer_latchesTotalMsAcrossCountdownTicks_andHandoffTriggersOnNormalAppSwitch() {
        IslandRepository.updateTimer(
            IslandContent.TimerEvent(
                key = "clock-1",
                label = "Timer",
                totalMs = 120_000L,
                remainingMs = 120_000L,
                isRunning = true,
                packageName = "com.google.android.deskclock",
                isSandbox = false
            )
        )
        // Simulated second notification update where clock notification only passes current remainingMs
        IslandRepository.updateTimer(
            IslandContent.TimerEvent(
                key = "clock-1",
                label = "Timer",
                totalMs = 45_000L,
                remainingMs = 45_000L,
                isRunning = true,
                packageName = "com.google.android.deskclock",
                isSandbox = false
            )
        )
        val updatedTimer = IslandRepository.uiState.value.content as IslandContent.TimerEvent
        assertEquals(120_000L, updatedTimer.totalMs)
        assertEquals(45_000L, updatedTimer.remainingMs)

        // Switching from Clock to a normal app (not just Launcher) triggers Smart App Handoff
        IslandRepository.onForegroundAppChanged("com.google.android.deskclock")
        assertEquals(IslandExpansion.COMPACT, IslandRepository.uiState.value.expansion)
        IslandRepository.onForegroundAppChanged("org.telegram.messenger")
        assertEquals(IslandExpansion.EXPANDED, IslandRepository.uiState.value.expansion)
    }
}

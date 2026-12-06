package com.example.nothingisland

import com.example.nothingisland.model.IslandContent
import com.example.nothingisland.model.IslandExpansion
import com.example.nothingisland.model.IslandStateMachine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IslandStateMachineTest {

    @Test
    fun priorityOrder_resolvesCorrectly() {
        val sm = IslandStateMachine()
        assertTrue(sm.resolveContent() is IslandContent.Idle)

        val media = IslandContent.MediaPlayback("Track", "Artist", "pkg", true, 0L, 1000L)
        sm.setMedia(media)
        assertTrue(sm.resolveContent() is IslandContent.MediaPlayback)

        val transient = IslandContent.ChargingEvent(85, isCharging = true, isFastCharging = true)
        sm.setTransientSystem(transient)
        assertTrue(sm.resolveContent() is IslandContent.ChargingEvent)

        val notif = IslandContent.NotificationAlert("k1", "App", "Title", "Body", "pkg")
        sm.setNotification(notif)
        assertTrue(sm.resolveContent() is IslandContent.NotificationAlert)

        val timer = IslandContent.TimerEvent("t1", "Timer", 60_000L, 45_000L, isRunning = true)
        sm.setActiveTimer(timer)
        assertTrue(sm.resolveContent() is IslandContent.TimerEvent)

        val call = IslandContent.ActiveCall("c1", "Caller", "CALL", "pkg")
        sm.setActiveCall(call)
        assertTrue(sm.resolveContent() is IslandContent.ActiveCall)

        val critical = IslandContent.CriticalAlert("cr1", "REC", "Active")
        sm.setCriticalAlert(critical)
        assertTrue(sm.resolveContent() is IslandContent.CriticalAlert)
    }

    @Test
    fun collapseOrDismiss_collapsesExpandedFirst_thenDismissesNotification() {
        val sm = IslandStateMachine()
        val media = IslandContent.MediaPlayback("Track", "Artist", "pkg", true, 0L, 1000L)
        val notif = IslandContent.NotificationAlert("k-sys", "App", "Title", "Body", "pkg", isSandbox = false)

        sm.setMedia(media)
        sm.setNotification(notif)
        assertEquals(IslandExpansion.COMPACT, sm.resolveExpansion())

        sm.toggleExpanded()
        assertEquals(IslandExpansion.EXPANDED, sm.resolveExpansion())

        // First collapseOrDismiss only collapses Expanded -> Compact
        assertNull(sm.collapseOrDismiss())
        assertEquals(IslandExpansion.COMPACT, sm.resolveExpansion())
        assertTrue(sm.resolveContent() is IslandContent.NotificationAlert)

        // Second collapseOrDismiss dismisses notification and falls back to MediaPlayback
        val dismissedKey = sm.collapseOrDismiss()
        assertEquals("k-sys", dismissedKey)
        assertTrue(sm.resolveContent() is IslandContent.MediaPlayback)
    }

    @Test
    fun quickGlance_opensFromIdle_andClosesOnCollapseOrHigherPriority() {
        val sm = IslandStateMachine()
        sm.openQuickGlance(torchOn = true, soundModeLabel = "VIBRATE")

        val content = sm.resolveContent()
        assertTrue(content is IslandContent.QuickGlance)
        assertEquals(IslandExpansion.EXPANDED, sm.resolveExpansion(content))
        assertNull(sm.resolveSecondaryMedia(content))

        // Higher priority event closes QuickGlance automatically
        sm.setActiveTimer(IslandContent.TimerEvent("t1", "Focus", 60_000L, 60_000L, isRunning = true))
        assertTrue(sm.resolveContent() is IslandContent.TimerEvent)
        assertNull(sm.quickGlance)

        // Reset to Idle -> openQuickGlance -> toggleExpanded returns to Idle
        sm.clearAll()
        sm.openQuickGlance(torchOn = false, soundModeLabel = "RING")
        assertTrue(sm.resolveContent() is IslandContent.QuickGlance)
        assertTrue(sm.toggleExpanded())
        assertTrue(sm.resolveContent() is IslandContent.Idle)
        assertEquals(IslandExpansion.IDLE, sm.resolveExpansion())
    }

    @Test
    fun secondaryMedia_showsWhileTimerActive_andFocusesOnSatelliteTap() {
        val sm = IslandStateMachine()
        val media = IslandContent.MediaPlayback("Track", "Artist", "pkg", true, 12_000L, 180_000L)
        val timer = IslandContent.TimerEvent("t1", "5M TIMER", 300_000L, 290_000L, isRunning = true)

        sm.setMedia(media)
        sm.setActiveTimer(timer)

        val primary = sm.resolveContent()
        assertTrue(primary is IslandContent.TimerEvent)
        assertEquals(media, sm.resolveSecondaryMedia(primary))

        // Tapping satellite focuses and expands Media even while Timer is still active
        sm.focusMediaFromSatellite()
        val focused = sm.resolveContent()
        assertTrue(focused is IslandContent.MediaPlayback)
        assertEquals(IslandExpansion.EXPANDED, sm.resolveExpansion(focused))
        assertNull(sm.resolveSecondaryMedia(focused))

        // Collapsing restores Timer as primary and Media as secondary satellite
        assertTrue(sm.collapseOnly())
        val restored = sm.resolveContent()
        assertTrue(restored is IslandContent.TimerEvent)
        assertEquals(IslandExpansion.COMPACT, sm.resolveExpansion(restored))
        assertEquals(media, sm.resolveSecondaryMedia(restored))
    }

    @Test
    fun expandForHandoff_onlyExpandsMediaOrTimer() {
        val sm = IslandStateMachine()
        assertTrue(!sm.expandForHandoff())

        sm.setMedia(IslandContent.MediaPlayback("Song", "Artist", "com.spotify", true, 0L, 1000L))
        assertTrue(sm.expandForHandoff())
        assertEquals(IslandExpansion.EXPANDED, sm.resolveExpansion())

        sm.setTransientSystem(IslandContent.VolumeEvent("MEDIA", 50, isMuted = false))
        assertTrue(sm.resolveContent() is IslandContent.VolumeEvent)
        assertNull(sm.collapseOrDismiss())
        assertTrue(sm.resolveContent() is IslandContent.MediaPlayback)
    }

    @Test
    fun notificationStack_cyclesUnreadAndDismissesOneByOne() {
        val sm = IslandStateMachine()
        val n1 = IslandContent.NotificationAlert("k1", "TG", "Alice", "First", "org.tg")
        val n2 = IslandContent.NotificationAlert("k2", "TG", "Bob", "Second", "org.tg")

        sm.setNotification(n1)
        sm.setNotification(n2)
        val top = sm.resolveContent() as IslandContent.NotificationAlert
        assertEquals("k2", top.key)
        assertEquals(2, top.stackCount)
        assertEquals(2, top.stackIndex)

        assertTrue(sm.cycleNotification(1))
        val cycled = sm.resolveContent() as IslandContent.NotificationAlert
        assertEquals("k1", cycled.key)
        assertEquals(1, cycled.stackIndex)

        sm.collapseOrDismiss()
        val remaining = sm.resolveContent() as IslandContent.NotificationAlert
        assertEquals("k2", remaining.key)
        assertEquals(1, remaining.stackCount)
    }

    @Test
    fun privacyAndNavigationPriority_andForcedQuickGlanceRestore() {
        val sm = IslandStateMachine()
        val media = IslandContent.MediaPlayback("Song", "Artist", "com.music", true, 0L, 1000L)
        val nav = IslandContent.NavigationEvent("nav1", "Maps", "Turn right", "250M", "Main St", "com.maps")
        val priv = IslandContent.PrivacyEvent(micActive = true, cameraActive = false)

        sm.setMedia(media)
        sm.setNavigation(nav)
        assertTrue(sm.resolveContent() is IslandContent.NavigationEvent)

        sm.setPrivacyEvent(priv)
        assertTrue(sm.resolveContent() is IslandContent.PrivacyEvent)

        // Long-press forces QuickGlance on top, then collapse restores Privacy cleanly
        sm.openQuickGlance(torchOn = false, soundModeLabel = "RING", allowOverActive = true)
        assertTrue(sm.resolveContent() is IslandContent.QuickGlance)
        assertTrue(sm.collapseOnly())
        assertTrue(sm.resolveContent() is IslandContent.PrivacyEvent)
    }

    @Test
    fun otpNotification_autoExpands_andDownloadAndPinnedNoteFollowPriority() {
        val sm = IslandStateMachine()
        sm.setPinnedNote("Gate B12")
        assertTrue(sm.resolveContent() is IslandContent.PinnedNote)

        sm.setDownload(IslandContent.DownloadProgress("dl1", "Chrome", "file.zip", 45, 100))
        assertTrue(sm.resolveContent() is IslandContent.DownloadProgress)

        val otp = IslandContent.NotificationAlert(
            key = "otp1",
            appName = "Bank",
            title = "Code",
            text = "Код: 482910",
            packageName = "com.bank",
            otpCode = "482910"
        )
        sm.setNotification(otp)
        assertTrue(sm.resolveContent() is IslandContent.NotificationAlert)
        assertEquals(IslandExpansion.EXPANDED, sm.resolveExpansion())

        sm.dismissNotificationByKey("otp1")
        assertTrue(sm.resolveContent() is IslandContent.DownloadProgress)
    }
}

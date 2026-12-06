package com.example.nothingisland

import com.example.nothingisland.glyph.GlyphMatrixRenderer
import com.example.nothingisland.model.IslandContent
import com.example.nothingisland.model.IslandSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GlyphMatrixRendererTest {

    @Test
    fun activeEventsRender13x13WithinBounds() {
        val events = listOf(
            IslandContent.ActiveCall("c1", "Carl", "CALL", "com.dialer"),
            IslandContent.TimerEvent("t1", "POMO FOCUS", 1500_000L, 900_000L, isRunning = true),
            IslandContent.ChargingEvent(75, isCharging = true, isFastCharging = true, watts = 42f),
            IslandContent.DownloadProgress("d1", "Chrome", "ota.zip", 50, 100),
            IslandContent.DownloadProgress("d2", "Chrome", "ota.zip", 100, 100, isCompleted = true),
            IslandContent.MediaPlayback("Song", "Artist", "pkg", isPlaying = true, 1000L, 60_000L),
            IslandContent.NotificationAlert("n1", "Telegram", "Carl", "Hello", "org.telegram.messenger"),
            IslandContent.NotificationAlert("n2", "Bank", "OTP", "Code 1234", "com.bank", otpCode = "1234"),
            IslandContent.PrivacyEvent(micActive = true, cameraActive = false, micStartTimeMs = 1000L),
            IslandContent.CriticalAlert("cr1", "ALERT", "Msg")
        )

        for (event in events) {
            val frame = GlyphMatrixRenderer.renderFrame(
                content = event,
                matrixLength = 13,
                phase = 0.7f,
                brightnessPercent = 80,
                spectrumBands = listOf(0.9f, 0.7f, 0.6f, 0.4f, 0.8f, 0.5f, 0.3f, 0.7f, 0.6f, 0.4f)
            )
            assertNotNull("Expected frame for $event", frame)
            assertEquals(169, frame!!.size)
            assertTrue("Expected lit LEDs for $event", frame.any { it > 0 })
            assertTrue("LED brightness out of range for $event", frame.all { it in 0..255 })
        }

        val pulse = GlyphMatrixRenderer.renderTestPulseFrame(matrixLength = 13, phase = 0.5f, brightnessPercent = 50)
        assertEquals(169, pulse.size)
        assertTrue(pulse.any { it > 0 })
        assertTrue(pulse.max() <= 130)
    }

    @Test
    fun nightQuietHours_wrapsOverMidnightProperly() {
        val s = IslandSettings(glyphNightModeEnabled = true, glyphNightStartHour = 23, glyphNightEndHour = 7)
        assertTrue(GlyphMatrixRenderer.isInNightQuietHours(s, hourOfDay = 23))
        assertTrue(GlyphMatrixRenderer.isInNightQuietHours(s, hourOfDay = 3))
        assertFalse(GlyphMatrixRenderer.isInNightQuietHours(s, hourOfDay = 7))
        assertFalse(GlyphMatrixRenderer.isInNightQuietHours(s, hourOfDay = 14))
    }

    @Test
    fun idleAndPausedMediaReturnNull_and25x25ScalesCleanly() {
        assertNull(GlyphMatrixRenderer.renderFrame(IslandContent.Idle, matrixLength = 13))
        assertNull(GlyphMatrixRenderer.renderFrame(IslandContent.PinnedNote("Test"), matrixLength = 13))
        assertNull(
            GlyphMatrixRenderer.renderFrame(
                IslandContent.MediaPlayback("Song", "Artist", "pkg", isPlaying = false, 0L, 1000L),
                matrixLength = 13
            )
        )

        val scaled = GlyphMatrixRenderer.renderFrame(
            IslandContent.TimerEvent("t1", "TMR", 60_000L, 30_000L, isRunning = true),
            matrixLength = 25,
            phase = 0.5f
        )
        assertNotNull(scaled)
        assertEquals(625, scaled!!.size)
    }
}

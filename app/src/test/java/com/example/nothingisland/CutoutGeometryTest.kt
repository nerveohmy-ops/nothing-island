package com.example.nothingisland

import com.example.nothingisland.model.CutoutMetrics
import com.example.nothingisland.overlay.CutoutGeometry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CutoutGeometryTest {

    @Test
    fun fallbackMetrics_matchNothingPhone4aProProfile() {
        val fallback = CutoutGeometry.nothingPhone4aProFallback
        assertEquals(1260, fallback.screenWidthPx)
        assertEquals(2800, fallback.screenHeightPx)
        assertEquals(0f, fallback.cutoutCenterXOffsetDp, 0.01f)
    }

    @Test
    fun recommendedCalibration_clearsCutoutWithSafeGap() {
        val metrics = CutoutMetrics(
            screenWidthPx = 1260,
            screenHeightPx = 2800,
            density = 2.8125f,
            cutoutCenterXOffsetDp = 0f,
            cutoutTopDp = 10f,
            cutoutWidthDp = 28f,
            cutoutHeightDp = 28f,
            isDetectedFromHardware = true
        )
        val cal = CutoutGeometry.calculateRecommendedCalibration(metrics)
        assertTrue(cal.cutoutGapDp > metrics.cutoutWidthDp)
        assertTrue(cal.idleHeightDp >= metrics.cutoutHeightDp)
        assertTrue(cal.idleWidthDp > cal.cutoutGapDp)
    }

    @Test
    fun windowDimensions_keepWidthConstantAcrossIdleCompactAndExpanded() {
        val settings = com.example.nothingisland.model.IslandSettings()
        val media = com.example.nothingisland.model.IslandContent.MediaPlayback(
            "Track", "Artist", "com.music", true, 0L, 1000L
        )
        val (wIdle, _) = com.example.nothingisland.overlay.IslandDimensions.measureWindowDp(
            settings, com.example.nothingisland.model.IslandContent.Idle, com.example.nothingisland.model.IslandExpansion.IDLE
        )
        val (wCompact, _) = com.example.nothingisland.overlay.IslandDimensions.measureWindowDp(
            settings, media, com.example.nothingisland.model.IslandExpansion.COMPACT
        )
        val (wExpanded, _) = com.example.nothingisland.overlay.IslandDimensions.measureWindowDp(
            settings, media, com.example.nothingisland.model.IslandExpansion.EXPANDED
        )
        assertEquals(wIdle, wCompact, 0.01f)
        assertEquals(wCompact, wExpanded, 0.01f)
    }
}

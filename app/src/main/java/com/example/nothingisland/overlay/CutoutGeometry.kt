package com.example.nothingisland.overlay

import android.content.Context
import android.os.Build
import android.util.DisplayMetrics
import android.view.DisplayCutout
import android.view.WindowManager
import androidx.core.view.WindowInsetsCompat
import com.example.nothingisland.model.CutoutMetrics
import kotlin.math.abs

data class CutoutCalibration(
    val offsetXdp: Float,
    val offsetYdp: Float,
    val cutoutGapDp: Float,
    val idleWidthDp: Float,
    val idleHeightDp: Float
)

/**
 * Computes physical punch-hole camera cutout geometry with fallback to the
 * Nothing Phone (4a) Pro display profile (6.83" AMOLED, 1260x2800 px, ~450 ppi, center cutout).
 */
object CutoutGeometry {

    val nothingPhone4aProFallback = CutoutMetrics(
        screenWidthPx = 1260,
        screenHeightPx = 2800,
        density = 2.8125f,
        cutoutCenterXOffsetDp = 0f,
        cutoutTopDp = 10f,
        cutoutWidthDp = 28f,
        cutoutHeightDp = 28f,
        safeInsetTopDp = 44f,
        safeInsetLeftDp = 0f,
        safeInsetRightDp = 0f,
        isDetectedFromHardware = false
    )

    fun readFromContext(context: Context): CutoutMetrics {
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
            ?: return nothingPhone4aProFallback
        val dm = context.resources.displayMetrics
        val density = dm.density.takeIf { it > 0f } ?: nothingPhone4aProFallback.density

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val metrics = wm.maximumWindowMetrics
            val bounds = metrics.bounds
            val cutout = metrics.windowInsets.displayCutout
            return fromDisplayCutout(
                screenWidthPx = bounds.width().takeIf { it > 0 } ?: dm.widthPixels,
                screenHeightPx = bounds.height().takeIf { it > 0 } ?: dm.heightPixels,
                density = density,
                cutout = cutout
            )
        }

        @Suppress("DEPRECATION")
        val display = wm.defaultDisplay
        val realDm = DisplayMetrics()
        @Suppress("DEPRECATION")
        display?.getRealMetrics(realDm)
        val width = realDm.widthPixels.takeIf { it > 0 } ?: dm.widthPixels
        val height = realDm.heightPixels.takeIf { it > 0 } ?: dm.heightPixels
        val cutout = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            display?.cutout
        } else {
            null
        }
        return fromDisplayCutout(width, height, density, cutout)
    }

    fun fromWindowInsets(
        context: Context,
        insets: WindowInsetsCompat
    ): CutoutMetrics {
        val dm = context.resources.displayMetrics
        val density = dm.density.takeIf { it > 0f } ?: nothingPhone4aProFallback.density
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        val (w, h) = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && wm != null) {
            val b = wm.maximumWindowMetrics.bounds
            b.width() to b.height()
        } else {
            dm.widthPixels to dm.heightPixels
        }

        val compatCutout = insets.displayCutout
        if (compatCutout == null) {
            return readFromContext(context)
        }

        val topRect = compatCutout.boundingRects.firstOrNull { !it.isEmpty && it.top < h / 4 }
        if (topRect == null) {
            return CutoutMetrics(
                screenWidthPx = w,
                screenHeightPx = h,
                density = density,
                cutoutCenterXOffsetDp = 0f,
                cutoutTopDp = 8f,
                cutoutWidthDp = 28f,
                cutoutHeightDp = 28f,
                safeInsetTopDp = compatCutout.safeInsetTop / density,
                safeInsetLeftDp = compatCutout.safeInsetLeft / density,
                safeInsetRightDp = compatCutout.safeInsetRight / density,
                isDetectedFromHardware = false
            )
        }

        val cutoutCenterX = topRect.centerX().toFloat()
        val screenCenterX = w / 2f
        val offsetXdp = (cutoutCenterX - screenCenterX) / density
        val topDp = topRect.top / density
        val widthDp = topRect.width() / density
        val heightDp = topRect.height() / density

        return CutoutMetrics(
            screenWidthPx = w,
            screenHeightPx = h,
            density = density,
            cutoutCenterXOffsetDp = if (abs(offsetXdp) < 1f) 0f else offsetXdp,
            cutoutTopDp = topDp,
            cutoutWidthDp = widthDp,
            cutoutHeightDp = heightDp,
            safeInsetTopDp = compatCutout.safeInsetTop / density,
            safeInsetLeftDp = compatCutout.safeInsetLeft / density,
            safeInsetRightDp = compatCutout.safeInsetRight / density,
            isDetectedFromHardware = true
        )
    }

    fun fromDisplayCutout(
        screenWidthPx: Int,
        screenHeightPx: Int,
        density: Float,
        cutout: DisplayCutout?
    ): CutoutMetrics {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P || cutout == null) {
            return nothingPhone4aProFallback.copy(
                screenWidthPx = screenWidthPx.takeIf { it > 0 } ?: 1260,
                screenHeightPx = screenHeightPx.takeIf { it > 0 } ?: 2800,
                density = density
            )
        }

        val rects = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            listOf(cutout.boundingRectTop).filter { !it.isEmpty }
        } else {
            cutout.boundingRects.filter { it.top < screenHeightPx / 4 }
        }

        val topRect = rects.firstOrNull()
        if (topRect == null) {
            return nothingPhone4aProFallback.copy(
                screenWidthPx = screenWidthPx,
                screenHeightPx = screenHeightPx,
                density = density,
                safeInsetTopDp = cutout.safeInsetTop / density,
                safeInsetLeftDp = cutout.safeInsetLeft / density,
                safeInsetRightDp = cutout.safeInsetRight / density,
                isDetectedFromHardware = false
            )
        }

        val cutoutCenterX = topRect.centerX().toFloat()
        val screenCenterX = screenWidthPx / 2f
        val offsetXdp = (cutoutCenterX - screenCenterX) / density

        return CutoutMetrics(
            screenWidthPx = screenWidthPx,
            screenHeightPx = screenHeightPx,
            density = density,
            cutoutCenterXOffsetDp = if (abs(offsetXdp) < 1f) 0f else offsetXdp,
            cutoutTopDp = topRect.top / density,
            cutoutWidthDp = topRect.width() / density,
            cutoutHeightDp = topRect.height() / density,
            safeInsetTopDp = cutout.safeInsetTop / density,
            safeInsetLeftDp = cutout.safeInsetLeft / density,
            safeInsetRightDp = cutout.safeInsetRight / density,
            isDetectedFromHardware = true
        )
    }

    /**
     * Derives symmetric capsule dimensions and center gap so left/right compact wings
     * never overlap the physical punch-hole camera lens.
     */
    fun calculateRecommendedCalibration(metrics: CutoutMetrics): CutoutCalibration {
        val gap = (metrics.cutoutWidthDp + 14f).coerceIn(36f, 68f)
        val idleHeight = (metrics.cutoutHeightDp + 4f).coerceIn(28f, 40f)
        val yOffset = (metrics.cutoutTopDp - 3f).coerceIn(4f, 20f)
        val idleWidth = (gap + 70f).coerceIn(104f, 148f)

        return CutoutCalibration(
            offsetXdp = metrics.cutoutCenterXOffsetDp,
            offsetYdp = yOffset,
            cutoutGapDp = gap,
            idleWidthDp = idleWidth,
            idleHeightDp = idleHeight
        )
    }
}

package com.example.nothingisland.util

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import androidx.core.graphics.createBitmap
import androidx.core.graphics.get
import androidx.core.graphics.scale

object BitmapUtils {
    fun drawableToBitmap(drawable: Drawable?, maxSizePx: Int = 96): Bitmap? {
        if (drawable == null) return null
        if (drawable is BitmapDrawable) {
            val bmp = drawable.bitmap
            if (bmp != null && !bmp.isRecycled) {
                return scaleDownIfNeeded(bmp, maxSizePx)
            }
        }
        val width = drawable.intrinsicWidth.takeIf { it > 0 } ?: maxSizePx
        val height = drawable.intrinsicHeight.takeIf { it > 0 } ?: maxSizePx
        val targetW = width.coerceAtMost(maxSizePx)
        val targetH = height.coerceAtMost(maxSizePx)
        return runCatching {
            val bitmap = createBitmap(targetW, targetH)
            val canvas = Canvas(bitmap)
            drawable.setBounds(0, 0, canvas.width, canvas.height)
            drawable.draw(canvas)
            bitmap
        }.getOrNull()
    }

    fun scaleDownIfNeeded(bitmap: Bitmap, maxSizePx: Int = 128): Bitmap {
        if (bitmap.isRecycled) return bitmap
        val maxDim = maxOf(bitmap.width, bitmap.height)
        if (maxDim <= maxSizePx) return bitmap
        val ratio = maxSizePx.toFloat() / maxDim.toFloat()
        val w = (bitmap.width * ratio).toInt().coerceAtLeast(1)
        val h = (bitmap.height * ratio).toInt().coerceAtLeast(1)
        return runCatching { bitmap.scale(w, h, true) }.getOrDefault(bitmap)
    }

    /**
     * Picks a vibrant, AMOLED-safe accent ARGB color from album art by sampling a sparse grid.
     * Returns null when art is predominantly monochrome so callers keep Nothing Red/White.
     */
    fun extractVibrantAccentColor(bitmap: Bitmap): Int? {
        if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return null
        return runCatching {
            val cols = 10
            val rows = 10
            val stepX = (bitmap.width / cols).coerceAtLeast(1)
            val stepY = (bitmap.height / rows).coerceAtLeast(1)
            val hsv = FloatArray(3)
            var bestScore = 0f
            var bestHsv: FloatArray? = null

            var y = stepY / 2
            while (y < bitmap.height) {
                var x = stepX / 2
                while (x < bitmap.width) {
                    val px = bitmap[x, y]
                    if (Color.alpha(px) >= 180) {
                        Color.colorToHSV(px, hsv)
                        val sat = hsv[1]
                        val valL = hsv[2]
                        if (sat > 0.30f && valL > 0.25f) {
                            val score = sat * 0.7f + valL * 0.3f
                            if (score > bestScore) {
                                bestScore = score
                                bestHsv = floatArrayOf(
                                    hsv[0],
                                    sat.coerceIn(0.55f, 0.92f),
                                    valL.coerceAtLeast(0.72f)
                                )
                            }
                        }
                    }
                    x += stepX
                }
                y += stepY
            }
            bestHsv?.let { Color.HSVToColor(it) }
        }.getOrNull()
    }
}

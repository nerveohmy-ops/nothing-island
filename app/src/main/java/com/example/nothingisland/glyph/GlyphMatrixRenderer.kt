package com.example.nothingisland.glyph

import com.example.nothingisland.model.IslandContent
import com.example.nothingisland.model.IslandSettings
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Pure 13×13 (or 25×25 scaled) monochrome LED frame generator for Nothing Phone (4a) Pro's
 * rear circular Glyph Matrix. Each cell holds brightness 0..255.
 * Returns null when the rear matrix should remain off.
 */
object GlyphMatrixRenderer {

    fun renderFrame(
        content: IslandContent,
        matrixLength: Int = 13,
        phase: Float = 0f,
        brightnessPercent: Int = 100,
        spectrumBands: List<Float> = emptyList()
    ): IntArray? {
        val size = matrixLength.coerceAtLeast(13)
        val grid13 = when (content) {
            is IslandContent.ActiveCall -> renderCall(phase)
            is IslandContent.CriticalAlert -> renderCriticalAlert(phase)
            is IslandContent.PrivacyEvent -> renderPrivacyRec(phase)
            is IslandContent.TimerEvent -> renderTimer(content, phase)
            is IslandContent.DownloadProgress -> renderDownload(content, phase)
            is IslandContent.NotificationAlert -> renderNotificationIcon(content, phase)
            is IslandContent.ChargingEvent -> renderCharging(content, phase)
            is IslandContent.MediaPlayback -> if (content.isPlaying) {
                renderEqualizer(phase, spectrumBands)
            } else {
                null
            }
            else -> null
        } ?: return null

        val brightnessScale = (brightnessPercent.coerceIn(20, 100) / 100f)
        if (brightnessScale < 0.99f) {
            for (i in grid13.indices) {
                if (grid13[i] > 0) {
                    grid13[i] = (grid13[i] * brightnessScale).roundToInt().coerceIn(8, 255)
                }
            }
        }
        return if (size == 13) grid13 else scaleMatrix(grid13, 13, size)
    }

    fun renderTestPulseFrame(matrixLength: Int = 13, phase: Float, brightnessPercent: Int = 100): IntArray {
        val out = IntArray(13 * 13)
        val radius = 1.5f + ((phase * 2.2f) % 5.5f)
        for (r in 0 until 13) {
            for (c in 0 until 13) {
                if (!isInCircle13(c, r)) continue
                val d = hypot((c - 6).toFloat(), (r - 6).toFloat())
                val ringDist = abs(d - radius)
                if (ringDist < 1.15f || d < 1.2f) {
                    out[r * 13 + c] = 255
                } else {
                    out[r * 13 + c] = 35
                }
            }
        }
        val scale = brightnessPercent.coerceIn(20, 100) / 100f
        if (scale < 0.99f) {
            for (i in out.indices) {
                if (out[i] > 0) out[i] = (out[i] * scale).roundToInt().coerceIn(8, 255)
            }
        }
        val target = matrixLength.coerceAtLeast(13)
        return if (target == 13) out else scaleMatrix(out, 13, target)
    }

    private fun renderEqualizer(phase: Float, spectrumBands: List<Float>): IntArray {
        val out = IntArray(13 * 13)
        val hasLiveBands = spectrumBands.size >= 9
        for (c in 2..10) {
            val distFromCenter = abs(c - 6)
            val maxHalfH = when (distFromCenter) {
                0, 1 -> 5.2f
                2 -> 4.3f
                3 -> 3.4f
                else -> 2.3f
            }
            val energy = if (hasLiveBands) {
                spectrumBands[c - 2].coerceIn(0f, 1f)
            } else {
                0.5f + 0.5f * sin(phase * 1.6f + c * 0.95f) * cos(phase * 0.7f - c * 0.45f)
            }
            val level = (0.85f + energy * maxHalfH).coerceIn(0.85f, maxHalfH)
            for (r in 0 until 13) {
                if (!isInCircle13(c, r)) continue
                val dy = abs(r - 6)
                if (dy <= level) {
                    val isPeak = dy >= level - 0.85f
                    out[r * 13 + c] = if (isPeak) 255 else 155
                }
            }
        }
        return out
    }

    private fun renderNotificationIcon(alert: IslandContent.NotificationAlert, phase: Float): IntArray {
        val pkg = alert.packageName.lowercase()
        val app = alert.appName.lowercase()
        val pulse = (190 + 65 * (0.5f + 0.5f * sin(phase * 2.4f))).roundToInt().coerceIn(120, 255)

        val pattern: Array<String> = when {
            alert.otpCode != null -> arrayOf(
                ".............",
                "....11111....",
                "...1.....1...",
                "...1..1..1...",
                "...1.111.1...",
                "...1..1..1...",
                "....1...1....",
                ".....1.1.....",
                "......1......",
                ".............",
                ".............",
                ".............",
                "............."
            )
            pkg.contains("telegram") || app.contains("telegram") -> arrayOf(
                ".............",
                ".........11..",
                ".......1111..",
                ".....111.11..",
                "...111..1.1..",
                "..111..1..1..",
                "....111...1..",
                ".....1.1.1...",
                ".....11..1...",
                "........1....",
                ".............",
                ".............",
                "............."
            )
            pkg.contains("whatsapp") || pkg.contains("messaging") || pkg.contains("mms") -> arrayOf(
                ".............",
                "....11111....",
                "...1.....1...",
                "..1..1.1..1..",
                "..1.......1..",
                "..1.......1..",
                "...1.....1...",
                "....11.11....",
                "...11........",
                "..1..........",
                ".............",
                ".............",
                "............."
            )
            pkg.contains("mail") || pkg.contains("gm") || app.contains("mail") -> arrayOf(
                ".............",
                ".............",
                "..111111111..",
                "..11.....11..",
                "..1.1...1.1..",
                "..1..1.1..1..",
                "..1...1...1..",
                "..1.......1..",
                "..111111111..",
                ".............",
                ".............",
                ".............",
                "............."
            )
            else -> arrayOf(
                ".............",
                "......1......",
                "....11111....",
                "...1.....1...",
                "...1.....1...",
                "...1.....1...",
                "...1.....1...",
                "..111111111..",
                ".....111.....",
                "......1......",
                ".............",
                ".............",
                "............."
            )
        }

        val out = IntArray(13 * 13)
        for (r in 0 until 13) {
            val rowStr = pattern[r]
            for (c in 0 until 13) {
                if (isInCircle13(c, r) && rowStr[c] == '1') {
                    out[r * 13 + c] = pulse
                }
            }
        }
        return out
    }

    private fun renderTimer(timer: IslandContent.TimerEvent, phase: Float): IntArray {
        val out = IntArray(13 * 13)
        val progress = when {
            timer.isStopwatch -> ((timer.remainingMs / 1000L) % 60L) / 60f
            timer.totalMs > 0L -> (timer.remainingMs.toFloat() / timer.totalMs.toFloat()).coerceIn(0f, 1f)
            else -> 0f
        }
        drawPerimeterArc(out, progress, brightness = if (timer.isRunning) 235 else 110)

        val pulse = if (timer.isRunning) (150 + (105 * (0.5f + 0.5f * sin(phase * 2.2f))).roundToInt()) else 120
        if (timer.isRunning) {
            out[6 * 13 + 6] = pulse
            out[5 * 13 + 6] = (pulse * 0.6f).roundToInt()
            out[7 * 13 + 6] = (pulse * 0.6f).roundToInt()
            out[6 * 13 + 5] = (pulse * 0.6f).roundToInt()
            out[6 * 13 + 7] = (pulse * 0.6f).roundToInt()
        } else {
            for (r in 5..7) {
                out[r * 13 + 5] = 140
                out[r * 13 + 7] = 140
            }
        }
        return out
    }

    private fun renderDownload(dl: IslandContent.DownloadProgress, phase: Float): IntArray {
        val out = IntArray(13 * 13)
        if (dl.isCompleted) {
            drawPerimeterArc(out, 1f, brightness = 240)
            val checkCoords = listOf(
                4 to 6, 5 to 7, 6 to 8, 7 to 7, 8 to 6, 9 to 5
            )
            for ((c, r) in checkCoords) {
                out[r * 13 + c] = 255
            }
            return out
        }

        val progress = if (!dl.isIndeterminate && dl.max > 0) {
            (dl.progress.toFloat() / dl.max.toFloat()).coerceIn(0.05f, 1f)
        } else {
            0.35f
        }
        val sweepOffset = if (dl.isIndeterminate) (phase * 0.35f) % 1f else 0f
        drawPerimeterArc(out, progress, startOffset = sweepOffset, brightness = 225)

        val arrowBounce = if ((phase * 2f).toInt() % 2 == 0) 0 else 1
        val arrowCoords = listOf(
            6 to (4 + arrowBounce),
            6 to (5 + arrowBounce),
            6 to (6 + arrowBounce),
            6 to (7 + arrowBounce),
            5 to (6 + arrowBounce),
            7 to (6 + arrowBounce)
        )
        for ((c, r) in arrowCoords) {
            if (r in 2..10) out[r * 13 + c] = 245
        }
        return out
    }

    private fun renderCharging(charging: IslandContent.ChargingEvent, phase: Float): IntArray {
        val out = IntArray(13 * 13)
        for (c in 5..7) out[1 * 13 + c] = 180
        for (r in 2..10) {
            out[r * 13 + 4] = 150
            out[r * 13 + 8] = 150
        }
        for (c in 4..8) {
            out[2 * 13 + c] = 150
            out[10 * 13 + c] = 150
        }

        val totalRows = 7
        val litRows = ((charging.percent.coerceIn(0, 100) / 100f) * totalRows).roundToInt().coerceIn(0, totalRows)
        val pulse = if (charging.isCharging) {
            (150 + 105 * (0.5f + 0.5f * sin(phase * 2.5f))).roundToInt()
        } else {
            220
        }
        for (i in 0 until litRows) {
            val r = 9 - i
            val isHead = charging.isCharging && i == litRows - 1
            val b = if (isHead) pulse else 210
            for (c in 5..7) {
                out[r * 13 + c] = b
            }
        }
        if (litRows == 0 && charging.isCharging) {
            for (c in 5..7) out[9 * 13 + c] = pulse
        }
        return out
    }

    private fun renderCall(phase: Float): IntArray {
        val out = IntArray(13 * 13)
        val wave = 0.5f + 0.5f * sin(phase * 2.4f)
        for (r in 0 until 13) {
            for (c in 0 until 13) {
                if (!isInCircle13(c, r)) continue
                val d = hypot((c - 6).toFloat(), (r - 6).toFloat())
                when {
                    d <= 1.6f -> out[r * 13 + c] = 255
                    abs(d - 3.4f) < 0.7f -> out[r * 13 + c] = (110 + 135 * wave).roundToInt()
                    abs(d - 5.4f) < 0.65f -> out[r * 13 + c] = (70 + 150 * (1f - wave)).roundToInt()
                }
            }
        }
        return out
    }

    private fun renderPrivacyRec(phase: Float): IntArray {
        val out = IntArray(13 * 13)
        val pulse = (130 + 125 * (0.5f + 0.5f * sin(phase * 2.6f))).roundToInt()
        for (r in 4..8) {
            for (c in 4..8) {
                val d = hypot((c - 6).toFloat(), (r - 6).toFloat())
                if (d <= 2.3f) {
                    out[r * 13 + c] = if (d <= 1.2f) 255 else pulse
                }
            }
        }
        return out
    }

    private fun renderCriticalAlert(phase: Float): IntArray {
        val out = IntArray(13 * 13)
        val b = (145 + 110 * (0.5f + 0.5f * sin(phase * 3.5f))).roundToInt()
        for (r in 2..7) {
            out[r * 13 + 6] = b
        }
        out[9 * 13 + 6] = 255
        out[10 * 13 + 6] = 255
        return out
    }

    private fun drawPerimeterArc(
        out: IntArray,
        progress: Float,
        startOffset: Float = 0f,
        brightness: Int = 230
    ) {
        val clamped = progress.coerceIn(0f, 1f)
        for (r in 0 until 13) {
            for (c in 0 until 13) {
                val d = hypot((c - 6).toFloat(), (r - 6).toFloat())
                if (d in 4.8f..6.35f) {
                    var angle = atan2((c - 6).toDouble(), -(r - 6).toDouble()) / (2.0 * PI)
                    if (angle < 0.0) angle += 1.0
                    val shifted = ((angle - startOffset) % 1.0 + 1.0) % 1.0
                    out[r * 13 + c] = if (shifted <= clamped) brightness else 28
                }
            }
        }
    }

    private fun isInCircle13(col: Int, row: Int): Boolean {
        val dx = col - 6
        val dy = row - 6
        return dx * dx + dy * dy <= 43
    }

    private fun scaleMatrix(src: IntArray, srcSize: Int, dstSize: Int): IntArray {
        val out = IntArray(dstSize * dstSize)
        val ratio = srcSize.toFloat() / dstSize.toFloat()
        for (r in 0 until dstSize) {
            val sr = (r * ratio).toInt().coerceIn(0, srcSize - 1)
            for (c in 0 until dstSize) {
                val sc = (c * ratio).toInt().coerceIn(0, srcSize - 1)
                out[r * dstSize + c] = src[sr * srcSize + sc]
            }
        }
        return out
    }

    fun isInNightQuietHours(settings: IslandSettings, hourOfDay: Int): Boolean {
        if (!settings.glyphNightModeEnabled) return false
        val start = settings.glyphNightStartHour.coerceIn(0, 23)
        val end = settings.glyphNightEndHour.coerceIn(0, 23)
        if (start == end) return false
        return if (start < end) {
            hourOfDay in start until end
        } else {
            hourOfDay >= start || hourOfDay < end
        }
    }
}

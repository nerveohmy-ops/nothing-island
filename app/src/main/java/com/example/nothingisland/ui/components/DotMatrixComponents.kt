package com.example.nothingisland.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.nothingisland.ui.theme.HairlineBorder
import com.example.nothingisland.ui.theme.HairlineBorderActive
import com.example.nothingisland.ui.theme.NothingRed
import com.example.nothingisland.ui.theme.NothingWhite
import com.example.nothingisland.ui.theme.VoidSurface
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

private object DotGlyphs {
    val table: Map<Char, IntArray> = mapOf(
        'A' to intArrayOf(0b01110, 0b10001, 0b10001, 0b11111, 0b10001, 0b10001, 0b10001),
        'B' to intArrayOf(0b11110, 0b10001, 0b10001, 0b11110, 0b10001, 0b10001, 0b11110),
        'C' to intArrayOf(0b01110, 0b10001, 0b10000, 0b10000, 0b10000, 0b10001, 0b01110),
        'D' to intArrayOf(0b11100, 0b10010, 0b10001, 0b10001, 0b10001, 0b10010, 0b11100),
        'E' to intArrayOf(0b11111, 0b10000, 0b10000, 0b11110, 0b10000, 0b10000, 0b11111),
        'F' to intArrayOf(0b11111, 0b10000, 0b10000, 0b11110, 0b10000, 0b10000, 0b10000),
        'G' to intArrayOf(0b01110, 0b10001, 0b10000, 0b10111, 0b10001, 0b10001, 0b01110),
        'H' to intArrayOf(0b10001, 0b10001, 0b10001, 0b11111, 0b10001, 0b10001, 0b10001),
        'I' to intArrayOf(0b01110, 0b00100, 0b00100, 0b00100, 0b00100, 0b00100, 0b01110),
        'J' to intArrayOf(0b00111, 0b00010, 0b00010, 0b00010, 0b10010, 0b10010, 0b01100),
        'K' to intArrayOf(0b10001, 0b10010, 0b10100, 0b11000, 0b10100, 0b10010, 0b10001),
        'L' to intArrayOf(0b10000, 0b10000, 0b10000, 0b10000, 0b10000, 0b10000, 0b11111),
        'M' to intArrayOf(0b10001, 0b11011, 0b10101, 0b10101, 0b10001, 0b10001, 0b10001),
        'N' to intArrayOf(0b10001, 0b11001, 0b10101, 0b10011, 0b10001, 0b10001, 0b10001),
        'O' to intArrayOf(0b01110, 0b10001, 0b10001, 0b10001, 0b10001, 0b10001, 0b01110),
        'P' to intArrayOf(0b11110, 0b10001, 0b10001, 0b11110, 0b10000, 0b10000, 0b10000),
        'Q' to intArrayOf(0b01110, 0b10001, 0b10001, 0b10001, 0b10101, 0b10010, 0b01101),
        'R' to intArrayOf(0b11110, 0b10001, 0b10001, 0b11110, 0b10100, 0b10010, 0b10001),
        'S' to intArrayOf(0b01111, 0b10000, 0b10000, 0b01110, 0b00001, 0b00001, 0b11110),
        'T' to intArrayOf(0b11111, 0b00100, 0b00100, 0b00100, 0b00100, 0b00100, 0b00100),
        'U' to intArrayOf(0b10001, 0b10001, 0b10001, 0b10001, 0b10001, 0b10001, 0b01110),
        'V' to intArrayOf(0b10001, 0b10001, 0b10001, 0b10001, 0b10001, 0b01010, 0b00100),
        'W' to intArrayOf(0b10001, 0b10001, 0b10001, 0b10101, 0b10101, 0b11011, 0b10001),
        'X' to intArrayOf(0b10001, 0b10001, 0b01010, 0b00100, 0b01010, 0b10001, 0b10001),
        'Y' to intArrayOf(0b10001, 0b10001, 0b01010, 0b00100, 0b00100, 0b00100, 0b00100),
        'Z' to intArrayOf(0b11111, 0b00001, 0b00010, 0b00100, 0b01000, 0b10000, 0b11111),
        '0' to intArrayOf(0b01110, 0b10001, 0b10011, 0b10101, 0b11001, 0b10001, 0b01110),
        '1' to intArrayOf(0b00100, 0b01100, 0b00100, 0b00100, 0b00100, 0b00100, 0b01110),
        '2' to intArrayOf(0b01110, 0b10001, 0b00001, 0b00110, 0b01000, 0b10000, 0b11111),
        '3' to intArrayOf(0b11110, 0b00001, 0b00001, 0b01110, 0b00001, 0b00001, 0b11110),
        '4' to intArrayOf(0b00010, 0b00110, 0b01010, 0b10010, 0b11111, 0b00010, 0b00010),
        '5' to intArrayOf(0b11111, 0b10000, 0b10000, 0b11110, 0b00001, 0b00001, 0b11110),
        '6' to intArrayOf(0b01110, 0b10000, 0b10000, 0b11110, 0b10001, 0b10001, 0b01110),
        '7' to intArrayOf(0b11111, 0b00001, 0b00010, 0b00100, 0b01000, 0b01000, 0b01000),
        '8' to intArrayOf(0b01110, 0b10001, 0b10001, 0b01110, 0b10001, 0b10001, 0b01110),
        '9' to intArrayOf(0b01110, 0b10001, 0b10001, 0b01111, 0b00001, 0b00001, 0b01110),
        ':' to intArrayOf(0b00000, 0b00100, 0b00100, 0b00000, 0b00100, 0b00100, 0b00000),
        '.' to intArrayOf(0b00000, 0b00000, 0b00000, 0b00000, 0b00000, 0b00100, 0b00100),
        '-' to intArrayOf(0b00000, 0b00000, 0b00000, 0b11111, 0b00000, 0b00000, 0b00000),
        '+' to intArrayOf(0b00000, 0b00100, 0b00100, 0b11111, 0b00100, 0b00100, 0b00000),
        '%' to intArrayOf(0b11001, 0b11010, 0b00010, 0b00100, 0b01000, 0b01011, 0b10011),
        '/' to intArrayOf(0b00001, 0b00010, 0b00010, 0b00100, 0b01000, 0b01000, 0b10000),
        '!' to intArrayOf(0b00100, 0b00100, 0b00100, 0b00100, 0b00100, 0b00000, 0b00100),
        '(' to intArrayOf(0b00010, 0b00100, 0b01000, 0b01000, 0b01000, 0b00100, 0b00010),
        ')' to intArrayOf(0b01000, 0b00100, 0b00010, 0b00010, 0b00010, 0b00100, 0b01000),
        '>' to intArrayOf(0b10000, 0b01000, 0b00100, 0b00010, 0b00100, 0b01000, 0b10000),
        ',' to intArrayOf(0b00000, 0b00000, 0b00000, 0b00000, 0b00100, 0b00100, 0b01000),
        '_' to intArrayOf(0b00000, 0b00000, 0b00000, 0b00000, 0b00000, 0b00000, 0b11111),
        '~' to intArrayOf(0b00000, 0b00000, 0b01001, 0b10110, 0b00000, 0b00000, 0b00000),
        ' ' to intArrayOf(0b00000, 0b00000, 0b00000, 0b00000, 0b00000, 0b00000, 0b00000)
    )

    val fallback = intArrayOf(0b11111, 0b10001, 0b10001, 0b10001, 0b10001, 0b10001, 0b11111)
}

/**
 * 5x7 dot-matrix text renderer inspired by Nothing OS Ndot typography.
 */
@Composable
fun DotMatrixText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = NothingWhite,
    dotSize: Dp = 2.dp,
    dotSpacing: Dp = 1.dp,
    charSpacing: Dp = 3.dp
) {
    val normalized = remember(text) { text.uppercase() }
    val charCols = 5
    val charRows = 7
    val step = dotSize + dotSpacing
    val charWidth = step * charCols - dotSpacing
    val totalHeight = step * charRows - dotSpacing
    val totalWidth = if (normalized.isEmpty()) {
        0.dp
    } else {
        charWidth * normalized.length + charSpacing * (normalized.length - 1)
    }

    Canvas(modifier = modifier.size(width = totalWidth.coerceAtLeast(1.dp), height = totalHeight)) {
        val dotPx = dotSize.toPx()
        val radius = dotPx * 0.45f
        val stepPx = step.toPx()
        val charAdvance = (charWidth + charSpacing).toPx()

        normalized.forEachIndexed { charIndex, ch ->
            val rows = DotGlyphs.table[ch] ?: DotGlyphs.fallback
            val xOrigin = charIndex * charAdvance
            for (r in 0 until charRows) {
                val mask = rows[r]
                for (c in 0 until charCols) {
                    val bit = (mask shr (charCols - 1 - c)) and 1
                    if (bit == 1) {
                        drawCircle(
                            color = color,
                            radius = radius,
                            center = Offset(
                                x = xOrigin + c * stepPx + dotPx / 2f,
                                y = r * stepPx + dotPx / 2f
                            )
                        )
                    }
                }
            }
        }
    }
}

/**
 * Reference-grade Nothing OS Glyph Audio Matrix visualizer running at native refresh rate (up to 144 Hz).
 * Features multi-harmonic smooth vertical spectrum waves, sub-row alpha anti-aliasing, floating accent
 * peak caps with soft LED glow, and smooth pause decay.
 */
@Composable
fun DotMatrixEqualizer(
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
    animated: Boolean = true,
    useRedAccent: Boolean = true,
    lowPower: Boolean = false,
    spectrumBands: List<Float> = emptyList(),
    columns: Int = 8,
    rows: Int = 6,
    dotSize: Dp = 1.6.dp,
    dotSpacing: Dp = 0.9.dp,
    activeColor: Color = NothingWhite,
    peakColor: Color = NothingRed
) {
    val envelope by animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0f,
        animationSpec = tween(durationMillis = 320),
        label = "eqEnvelope"
    )
    val useLiveFft = isPlaying && spectrumBands.isNotEmpty()
    var phase by remember { mutableFloatStateOf(0f) }
    val running = animated && !useLiveFft && (isPlaying || envelope > 0.01f)

    LaunchedEffect(running, lowPower) {
        if (!running) return@LaunchedEffect
        val minFrameNs = if (lowPower) 38_000_000L else 18_000_000L
        var lastDrawNs = 0L
        while (true) {
            withFrameNanos { now ->
                if (lastDrawNs == 0L) {
                    lastDrawNs = now
                } else if (now - lastDrawNs >= minFrameNs) {
                    val dt = ((now - lastDrawNs) / 1_000_000_000f).coerceIn(0f, 0.12f)
                    phase = (phase + dt * 4.8f) % (2f * PI.toFloat() * 12f)
                    lastDrawNs = now
                }
            }
        }
    }

    val colStep = dotSize + dotSpacing
    val rowStep = dotSize + (dotSpacing * 0.85f)
    val width = colStep * columns - dotSpacing
    val height = rowStep * rows - (dotSpacing * 0.85f)

    Canvas(modifier = modifier.size(width = width, height = height)) {
        val dotPx = dotSize.toPx()
        val radius = dotPx * 0.45f
        val colAdvance = colStep.toPx()
        val rowAdvance = rowStep.toPx()
        val currentPhase = phase
        val currentEnv = envelope
        val midCol = (columns - 1) / 2f

        for (c in 0 until columns) {
            val normDist = abs(c - midCol) / maxOf(1f, midCol)
            val centerBias = 0.62f + 0.38f * exp((-normDist * normDist * 1.4f).toDouble()).toFloat()

            val normalizedEnergy = if (useLiveFft) {
                val bandIdx = ((c * spectrumBands.size) / columns).coerceIn(0, spectrumBands.lastIndex)
                spectrumBands[bandIdx].coerceIn(0f, 1f)
            } else {
                val h1 = sin(currentPhase * 1.15f + c * 0.92f)
                val h2 = cos(currentPhase * 1.85f - c * 1.41f)
                val h3 = sin(currentPhase * 2.95f + c * 0.53f)
                ((0.50f * h1 + 0.32f * h2 + 0.18f * h3) * 0.5f + 0.5f).coerceIn(0f, 1f)
            }

            val bias = if (useLiveFft) 1f else centerBias
            // When paused (envelope -> 0), smoothly settle to bottom row baseline
            val continuousHeight = 0.85f + currentEnv * (0.35f + normalizedEnergy * (rows - 1.15f) * bias)
            val peakRow = continuousHeight.toInt().coerceIn(0, rows - 1)

            for (r in 0 until rows) {
                val rowFromBottom = rows - 1 - r
                val fillFraction = (continuousHeight - rowFromBottom).coerceIn(0f, 1f)
                val cx = c * colAdvance + dotPx / 2f
                val cy = r * rowAdvance + dotPx / 2f

                if (fillFraction <= 0.04f) {
                    drawCircle(
                        color = HairlineBorder.copy(alpha = 0.24f),
                        radius = radius * 0.85f,
                        center = Offset(cx, cy)
                    )
                } else if (useRedAccent && rowFromBottom == peakRow && currentEnv > 0.25f) {
                    drawCircle(
                        color = peakColor.copy(alpha = 0.30f * currentEnv),
                        radius = radius * 1.55f,
                        center = Offset(cx, cy)
                    )
                    drawCircle(
                        color = peakColor.copy(alpha = (0.45f + 0.55f * fillFraction).coerceIn(0f, 1f)),
                        radius = radius * 1.04f,
                        center = Offset(cx, cy)
                    )
                } else {
                    val alpha = (0.28f + 0.72f * fillFraction).coerceIn(0f, 1f)
                    drawCircle(
                        color = activeColor.copy(alpha = alpha),
                        radius = radius,
                        center = Offset(cx, cy)
                    )
                }
            }
        }
    }
}

/**
 * Pulsing attention dot-ring indicator that pauses cleanly when [animated] is false.
 */
@Composable
fun GlyphPulseIndicator(
    modifier: Modifier = Modifier,
    color: Color = NothingRed,
    size: Dp = 14.dp,
    animated: Boolean = true
) {
    val pulse = if (animated) {
        val transition = rememberInfiniteTransition(label = "glyphPulse")
        val value by transition.animateFloat(
            initialValue = 0.35f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 800),
                repeatMode = RepeatMode.Reverse
            ),
            label = "pulseAlpha"
        )
        value
    } else {
        0.8f
    }

    Canvas(modifier = modifier.size(size)) {
        val maxR = this.size.minDimension / 2f
        drawCircle(
            color = color.copy(alpha = 0.28f * pulse),
            radius = maxR * (0.65f + 0.35f * pulse)
        )
        drawCircle(
            color = color,
            radius = maxR * 0.42f
        )
    }
}

/**
 * Segmented dot-matrix battery bar for charging events.
 */
@Composable
fun DotMatrixBatteryMeter(
    percent: Int,
    isCharging: Boolean,
    modifier: Modifier = Modifier,
    animated: Boolean = true,
    segments: Int = 10
) {
    val clamped = percent.coerceIn(0, 100)
    val litSegments = ((clamped / 100f) * segments).toInt().coerceIn(0, segments)
    val pulse = if (isCharging && animated) {
        val transition = rememberInfiniteTransition(label = "chargePulse")
        val value by transition.animateFloat(
            initialValue = 0.4f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 650),
                repeatMode = RepeatMode.Reverse
            ),
            label = "chargeAlpha"
        )
        value
    } else {
        1f
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(10.dp)
    ) {
        val dotRadius = 3.2.dp.toPx()
        val spacing = if (segments > 1) (size.width - dotRadius * 2f) / (segments - 1) else 0f
        for (i in 0 until segments) {
            val isLit = i < litSegments
            val isHead = isCharging && i == litSegments.coerceAtMost(segments - 1)
            val color = when {
                isHead -> NothingRed.copy(alpha = pulse)
                isLit && clamped <= 20 -> NothingRed
                isLit -> NothingWhite
                else -> HairlineBorder
            }
            drawCircle(
                color = color,
                radius = dotRadius,
                center = Offset(x = dotRadius + i * spacing, y = size.height / 2f)
            )
        }
    }
}

@Composable
fun NothingDotDivider(
    modifier: Modifier = Modifier,
    color: Color = HairlineBorder
) {
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(4.dp)
    ) {
        val r = 1.dp.toPx()
        val step = 6.dp.toPx()
        var x = r
        while (x < size.width) {
            drawCircle(color = color, radius = r, center = Offset(x, size.height / 2f))
            x += step
        }
    }
}

@Composable
fun NothingCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = VoidSurface,
        border = BorderStroke(1.dp, HairlineBorderActive)
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            content = content
        )
    }
}

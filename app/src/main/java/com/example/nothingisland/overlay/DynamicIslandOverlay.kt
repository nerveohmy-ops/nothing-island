package com.example.nothingisland.overlay

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.nothingisland.model.IslandContent
import com.example.nothingisland.model.IslandExpansion
import com.example.nothingisland.model.IslandSettings
import com.example.nothingisland.model.IslandStyle
import com.example.nothingisland.model.IslandSwipeAction
import com.example.nothingisland.model.IslandUiState
import com.example.nothingisland.ui.components.DotMatrixBatteryMeter
import com.example.nothingisland.ui.components.DotMatrixEqualizer
import com.example.nothingisland.ui.components.DotMatrixText
import com.example.nothingisland.ui.components.GlyphPulseIndicator
import com.example.nothingisland.ui.theme.HairlineBorder
import com.example.nothingisland.ui.theme.HairlineBorderActive
import com.example.nothingisland.ui.theme.NothingAmber
import com.example.nothingisland.ui.theme.NothingGreen
import com.example.nothingisland.ui.theme.NothingMonoFontFamily
import com.example.nothingisland.ui.theme.NothingRed
import com.example.nothingisland.ui.theme.NothingWhite
import com.example.nothingisland.ui.theme.PureBlack
import com.example.nothingisland.ui.theme.TechnicalGray
import com.example.nothingisland.ui.theme.TechnicalGrayLight
import com.example.nothingisland.ui.theme.VoidElevated
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

object IslandDimensions {
    fun measureTargetDp(
        settings: IslandSettings,
        content: IslandContent,
        expansion: IslandExpansion
    ): Pair<Float, Float> {
        val scale = settings.scale.coerceIn(0.85f, 1.25f)
        if (!settings.enabled || (content is IslandContent.Idle && !settings.showWhenIdle)) {
            return 1f to 1f
        }
        if (content is IslandContent.Idle) {
            return (settings.idleWidthDp * scale) to (settings.idleHeightDp * scale)
        }
        if (expansion == IslandExpansion.COMPACT) {
            val extraGap = (settings.cutoutGapDp - 42f).coerceAtLeast(0f)
            val baseW = when (content) {
                is IslandContent.NotificationAlert -> 230f
                is IslandContent.DownloadProgress -> 230f
                is IslandContent.BluetoothEvent -> 230f
                is IslandContent.PrivacyEvent -> 230f
                else -> 228f
            } + extraGap
            val baseH = maxOf(settings.idleHeightDp, 34f)
            return (baseW * scale) to (baseH * scale)
        }

        val expandedW = when (content) {
            is IslandContent.QuickGlance -> (348f * scale).coerceAtMost(384f)
            else -> (340f * scale).coerceAtMost(384f)
        }
        val expandedH = when (content) {
            is IslandContent.MediaPlayback -> 182f
            is IslandContent.NotificationAlert -> when {
                content.otpCode != null -> 192f
                content.hasQuickReply && content.actions.isNotEmpty() -> 216f
                content.hasQuickReply -> 190f
                content.actions.isNotEmpty() && content.text.isNotBlank() -> 192f
                content.actions.isNotEmpty() || content.text.isNotBlank() -> 160f
                else -> 132f
            }
            is IslandContent.DownloadProgress -> 154f
            is IslandContent.NavigationEvent -> 144f
            is IslandContent.PrivacyEvent -> 130f
            is IslandContent.ActiveCall -> 134f
            is IslandContent.TimerEvent -> 134f
            is IslandContent.PinnedNote -> 138f
            is IslandContent.QuickGlance -> 266f
            is IslandContent.VolumeEvent -> 96f
            is IslandContent.CriticalAlert -> if (content.message.isNotBlank()) 124f else 102f
            is IslandContent.ChargingEvent -> 132f
            is IslandContent.BluetoothEvent -> 100f
            is IslandContent.RingerEvent -> 92f
            IslandContent.Idle -> settings.idleHeightDp
        }
        return expandedW to expandedH
    }

    fun measureWindowDp(
        settings: IslandSettings,
        content: IslandContent,
        expansion: IslandExpansion
    ): Pair<Float, Float> {
        val scale = settings.scale.coerceIn(0.85f, 1.25f)
        val extraGap = (settings.cutoutGapDp - 42f).coerceAtLeast(0f)
        val fixedActiveW = ((382f + extraGap * 2f) * scale).coerceAtMost(420f)
        if (!settings.enabled || (content is IslandContent.Idle && !settings.showWhenIdle)) {
            return fixedActiveW to (settings.idleHeightDp * scale + 18f)
        }
        val (_, targetH) = measureTargetDp(settings, content, expansion)
        return fixedActiveW to (targetH + 18f)
    }

    fun layoutSignature(content: IslandContent): String = when (content) {
        IslandContent.Idle -> "idle"
        is IslandContent.CriticalAlert -> "critical:${content.message.isNotBlank()}"
        is IslandContent.PrivacyEvent -> "privacy:${content.micActive}"
        is IslandContent.ActiveCall -> "call"
        is IslandContent.TimerEvent -> "timer"
        is IslandContent.NavigationEvent -> "nav"
        is IslandContent.NotificationAlert -> "notif:${content.otpCode != null}:${content.hasQuickReply}:${content.text.isNotBlank()}:${content.actions.size}"
        is IslandContent.DownloadProgress -> "dl"
        is IslandContent.MediaPlayback -> "media"
        is IslandContent.ChargingEvent -> "charge"
        is IslandContent.BluetoothEvent -> "bt"
        is IslandContent.RingerEvent -> "ringer"
        is IslandContent.VolumeEvent -> "volume"
        is IslandContent.PinnedNote -> "note"
        is IslandContent.QuickGlance -> "quick:${content.canWriteBrightness}:${content.pinnedNote != null}"
    }
}

private fun contentTypeKey(content: IslandContent): String = when (content) {
    IslandContent.Idle -> "idle"
    is IslandContent.CriticalAlert -> "critical:${content.key}"
    is IslandContent.PrivacyEvent -> "privacy:${content.key}"
    is IslandContent.ActiveCall -> "call:${content.key}"
    is IslandContent.TimerEvent -> "timer:${content.key}"
    is IslandContent.NavigationEvent -> "nav:${content.key}"
    is IslandContent.NotificationAlert -> "notif:${content.key}"
    is IslandContent.DownloadProgress -> "dl:${content.key}"
    is IslandContent.MediaPlayback -> "media:${content.packageName}"
    is IslandContent.ChargingEvent -> "charging"
    is IslandContent.BluetoothEvent -> "bt:${content.deviceName}"
    is IslandContent.RingerEvent -> "ringer"
    is IslandContent.VolumeEvent -> "volume"
    is IslandContent.PinnedNote -> "note"
    is IslandContent.QuickGlance -> "quick"
}

private class IslandTransitionSlot(
    val typeKey: String,
    val expansion: IslandExpansion
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is IslandTransitionSlot) return false
        return typeKey == other.typeKey && expansion == other.expansion
    }

    override fun hashCode(): Int = 31 * typeKey.hashCode() + expansion.hashCode()
}

@Composable
fun DynamicIslandOverlay(
    uiState: IslandUiState,
    settings: IslandSettings,
    onToggleExpand: () -> Unit,
    onCollapseOrDismiss: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSeek: (Float) -> Unit,
    onTimerPauseResume: () -> Unit,
    onTimerReset: () -> Unit,
    onOpenApp: () -> Unit,
    onFocusSecondaryMedia: () -> Unit = {},
    onToggleTorch: () -> Unit = {},
    onCycleSound: () -> Unit = {},
    onStartQuickTimer: () -> Unit = {},
    onStartPomodoro: () -> Unit = {},
    onStartQuickStopwatch: () -> Unit = {},
    onLongPressQuickHub: () -> Unit = {},
    onCycleNotification: (Int) -> Unit = {},
    onTriggerNotificationAction: (Int) -> Unit = {},
    onSendQuickReply: (String) -> Unit = {},
    onCopyOtp: (String, String) -> Unit = { _, _ -> },
    onChangeMediaVolume: (Int) -> Unit = {},
    onChangeBrightness: (Int) -> Unit = {},
    onRequestWriteSettings: () -> Unit = {},
    onPinNote: (String?) -> Unit = {},
    onOpenNoteEditor: () -> Unit = {},
    onToggleTouchGuard: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    if (!settings.enabled) return
    val isIdleHidden = uiState.content is IslandContent.Idle && !settings.showWhenIdle
    if (isIdleHidden) return

    val haptic = LocalHapticFeedback.current
    val scale = settings.scale.coerceIn(0.85f, 1.25f)
    val animatedActive = uiState.isScreenInteractive
    val lowPowerMode = settings.ecoMode || uiState.isPowerSaveActive
    val isExpanded = uiState.expansion == IslandExpansion.EXPANDED
    val isTouchGuarded = uiState.isTouchGuardActive && !isExpanded
    val isFrosted = settings.islandStyle == IslandStyle.FROSTED_GLASS || isTouchGuarded

    val baseAccentColor = if (settings.useRedAccent) NothingRed else NothingWhite
    val mediaAccentColor = when (val c = uiState.content) {
        is IslandContent.MediaPlayback -> if (c.albumAccentArgb != null && (settings.dynamicAlbumTint || settings.musicContourGlow)) {
            Color(c.albumAccentArgb)
        } else {
            baseAccentColor
        }
        is IslandContent.DownloadProgress -> if (c.isCompleted) NothingGreen else baseAccentColor
        else -> baseAccentColor
    }

    val (targetWFloat, targetHFloat) = IslandDimensions.measureTargetDp(
        settings = settings,
        content = uiState.content,
        expansion = uiState.expansion
    )

    val widthSpring = spring<Dp>(dampingRatio = 0.86f, stiffness = 520f)
    val heightSpring = spring<Dp>(dampingRatio = 0.78f, stiffness = 480f)

    val animatedWidth by animateDpAsState(targetValue = targetWFloat.dp, animationSpec = widthSpring, label = "islandWidth")
    val animatedHeight by animateDpAsState(targetValue = targetHFloat.dp, animationSpec = heightSpring, label = "islandHeight")
    val animatedCorner by animateDpAsState(
        targetValue = if (isExpanded) 26.dp else settings.cornerRadiusDp.dp,
        animationSpec = widthSpring,
        label = "islandCorner"
    )

    val currentTypeKey = contentTypeKey(uiState.content)
    val slotCache = remember { HashMap<String, IslandContent>() }
    slotCache[currentTypeKey] = uiState.content
    val transitionSlot = remember(currentTypeKey, uiState.expansion) {
        IslandTransitionSlot(typeKey = currentTypeKey, expansion = uiState.expansion)
    }

    val isMediaSpinning = animatedActive && (
        (uiState.content as? IslandContent.MediaPlayback)?.isPlaying == true ||
            uiState.secondaryMedia?.isPlaying == true
        )
    val sharedDiscAngle = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(isMediaSpinning, lowPowerMode) {
        if (!isMediaSpinning) return@LaunchedEffect
        val minFrameNs = if (lowPowerMode) 36_000_000L else 18_000_000L
        var lastDrawNs = 0L
        while (true) {
            withFrameNanos { now ->
                if (lastDrawNs == 0L) {
                    lastDrawNs = now
                } else if (now - lastDrawNs >= minFrameNs) {
                    val dtSec = ((now - lastDrawNs) / 1_000_000_000f).coerceIn(0f, 0.15f)
                    sharedDiscAngle.floatValue = (sharedDiscAngle.floatValue + dtSec * 36f) % 360f
                    lastDrawNs = now
                }
            }
        }
    }
    val discAngleProvider = remember { { sharedDiscAngle.floatValue } }

    var guardBlockedFlash by remember { mutableStateOf(false) }
    LaunchedEffect(guardBlockedFlash) {
        if (guardBlockedFlash) {
            delay(420L)
            guardBlockedFlash = false
        }
    }

    val isBeatGlowActive = animatedActive &&
        settings.musicContourGlow &&
        uiState.content is IslandContent.MediaPlayback &&
        uiState.content.isPlaying
    val beatIntensity by animateFloatAsState(
        targetValue = if (isBeatGlowActive) 1f else 0f,
        animationSpec = tween(durationMillis = 360),
        label = "beatIntensity"
    )
    val beatPhase = remember { mutableFloatStateOf(0f) }
    val runBeatLoop = animatedActive && settings.musicContourGlow && (isBeatGlowActive || beatIntensity > 0.01f)
    LaunchedEffect(runBeatLoop, lowPowerMode) {
        if (!runBeatLoop) return@LaunchedEffect
        val minFrameNs = if (lowPowerMode) 36_000_000L else 18_000_000L
        var lastDrawNs = 0L
        while (true) {
            withFrameNanos { now ->
                if (lastDrawNs == 0L) {
                    lastDrawNs = now
                } else if (now - lastDrawNs >= minFrameNs) {
                    val dtSec = ((now - lastDrawNs) / 1_000_000_000f).coerceIn(0f, 0.15f)
                    beatPhase.floatValue = (beatPhase.floatValue + dtSec * 3.1f) % (2f * PI.toFloat() * 12f)
                    lastDrawNs = now
                }
            }
        }
    }

    val rawRimProgress = when (val c = uiState.content) {
        is IslandContent.MediaPlayback -> if (c.durationMs > 0L) (c.positionMs.toFloat() / c.durationMs.toFloat()).coerceIn(0f, 1f) else null
        is IslandContent.TimerEvent -> if (!c.isStopwatch && c.totalMs > 0L) (c.remainingMs.toFloat() / c.totalMs.toFloat()).coerceIn(0f, 1f) else null
        is IslandContent.ChargingEvent -> (c.percent / 100f).coerceIn(0f, 1f)
        is IslandContent.DownloadProgress -> when {
            c.isCompleted -> 1f
            !c.isIndeterminate && c.max > 0 -> (c.progress.toFloat() / c.max.toFloat()).coerceIn(0.02f, 1f)
            else -> null
        }
        else -> null
    }
    val animatedRimProgress by animateFloatAsState(
        targetValue = rawRimProgress ?: 0f,
        animationSpec = tween(durationMillis = 260),
        label = "rimProgress"
    )
    val showRimProgress = settings.rimProgressEnabled && rawRimProgress != null && uiState.expansion == IslandExpansion.COMPACT
    val rimColor = when (val c = uiState.content) {
        is IslandContent.ChargingEvent -> NothingGreen
        is IslandContent.DownloadProgress -> if (c.isCompleted) NothingGreen else mediaAccentColor
        is IslandContent.MediaPlayback -> mediaAccentColor
        else -> baseAccentColor
    }
    val rimFullPath = remember { Path() }
    val rimSegPath = remember { Path() }
    val rimMeasure = remember { PathMeasure() }

    var rawSwipeX by remember { mutableFloatStateOf(0f) }
    var isSwipingX by remember { mutableStateOf(false) }
    val animatedSwipeX by animateFloatAsState(
        targetValue = rawSwipeX,
        animationSpec = if (isSwipingX) snap() else spring(dampingRatio = 0.68f, stiffness = 520f),
        label = "islandSwipeX"
    )

    val borderStroke = when {
        guardBlockedFlash -> BorderStroke(1.3.dp, NothingRed.copy(alpha = 0.9f))
        uiState.content is IslandContent.CriticalAlert && settings.useRedAccent ->
            BorderStroke(1.dp, NothingRed.copy(alpha = 0.85f))
        uiState.content is IslandContent.PrivacyEvent && settings.useRedAccent ->
            BorderStroke(1.dp, NothingRed.copy(alpha = 0.85f))
        isFrosted -> BorderStroke(
            width = 1.dp,
            brush = Brush.verticalGradient(
                listOf(
                    Color.White.copy(alpha = if (isTouchGuarded) 0.36f else 0.44f),
                    Color.White.copy(alpha = 0.14f),
                    Color.White.copy(alpha = 0.07f)
                )
            )
        )
        isExpanded -> BorderStroke(1.dp, HairlineBorderActive)
        else -> BorderStroke(1.dp, HairlineBorder)
    }

    val glassAlpha = when {
        isTouchGuarded -> 0.54f
        else -> 1f
    }

    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.TopCenter
    ) {
        if (beatIntensity > 0.01f && !isTouchGuarded) {
            AudioContourWaveHalo(
                width = animatedWidth,
                height = animatedHeight,
                corner = animatedCorner,
                accentColor = mediaAccentColor,
                intensity = beatIntensity,
                phaseProvider = { beatPhase.floatValue },
                bassLevel = if (uiState.isLiveAudioFft) uiState.bassLevel else null,
                swipeOffsetX = animatedSwipeX,
                isExpanded = isExpanded,
                lowPower = lowPowerMode,
                modifier = Modifier.align(Alignment.TopCenter)
            )
        }

        val shape = RoundedCornerShape(animatedCorner)
        Surface(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .graphicsLayer {
                    translationX = animatedSwipeX
                    alpha = glassAlpha
                }
                .size(width = animatedWidth, height = animatedHeight)
                .clip(shape)
                .drawWithContent {
                    drawContent()

                    val cornerPx = animatedCorner.toPx().coerceAtMost(size.minDimension / 2f)

                    // Top specular liquid-glass highlight inside clipped capsule
                    if (isFrosted) {
                        val sheenStroke = 1.1.dp.toPx()
                        drawRoundRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = if (isExpanded) 0.24f else 0.20f),
                                    Color.Transparent
                                ),
                                startY = 0f,
                                endY = size.height * 0.36f
                            ),
                            topLeft = Offset(sheenStroke * 0.5f, sheenStroke * 0.5f),
                            size = Size(
                                (size.width - sheenStroke).coerceAtLeast(1f),
                                (size.height - sheenStroke).coerceAtLeast(1f)
                            ),
                            cornerRadius = CornerRadius(cornerPx, cornerPx),
                            style = Stroke(width = sheenStroke)
                        )
                    }

                    if (showRimProgress) {
                        val strokeW = 1.7.dp.toPx()
                        val inset = strokeW * 0.65f
                        val innerCorner = (cornerPx - inset).coerceAtLeast(1f)
                        rimFullPath.reset()
                        rimFullPath.addRoundRect(
                            RoundRect(
                                left = inset,
                                top = inset,
                                right = (size.width - inset).coerceAtLeast(inset + 1f),
                                bottom = (size.height - inset).coerceAtLeast(inset + 1f),
                                cornerRadius = CornerRadius(innerCorner, innerCorner)
                            )
                        )
                        rimMeasure.setPath(rimFullPath, false)
                        val totalLen = rimMeasure.length
                        if (totalLen > 0f && animatedRimProgress > 0.01f) {
                            rimSegPath.reset()
                            rimMeasure.getSegment(0f, totalLen * animatedRimProgress, rimSegPath, true)
                            drawPath(
                                path = rimSegPath,
                                color = rimColor.copy(alpha = 0.94f),
                                style = Stroke(width = strokeW, cap = StrokeCap.Round)
                            )
                        }
                    }
                }
                .pointerInput(currentTypeKey, uiState.expansion, isTouchGuarded, settings.swipeUpAction) {
                    if (isTouchGuarded || settings.swipeUpAction == IslandSwipeAction.DISABLED) return@pointerInput
                    var totalDrag = 0f
                    detectVerticalDragGestures(
                        onDragStart = { totalDrag = 0f },
                        onVerticalDrag = { _, dragAmount -> totalDrag += dragAmount },
                        onDragEnd = {
                            if (totalDrag < -24f) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                when (settings.swipeUpAction) {
                                    IslandSwipeAction.QUICK_HUB -> onLongPressQuickHub()
                                    IslandSwipeAction.EXPAND_COLLAPSE -> if (uiState.expansion == IslandExpansion.EXPANDED) onToggleExpand()
                                    IslandSwipeAction.DISMISS_OR_SKIP -> onCollapseOrDismiss()
                                    IslandSwipeAction.DISABLED -> Unit
                                }
                            } else if (totalDrag > 28f && uiState.expansion == IslandExpansion.COMPACT) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onToggleExpand()
                            }
                        }
                    )
                }
                .pointerInput(currentTypeKey, uiState.expansion, isTouchGuarded, settings.swipeHorizontalAction) {
                    if (isTouchGuarded || uiState.expansion != IslandExpansion.COMPACT || settings.swipeHorizontalAction == IslandSwipeAction.DISABLED) {
                        return@pointerInput
                    }
                    var dragX = 0f
                    detectHorizontalDragGestures(
                        onDragStart = {
                            dragX = 0f
                            isSwipingX = true
                        },
                        onDragCancel = {
                            isSwipingX = false
                            rawSwipeX = 0f
                        },
                        onHorizontalDrag = { change, deltaX ->
                            change.consume()
                            dragX += deltaX
                            rawSwipeX = (dragX * 0.42f).coerceIn(-44f, 44f)
                        },
                        onDragEnd = {
                            isSwipingX = false
                            rawSwipeX = 0f
                            when (settings.swipeHorizontalAction) {
                                IslandSwipeAction.QUICK_HUB -> if (kotlin.math.abs(dragX) > 72f) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onLongPressQuickHub()
                                }
                                IslandSwipeAction.EXPAND_COLLAPSE -> if (kotlin.math.abs(dragX) > 72f) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onToggleExpand()
                                }
                                IslandSwipeAction.DISMISS_OR_SKIP -> {
                                    if (uiState.content is IslandContent.MediaPlayback) {
                                        if (dragX < -64f) {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onNext()
                                        } else if (dragX > 64f) {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onPrevious()
                                        }
                                    } else if (kotlin.math.abs(dragX) > 96f) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onCollapseOrDismiss()
                                    }
                                }
                                IslandSwipeAction.DISABLED -> Unit
                            }
                        }
                    )
                }
                .pointerInput(currentTypeKey, uiState.expansion, isTouchGuarded) {
                    detectTapGestures(
                        onTap = {
                            if (isTouchGuarded) {
                                guardBlockedFlash = true
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            } else {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onToggleExpand()
                            }
                        },
                        onLongPress = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            if (isTouchGuarded) {
                                onToggleTouchGuard()
                            }
                            onLongPressQuickHub()
                        }
                    )
                },
            shape = shape,
            color = if (isFrosted) Color.Transparent else PureBlack,
            border = borderStroke,
            shadowElevation = 0.dp
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (isFrosted) {
                            Modifier.background(
                                brush = Brush.verticalGradient(
                                    colors = if (isTouchGuarded) {
                                        listOf(Color(0xA6191D26), Color(0xBD0B0D12))
                                    } else if (isExpanded) {
                                        listOf(Color(0xDE161922), Color(0xEB080A0E))
                                    } else {
                                        listOf(Color(0xD414171F), Color(0xE207080B))
                                    }
                                )
                            )
                        } else {
                            Modifier.background(PureBlack)
                        }
                    )
            ) {
                // Soft internal RenderEffect blur substrate clipped strictly inside expanded card bounds
                if (isFrosted && isExpanded && !lowPowerMode) {
                    FrostedInternalAuraLayer(
                        accentColor = mediaAccentColor,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                AnimatedContent(
                    targetState = transitionSlot,
                    contentAlignment = Alignment.TopCenter,
                    transitionSpec = {
                        (fadeIn(
                            animationSpec = tween(160, delayMillis = 35, easing = FastOutSlowInEasing)
                        ) + scaleIn(
                            initialScale = 0.94f,
                            animationSpec = tween(160, delayMillis = 35, easing = FastOutSlowInEasing)
                        )) togetherWith fadeOut(animationSpec = tween(80)) using
                            SizeTransform(clip = false) { _, _ -> snap() }
                    },
                    label = "islandContent"
                ) { slot ->
                    val content = if (slot.typeKey == currentTypeKey) {
                        uiState.content
                    } else {
                        slotCache[slot.typeKey] ?: uiState.content
                    }
                    val expansion = slot.expansion
                    when {
                        content is IslandContent.Idle -> {
                            IdlePill(
                                accentColor = baseAccentColor,
                                touchGuardActive = isTouchGuarded,
                                guardFlash = guardBlockedFlash
                            )
                        }
                        expansion == IslandExpansion.COMPACT -> {
                            CompactPill(
                                content = content,
                                cutoutGapDp = (settings.cutoutGapDp * scale).dp,
                                animated = animatedActive,
                                lowPower = lowPowerMode,
                                useRedAccent = settings.useRedAccent,
                                dynamicAlbumTint = settings.dynamicAlbumTint,
                                spectrumBands = uiState.spectrumBands,
                                touchGuardActive = isTouchGuarded,
                                guardFlash = guardBlockedFlash,
                                discAngleProvider = discAngleProvider
                            )
                        }
                        else -> {
                            ExpandedCard(
                                content = content,
                                batteryPercent = uiState.batteryPercent,
                                isCharging = uiState.isCharging,
                                isTouchGuardActive = uiState.isTouchGuardActive,
                                isFrostedGlass = isFrosted,
                                cutoutGapDp = (settings.cutoutGapDp * scale).dp,
                                animated = animatedActive,
                                lowPower = lowPowerMode,
                                useRedAccent = settings.useRedAccent,
                                dynamicAlbumTint = settings.dynamicAlbumTint,
                                spectrumBands = uiState.spectrumBands,
                                discAngleProvider = discAngleProvider,
                                onPlayPause = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onPlayPause()
                                },
                                onNext = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onNext()
                                },
                                onPrevious = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onPrevious()
                                },
                                onSeek = onSeek,
                                onTimerPauseResume = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onTimerPauseResume()
                                },
                                onTimerReset = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onTimerReset()
                                },
                                onOpenApp = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onOpenApp()
                                },
                                onDismiss = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onCollapseOrDismiss()
                                },
                                onToggleTorch = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onToggleTorch()
                                },
                                onCycleSound = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onCycleSound()
                                },
                                onStartQuickTimer = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onStartQuickTimer()
                                },
                                onStartPomodoro = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onStartPomodoro()
                                },
                                onStartQuickStopwatch = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onStartQuickStopwatch()
                                },
                                onCycleNotification = { delta ->
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onCycleNotification(delta)
                                },
                                onTriggerNotificationAction = { idx ->
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onTriggerNotificationAction(idx)
                                },
                                onSendQuickReply = { reply ->
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSendQuickReply(reply)
                                },
                                onCopyOtp = { key, code ->
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onCopyOtp(key, code)
                                },
                                onChangeMediaVolume = onChangeMediaVolume,
                                onChangeBrightness = onChangeBrightness,
                                onRequestWriteSettings = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onRequestWriteSettings()
                                },
                                onPinNote = { note ->
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onPinNote(note)
                                },
                                onOpenNoteEditor = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onOpenNoteEditor()
                                },
                                onToggleTouchGuard = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onToggleTouchGuard()
                                }
                            )
                        }
                    }
                }
            }
        }

        // Dual-Activity Split Satellite Bubble when Media plays behind another active Compact event
        val secondaryMedia = uiState.secondaryMedia
        AnimatedVisibility(
            visible = secondaryMedia != null && uiState.expansion == IslandExpansion.COMPACT && !isTouchGuarded,
            enter = fadeIn(tween(150)) + scaleIn(
                initialScale = 0.6f,
                animationSpec = spring(dampingRatio = 0.78f, stiffness = 560f)
            ),
            exit = fadeOut(tween(90)) + scaleOut(targetScale = 0.6f, animationSpec = tween(90)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset(
                    x = (animatedWidth / 2f) + 23.dp,
                    y = ((animatedHeight - 34.dp) / 2f).coerceAtLeast(0.dp)
                )
        ) {
            if (secondaryMedia != null) {
                val satAccent = if (settings.dynamicAlbumTint && secondaryMedia.albumAccentArgb != null) {
                    Color(secondaryMedia.albumAccentArgb)
                } else {
                    mediaAccentColor
                }
                Surface(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onFocusSecondaryMedia()
                        },
                    shape = CircleShape,
                    color = if (isFrosted) Color(0xD412151D) else PureBlack,
                    border = BorderStroke(1.dp, if (isFrosted) Color.White.copy(alpha = 0.34f) else HairlineBorderActive),
                    shadowElevation = 0.dp
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        SpinningMediaDisc(
                            albumArt = secondaryMedia.albumArt,
                            angleProvider = discAngleProvider,
                            size = 24.dp,
                            accentColor = satAccent,
                            showCenterHole = true
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FrostedInternalAuraLayer(
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    Canvas(
        modifier = modifier.blur(26.dp)
    ) {
        drawCircle(
            color = accentColor.copy(alpha = 0.16f),
            radius = size.width * 0.28f,
            center = Offset(size.width * 0.18f, size.height * 0.22f)
        )
        drawCircle(
            color = Color.White.copy(alpha = 0.08f),
            radius = size.width * 0.34f,
            center = Offset(size.width * 0.82f, size.height * 0.15f)
        )
        drawCircle(
            color = accentColor.copy(alpha = 0.08f),
            radius = size.width * 0.24f,
            center = Offset(size.width * 0.72f, size.height * 0.88f)
        )
    }
}

@Composable
private fun IdlePill(
    accentColor: Color,
    touchGuardActive: Boolean = false,
    guardFlash: Boolean = false
) {
    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        if (touchGuardActive) {
            DotLockGlyph(
                color = if (guardFlash) NothingRed else Color.White.copy(alpha = 0.82f),
                modifier = Modifier.size(9.dp)
            )
        } else {
            Box(
                modifier = Modifier
                    .size(4.dp)
                    .clip(CircleShape)
                    .background(HairlineBorderActive)
            )
        }
        Box(
            modifier = Modifier
                .size(5.dp)
                .clip(CircleShape)
                .background(
                    if (guardFlash) NothingRed
                    else accentColor.copy(alpha = if (touchGuardActive) 0.65f else 0.85f)
                )
        )
    }
}

@Composable
private fun CompactPill(
    content: IslandContent,
    cutoutGapDp: Dp,
    animated: Boolean,
    lowPower: Boolean,
    useRedAccent: Boolean,
    dynamicAlbumTint: Boolean,
    spectrumBands: List<Float>,
    touchGuardActive: Boolean,
    guardFlash: Boolean,
    discAngleProvider: () -> Float
) {
    val accent = if (content is IslandContent.MediaPlayback && dynamicAlbumTint && content.albumAccentArgb != null) {
        Color(content.albumAccentArgb)
    } else if (content is IslandContent.DownloadProgress && content.isCompleted) {
        NothingGreen
    } else if (useRedAccent) {
        NothingRed
    } else {
        NothingWhite
    }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.CenterStart
        ) {
            when (content) {
                is IslandContent.CriticalAlert -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        GlyphPulseIndicator(size = 11.dp, color = accent, animated = animated)
                        DotMatrixText(
                            text = content.badge.take(5),
                            color = accent,
                            dotSize = 1.4.dp,
                            dotSpacing = 0.7.dp,
                            charSpacing = 2.dp
                        )
                    }
                }
                is IslandContent.ActiveCall -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        GlyphPulseIndicator(size = 11.dp, color = accent, animated = animated)
                        DotMatrixText(text = "CALL", dotSize = 1.4.dp, dotSpacing = 0.7.dp, charSpacing = 2.dp)
                    }
                }
                is IslandContent.TimerEvent -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        GlyphPulseIndicator(
                            size = 10.dp,
                            color = if (content.isRunning) accent else TechnicalGray,
                            animated = animated && content.isRunning
                        )
                        DotMatrixText(
                            text = if (content.isStopwatch) "SW" else if (content.label.startsWith("POMO")) "PM" else "TMR",
                            dotSize = 1.4.dp,
                            dotSpacing = 0.7.dp,
                            charSpacing = 2.dp
                        )
                    }
                }
                is IslandContent.NotificationAlert -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (content.appIcon != null) {
                            Image(
                                bitmap = content.appIcon.asImageBitmap(),
                                contentDescription = null,
                                modifier = Modifier
                                    .size(20.dp)
                                    .clip(CircleShape)
                            )
                        } else {
                            GlyphPulseIndicator(size = 11.dp, color = accent, animated = animated)
                        }
                        if (content.otpCode != null) {
                            DotMatrixText(
                                text = "OTP",
                                color = accent,
                                dotSize = 1.35.dp,
                                dotSpacing = 0.65.dp,
                                charSpacing = 1.7.dp
                            )
                        } else {
                            Text(
                                text = content.appName.uppercase(),
                                color = NothingWhite,
                                fontSize = 10.sp,
                                fontFamily = NothingMonoFontFamily,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                is IslandContent.DownloadProgress -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (content.appIcon != null) {
                            Image(
                                bitmap = content.appIcon.asImageBitmap(),
                                contentDescription = null,
                                modifier = Modifier
                                    .size(18.dp)
                                    .clip(CircleShape)
                            )
                        } else {
                            GlyphPulseIndicator(
                                size = 10.dp,
                                color = if (content.isCompleted) NothingGreen else accent,
                                animated = animated && !content.isCompleted
                            )
                        }
                        DotMatrixText(
                            text = if (content.isCompleted) "DONE" else "DL",
                            color = if (content.isCompleted) NothingGreen else NothingWhite,
                            dotSize = 1.35.dp,
                            dotSpacing = 0.65.dp,
                            charSpacing = 1.6.dp
                        )
                    }
                }
                is IslandContent.MediaPlayback -> {
                    SpinningMediaDisc(
                        albumArt = content.albumArt,
                        angleProvider = discAngleProvider,
                        size = 22.dp,
                        accentColor = accent,
                        showCenterHole = true
                    )
                }
                is IslandContent.ChargingEvent -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(if (content.isCharging) NothingGreen else accent)
                        )
                        DotMatrixText(
                            text = if (content.isFastCharging) "FAST" else "CHG",
                            dotSize = 1.4.dp,
                            dotSpacing = 0.7.dp,
                            charSpacing = 2.dp
                        )
                    }
                }
                is IslandContent.BluetoothEvent -> {
                    DotMatrixText(
                        text = "BT",
                        color = if (content.isConnected) NothingWhite else TechnicalGray,
                        dotSize = 1.5.dp,
                        dotSpacing = 0.8.dp,
                        charSpacing = 2.dp
                    )
                }
                is IslandContent.RingerEvent -> {
                    DotMatrixText(
                        text = "SND",
                        dotSize = 1.4.dp,
                        dotSpacing = 0.7.dp,
                        charSpacing = 2.dp
                    )
                }
                is IslandContent.VolumeEvent -> {
                    DotMatrixText(
                        text = "VOL",
                        color = if (content.isMuted) accent else NothingWhite,
                        dotSize = 1.4.dp,
                        dotSpacing = 0.7.dp,
                        charSpacing = 2.dp
                    )
                }
                is IslandContent.NavigationEvent -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        DotMatrixText(
                            text = ">",
                            color = accent,
                            dotSize = 1.4.dp,
                            dotSpacing = 0.7.dp,
                            charSpacing = 1.dp
                        )
                        DotMatrixText(
                            text = "NAV",
                            dotSize = 1.4.dp,
                            dotSpacing = 0.7.dp,
                            charSpacing = 1.8.dp
                        )
                    }
                }
                is IslandContent.PrivacyEvent -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        GlyphPulseIndicator(size = 9.dp, color = NothingRed, animated = animated)
                        DotMatrixText(
                            text = "REC",
                            color = NothingRed,
                            dotSize = 1.25.dp,
                            dotSpacing = 0.55.dp,
                            charSpacing = 1.4.dp
                        )
                        if (content.micActive && content.micStartTimeMs != null) {
                            CallElapsedDotTimer(
                                startTimeMs = content.micStartTimeMs,
                                screenInteractive = animated,
                                dotSize = 1.15.dp,
                                color = NothingWhite
                            )
                        }
                    }
                }
                is IslandContent.PinnedNote -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(accent)
                        )
                        DotMatrixText(
                            text = "PIN",
                            color = accent,
                            dotSize = 1.35.dp,
                            dotSpacing = 0.65.dp,
                            charSpacing = 1.8.dp
                        )
                    }
                }
                is IslandContent.QuickGlance,
                IslandContent.Idle -> Unit
            }
        }

        Spacer(modifier = Modifier.width(cutoutGapDp))

        Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.CenterEnd
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                when (content) {
                    is IslandContent.CriticalAlert -> {
                        Text(
                            text = content.title,
                            color = NothingWhite,
                            fontSize = 10.sp,
                            fontFamily = NothingMonoFontFamily,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                    }
                    is IslandContent.ActiveCall -> {
                        CallElapsedDotTimer(
                            startTimeMs = content.startTimeMs,
                            screenInteractive = animated
                        )
                    }
                    is IslandContent.TimerEvent -> {
                        TimerCountdownDotText(
                            remainingMs = content.remainingMs,
                            color = if (content.remainingMs <= 10_000L && useRedAccent) NothingRed else NothingWhite,
                            dotSize = 1.4.dp
                        )
                    }
                    is IslandContent.NotificationAlert -> {
                        if (content.otpCode != null) {
                            DotMatrixText(
                                text = content.otpCode.take(8),
                                color = NothingWhite,
                                dotSize = 1.3.dp,
                                dotSpacing = 0.6.dp,
                                charSpacing = 1.5.dp
                            )
                        } else {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = content.title,
                                    color = TechnicalGrayLight,
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.SansSerif,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                if (content.stackCount > 1) {
                                    DotMatrixText(
                                        text = "+${content.stackCount - 1}",
                                        color = accent,
                                        dotSize = 1.15.dp,
                                        dotSpacing = 0.55.dp,
                                        charSpacing = 1.3.dp
                                    )
                                }
                            }
                        }
                    }
                    is IslandContent.DownloadProgress -> {
                        val rightText = when {
                            content.isCompleted -> "100%"
                            content.isIndeterminate -> "SYNC"
                            else -> "${((content.progress * 100f) / content.max.coerceAtLeast(1)).roundToInt().coerceIn(0, 100)}%"
                        }
                        DotMatrixText(
                            text = rightText,
                            color = if (content.isCompleted) NothingGreen else NothingWhite,
                            dotSize = 1.35.dp,
                            dotSpacing = 0.65.dp,
                            charSpacing = 1.6.dp
                        )
                    }
                    is IslandContent.MediaPlayback -> {
                        DotMatrixEqualizer(
                            isPlaying = content.isPlaying,
                            animated = animated,
                            useRedAccent = useRedAccent || (dynamicAlbumTint && content.albumAccentArgb != null),
                            lowPower = lowPower,
                            spectrumBands = spectrumBands,
                            peakColor = accent,
                            columns = 8,
                            rows = 6,
                            dotSize = 1.55.dp,
                            dotSpacing = 0.85.dp
                        )
                    }
                    is IslandContent.ChargingEvent -> {
                        val wattsStr = content.watts?.takeIf { it >= 1f }?.let { "~${it.roundToInt()}W" }
                        if (wattsStr != null) {
                            Text(
                                text = wattsStr,
                                color = NothingGreen,
                                fontSize = 10.sp,
                                fontFamily = NothingMonoFontFamily,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        DotMatrixText(
                            text = "${content.percent}%",
                            color = if (content.percent <= 20) NothingRed else NothingWhite,
                            dotSize = 1.35.dp,
                            dotSpacing = 0.65.dp,
                            charSpacing = 1.7.dp
                        )
                    }
                    is IslandContent.BluetoothEvent -> {
                        val rightLabel = when {
                            content.batteryPercent != null && content.isConnected -> "${content.batteryPercent}%"
                            content.isConnected -> "ON"
                            else -> "OFF"
                        }
                        DotMatrixText(
                            text = rightLabel,
                            color = if (content.isConnected) accent else TechnicalGray,
                            dotSize = 1.4.dp,
                            dotSpacing = 0.7.dp,
                            charSpacing = 2.dp
                        )
                    }
                    is IslandContent.RingerEvent -> {
                        DotMatrixText(
                            text = content.modeLabel.take(6),
                            color = if (content.modeLabel == "SILENT" || content.modeLabel == "DND") accent else NothingWhite,
                            dotSize = 1.35.dp,
                            dotSpacing = 0.65.dp,
                            charSpacing = 1.7.dp
                        )
                    }
                    is IslandContent.VolumeEvent -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            CompactDotMeter(
                                percent = if (content.isMuted) 0 else content.levelPercent,
                                accentColor = accent,
                                dots = 5
                            )
                            DotMatrixText(
                                text = if (content.isMuted) "MUTE" else "${content.levelPercent}%",
                                color = if (content.isMuted) accent else NothingWhite,
                                dotSize = 1.35.dp,
                                dotSpacing = 0.65.dp,
                                charSpacing = 1.8.dp
                            )
                        }
                    }
                    is IslandContent.NavigationEvent -> {
                        DotMatrixText(
                            text = content.distance,
                            color = NothingWhite,
                            dotSize = 1.4.dp,
                            dotSpacing = 0.7.dp,
                            charSpacing = 1.8.dp
                        )
                    }
                    is IslandContent.PrivacyEvent -> {
                        val rightBadge = when {
                            content.micActive && content.cameraActive -> "MIC+CAM"
                            content.cameraActive -> "CAM"
                            else -> "MIC"
                        }
                        DotMatrixText(
                            text = rightBadge,
                            color = NothingRed,
                            dotSize = 1.25.dp,
                            dotSpacing = 0.6.dp,
                            charSpacing = 1.5.dp
                        )
                    }
                    is IslandContent.PinnedNote -> {
                        Text(
                            text = content.note,
                            color = NothingWhite,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.SansSerif,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                    }
                    is IslandContent.QuickGlance,
                    IslandContent.Idle -> Unit
                }

                if (touchGuardActive) {
                    DotLockGlyph(
                        color = if (guardFlash) NothingRed else Color.White.copy(alpha = 0.85f),
                        modifier = Modifier.size(9.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ExpandedCard(
    content: IslandContent,
    batteryPercent: Int,
    isCharging: Boolean,
    isTouchGuardActive: Boolean,
    isFrostedGlass: Boolean,
    cutoutGapDp: Dp,
    animated: Boolean,
    lowPower: Boolean,
    useRedAccent: Boolean,
    dynamicAlbumTint: Boolean,
    spectrumBands: List<Float>,
    discAngleProvider: () -> Float,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSeek: (Float) -> Unit,
    onTimerPauseResume: () -> Unit,
    onTimerReset: () -> Unit,
    onOpenApp: () -> Unit,
    onDismiss: () -> Unit,
    onToggleTorch: () -> Unit,
    onCycleSound: () -> Unit,
    onStartQuickTimer: () -> Unit,
    onStartPomodoro: () -> Unit,
    onStartQuickStopwatch: () -> Unit,
    onCycleNotification: (Int) -> Unit,
    onTriggerNotificationAction: (Int) -> Unit,
    onSendQuickReply: (String) -> Unit,
    onCopyOtp: (String, String) -> Unit,
    onChangeMediaVolume: (Int) -> Unit,
    onChangeBrightness: (Int) -> Unit,
    onRequestWriteSettings: () -> Unit,
    onPinNote: (String?) -> Unit,
    onOpenNoteEditor: () -> Unit,
    onToggleTouchGuard: () -> Unit
) {
    val accent = if (content is IslandContent.MediaPlayback && dynamicAlbumTint && content.albumAccentArgb != null) {
        Color(content.albumAccentArgb)
    } else if (content is IslandContent.DownloadProgress && content.isCompleted) {
        NothingGreen
    } else if (useRedAccent) {
        NothingRed
    } else {
        NothingWhite
    }

    val chipSurface = if (isFrostedGlass) Color(0x661C2029) else VoidElevated
    val chipBorder = if (isFrostedGlass) Color.White.copy(alpha = 0.22f) else HairlineBorderActive

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // Top header aligned around center camera punch-hole
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(22.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart
            ) {
                val tag = when (content) {
                    is IslandContent.MediaPlayback -> "NOW PLAYING"
                    is IslandContent.NotificationAlert -> if (content.otpCode != null) "OTP CODE" else content.appName.take(12)
                    is IslandContent.DownloadProgress -> if (content.isCompleted) "COMPLETE" else "DOWNLOAD"
                    is IslandContent.NavigationEvent -> content.appName.take(12)
                    is IslandContent.PrivacyEvent -> "PRIVACY TALLY"
                    is IslandContent.ActiveCall -> content.statusLabel.take(12)
                    is IslandContent.TimerEvent -> when {
                        content.isStopwatch -> "STOPWATCH"
                        content.label.startsWith("POMO") -> content.label.take(12)
                        else -> "TIMER"
                    }
                    is IslandContent.CriticalAlert -> content.badge.take(10)
                    is IslandContent.ChargingEvent -> if (content.isFastCharging) "FAST CHG" else "CHARGING"
                    is IslandContent.BluetoothEvent -> if (content.isConnected) "CONNECTED" else "BLUETOOTH"
                    is IslandContent.RingerEvent -> "SOUND"
                    is IslandContent.VolumeEvent -> "${content.streamLabel} VOL"
                    is IslandContent.PinnedNote -> "PINNED NOTE"
                    is IslandContent.QuickGlance -> "QUICK HUB"
                    IslandContent.Idle -> ""
                }
                DotMatrixText(
                    text = tag,
                    color = accent,
                    dotSize = 1.3.dp,
                    dotSpacing = 0.65.dp,
                    charSpacing = 1.8.dp
                )
            }

            Spacer(modifier = Modifier.width(cutoutGapDp))

            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterEnd
            ) {
                when (content) {
                    is IslandContent.MediaPlayback -> {
                        DotMatrixEqualizer(
                            isPlaying = content.isPlaying,
                            animated = animated,
                            useRedAccent = useRedAccent || (dynamicAlbumTint && content.albumAccentArgb != null),
                            lowPower = lowPower,
                            spectrumBands = spectrumBands,
                            peakColor = accent,
                            columns = 10,
                            rows = 6,
                            dotSize = 1.55.dp,
                            dotSpacing = 0.95.dp
                        )
                    }
                    is IslandContent.ActiveCall -> {
                        CallElapsedDotTimer(
                            startTimeMs = content.startTimeMs,
                            screenInteractive = animated
                        )
                    }
                    is IslandContent.ChargingEvent -> {
                        DotMatrixText(
                            text = "${content.percent}%",
                            color = NothingWhite,
                            dotSize = 1.5.dp,
                            dotSpacing = 0.7.dp,
                            charSpacing = 2.dp
                        )
                    }
                    is IslandContent.DownloadProgress -> {
                        val rightPct = when {
                            content.isCompleted -> "DONE"
                            content.isIndeterminate -> "SYNC"
                            else -> "${((content.progress * 100f) / content.max.coerceAtLeast(1)).roundToInt().coerceIn(0, 100)}%"
                        }
                        DotMatrixText(
                            text = rightPct,
                            color = if (content.isCompleted) NothingGreen else NothingWhite,
                            dotSize = 1.5.dp,
                            dotSpacing = 0.7.dp,
                            charSpacing = 1.8.dp
                        )
                    }
                    is IslandContent.BluetoothEvent -> {
                        if (content.batteryPercent != null) {
                            DotMatrixText(
                                text = "${content.batteryPercent}%",
                                color = NothingWhite,
                                dotSize = 1.5.dp,
                                dotSpacing = 0.7.dp,
                                charSpacing = 2.dp
                            )
                        }
                    }
                    is IslandContent.CriticalAlert -> {
                        GlyphPulseIndicator(size = 12.dp, color = accent, animated = animated)
                    }
                    is IslandContent.TimerEvent -> {
                        GlyphPulseIndicator(
                            size = 10.dp,
                            color = if (content.isRunning) accent else TechnicalGray,
                            animated = animated && content.isRunning
                        )
                    }
                    is IslandContent.QuickGlance -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (isTouchGuardActive) {
                                DotLockGlyph(color = NothingRed, modifier = Modifier.size(10.dp))
                            }
                            DotMatrixText(
                                text = if (isCharging) "CHG ${batteryPercent}%" else "${batteryPercent}%",
                                color = when {
                                    isCharging -> NothingGreen
                                    batteryPercent <= 20 -> NothingRed
                                    else -> NothingWhite
                                },
                                dotSize = 1.35.dp,
                                dotSpacing = 0.65.dp,
                                charSpacing = 1.7.dp
                            )
                        }
                    }
                    is IslandContent.VolumeEvent -> {
                        DotMatrixText(
                            text = if (content.isMuted) "MUTE" else "${content.levelPercent}%",
                            color = if (content.isMuted) accent else NothingWhite,
                            dotSize = 1.5.dp,
                            dotSpacing = 0.7.dp,
                            charSpacing = 2.dp
                        )
                    }
                    is IslandContent.NavigationEvent -> {
                        DotMatrixText(
                            text = content.distance,
                            color = NothingWhite,
                            dotSize = 1.5.dp,
                            dotSpacing = 0.7.dp,
                            charSpacing = 1.8.dp
                        )
                    }
                    is IslandContent.PrivacyEvent -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (content.micActive && content.micStartTimeMs != null) {
                                CallElapsedDotTimer(
                                    startTimeMs = content.micStartTimeMs,
                                    screenInteractive = animated
                                )
                            }
                            GlyphPulseIndicator(size = 12.dp, color = NothingRed, animated = animated)
                        }
                    }
                    is IslandContent.PinnedNote -> {
                        DotMatrixText(
                            text = "PIN",
                            color = accent,
                            dotSize = 1.35.dp,
                            dotSpacing = 0.65.dp,
                            charSpacing = 1.8.dp
                        )
                    }
                    is IslandContent.NotificationAlert -> {
                        if (content.otpCode != null) {
                            DotMatrixText(
                                text = "1-TAP",
                                color = NothingGreen,
                                dotSize = 1.3.dp,
                                dotSpacing = 0.65.dp,
                                charSpacing = 1.6.dp
                            )
                        } else if (content.stackCount > 1) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "${content.stackIndex}/${content.stackCount}",
                                    color = TechnicalGrayLight,
                                    fontSize = 10.sp,
                                    fontFamily = NothingMonoFontFamily
                                )
                                DotMatrixText(
                                    text = ">",
                                    color = accent,
                                    dotSize = 1.3.dp,
                                    dotSpacing = 0.6.dp,
                                    modifier = Modifier.clickable { onCycleNotification(1) }
                                )
                            }
                        }
                    }
                    else -> Unit
                }
            }
        }

        // Main card body directly under camera cutout row
        when (content) {
            is IslandContent.MediaPlayback -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onOpenApp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SpinningMediaDisc(
                        albumArt = content.albumArt,
                        angleProvider = discAngleProvider,
                        size = 46.dp,
                        accentColor = accent,
                        showCenterHole = true
                    )

                    Spacer(modifier = Modifier.width(12.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = content.title,
                            color = NothingWhite,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = content.artist.ifBlank { "Playing" },
                                color = TechnicalGrayLight,
                                fontSize = 12.sp,
                                fontFamily = FontFamily.SansSerif,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f).padding(end = 8.dp)
                            )
                            Text(
                                text = "-${formatMs((content.durationMs - content.positionMs).coerceAtLeast(0L))}",
                                color = TechnicalGray,
                                fontSize = 10.sp,
                                fontFamily = NothingMonoFontFamily
                            )
                        }
                    }
                }

                MediaProgressSection(
                    positionMs = content.positionMs,
                    durationMs = content.durationMs,
                    accentColor = accent,
                    onSeek = onSeek
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TransportIconButton(bgColor = chipSurface, borderColor = chipBorder, onClick = onPrevious) {
                        PrevGlyphIcon(color = NothingWhite)
                    }
                    Surface(
                        shape = CircleShape,
                        color = accent,
                        modifier = Modifier
                            .size(38.dp)
                            .clickable(onClick = onPlayPause)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            val iconTint = if (useRedAccent) NothingWhite else PureBlack
                            if (content.isPlaying) {
                                PauseGlyphIcon(color = iconTint)
                            } else {
                                PlayGlyphIcon(color = iconTint)
                            }
                        }
                    }
                    TransportIconButton(bgColor = chipSurface, borderColor = chipBorder, onClick = onNext) {
                        NextGlyphIcon(color = NothingWhite)
                    }
                }
            }

            is IslandContent.NotificationAlert -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (content.appIcon != null) {
                        Image(
                            bitmap = content.appIcon.asImageBitmap(),
                            contentDescription = null,
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(chipSurface),
                            contentAlignment = Alignment.Center
                        ) {
                            GlyphPulseIndicator(size = 14.dp, color = accent, animated = animated)
                        }
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = content.title,
                            color = NothingWhite,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (content.text.isNotBlank()) {
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = content.text,
                                color = TechnicalGrayLight,
                                fontSize = 12.sp,
                                fontFamily = FontFamily.SansSerif,
                                maxLines = if (content.otpCode != null) 1 else 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                if (content.otpCode != null) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onCopyOtp(content.key, content.otpCode) },
                        shape = RoundedCornerShape(16.dp),
                        color = chipSurface,
                        border = BorderStroke(1.dp, accent.copy(alpha = 0.65f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = "VERIFICATION CODE",
                                    color = TechnicalGray,
                                    fontSize = 9.sp,
                                    fontFamily = NothingMonoFontFamily
                                )
                                Text(
                                    text = content.otpCode,
                                    color = NothingWhite,
                                    fontSize = 22.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = NothingMonoFontFamily,
                                    letterSpacing = 3.sp
                                )
                            }
                            ControlPillButton(
                                label = "COPY",
                                accent = true,
                                onClick = { onCopyOtp(content.key, content.otpCode) }
                            )
                        }
                    }
                } else if (content.actions.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        content.actions.forEach { act ->
                            QuickHubPillButton(
                                label = act.title,
                                bgColor = chipSurface,
                                borderColor = chipBorder,
                                modifier = Modifier.weight(1f),
                                onClick = { onTriggerNotificationAction(act.actionIndex) }
                            )
                        }
                    }
                }

                if (content.hasQuickReply && content.otpCode == null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        listOf("ОК", "👍", "ЗАНЯТ", "В ПУТИ").forEach { reply ->
                            QuickHubMiniChip(
                                label = reply,
                                accent = false,
                                onClick = { onSendQuickReply(reply) }
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ControlPillButton(
                        label = "OPEN",
                        accent = content.otpCode == null,
                        bgColor = chipSurface,
                        borderColor = chipBorder,
                        modifier = Modifier.weight(1f),
                        onClick = onOpenApp
                    )
                    ControlPillButton(
                        label = "CLOSE",
                        bgColor = chipSurface,
                        borderColor = chipBorder,
                        modifier = Modifier.weight(1f),
                        onClick = onDismiss
                    )
                }
            }

            is IslandContent.DownloadProgress -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (content.appIcon != null) {
                        Image(
                            bitmap = content.appIcon.asImageBitmap(),
                            contentDescription = null,
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(chipSurface),
                            contentAlignment = Alignment.Center
                        ) {
                            GlyphPulseIndicator(
                                size = 12.dp,
                                color = if (content.isCompleted) NothingGreen else accent,
                                animated = animated && !content.isCompleted
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = content.title,
                            color = NothingWhite,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val speedSuffix = content.speedBytesPerSec?.takeIf { it > 0L && !content.isCompleted }
                            ?.let { " • ↓ ${formatNetSpeed(it)}" }.orEmpty()
                        Text(
                            text = if (content.isCompleted) "${content.appName} • Ready" else "${content.appName}$speedSuffix",
                            color = if (content.isCompleted) NothingGreen else TechnicalGrayLight,
                            fontSize = 11.sp,
                            fontFamily = NothingMonoFontFamily,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                val dlPct = if (content.isCompleted) {
                    100
                } else if (content.isIndeterminate) {
                    50
                } else {
                    ((content.progress * 100f) / content.max.coerceAtLeast(1)).roundToInt().coerceIn(0, 100)
                }
                NothingVolumeDotBar(
                    percent = dlPct,
                    accentColor = if (content.isCompleted) NothingGreen else accent,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ControlPillButton(
                        label = "OPEN",
                        accent = true,
                        modifier = Modifier.weight(1f),
                        onClick = onOpenApp
                    )
                    ControlPillButton(
                        label = "HIDE",
                        bgColor = chipSurface,
                        borderColor = chipBorder,
                        modifier = Modifier.weight(1f),
                        onClick = onDismiss
                    )
                }
            }

            is IslandContent.NavigationEvent -> {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = content.maneuver,
                        color = NothingWhite,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (content.streetOrEta.isNotBlank()) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = content.streetOrEta,
                            color = TechnicalGrayLight,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ControlPillButton(
                        label = "OPEN",
                        accent = true,
                        modifier = Modifier.weight(1f),
                        onClick = onOpenApp
                    )
                    ControlPillButton(
                        label = "HIDE",
                        bgColor = chipSurface,
                        borderColor = chipBorder,
                        modifier = Modifier.weight(1f),
                        onClick = onDismiss
                    )
                }
            }

            is IslandContent.PrivacyEvent -> {
                val activeLabel = when {
                    content.micActive && content.cameraActive -> "Microphone & Camera Active"
                    content.cameraActive -> "Camera Sensor In Use"
                    else -> "Microphone In Use"
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f).padding(end = 10.dp)
                    ) {
                        GlyphPulseIndicator(size = 14.dp, color = NothingRed, animated = animated)
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = activeLabel,
                                color = NothingWhite,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (content.micActive && content.micStartTimeMs != null) {
                                Text(
                                    text = "LIVE REC TIMER ACTIVE",
                                    color = TechnicalGray,
                                    fontSize = 10.sp,
                                    fontFamily = NothingMonoFontFamily
                                )
                            }
                        }
                    }
                    ControlPillButton(label = "OK", accent = true, onClick = onDismiss)
                }
            }

            is IslandContent.ActiveCall -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    GlyphPulseIndicator(size = 16.dp, color = accent, animated = animated)
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = content.caller,
                        color = NothingWhite,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ControlPillButton(
                        label = "OPEN",
                        accent = true,
                        modifier = Modifier.weight(1f),
                        onClick = onOpenApp
                    )
                    ControlPillButton(
                        label = "HIDE",
                        bgColor = chipSurface,
                        borderColor = chipBorder,
                        modifier = Modifier.weight(1f),
                        onClick = onDismiss
                    )
                }
            }

            is IslandContent.TimerEvent -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = content.label,
                        color = NothingWhite,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    TimerCountdownDotText(
                        remainingMs = content.remainingMs,
                        color = if (content.remainingMs <= 10_000L && useRedAccent) NothingRed else NothingWhite,
                        dotSize = 2.1.dp
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ControlPillButton(
                        label = if (content.isRunning) "PAUSE" else "RESUME",
                        accent = true,
                        modifier = Modifier.weight(1f),
                        onClick = onTimerPauseResume
                    )
                    ControlPillButton(
                        label = "RESET",
                        bgColor = chipSurface,
                        borderColor = chipBorder,
                        modifier = Modifier.weight(1f),
                        onClick = onTimerReset
                    )
                }
            }

            is IslandContent.CriticalAlert -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                        Text(
                            text = content.title,
                            color = NothingWhite,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (content.message.isNotBlank()) {
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = content.message,
                                color = TechnicalGrayLight,
                                fontSize = 12.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    ControlPillButton(label = "CLEAR", accent = true, onClick = onDismiss)
                }
            }

            is IslandContent.ChargingEvent -> {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DotMatrixBatteryMeter(
                        percent = content.percent,
                        isCharging = content.isCharging,
                        animated = animated
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val wattsLabel = content.watts?.let {
                            String.format(Locale.US, "~%.1f W", it)
                        } ?: if (content.isFastCharging) "FAST PD" else "STD CHG"
                        val maLabel = content.currentMa?.let { "$it mA" } ?: "-- mA"
                        val tempLabel = content.temperatureC?.let {
                            String.format(Locale.US, "%.1f°C", it)
                        } ?: "--°C"
                        val etaLabel = content.chargeEtaMinutes?.let { "~${it}m" }
                        val tempColor = when {
                            (content.temperatureC ?: 0f) >= 44f -> NothingRed
                            (content.temperatureC ?: 0f) >= 39f -> NothingAmber
                            else -> NothingGreen
                        }

                        Text(
                            text = wattsLabel,
                            color = NothingGreen,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = NothingMonoFontFamily
                        )
                        Text(
                            text = maLabel,
                            color = TechnicalGrayLight,
                            fontSize = 11.sp,
                            fontFamily = NothingMonoFontFamily
                        )
                        Text(
                            text = tempLabel,
                            color = tempColor,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFamily = NothingMonoFontFamily
                        )
                        if (etaLabel != null) {
                            Text(
                                text = etaLabel,
                                color = NothingWhite,
                                fontSize = 11.sp,
                                fontFamily = NothingMonoFontFamily
                            )
                        }
                    }
                }
            }

            is IslandContent.BluetoothEvent -> {
                Text(
                    text = content.deviceName,
                    color = NothingWhite,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            is IslandContent.RingerEvent -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Sound Mode",
                        color = TechnicalGrayLight,
                        fontSize = 13.sp
                    )
                    DotMatrixText(
                        text = content.modeLabel.take(12),
                        color = if (content.modeLabel == "SILENT" || content.modeLabel == "DND") accent else NothingWhite,
                        dotSize = 1.7.dp,
                        dotSpacing = 0.8.dp,
                        charSpacing = 2.dp
                    )
                }
            }

            is IslandContent.VolumeEvent -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = if (content.isMuted) "MUTED" else content.streamLabel,
                        color = TechnicalGrayLight,
                        fontSize = 12.sp,
                        fontFamily = NothingMonoFontFamily
                    )
                    NothingVolumeDotBar(
                        percent = content.levelPercent,
                        accentColor = accent,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            is IslandContent.PinnedNote -> {
                Text(
                    text = content.note,
                    color = NothingWhite,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ControlPillButton(
                        label = "EDIT",
                        accent = true,
                        modifier = Modifier.weight(1f),
                        onClick = onOpenNoteEditor
                    )
                    ControlPillButton(
                        label = "UNPIN",
                        bgColor = chipSurface,
                        borderColor = chipBorder,
                        modifier = Modifier.weight(1f),
                        onClick = { onPinNote(null) }
                    )
                }
            }

            is IslandContent.QuickGlance -> {
                QuickGlanceBody(
                    state = content,
                    screenInteractive = animated,
                    accentColor = accent,
                    chipSurface = chipSurface,
                    chipBorder = chipBorder,
                    onToggleTorch = onToggleTorch,
                    onCycleSound = onCycleSound,
                    onStartQuickTimer = onStartQuickTimer,
                    onStartPomodoro = onStartPomodoro,
                    onStartQuickStopwatch = onStartQuickStopwatch,
                    onChangeMediaVolume = onChangeMediaVolume,
                    onChangeBrightness = onChangeBrightness,
                    onRequestWriteSettings = onRequestWriteSettings,
                    onPinNote = onPinNote,
                    onOpenNoteEditor = onOpenNoteEditor,
                    onToggleTouchGuard = onToggleTouchGuard
                )
            }

            IslandContent.Idle -> Unit
        }
    }
}

@Composable
private fun MediaProgressSection(
    positionMs: Long,
    durationMs: Long,
    accentColor: Color,
    onSeek: (Float) -> Unit
) {
    val safeDuration = durationMs.coerceAtLeast(1L)
    val progress = (positionMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = formatMs(positionMs),
            color = TechnicalGray,
            fontSize = 10.sp,
            fontFamily = NothingMonoFontFamily
        )
        NothingSeekBar(
            progress = progress,
            accentColor = accentColor,
            onSeek = onSeek,
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 10.dp)
        )
        Text(
            text = formatMs(durationMs),
            color = TechnicalGray,
            fontSize = 10.sp,
            fontFamily = NothingMonoFontFamily
        )
    }
}

@Composable
private fun NothingSeekBar(
    progress: Float,
    accentColor: Color,
    onSeek: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    var widthPx by remember { mutableFloatStateOf(1f) }
    var isDragging by remember { mutableStateOf(false) }
    var dragPreviewProgress by remember { mutableFloatStateOf(progress) }
    var lastCommitMs by remember { mutableLongStateOf(0L) }
    val displayProgress = if (isDragging) dragPreviewProgress else progress

    Box(
        modifier = modifier
            .height(20.dp)
            .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSeek((offset.x / widthPx).coerceIn(0f, 1f))
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { startOffset ->
                        isDragging = true
                        dragPreviewProgress = (startOffset.x / widthPx).coerceIn(0f, 1f)
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    },
                    onDragEnd = {
                        val finalPos = dragPreviewProgress
                        isDragging = false
                        onSeek(finalPos)
                    },
                    onDragCancel = { isDragging = false },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        val frac = (change.position.x / widthPx).coerceIn(0f, 1f)
                        dragPreviewProgress = frac
                        val now = System.currentTimeMillis()
                        if (now - lastCommitMs >= 180L) {
                            lastCommitMs = now
                            onSeek(frac)
                        }
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(12.dp)
        ) {
            val trackHeight = 3.dp.toPx()
            val cy = size.height / 2f
            val corner = CornerRadius(trackHeight / 2f, trackHeight / 2f)

            drawRoundRect(
                color = HairlineBorderActive,
                topLeft = Offset(0f, cy - trackHeight / 2f),
                size = Size(size.width, trackHeight),
                cornerRadius = corner
            )

            val fillW = (size.width * displayProgress.coerceIn(0f, 1f)).coerceAtLeast(0f)
            if (fillW > 0f) {
                drawRoundRect(
                    color = NothingWhite,
                    topLeft = Offset(0f, cy - trackHeight / 2f),
                    size = Size(fillW, trackHeight),
                    cornerRadius = corner
                )
            }

            val thumbRadius = (if (isDragging) 5.5.dp else 4.dp).toPx()
            drawCircle(
                color = accentColor,
                radius = thumbRadius,
                center = Offset(x = fillW.coerceIn(thumbRadius, size.width - thumbRadius), y = cy)
            )
        }
    }
}

@Composable
private fun NothingDotSlider(
    percent: Int,
    accentColor: Color,
    onPercentChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    dots: Int = 14
) {
    val haptic = LocalHapticFeedback.current
    var widthPx by remember { mutableFloatStateOf(1f) }
    var isDragging by remember { mutableStateOf(false) }
    var dragPercent by remember { mutableFloatStateOf(percent.toFloat()) }
    var lastSendMs by remember { mutableLongStateOf(0L) }
    val displayPercent = if (isDragging) dragPercent else percent.toFloat()

    Box(
        modifier = modifier
            .height(22.dp)
            .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val next = ((offset.x / widthPx) * 100f).roundToInt().coerceIn(0, 100)
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onPercentChange(next)
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { start ->
                        isDragging = true
                        dragPercent = ((start.x / widthPx) * 100f).coerceIn(0f, 100f)
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    },
                    onDragEnd = {
                        val finalPct = dragPercent.roundToInt().coerceIn(0, 100)
                        isDragging = false
                        onPercentChange(finalPct)
                    },
                    onDragCancel = { isDragging = false },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        val pctF = ((change.position.x / widthPx) * 100f).coerceIn(0f, 100f)
                        dragPercent = pctF
                        val now = System.currentTimeMillis()
                        if (now - lastSendMs >= 65L) {
                            lastSendMs = now
                            onPercentChange(pctF.roundToInt().coerceIn(0, 100))
                        }
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(14.dp)
        ) {
            val spacing = size.width / dots
            val baseR = 2.4.dp.toPx().coerceAtMost(spacing * 0.35f)
            val cy = size.height / 2f
            val litFloat = (displayPercent / 100f) * dots
            for (i in 0 until dots) {
                val frac = (litFloat - i).coerceIn(0f, 1f)
                val color = when {
                    frac <= 0.05f -> HairlineBorderActive.copy(alpha = 0.55f)
                    i >= dots - 2 -> accentColor.copy(alpha = (0.38f + 0.62f * frac).coerceIn(0f, 1f))
                    else -> NothingWhite.copy(alpha = (0.38f + 0.62f * frac).coerceIn(0f, 1f))
                }
                drawCircle(
                    color = color,
                    radius = if (frac > 0.45f) baseR * 1.08f else baseR * 0.8f,
                    center = Offset(x = i * spacing + spacing / 2f, y = cy)
                )
            }
        }
    }
}

@Composable
private fun TransportIconButton(
    bgColor: Color = VoidElevated,
    borderColor: Color = HairlineBorderActive,
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    Surface(
        modifier = Modifier
            .size(width = 64.dp, height = 34.dp)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(17.dp),
        color = bgColor,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Box(contentAlignment = Alignment.Center) {
            content()
        }
    }
}

@Composable
private fun PlayGlyphIcon(color: Color) {
    Canvas(modifier = Modifier.size(14.dp)) {
        val path = Path().apply {
            moveTo(size.width * 0.25f, size.height * 0.12f)
            lineTo(size.width * 0.88f, size.height * 0.50f)
            lineTo(size.width * 0.25f, size.height * 0.88f)
            close()
        }
        drawPath(path = path, color = color)
    }
}

@Composable
private fun PauseGlyphIcon(color: Color) {
    Canvas(modifier = Modifier.size(14.dp)) {
        val barW = size.width * 0.24f
        val barH = size.height * 0.72f
        val top = (size.height - barH) / 2f
        drawRoundRect(
            color = color,
            topLeft = Offset(size.width * 0.18f, top),
            size = Size(barW, barH),
            cornerRadius = CornerRadius(2f, 2f)
        )
        drawRoundRect(
            color = color,
            topLeft = Offset(size.width * 0.58f, top),
            size = Size(barW, barH),
            cornerRadius = CornerRadius(2f, 2f)
        )
    }
}

@Composable
private fun PrevGlyphIcon(color: Color) {
    Canvas(modifier = Modifier.size(14.dp)) {
        val barW = size.width * 0.14f
        drawRoundRect(
            color = color,
            topLeft = Offset(size.width * 0.16f, size.height * 0.18f),
            size = Size(barW, size.height * 0.64f),
            cornerRadius = CornerRadius(1.5f, 1.5f)
        )
        val path = Path().apply {
            moveTo(size.width * 0.84f, size.height * 0.16f)
            lineTo(size.width * 0.34f, size.height * 0.50f)
            lineTo(size.width * 0.84f, size.height * 0.84f)
            close()
        }
        drawPath(path = path, color = color)
    }
}

@Composable
private fun NextGlyphIcon(color: Color) {
    Canvas(modifier = Modifier.size(14.dp)) {
        val path = Path().apply {
            moveTo(size.width * 0.16f, size.height * 0.16f)
            lineTo(size.width * 0.66f, size.height * 0.50f)
            lineTo(size.width * 0.16f, size.height * 0.84f)
            close()
        }
        drawPath(path = path, color = color)
        val barW = size.width * 0.14f
        drawRoundRect(
            color = color,
            topLeft = Offset(size.width * 0.70f, size.height * 0.18f),
            size = Size(barW, size.height * 0.64f),
            cornerRadius = CornerRadius(1.5f, 1.5f)
        )
    }
}

@Composable
private fun DotLockGlyph(
    color: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val cols = 5
        val rows = 6
        val step = minOf(size.width / cols, size.height / rows)
        val r = step * 0.34f
        val pattern = intArrayOf(
            0b01110,
            0b10001,
            0b11111,
            0b11011,
            0b11011,
            0b11111
        )
        for (row in 0 until rows) {
            val mask = pattern[row]
            for (col in 0 until cols) {
                if (((mask shr (cols - 1 - col)) and 1) == 1) {
                    drawCircle(
                        color = color,
                        radius = r,
                        center = Offset(col * step + step * 0.5f, row * step + step * 0.5f)
                    )
                }
            }
        }
    }
}

@Composable
private fun ControlPillButton(
    label: String,
    modifier: Modifier = Modifier,
    accent: Boolean = false,
    bgColor: Color = VoidElevated,
    borderColor: Color = HairlineBorderActive,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier
            .height(32.dp)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = if (accent) NothingRed else bgColor,
        border = BorderStroke(1.dp, if (accent) NothingRed else borderColor)
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 14.dp),
            contentAlignment = Alignment.Center
        ) {
            DotMatrixText(
                text = label,
                color = NothingWhite,
                dotSize = 1.4.dp,
                dotSpacing = 0.7.dp,
                charSpacing = 2.dp
            )
        }
    }
}

@Composable
private fun CallElapsedDotTimer(
    startTimeMs: Long,
    screenInteractive: Boolean,
    dotSize: Dp = 1.4.dp,
    color: Color = NothingWhite
) {
    var elapsedSec by remember(startTimeMs) {
        mutableLongStateOf(((System.currentTimeMillis() - startTimeMs) / 1000L).coerceAtLeast(0L))
    }
    LaunchedEffect(startTimeMs, screenInteractive) {
        if (!screenInteractive) return@LaunchedEffect
        while (true) {
            elapsedSec = ((System.currentTimeMillis() - startTimeMs) / 1000L).coerceAtLeast(0L)
            delay(1000L)
        }
    }
    val mins = elapsedSec / 60L
    val secs = elapsedSec % 60L
    val formatted = String.format(Locale.US, "%02d:%02d", mins, secs)
    DotMatrixText(
        text = formatted,
        color = color,
        dotSize = dotSize,
        dotSpacing = dotSize * 0.5f,
        charSpacing = dotSize * 1.35f
    )
}

@Composable
private fun TimerCountdownDotText(
    remainingMs: Long,
    color: Color,
    dotSize: Dp
) {
    DotMatrixText(
        text = formatMs(remainingMs),
        color = color,
        dotSize = dotSize,
        dotSpacing = dotSize * 0.5f,
        charSpacing = dotSize * 1.2f
    )
}

private fun formatMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val hours = totalSec / 3600L
    val mins = (totalSec % 3600L) / 60L
    val secs = totalSec % 60L
    return if (hours > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", hours, mins, secs)
    } else {
        String.format(Locale.US, "%02d:%02d", mins, secs)
    }
}

private fun formatNetSpeed(bytesPerSec: Long): String {
    val kb = bytesPerSec / 1024.0
    return if (kb >= 1024.0) {
        String.format(Locale.US, "%.1f MB/s", kb / 1024.0)
    } else {
        String.format(Locale.US, "%.0f KB/s", kb.coerceAtLeast(1.0))
    }
}

@Composable
private fun SpinningMediaDisc(
    albumArt: Bitmap?,
    angleProvider: () -> Float,
    size: Dp,
    accentColor: Color,
    showCenterHole: Boolean
) {
    Surface(
        modifier = Modifier
            .size(size)
            .graphicsLayer { rotationZ = angleProvider() },
        shape = CircleShape,
        color = VoidElevated,
        border = BorderStroke(
            width = 1.dp,
            color = if (albumArt != null) accentColor.copy(alpha = 0.65f) else HairlineBorderActive
        )
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (albumArt != null) {
                Image(
                    bitmap = albumArt.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                if (showCenterHole) {
                    Box(
                        modifier = Modifier
                            .size(if (size > 30.dp) 9.dp else 5.dp)
                            .clip(CircleShape)
                            .background(PureBlack)
                    )
                }
            } else {
                DotMatrixText(
                    text = "N",
                    color = accentColor,
                    dotSize = if (size > 30.dp) 1.7.dp else 1.1.dp,
                    dotSpacing = if (size > 30.dp) 0.85.dp else 0.55.dp
                )
            }
        }
    }
}

@Composable
private fun QuickGlanceBody(
    state: IslandContent.QuickGlance,
    screenInteractive: Boolean,
    accentColor: Color,
    chipSurface: Color,
    chipBorder: Color,
    onToggleTorch: () -> Unit,
    onCycleSound: () -> Unit,
    onStartQuickTimer: () -> Unit,
    onStartPomodoro: () -> Unit,
    onStartQuickStopwatch: () -> Unit,
    onChangeMediaVolume: (Int) -> Unit,
    onChangeBrightness: (Int) -> Unit,
    onRequestWriteSettings: () -> Unit,
    onPinNote: (String?) -> Unit,
    onOpenNoteEditor: () -> Unit,
    onToggleTouchGuard: () -> Unit
) {
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(screenInteractive) {
        if (!screenInteractive) return@LaunchedEffect
        while (true) {
            nowMs = System.currentTimeMillis()
            delay(10_000L)
        }
    }
    val timeText = remember(nowMs / 60_000L) {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(nowMs))
    }
    val dateText = remember(nowMs / 3_600_000L) {
        SimpleDateFormat("EEE dd MMM", Locale.US).format(Date(nowMs)).uppercase(Locale.US)
    }
    val shortSoundLabel = when (state.soundModeLabel) {
        "SILENT" -> "MUTE"
        "VIBRATE" -> "VIB"
        else -> "RING"
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Clock + Date + Touch Guard Toggle
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                DotMatrixText(
                    text = timeText,
                    color = NothingWhite,
                    dotSize = 1.9.dp,
                    dotSpacing = 0.85.dp,
                    charSpacing = 2.1.dp
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = dateText,
                    color = TechnicalGrayLight,
                    fontSize = 10.sp,
                    fontFamily = NothingMonoFontFamily
                )
            }

            Surface(
                modifier = Modifier
                    .height(28.dp)
                    .clickable(onClick = onToggleTouchGuard),
                shape = RoundedCornerShape(14.dp),
                color = if (state.touchGuardLocked) NothingRed.copy(alpha = 0.25f) else chipSurface,
                border = BorderStroke(
                    1.dp,
                    if (state.touchGuardLocked) NothingRed else chipBorder
                )
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    DotLockGlyph(
                        color = if (state.touchGuardLocked) NothingRed else TechnicalGrayLight,
                        modifier = Modifier.size(9.dp)
                    )
                    DotMatrixText(
                        text = if (state.touchGuardLocked) "GUARD ON" else "GUARD",
                        color = NothingWhite,
                        dotSize = 1.0.dp,
                        dotSpacing = 0.45.dp,
                        charSpacing = 1.1.dp
                    )
                }
            }
        }

        // Quick Actions Row: TORCH | SOUND | 5M | POMO (25/5) | STPW
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            QuickHubPillButton(
                label = "TORCH",
                accent = state.torchOn,
                bgColor = chipSurface,
                borderColor = chipBorder,
                modifier = Modifier.weight(1.05f),
                onClick = onToggleTorch
            )
            QuickHubPillButton(
                label = shortSoundLabel,
                accent = state.soundModeLabel == "SILENT",
                bgColor = chipSurface,
                borderColor = chipBorder,
                modifier = Modifier.weight(0.95f),
                onClick = onCycleSound
            )
            QuickHubPillButton(
                label = "5M",
                bgColor = chipSurface,
                borderColor = chipBorder,
                modifier = Modifier.weight(0.72f),
                onClick = onStartQuickTimer
            )
            QuickHubPillButton(
                label = "POMO",
                bgColor = chipSurface,
                borderColor = chipBorder,
                modifier = Modifier.weight(0.92f),
                onClick = onStartPomodoro
            )
            QuickHubPillButton(
                label = "STPW",
                bgColor = chipSurface,
                borderColor = chipBorder,
                modifier = Modifier.weight(0.92f),
                onClick = onStartQuickStopwatch
            )
        }

        // Media Volume Dot Slider
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            DotMatrixText(
                text = "VOL",
                color = TechnicalGrayLight,
                dotSize = 1.1.dp,
                dotSpacing = 0.5.dp,
                charSpacing = 1.3.dp
            )
            NothingDotSlider(
                percent = state.mediaVolumePercent,
                accentColor = accentColor,
                onPercentChange = onChangeMediaVolume,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = "${state.mediaVolumePercent}%",
                color = NothingWhite,
                fontSize = 10.sp,
                fontFamily = NothingMonoFontFamily,
                modifier = Modifier.width(32.dp)
            )
        }

        // Brightness Dot Slider (with WRITE_SETTINGS permission check)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            DotMatrixText(
                text = "BRT",
                color = TechnicalGrayLight,
                dotSize = 1.1.dp,
                dotSpacing = 0.5.dp,
                charSpacing = 1.3.dp
            )
            if (state.canWriteBrightness) {
                NothingDotSlider(
                    percent = state.brightnessPercent,
                    accentColor = NothingAmber,
                    onPercentChange = onChangeBrightness,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "${state.brightnessPercent}%",
                    color = NothingWhite,
                    fontSize = 10.sp,
                    fontFamily = NothingMonoFontFamily,
                    modifier = Modifier.width(32.dp)
                )
            } else {
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .height(24.dp)
                        .clickable(onClick = onRequestWriteSettings),
                    shape = RoundedCornerShape(12.dp),
                    color = chipSurface,
                    border = BorderStroke(1.dp, NothingAmber.copy(alpha = 0.6f))
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = "ALLOW WRITE_SETTINGS FOR BRIGHTNESS",
                            color = NothingAmber,
                            fontSize = 9.sp,
                            fontFamily = NothingMonoFontFamily,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // Pin to Island Sticky Note Bar
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            color = chipSurface,
            border = BorderStroke(1.dp, chipBorder)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = state.pinnedNote?.let { "PIN: $it" } ?: "STICKY NOTE: NONE",
                    color = if (state.pinnedNote != null) NothingWhite else TechnicalGray,
                    fontSize = 11.sp,
                    fontFamily = NothingMonoFontFamily,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .clickable(onClick = onOpenNoteEditor)
                        .padding(end = 6.dp)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    if (state.pinnedNote == null) {
                        QuickHubMiniChip(
                            label = "FOCUS",
                            accent = true,
                            onClick = { onPinNote("DEEP FOCUS • DO NOT DISTURB") }
                        )
                    } else {
                        QuickHubMiniChip(
                            label = "UNPIN",
                            accent = true,
                            onClick = { onPinNote(null) }
                        )
                    }
                    QuickHubMiniChip(
                        label = "EDIT",
                        accent = false,
                        onClick = onOpenNoteEditor
                    )
                }
            }
        }
    }
}

@Composable
private fun QuickHubMiniChip(
    label: String,
    accent: Boolean,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .height(22.dp)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(11.dp),
        color = if (accent) NothingRed else VoidElevated,
        border = BorderStroke(1.dp, if (accent) NothingRed else HairlineBorderActive)
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                color = NothingWhite,
                fontSize = 9.sp,
                fontFamily = NothingMonoFontFamily,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun QuickHubPillButton(
    label: String,
    modifier: Modifier = Modifier,
    accent: Boolean = false,
    bgColor: Color = VoidElevated,
    borderColor: Color = HairlineBorderActive,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier
            .height(30.dp)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(15.dp),
        color = if (accent) NothingRed else bgColor,
        border = BorderStroke(1.dp, if (accent) NothingRed else borderColor)
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 5.dp),
            contentAlignment = Alignment.Center
        ) {
            DotMatrixText(
                text = label,
                color = NothingWhite,
                dotSize = 1.0.dp,
                dotSpacing = 0.45.dp,
                charSpacing = 1.05.dp
            )
        }
    }
}

private class ContourGeometryCache(sampleCount: Int) {
    var width: Float = -1f
    var height: Float = -1f
    var cornerPx: Float = -1f
    val baseX = FloatArray(sampleCount)
    val baseY = FloatArray(sampleCount)
    val normX = FloatArray(sampleCount)
    val normY = FloatArray(sampleCount)
}

@Composable
private fun AudioContourWaveHalo(
    width: Dp,
    height: Dp,
    corner: Dp,
    accentColor: Color,
    intensity: Float,
    phaseProvider: () -> Float,
    bassLevel: Float? = null,
    swipeOffsetX: Float,
    isExpanded: Boolean,
    lowPower: Boolean = false,
    modifier: Modifier = Modifier
) {
    val sampleCount = 48
    val ptsX = remember { FloatArray(sampleCount) }
    val ptsY = remember { FloatArray(sampleCount) }
    val geoCache = remember { ContourGeometryCache(sampleCount) }
    val baseRectPath = remember { Path() }
    val wavePath = remember { Path() }
    val pathMeasure = remember { PathMeasure() }

    Canvas(
        modifier = modifier
            .graphicsLayer { translationX = swipeOffsetX }
            .size(width = width, height = height)
    ) {
        if (intensity <= 0.01f || size.width <= 1f || size.height <= 1f) return@Canvas

        val cornerPx = corner.toPx().coerceAtMost(size.minDimension / 2f)
        if (kotlin.math.abs(geoCache.width - size.width) > 0.25f ||
            kotlin.math.abs(geoCache.height - size.height) > 0.25f ||
            kotlin.math.abs(geoCache.cornerPx - cornerPx) > 0.25f
        ) {
            baseRectPath.reset()
            baseRectPath.addRoundRect(
                RoundRect(
                    left = 0f,
                    top = 0f,
                    right = size.width,
                    bottom = size.height,
                    cornerRadius = CornerRadius(cornerPx, cornerPx)
                )
            )
            pathMeasure.setPath(baseRectPath, forceClosed = true)
            val totalLen = pathMeasure.length
            if (totalLen <= 0f) return@Canvas

            val cx = size.width / 2f
            val cy = size.height / 2f
            val step = totalLen / sampleCount
            for (i in 0 until sampleCount) {
                val d = i * step
                val dPrev = (d - 2f + totalLen) % totalLen
                val dNext = (d + 2f) % totalLen
                val pos = pathMeasure.getPosition(d)
                val pA = pathMeasure.getPosition(dPrev)
                val pB = pathMeasure.getPosition(dNext)
                val tx = pB.x - pA.x
                val ty = pB.y - pA.y
                val tLen = hypot(tx, ty).coerceAtLeast(0.001f)
                var nx = ty / tLen
                var ny = -tx / tLen
                if ((pos.x - cx) * nx + (pos.y - cy) * ny < 0f) {
                    nx = -nx
                    ny = -ny
                }
                geoCache.baseX[i] = pos.x
                geoCache.baseY[i] = pos.y
                geoCache.normX[i] = nx
                geoCache.normY[i] = ny
            }
            geoCache.width = size.width
            geoCache.height = size.height
            geoCache.cornerPx = cornerPx
        }

        val p = phaseProvider()
        val baseRimPx = 0.8.dp.toPx()
        val maxLiftPx = (if (isExpanded) 3.4.dp else 3.8.dp).toPx()

        for (i in 0 until sampleCount) {
            val theta = (2f * PI.toFloat() * i) / sampleCount
            val h1 = 0.5f + 0.5f * sin(5f * theta - p * 2.5f)
            val h2 = 0.5f + 0.5f * cos(9f * theta + p * 3.8f)
            val h3 = 0.5f + 0.5f * sin(13f * theta - p * 5.1f)
            val crest = 0.46f * h1 + 0.34f * h2 + 0.20f * h3
            val waveShape = crest * crest
            val beatEnvelope = if (bassLevel != null) {
                (0.42f + 0.85f * bassLevel.coerceIn(0f, 1f))
            } else {
                0.55f + 0.45f * sin(p * 3.1f)
            }
            val lift = intensity * (baseRimPx + maxLiftPx * waveShape * beatEnvelope)

            ptsX[i] = geoCache.baseX[i] + geoCache.normX[i] * lift
            ptsY[i] = geoCache.baseY[i] + geoCache.normY[i] * lift
        }

        wavePath.reset()
        val startX = (ptsX[sampleCount - 1] + ptsX[0]) * 0.5f
        val startY = (ptsY[sampleCount - 1] + ptsY[0]) * 0.5f
        wavePath.moveTo(startX, startY)
        for (i in 0 until sampleCount) {
            val next = (i + 1) % sampleCount
            val midX = (ptsX[i] + ptsX[next]) * 0.5f
            val midY = (ptsY[i] + ptsY[next]) * 0.5f
            wavePath.quadraticTo(ptsX[i], ptsY[i], midX, midY)
        }
        wavePath.close()

        val shimmer = 0.5f + 0.5f * cos(p * 1.9f + 0.7f)
        val liveColor = lerp(accentColor, NothingWhite, 0.22f * shimmer)

        if (!lowPower) {
            drawPath(
                path = wavePath,
                color = liveColor.copy(alpha = 0.16f * intensity),
                style = Stroke(width = 4.6.dp.toPx(), cap = StrokeCap.Round)
            )
            drawPath(
                path = wavePath,
                color = liveColor.copy(alpha = 0.34f * intensity),
                style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round)
            )
        }
        drawPath(
            path = wavePath,
            color = liveColor.copy(alpha = if (lowPower) 0.78f * intensity else 0.88f * intensity),
            style = Stroke(width = if (lowPower) 1.5.dp.toPx() else 1.3.dp.toPx(), cap = StrokeCap.Round)
        )
    }
}

@Composable
private fun CompactDotMeter(
    percent: Int,
    accentColor: Color,
    dots: Int = 5
) {
    val active = ((percent.coerceIn(0, 100) / 100f) * dots + 0.45f).toInt()
    Canvas(modifier = Modifier.size(width = (dots * 5.2f).dp, height = 6.dp)) {
        val spacing = size.width / dots
        val radius = 1.6.dp.toPx().coerceAtMost(spacing * 0.36f)
        val cy = size.height / 2f
        for (i in 0 until dots) {
            val lit = i < active
            val color = when {
                !lit -> HairlineBorder
                i == dots - 1 -> accentColor
                else -> NothingWhite
            }
            drawCircle(
                color = color,
                radius = radius,
                center = Offset(x = i * spacing + spacing / 2f, y = cy)
            )
        }
    }
}

@Composable
private fun NothingVolumeDotBar(
    percent: Int,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val animatedPercent by animateFloatAsState(
        targetValue = percent.coerceIn(0, 100).toFloat(),
        animationSpec = tween(durationMillis = 120),
        label = "volumeBar"
    )
    val dots = 16
    val litFloat = (animatedPercent / 100f) * dots
    Canvas(modifier = modifier.height(14.dp)) {
        val spacing = size.width / dots
        val radius = 2.6.dp.toPx().coerceAtMost(spacing * 0.35f)
        val cy = size.height / 2f
        for (i in 0 until dots) {
            val frac = (litFloat - i).coerceIn(0f, 1f)
            val baseColor = when {
                frac <= 0.05f -> HairlineBorder.copy(alpha = 0.45f)
                i >= dots - 3 -> accentColor.copy(alpha = (0.35f + 0.65f * frac).coerceIn(0f, 1f))
                else -> NothingWhite.copy(alpha = (0.35f + 0.65f * frac).coerceIn(0f, 1f))
            }
            drawCircle(
                color = baseColor,
                radius = if (frac > 0.5f) radius else radius * 0.85f,
                center = Offset(x = i * spacing + spacing / 2f, y = cy)
            )
        }
    }
}

package com.example.nothingisland.ui.screens

import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.nothingisland.data.IslandRepository
import com.example.nothingisland.glyph.GlyphMatrixController
import com.example.nothingisland.glyph.GlyphMatrixRenderer
import com.example.nothingisland.model.GlyphMatrixStatus
import com.example.nothingisland.model.IslandContent
import com.example.nothingisland.model.IslandSettings
import com.example.nothingisland.model.IslandStyle
import com.example.nothingisland.model.IslandSwipeAction
import com.example.nothingisland.model.IslandUiState
import com.example.nothingisland.overlay.DynamicIslandOverlay
import com.example.nothingisland.settings.SettingsRepository
import com.example.nothingisland.testlab.TestLabController
import com.example.nothingisland.ui.components.DotMatrixText
import com.example.nothingisland.ui.components.GlyphPulseIndicator
import com.example.nothingisland.ui.components.NothingCard
import com.example.nothingisland.ui.components.NothingDotDivider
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
import com.example.nothingisland.ui.theme.VoidHighlight
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.roundToInt

data class PermissionStatusState(
    val accessibilityOverlayGranted: Boolean,
    val overlayGranted: Boolean,
    val notificationListenerGranted: Boolean,
    val postNotificationsGranted: Boolean,
    val bluetoothConnectGranted: Boolean,
    val batteryUnrestricted: Boolean,
    val writeSettingsGranted: Boolean = false,
    val recordAudioGranted: Boolean = false
)

private data class InstalledAppEntry(
    val packageName: String,
    val label: String
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MainScreen(
    uiState: IslandUiState,
    settings: IslandSettings,
    permissions: PermissionStatusState,
    focusNoteSignal: Int = 0,
    onToggleService: (Boolean) -> Unit,
    onRequestAccessibility: () -> Unit,
    onOpenAppInfo: () -> Unit,
    onRequestOverlay: () -> Unit,
    onRequestNotificationListener: () -> Unit,
    onRequestPostNotifications: () -> Unit,
    onRequestBluetooth: () -> Unit,
    onRequestBatteryUnrestricted: () -> Unit,
    onRequestWriteSettings: () -> Unit = {},
    onRequestRecordAudio: () -> Unit = {}
) {
    val context = LocalContext.current
    val scrollState = rememberScrollState()
    val noteFocusRequester = remember { FocusRequester() }
    var noteDraft by remember(settings.pinnedNote) { mutableStateOf(settings.pinnedNote.orEmpty()) }
    var showAppRules by remember { mutableStateOf(false) }
    var appSearchQuery by remember { mutableStateOf("") }
    var installedApps by remember { mutableStateOf<List<InstalledAppEntry>>(emptyList()) }

    LaunchedEffect(focusNoteSignal) {
        if (focusNoteSignal > 0) {
            runCatching {
                scrollState.animateScrollTo(460)
                noteFocusRequester.requestFocus()
            }
        }
    }

    LaunchedEffect(showAppRules) {
        if (showAppRules && installedApps.isEmpty()) {
            installedApps = withContext(Dispatchers.IO) {
                loadLaunchableApps(context.packageManager, context.packageName)
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PureBlack)
            .systemBarsPadding()
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header + Telemetry Badges
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            color = VoidElevated,
            border = BorderStroke(
                width = 1.dp,
                brush = Brush.verticalGradient(
                    listOf(Color.White.copy(alpha = 0.20f), HairlineBorder)
                )
            )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    DotMatrixText(
                        text = "NOTHING ISLAND",
                        color = NothingWhite,
                        dotSize = 2.3.dp,
                        dotSpacing = 1.15.dp,
                        charSpacing = 3.2.dp
                    )
                    Spacer(modifier = Modifier.height(7.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        StatusChip(label = "4A PRO", color = NothingRed)
                        StatusChip(label = "V2.1.0", color = NothingWhite)
                        Text(
                            text = when {
                                uiState.isAccessibilityOverlayActive -> "TOP-LAYER"
                                uiState.isServiceRunning -> "OVERLAY"
                                else -> "STANDBY"
                            },
                            color = when {
                                uiState.isAccessibilityOverlayActive -> NothingGreen
                                uiState.isServiceRunning -> NothingAmber
                                else -> TechnicalGray
                            },
                            fontFamily = NothingMonoFontFamily,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = buildString {
                            append(
                                if (uiState.isNotificationListenerConnected) "LISTENER OK"
                                else if (permissions.notificationListenerGranted) "LISTENER BINDING"
                                else "LISTENER OFF"
                            )
                            append(" • FFT: ")
                            append(if (uiState.isLiveAudioFft) "LIVE" else if (permissions.recordAudioGranted) "READY" else "HARMONIC")
                            append(" • GLYPH: ")
                            append(
                                when (uiState.glyphStatus) {
                                    GlyphMatrixStatus.CONNECTED -> "OK"
                                    GlyphMatrixStatus.CONNECTING -> "INIT"
                                    GlyphMatrixStatus.DISABLED -> "OFF"
                                    GlyphMatrixStatus.UNAVAILABLE -> "N/A"
                                }
                            )
                        },
                        color = TechnicalGrayLight,
                        fontFamily = NothingMonoFontFamily,
                        fontSize = 10.sp
                    )
                }

                NothingSwitch(
                    checked = settings.enabled,
                    onCheckedChange = { checked ->
                        SettingsRepository.update { it.copy(enabled = checked) }
                        onToggleService(checked)
                    }
                )
            }
        }

        // Dedicated In-App Touch Guard Switch (Lock / Game & Fullscreen Video Glass Mode)
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = if (uiState.isTouchGuardActive) Color(0xFF191215) else VoidElevated,
            border = BorderStroke(
                1.dp,
                if (uiState.isTouchGuardActive) NothingRed.copy(alpha = 0.7f) else HairlineBorderActive
            )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DotMatrixText(
                            text = "TOUCH GUARD LOCK",
                            color = if (uiState.isTouchGuardActive) NothingRed else NothingWhite,
                            dotSize = 1.45.dp,
                            dotSpacing = 0.7.dp,
                            charSpacing = 2.dp
                        )
                        if (uiState.isTouchGuardActive) {
                            StatusChip(label = "GLASS LOCKED", color = NothingRed)
                        }
                    }
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = "Locks capsule from accidental taps & switches it to subtle translucent glass (auto-active in fullscreen games/video).",
                        color = TechnicalGray,
                        fontSize = 11.sp
                    )
                }
                NothingSwitch(
                    checked = uiState.manualTouchGuard,
                    onCheckedChange = { checked -> IslandRepository.setManualTouchGuard(checked) }
                )
            }
        }

        // Live Preview Stage (Pure Black default; translucent glass in Touch Guard / fullscreen)
        NothingCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                DotMatrixText(
                    text = "LIVE STAGE",
                    color = TechnicalGrayLight,
                    dotSize = 1.7.dp,
                    dotSpacing = 0.9.dp,
                    charSpacing = 2.5.dp
                )
                if (uiState.isServiceRunning || uiState.isAccessibilityOverlayActive) {
                    GlyphPulseIndicator(
                        size = 12.dp,
                        color = NothingRed,
                        animated = uiState.isScreenInteractive
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(VoidHighlight)
                    .padding(vertical = 20.dp),
                contentAlignment = Alignment.TopCenter
            ) {
                StageGridBackdrop(modifier = Modifier.matchParentSize())

                // Simulated center punch-hole camera beneath live preview
                Box(
                    modifier = Modifier
                        .padding(top = 9.dp)
                        .size(14.dp)
                        .clip(CircleShape)
                        .background(HairlineBorderActive)
                )

                DynamicIslandOverlay(
                    uiState = uiState,
                    settings = settings,
                    onToggleExpand = { IslandRepository.toggleExpansion(context) },
                    onCollapseOrDismiss = IslandRepository::collapseOrDismiss,
                    onPlayPause = IslandRepository::onMediaPlayPause,
                    onNext = IslandRepository::onMediaNext,
                    onPrevious = IslandRepository::onMediaPrevious,
                    onSeek = IslandRepository::onMediaSeek,
                    onTimerPauseResume = IslandRepository::onTimerPauseResume,
                    onTimerReset = IslandRepository::onTimerResetOrDismiss,
                    onOpenApp = IslandRepository::onOpenContentApp,
                    onFocusSecondaryMedia = IslandRepository::focusSecondaryMedia,
                    onToggleTorch = { IslandRepository.toggleTorch(context) },
                    onCycleSound = { IslandRepository.cycleSoundMode(context) },
                    onStartQuickTimer = { IslandRepository.startQuickTimer(5) },
                    onStartPomodoro = { IslandRepository.startPomodoro() },
                    onStartQuickStopwatch = IslandRepository::startQuickStopwatch,
                    onLongPressQuickHub = { IslandRepository.openQuickGlanceOverActive(context) },
                    onCycleNotification = IslandRepository::cycleNotification,
                    onTriggerNotificationAction = IslandRepository::triggerNotificationAction,
                    onSendQuickReply = IslandRepository::sendNotificationQuickReply,
                    onCopyOtp = { key, code -> IslandRepository.copyOtpCode(context, key, code) },
                    onChangeMediaVolume = { pct -> IslandRepository.setMediaVolumeFromQuickHub(context, pct) },
                    onChangeBrightness = { pct -> IslandRepository.setBrightnessFromQuickHub(context, pct) },
                    onRequestWriteSettings = onRequestWriteSettings,
                    onPinNote = IslandRepository::pinNote,
                    onOpenNoteEditor = {
                        IslandRepository.collapseOnly()
                        noteFocusRequester.requestFocus()
                    },
                    onToggleTouchGuard = IslandRepository::toggleManualTouchGuard
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                NothingPillButton(
                    label = if (uiState.isServiceRunning) "RESTART SERVICE" else "START OVERLAY",
                    accent = !uiState.isServiceRunning,
                    modifier = Modifier.weight(1f),
                    onClick = { onToggleService(true) }
                )
                if (uiState.isServiceRunning) {
                    NothingPillButton(
                        label = "STOP",
                        modifier = Modifier.weight(0.55f),
                        onClick = { onToggleService(false) }
                    )
                }
            }
        }

        // Rear 13x13 Glyph Matrix Controls, Diagnostic & Live Preview
        NothingCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    DotMatrixText(
                        text = "GLYPH MATRIX 13X13",
                        color = TechnicalGrayLight,
                        dotSize = 1.6.dp,
                        dotSpacing = 0.85.dp,
                        charSpacing = 2.2.dp
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "SDK: ${uiState.glyphStatus.name}${if (uiState.glyphDiagnostic.isNotBlank()) " • ${uiState.glyphDiagnostic}" else ""}",
                        color = if (uiState.glyphStatus == GlyphMatrixStatus.CONNECTED) NothingGreen else TechnicalGray,
                        fontFamily = NothingMonoFontFamily,
                        fontSize = 10.sp
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Displays music FFT, timers, downloads, charging, calls & notification app icons on Phone (4a) Pro rear LEDs.",
                        color = TechnicalGray,
                        fontSize = 11.sp
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                GlyphMatrixMiniPreview(
                    content = uiState.content,
                    enabled = settings.enableGlyphMatrix,
                    brightnessPercent = settings.glyphMatrixBrightness,
                    spectrumBands = uiState.spectrumBands
                )
            }

            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                NothingPillButton(
                    label = "TEST 13X13 MATRIX",
                    accent = true,
                    modifier = Modifier.weight(1f),
                    onClick = { GlyphMatrixController.triggerHardwarePulseTest(context) }
                )
                NothingSwitch(
                    checked = settings.enableGlyphMatrix,
                    onCheckedChange = { c -> SettingsRepository.update { it.copy(enableGlyphMatrix = c) } }
                )
            }

            Spacer(modifier = Modifier.height(8.dp))
            CalibrationSlider(
                label = "Matrix Brightness",
                value = settings.glyphMatrixBrightness.toFloat(),
                valueRange = 20f..100f,
                unit = "%",
                onValueChange = { v ->
                    SettingsRepository.update { it.copy(glyphMatrixBrightness = v.roundToInt().coerceIn(20, 100)) }
                }
            )

            ModuleToggleRow(
                title = "Night Quiet Hours (${String.format(Locale.US, "%02d:00–%02d:00", settings.glyphNightStartHour, settings.glyphNightEndHour)})",
                subtitle = "Keep rear 13x13 matrix dark overnight (except active calls)",
                checked = settings.glyphNightModeEnabled,
                onCheckedChange = { c -> SettingsRepository.update { it.copy(glyphNightModeEnabled = c) } }
            )
            if (settings.glyphNightModeEnabled) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    NothingPillButton(
                        label = "START ${String.format(Locale.US, "%02d:00", settings.glyphNightStartHour)}",
                        modifier = Modifier.weight(1f),
                        onClick = {
                            SettingsRepository.update {
                                it.copy(glyphNightStartHour = (it.glyphNightStartHour + 1) % 24)
                            }
                        }
                    )
                    NothingPillButton(
                        label = "END ${String.format(Locale.US, "%02d:00", settings.glyphNightEndHour)}",
                        modifier = Modifier.weight(1f),
                        onClick = {
                            SettingsRepository.update {
                                it.copy(glyphNightEndHour = (it.glyphNightEndHour + 1) % 24)
                            }
                        }
                    )
                }
            }
        }

        // Pin to Island Sticky Note Card
        NothingCard {
            DotMatrixText(
                text = "PIN TO ISLAND",
                color = TechnicalGrayLight,
                dotSize = 1.6.dp,
                dotSpacing = 0.85.dp,
                charSpacing = 2.2.dp
            )
            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .height(38.dp),
                    shape = RoundedCornerShape(14.dp),
                    color = VoidElevated,
                    border = BorderStroke(1.dp, HairlineBorderActive)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (noteDraft.isEmpty()) {
                            Text(
                                text = "Pin sticky reminder to island...",
                                color = TechnicalGray,
                                fontSize = 12.sp,
                                fontFamily = NothingMonoFontFamily
                            )
                        }
                        BasicTextField(
                            value = noteDraft,
                            onValueChange = { noteDraft = it.take(48) },
                            singleLine = true,
                            textStyle = TextStyle(
                                color = NothingWhite,
                                fontSize = 12.sp,
                                fontFamily = NothingMonoFontFamily
                            ),
                            cursorBrush = SolidColor(NothingRed),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(noteFocusRequester)
                        )
                    }
                }
                NothingPillButton(
                    label = "PIN",
                    accent = noteDraft.isNotBlank(),
                    onClick = { IslandRepository.pinNote(noteDraft) }
                )
                if (!settings.pinnedNote.isNullOrBlank()) {
                    NothingPillButton(
                        label = "CLEAR",
                        onClick = {
                            noteDraft = ""
                            IslandRepository.pinNote(null)
                        }
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf("DEEP FOCUS", "CALL BACK 18:00", "GATE B12").forEach { preset ->
                    Surface(
                        modifier = Modifier.clickable {
                            noteDraft = preset
                            IslandRepository.pinNote(preset)
                        },
                        shape = RoundedCornerShape(12.dp),
                        color = VoidHighlight,
                        border = BorderStroke(1.dp, HairlineBorder)
                    ) {
                        Text(
                            text = preset,
                            color = TechnicalGrayLight,
                            fontSize = 10.sp,
                            fontFamily = NothingMonoFontFamily,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
            }
        }

        // Per-App Rules (Notification Blacklist + Auto Touch Guard Apps)
        NothingCard {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showAppRules = !showAppRules },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    DotMatrixText(
                        text = "APP FILTERS & GUARD APPS",
                        color = TechnicalGrayLight,
                        dotSize = 1.6.dp,
                        dotSpacing = 0.85.dp,
                        charSpacing = 2.0.dp
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Muted: ${settings.blockedNotificationPackages.size} • Auto-Guard: ${settings.touchGuardPackages.size} apps",
                        color = TechnicalGray,
                        fontSize = 11.sp,
                        fontFamily = NothingMonoFontFamily
                    )
                }
                NothingPillButton(
                    label = if (showAppRules) "HIDE" else "MANAGE",
                    onClick = { showAppRules = !showAppRules }
                )
            }

            if (showAppRules) {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(36.dp),
                    shape = RoundedCornerShape(12.dp),
                    color = VoidElevated,
                    border = BorderStroke(1.dp, HairlineBorderActive)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (appSearchQuery.isEmpty()) {
                            Text(
                                text = "Filter installed apps...",
                                color = TechnicalGray,
                                fontSize = 12.sp,
                                fontFamily = NothingMonoFontFamily
                            )
                        }
                        BasicTextField(
                            value = appSearchQuery,
                            onValueChange = { appSearchQuery = it },
                            singleLine = true,
                            textStyle = TextStyle(
                                color = NothingWhite,
                                fontSize = 12.sp,
                                fontFamily = NothingMonoFontFamily
                            ),
                            cursorBrush = SolidColor(NothingRed),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                val filteredApps = installedApps.filter {
                    appSearchQuery.isBlank() ||
                        it.label.contains(appSearchQuery, ignoreCase = true) ||
                        it.packageName.contains(appSearchQuery, ignoreCase = true)
                }.take(18)

                if (installedApps.isEmpty()) {
                    Text(
                        text = "Loading installed apps...",
                        color = TechnicalGray,
                        fontSize = 11.sp,
                        fontFamily = NothingMonoFontFamily
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        filteredApps.forEach { app ->
                            val isMuted = app.packageName in settings.blockedNotificationPackages
                            val isGuard = app.packageName in settings.touchGuardPackages
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                    Text(
                                        text = app.label,
                                        color = NothingWhite,
                                        fontSize = 13.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = app.packageName,
                                        color = TechnicalGray,
                                        fontSize = 10.sp,
                                        fontFamily = NothingMonoFontFamily,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    SmallToggleChip(
                                        label = if (isMuted) "MUTED" else "ALLOW",
                                        active = isMuted,
                                        onClick = { IslandRepository.toggleBlockedNotificationPackage(app.packageName) }
                                    )
                                    SmallToggleChip(
                                        label = "GUARD",
                                        active = isGuard,
                                        onClick = { IslandRepository.toggleTouchGuardPackage(app.packageName) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Test Lab
        NothingCard {
            DotMatrixText(
                text = "TEST LAB",
                color = TechnicalGrayLight,
                dotSize = 1.7.dp,
                dotSpacing = 0.9.dp,
                charSpacing = 2.5.dp
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Simulate real-time states on Live Stage & overlay. Long-press pill for Quick Hub 2.0.",
                color = TechnicalGray,
                fontSize = 12.sp
            )
            Spacer(modifier = Modifier.height(12.dp))

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                NothingPillButton(label = "MUSIC", onClick = TestLabController::triggerMedia)
                NothingPillButton(label = "TIMER", onClick = TestLabController::triggerTimer)
                NothingPillButton(label = "POMO", onClick = TestLabController::triggerPomodoro)
                NothingPillButton(label = "DOWNLOAD", onClick = TestLabController::triggerDownload)
                NothingPillButton(label = "OTP", accent = true, onClick = TestLabController::triggerOtp)
                NothingPillButton(label = "NAV", onClick = TestLabController::triggerNavigation)
                NothingPillButton(label = "ALERT", onClick = TestLabController::triggerNotification)
                NothingPillButton(label = "EARBUDS", onClick = TestLabController::triggerBluetooth)
                NothingPillButton(label = "CHARGE", onClick = TestLabController::triggerCharging)
                NothingPillButton(label = "VOLUME", onClick = TestLabController::triggerVolume)
                NothingPillButton(label = "HANDOFF", onClick = TestLabController::triggerHandoff)
                NothingPillButton(label = "MIC/CAM", accent = true, onClick = TestLabController::triggerPrivacy)
                NothingPillButton(label = "RED REC", accent = true, onClick = TestLabController::triggerCriticalAlert)
                NothingPillButton(label = "IDLE", onClick = TestLabController::resetToIdle)
            }
        }

        // Permissions Checklist
        NothingCard {
            DotMatrixText(
                text = "PERMISSIONS",
                color = TechnicalGrayLight,
                dotSize = 1.7.dp,
                dotSpacing = 0.9.dp,
                charSpacing = 2.5.dp
            )
            Spacer(modifier = Modifier.height(12.dp))

            PermissionRow(
                title = "Always on top of everything",
                subtitle = "Accessibility layer draws above status bar & VPN icon. If blocked: INFO -> Allow restricted settings.",
                granted = permissions.accessibilityOverlayGranted,
                onAction = onRequestAccessibility,
                secondaryLabel = if (!permissions.accessibilityOverlayGranted) "INFO" else null,
                onSecondaryAction = onOpenAppInfo
            )
            NothingDotDivider(modifier = Modifier.padding(vertical = 10.dp))

            PermissionRow(
                title = "Display over other apps",
                subtitle = "Standard overlay permission (TYPE_APPLICATION_OVERLAY)",
                granted = permissions.overlayGranted,
                onAction = onRequestOverlay
            )
            NothingDotDivider(modifier = Modifier.padding(vertical = 10.dp))

            PermissionRow(
                title = "Notification access",
                subtitle = "Required for live alerts, quick replies, downloads, OTP copy, timers & media",
                granted = permissions.notificationListenerGranted,
                onAction = onRequestNotificationListener
            )
            NothingDotDivider(modifier = Modifier.padding(vertical = 10.dp))

            PermissionRow(
                title = "Audio FFT Visualizer",
                subtitle = "Optional RECORD_AUDIO lets equalizer & 13x13 Glyph Matrix react to real music bass",
                granted = permissions.recordAudioGranted,
                onAction = onRequestRecordAudio
            )
            NothingDotDivider(modifier = Modifier.padding(vertical = 10.dp))

            PermissionRow(
                title = "Modify system settings",
                subtitle = "Allows Quick Hub 2.0 dot-slider to adjust screen brightness",
                granted = permissions.writeSettingsGranted,
                onAction = onRequestWriteSettings
            )
            NothingDotDivider(modifier = Modifier.padding(vertical = 10.dp))

            PermissionRow(
                title = "Post notifications",
                subtitle = "Foreground service reliability on Android 13-16",
                granted = permissions.postNotificationsGranted,
                onAction = onRequestPostNotifications
            )
            NothingDotDivider(modifier = Modifier.padding(vertical = 10.dp))

            PermissionRow(
                title = "Bluetooth devices",
                subtitle = "Detects Nothing Ear / headset connections",
                granted = permissions.bluetoothConnectGranted,
                onAction = onRequestBluetooth
            )
            NothingDotDivider(modifier = Modifier.padding(vertical = 10.dp))

            PermissionRow(
                title = "Unrestricted battery",
                subtitle = "Prevents Nothing OS from killing the overlay service",
                granted = permissions.batteryUnrestricted,
                onAction = onRequestBatteryUnrestricted
            )
        }

        // Calibration for Nothing Phone (4a) Pro
        NothingCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                DotMatrixText(
                    text = "CUTOUT CALIBRATION",
                    color = TechnicalGrayLight,
                    dotSize = 1.7.dp,
                    dotSpacing = 0.9.dp,
                    charSpacing = 2.5.dp
                )
                Text(
                    text = "AUTO RESET",
                    color = NothingRed,
                    fontFamily = NothingMonoFontFamily,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickable {
                        SettingsRepository.resetToAutoCutout(uiState.cutoutMetrics)
                    }
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            val cm = uiState.cutoutMetrics
            Text(
                text = String.format(
                    Locale.US,
                    "%dx%d px • %s • Cutout %.0fx%.0f dp",
                    cm.screenWidthPx,
                    cm.screenHeightPx,
                    if (cm.isDetectedFromHardware) "HARDWARE CUTOUT" else "4A PRO PRESET",
                    cm.cutoutWidthDp,
                    cm.cutoutHeightDp
                ),
                color = TechnicalGray,
                fontFamily = NothingMonoFontFamily,
                fontSize = 10.sp
            )
            Spacer(modifier = Modifier.height(12.dp))

            CalibrationSlider(
                label = "Horizontal Offset (X)",
                value = settings.offsetXdp,
                valueRange = -40f..40f,
                unit = "dp",
                onValueChange = { v -> SettingsRepository.update { it.copy(offsetXdp = v) } }
            )
            CalibrationSlider(
                label = "Top Offset (Y)",
                value = settings.offsetYdp,
                valueRange = 0f..36f,
                unit = "dp",
                onValueChange = { v -> SettingsRepository.update { it.copy(offsetYdp = v) } }
            )
            CalibrationSlider(
                label = "Center Camera Gap",
                value = settings.cutoutGapDp,
                valueRange = 32f..68f,
                unit = "dp",
                onValueChange = { v -> SettingsRepository.update { it.copy(cutoutGapDp = v) } }
            )
            CalibrationSlider(
                label = "Island Scale",
                value = settings.scale * 100f,
                valueRange = 85f..125f,
                unit = "%",
                onValueChange = { v -> SettingsRepository.update { it.copy(scale = v / 100f) } }
            )
            CalibrationSlider(
                label = "Idle Width",
                value = settings.idleWidthDp,
                valueRange = 80f..170f,
                unit = "dp",
                onValueChange = { v -> SettingsRepository.update { it.copy(idleWidthDp = v) } }
            )
            CalibrationSlider(
                label = "Idle Height",
                value = settings.idleHeightDp,
                valueRange = 26f..46f,
                unit = "dp",
                onValueChange = { v -> SettingsRepository.update { it.copy(idleHeightDp = v) } }
            )
            CalibrationSlider(
                label = "Corner Radius",
                value = settings.cornerRadiusDp,
                valueRange = 12f..32f,
                unit = "dp",
                onValueChange = { v -> SettingsRepository.update { it.copy(cornerRadiusDp = v) } }
            )
        }

        // Gestures & Modules
        NothingCard {
            DotMatrixText(
                text = "GESTURES & MODULES",
                color = TechnicalGrayLight,
                dotSize = 1.7.dp,
                dotSpacing = 0.9.dp,
                charSpacing = 2.5.dp
            )
            Spacer(modifier = Modifier.height(10.dp))

            GestureSelectorRow(
                label = "Swipe Left / Right",
                action = settings.swipeHorizontalAction,
                onCycle = {
                    val next = IslandSwipeAction.entries[(settings.swipeHorizontalAction.ordinal + 1) % IslandSwipeAction.entries.size]
                    SettingsRepository.update { it.copy(swipeHorizontalAction = next) }
                }
            )
            GestureSelectorRow(
                label = "Swipe Up",
                action = settings.swipeUpAction,
                onCycle = {
                    val next = IslandSwipeAction.entries[(settings.swipeUpAction.ordinal + 1) % IslandSwipeAction.entries.size]
                    SettingsRepository.update { it.copy(swipeUpAction = next) }
                }
            )

            NothingDotDivider(modifier = Modifier.padding(vertical = 8.dp))

            ModuleToggleRow(
                title = "Always Frosted Glass (Optional)",
                subtitle = "Default is Pure Black; translucent glass automatically activates in fullscreen games & video",
                checked = settings.islandStyle == IslandStyle.FROSTED_GLASS,
                onCheckedChange = { c ->
                    SettingsRepository.update {
                        it.copy(islandStyle = if (c) IslandStyle.FROSTED_GLASS else IslandStyle.PURE_BLACK)
                    }
                }
            )
            ModuleToggleRow(
                title = "Smart Touch Guard (Fullscreen Auto)",
                subtitle = "Auto-lock & turn capsule into subtle glass inside fullscreen games, videos & selected Guard apps",
                checked = settings.smartTouchGuard,
                onCheckedChange = { c -> SettingsRepository.update { it.copy(smartTouchGuard = c) } }
            )
            ModuleToggleRow(
                title = "Real Audio FFT Visualizer",
                subtitle = "Drive equalizer bars, contour wave & 13x13 matrix from live music spectrum",
                checked = settings.enableAudioVisualizer,
                onCheckedChange = { c -> SettingsRepository.update { it.copy(enableAudioVisualizer = c) } }
            )
            ModuleToggleRow(
                title = "Download Network Speed",
                subtitle = "Show live MB/s / KB/s download speed during active file downloads",
                checked = settings.enableNetworkSpeed,
                onCheckedChange = { c -> SettingsRepository.update { it.copy(enableNetworkSpeed = c) } }
            )
            ModuleToggleRow(
                title = "Show pill when idle",
                subtitle = "Keep subtle capsule around cutout vs active-events only",
                checked = settings.showWhenIdle,
                onCheckedChange = { c -> SettingsRepository.update { it.copy(showWhenIdle = c) } }
            )
            ModuleToggleRow(
                title = "Nothing Red accent",
                subtitle = "Signature red live indicators & attention signals",
                checked = settings.useRedAccent,
                onCheckedChange = { c -> SettingsRepository.update { it.copy(useRedAccent = c) } }
            )
            ModuleToggleRow(
                title = "Download Progress Live Activity",
                subtitle = "Track active downloads along Rim Progress Halo with DONE state",
                checked = settings.enableDownloads,
                onCheckedChange = { c -> SettingsRepository.update { it.copy(enableDownloads = c) } }
            )
            ModuleToggleRow(
                title = "OTP One-Tap Copy",
                subtitle = "Auto-detect 4–8 digit verification codes from SMS & banks with 1-tap COPY",
                checked = settings.enableOtpDetection,
                onCheckedChange = { c -> SettingsRepository.update { it.copy(enableOtpDetection = c) } }
            )
            ModuleToggleRow(
                title = "Music & Media",
                subtitle = "Dot-matrix equalizer & playback controls",
                checked = settings.enableMedia,
                onCheckedChange = { c -> SettingsRepository.update { it.copy(enableMedia = c) } }
            )
            ModuleToggleRow(
                title = "Timers & Alarms",
                subtitle = "Countdown display with Pause / Reset actions",
                checked = settings.enableTimers,
                onCheckedChange = { c -> SettingsRepository.update { it.copy(enableTimers = c) } }
            )
            ModuleToggleRow(
                title = "Notifications",
                subtitle = "Morph incoming alerts into the island",
                checked = settings.enableNotifications,
                onCheckedChange = { c -> SettingsRepository.update { it.copy(enableNotifications = c) } }
            )
            ModuleToggleRow(
                title = "Voice Calls",
                subtitle = "Live red dot indicator & call timer",
                checked = settings.enableCalls,
                onCheckedChange = { c -> SettingsRepository.update { it.copy(enableCalls = c) } }
            )
            ModuleToggleRow(
                title = "Charging Status & ETA",
                subtitle = "Dot-matrix battery meter with ~W / mA, °C & remaining charge time",
                checked = settings.enableCharging,
                onCheckedChange = { c -> SettingsRepository.update { it.copy(enableCharging = c) } }
            )
            ModuleToggleRow(
                title = "Bluetooth / Headphones",
                subtitle = "Connection alerts for Nothing Ear & wired headsets",
                checked = settings.enableBluetooth,
                onCheckedChange = { c -> SettingsRepository.update { it.copy(enableBluetooth = c) } }
            )
            ModuleToggleRow(
                title = "Sound & DND Profile",
                subtitle = "Silent / Vibrate / Ring / DND badge",
                checked = settings.enableRinger,
                onCheckedChange = { c -> SettingsRepository.update { it.copy(enableRinger = c) } }
            )
            ModuleToggleRow(
                title = "Volume HUD",
                subtitle = "Dot-matrix volume slider on hardware key press",
                checked = settings.enableVolume,
                onCheckedChange = { c -> SettingsRepository.update { it.copy(enableVolume = c) } }
            )
            ModuleToggleRow(
                title = "Smart App Handoff",
                subtitle = "Auto-expand Live Activity when minimizing music or timer app",
                checked = settings.smartHandoff,
                onCheckedChange = { c -> SettingsRepository.update { it.copy(smartHandoff = c) } }
            )
            ModuleToggleRow(
                title = "Music Contour Glow",
                subtitle = "Curved album-colored equalizer wave contour rippling around the pill",
                checked = settings.musicContourGlow,
                onCheckedChange = { c -> SettingsRepository.update { it.copy(musicContourGlow = c) } }
            )
            ModuleToggleRow(
                title = "Rim Progress Halo",
                subtitle = "Perimeter progress trace along capsule edges for music, timer, download & charge",
                checked = settings.rimProgressEnabled,
                onCheckedChange = { c -> SettingsRepository.update { it.copy(rimProgressEnabled = c) } }
            )
            ModuleToggleRow(
                title = "Navigation Alerts",
                subtitle = "Turn-by-turn distance & maneuvers from Maps / Navigator",
                checked = settings.enableNavigation,
                onCheckedChange = { c -> SettingsRepository.update { it.copy(enableNavigation = c) } }
            )
            ModuleToggleRow(
                title = "Mic & Cam Privacy Tally",
                subtitle = "Red REC indicator with live MM:SS mic timer & debounced camera detection",
                checked = settings.enablePrivacyIndicators,
                onCheckedChange = { c -> SettingsRepository.update { it.copy(enablePrivacyIndicators = c) } }
            )
            ModuleToggleRow(
                title = "Dynamic Album Tint",
                subtitle = "Adapt vinyl ring & equalizer peaks to album cover colors",
                checked = settings.dynamicAlbumTint,
                onCheckedChange = { c -> SettingsRepository.update { it.copy(dynamicAlbumTint = c) } }
            )
            ModuleToggleRow(
                title = "Hide in landscape",
                subtitle = "Conceal centered island in landscape (turn off to keep Smart Touch Guard glass pill)",
                checked = settings.hideInLandscape,
                onCheckedChange = { c -> SettingsRepository.update { it.copy(hideInLandscape = c) } }
            )
            ModuleToggleRow(
                title = "Eco Cooling Mode",
                subtitle = "Throttle visualizer frame cadence & simplify contour halo (auto-on in Battery Saver)",
                checked = settings.ecoMode,
                onCheckedChange = { c -> SettingsRepository.update { it.copy(ecoMode = c) } }
            )
            ModuleToggleRow(
                title = "Start on Boot",
                subtitle = "Launch overlay automatically after restart",
                checked = settings.startOnBoot,
                onCheckedChange = { c -> SettingsRepository.update { it.copy(startOnBoot = c) } }
            )

            NothingDotDivider(modifier = Modifier.padding(vertical = 8.dp))

            CalibrationSlider(
                label = "Alert Auto-Hide",
                value = settings.autoCollapseSeconds.toFloat(),
                valueRange = 2f..12f,
                unit = "s",
                onValueChange = { v ->
                    SettingsRepository.update { it.copy(autoCollapseSeconds = v.roundToInt()) }
                }
            )
        }

        Spacer(modifier = Modifier.height(12.dp))
    }
}

private fun loadLaunchableApps(pm: PackageManager, selfPkg: String): List<InstalledAppEntry> {
    val query = Intent(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) }
    val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        pm.queryIntentActivities(query, PackageManager.ResolveInfoFlags.of(0L))
    } else {
        @Suppress("DEPRECATION")
        pm.queryIntentActivities(query, 0)
    }
    return resolved
        .mapNotNull { info ->
            val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
            if (pkg == selfPkg) return@mapNotNull null
            val label = info.loadLabel(pm)?.toString()?.takeIf { it.isNotBlank() } ?: pkg
            InstalledAppEntry(packageName = pkg, label = label)
        }
        .distinctBy { it.packageName }
        .sortedBy { it.label.lowercase() }
}

@Composable
private fun GestureSelectorRow(
    label: String,
    action: IslandSwipeAction,
    onCycle: () -> Unit
) {
    val actionLabel = when (action) {
        IslandSwipeAction.DISMISS_OR_SKIP -> "DISMISS / SKIP"
        IslandSwipeAction.EXPAND_COLLAPSE -> "EXPAND / COLLAPSE"
        IslandSwipeAction.QUICK_HUB -> "QUICK HUB"
        IslandSwipeAction.DISABLED -> "DISABLED"
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = NothingWhite,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium
        )
        SmallToggleChip(
            label = actionLabel,
            active = action != IslandSwipeAction.DISABLED,
            onClick = onCycle
        )
    }
}

@Composable
private fun SmallToggleChip(
    label: String,
    active: Boolean,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .height(26.dp)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(13.dp),
        color = if (active) NothingRed else VoidElevated,
        border = BorderStroke(1.dp, if (active) NothingRed else HairlineBorderActive)
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 10.dp),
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
private fun StageGridBackdrop(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val step = 18.dp.toPx()
        val r = 0.85.dp.toPx()
        var y = step / 2f
        while (y < size.height) {
            var x = step / 2f
            while (x < size.width) {
                drawCircle(
                    color = Color.White.copy(alpha = 0.06f),
                    radius = r,
                    center = Offset(x, y)
                )
                x += step
            }
            y += step
        }
    }
}

@Composable
private fun GlyphMatrixMiniPreview(
    content: IslandContent,
    enabled: Boolean,
    brightnessPercent: Int = 100,
    spectrumBands: List<Float> = emptyList()
) {
    var phase by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(content, enabled) {
        if (!enabled) return@LaunchedEffect
        while (true) {
            delay(180L)
            phase += 0.4f
        }
    }
    val frame = remember(content, enabled, phase, brightnessPercent, spectrumBands) {
        if (!enabled) {
            null
        } else {
            GlyphMatrixRenderer.renderFrame(
                content = content,
                matrixLength = 13,
                phase = phase,
                brightnessPercent = brightnessPercent,
                spectrumBands = spectrumBands
            )
        }
    }

    Surface(
        modifier = Modifier.size(58.dp),
        shape = CircleShape,
        color = PureBlack,
        border = BorderStroke(1.dp, if (frame != null) NothingWhite.copy(alpha = 0.45f) else HairlineBorderActive)
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .padding(7.dp)
        ) {
            val step = size.width / 13f
            val r = step * 0.36f
            for (row in 0 until 13) {
                for (col in 0 until 13) {
                    val dx = col - 6
                    val dy = row - 6
                    if (dx * dx + dy * dy > 43) continue
                    val brightness = frame?.get(row * 13 + col) ?: 0
                    val color = if (brightness > 0) {
                        NothingWhite.copy(alpha = (brightness / 255f).coerceIn(0.18f, 1f))
                    } else {
                        HairlineBorder.copy(alpha = 0.45f)
                    }
                    drawCircle(
                        color = color,
                        radius = r,
                        center = Offset(col * step + step / 2f, row * step + step / 2f)
                    )
                }
            }
        }
    }
}

@Composable
private fun StatusChip(label: String, color: Color) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = PureBlack,
        border = BorderStroke(1.dp, color.copy(alpha = 0.55f))
    ) {
        Box(modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)) {
            DotMatrixText(
                text = label,
                color = color,
                dotSize = 1.25.dp,
                dotSpacing = 0.6.dp,
                charSpacing = 1.6.dp
            )
        }
    }
}

@Composable
private fun PermissionRow(
    title: String,
    subtitle: String,
    granted: Boolean,
    onAction: () -> Unit,
    secondaryLabel: String? = null,
    onSecondaryAction: (() -> Unit)? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(
                text = title,
                color = NothingWhite,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                color = TechnicalGray,
                fontSize = 11.sp
            )
        }

        if (granted) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = VoidElevated,
                border = BorderStroke(1.dp, NothingGreen.copy(alpha = 0.5f))
            ) {
                Box(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                    DotMatrixText(
                        text = "OK",
                        color = NothingGreen,
                        dotSize = 1.4.dp,
                        dotSpacing = 0.7.dp,
                        charSpacing = 2.dp
                    )
                }
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (secondaryLabel != null && onSecondaryAction != null) {
                    NothingPillButton(
                        label = secondaryLabel,
                        onClick = onSecondaryAction
                    )
                }
                NothingPillButton(
                    label = "GRANT",
                    accent = true,
                    onClick = onAction
                )
            }
        }
    }
}

@Composable
private fun CalibrationSlider(
    label: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    unit: String,
    onValueChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = label,
                color = NothingWhite,
                fontSize = 13.sp
            )
            Text(
                text = "${value.roundToInt()} $unit",
                color = TechnicalGrayLight,
                fontFamily = NothingMonoFontFamily,
                fontSize = 12.sp
            )
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            colors = SliderDefaults.colors(
                thumbColor = NothingRed,
                activeTrackColor = NothingWhite,
                inactiveTrackColor = HairlineBorder
            )
        )
    }
}

@Composable
private fun ModuleToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = title,
                color = NothingWhite,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = subtitle,
                color = TechnicalGray,
                fontSize = 11.sp
            )
        }
        NothingSwitch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun NothingSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        colors = SwitchDefaults.colors(
            checkedThumbColor = NothingWhite,
            checkedTrackColor = NothingRed,
            uncheckedThumbColor = TechnicalGrayLight,
            uncheckedTrackColor = VoidElevated,
            uncheckedBorderColor = HairlineBorderActive
        )
    )
}

@Composable
private fun NothingPillButton(
    label: String,
    modifier: Modifier = Modifier,
    accent: Boolean = false,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier
            .height(34.dp)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(17.dp),
        color = if (accent) NothingRed else VoidElevated,
        border = BorderStroke(1.dp, if (accent) NothingRed else HairlineBorderActive)
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 14.dp),
            contentAlignment = Alignment.Center
        ) {
            DotMatrixText(
                text = label,
                color = NothingWhite,
                dotSize = 1.35.dp,
                dotSpacing = 0.65.dp,
                charSpacing = 1.8.dp
            )
        }
    }
}

package com.example.nothingisland.data

import android.app.NotificationManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.TrafficStats
import android.os.Build
import android.provider.Settings
import com.example.nothingisland.model.CutoutMetrics
import com.example.nothingisland.model.GlyphMatrixStatus
import com.example.nothingisland.model.IslandContent
import com.example.nothingisland.model.IslandSettings
import com.example.nothingisland.model.IslandStateMachine
import com.example.nothingisland.model.IslandUiState
import com.example.nothingisland.settings.SettingsRepository
import com.example.nothingisland.util.PermissionHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

interface MediaActionDelegate {
    fun togglePlayPause()
    fun skipNext()
    fun skipPrevious()
    fun seekTo(positionMs: Long)
    fun openMediaApp(packageName: String)
}

interface NotificationActionDelegate {
    fun openNotification(key: String, packageName: String)
    fun dismissNotification(key: String)
    fun triggerNotificationAction(key: String, actionIndex: Int)
    fun sendQuickReply(key: String, replyText: String)
}

interface TimerActionDelegate {
    fun togglePauseResume(key: String)
    fun resetOrDismiss(key: String)
}

object IslandRepository {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val stateMachine = IslandStateMachine()

    private val _uiState = MutableStateFlow(IslandUiState())
    val uiState: StateFlow<IslandUiState> = _uiState.asStateFlow()

    private var transientJob: Job? = null
    private var notificationCollapseJob: Job? = null
    private var downloadDoneJob: Job? = null
    private var networkSpeedJob: Job? = null
    private var sandboxMediaJob: Job? = null
    private var sandboxTimerJob: Job? = null
    private var sandboxDownloadJob: Job? = null
    private var quickGlanceTimeoutJob: Job? = null
    private var handoffAutoCollapseJob: Job? = null
    private var pausedMediaIdleJob: Job? = null
    private var lowBatteryAlerted: Boolean = false
    private var dismissedPausedTrackSig: String? = null
    private var isPomodoroSession: Boolean = false
    private var pomodoroPhase: String = "FOCUS"
    internal var pausedMediaIdleDelayMs: Long = 3000L

    private val ignoredForegroundPackages = setOf(
        "com.example.nothingisland",
        "com.android.systemui",
        "android",
        "com.google.android.gms",
        "com.android.vending",
        "com.google.android.permissioncontroller",
        "com.android.permissioncontroller",
        "com.android.packageinstaller"
    )

    private val knownGameOrVideoPackages = setOf(
        "com.google.android.youtube",
        "com.netflix.mediaclient",
        "com.zhiliaoapp.musically",
        "com.ss.android.ugc.trill",
        "tv.twitch.android.app",
        "com.miHoYo.GenshinImpact",
        "com.supercell.brawlstars",
        "com.supercell.clashroyale",
        "com.tencent.ig",
        "com.activision.callofduty.shooter",
        "com.dts.freefireth",
        "com.roblox.client",
        "com.mojang.minecraftpe"
    )

    private fun isTransientForegroundPackage(pkg: String): Boolean {
        if (pkg in ignoredForegroundPackages) return true
        return pkg.contains("inputmethod", ignoreCase = true) ||
            pkg.contains("keyboard", ignoreCase = true) ||
            pkg.contains("gboard", ignoreCase = true) ||
            pkg.contains("swiftkey", ignoreCase = true) ||
            pkg.contains("biometric", ignoreCase = true) ||
            pkg.contains("autofill", ignoreCase = true) ||
            pkg.contains("permissioncontroller", ignoreCase = true) ||
            pkg.contains("packageinstaller", ignoreCase = true)
    }

    @Volatile
    var mediaDelegate: MediaActionDelegate? = null

    @Volatile
    var notificationDelegate: NotificationActionDelegate? = null

    @Volatile
    var timerDelegate: TimerActionDelegate? = null

    @Volatile
    var onTorchCameraActivatedListener: ((String) -> Unit)? = null

    @Volatile
    private var torchCameraId: String? = null

    @Volatile
    private var lastKnownSoundMode: String = "RING"

    @Volatile
    private var suppressRingerTransientUntilMs: Long = 0L

    @Volatile
    private var suppressVolumeTransientUntilMs: Long = 0L

    @Volatile
    private var torchCallbackRegistered: Boolean = false

    private var persistentTorchCallback: CameraManager.TorchCallback? = null
    private val activeTorchCameraIds = mutableSetOf<String>()
    private val recentlyTorchDisabledUntilMs = mutableMapOf<String, Long>()

    fun setServiceRunning(running: Boolean) {
        _uiState.value = _uiState.value.copy(isServiceRunning = running)
    }

    fun setAccessibilityOverlayActive(active: Boolean) {
        _uiState.value = _uiState.value.copy(isAccessibilityOverlayActive = active)
    }

    fun setNotificationListenerConnected(connected: Boolean) {
        _uiState.value = _uiState.value.copy(isNotificationListenerConnected = connected)
    }

    fun setGlyphStatus(status: GlyphMatrixStatus, diagnostic: String? = null) {
        val current = _uiState.value
        val nextDiag = diagnostic ?: current.glyphDiagnostic
        if (current.glyphStatus != status || current.glyphDiagnostic != nextDiag) {
            _uiState.value = current.copy(glyphStatus = status, glyphDiagnostic = nextDiag)
        }
    }

    fun updateAudioSpectrum(bands: List<Float>, bassLevel: Float, isLiveFft: Boolean) {
        _uiState.value = _uiState.value.copy(
            spectrumBands = bands,
            bassLevel = bassLevel.coerceIn(0f, 1f),
            isLiveAudioFft = isLiveFft
        )
    }

    fun setScreenInteractive(interactive: Boolean) {
        _uiState.value = _uiState.value.copy(isScreenInteractive = interactive)
        if (!interactive) {
            collapseOnly()
        }
    }

    fun setPowerSaveActive(active: Boolean) {
        if (_uiState.value.isPowerSaveActive != active) {
            _uiState.value = _uiState.value.copy(isPowerSaveActive = active)
        }
    }

    fun setLandscape(landscape: Boolean) {
        synchronized(this) {
            if (_uiState.value.isLandscape != landscape) {
                _uiState.value = _uiState.value.copy(isLandscape = landscape)
                recomputeTouchGuardLocked(SettingsRepository.settings.value)
            }
        }
    }

    fun syncPinnedNoteFromSettings(note: String?) {
        val clean = note?.trim()?.takeIf { it.isNotEmpty() }
        synchronized(this) {
            stateMachine.setPinnedNote(clean)
            _uiState.value = _uiState.value.copy(pinnedNote = clean)
            publishLocked()
        }
    }

    fun pinNote(note: String?) {
        val clean = note?.trim()?.takeIf { it.isNotEmpty() }
        SettingsRepository.update { it.copy(pinnedNote = clean) }
        synchronized(this) {
            stateMachine.setPinnedNote(clean)
            stateMachine.updateQuickGlance(pinnedNote = clean)
            _uiState.value = _uiState.value.copy(pinnedNote = clean)
            publishLocked()
        }
    }

    fun applySettingsFilter(settings: IslandSettings) {
        synchronized(this) {
            if (!settings.enableMedia) {
                sandboxMediaJob?.cancel()
                stateMachine.setMedia(null)
            }
            if (!settings.enableTimers) {
                sandboxTimerJob?.cancel()
                stateMachine.setActiveTimer(null)
            }
            if (!settings.enableNotifications) {
                notificationCollapseJob?.cancel()
                stateMachine.setNotification(null)
            }
            if (!settings.enableDownloads) {
                downloadDoneJob?.cancel()
                sandboxDownloadJob?.cancel()
                stateMachine.setDownload(null)
            }
            if (!settings.enableCalls) {
                stateMachine.setActiveCall(null)
            }
            if (!settings.enableCharging && stateMachine.transientSystem is IslandContent.ChargingEvent) {
                transientJob?.cancel()
                stateMachine.setTransientSystem(null)
            }
            if (!settings.enableBluetooth && stateMachine.transientSystem is IslandContent.BluetoothEvent) {
                transientJob?.cancel()
                stateMachine.setTransientSystem(null)
            }
            if (!settings.enableRinger && stateMachine.transientSystem is IslandContent.RingerEvent) {
                transientJob?.cancel()
                stateMachine.setTransientSystem(null)
            }
            if (!settings.enableVolume && stateMachine.transientSystem is IslandContent.VolumeEvent) {
                transientJob?.cancel()
                stateMachine.setTransientSystem(null)
            }
            if (!settings.enableNavigation) {
                stateMachine.setNavigation(null)
            }
            if (!settings.enablePrivacyIndicators) {
                stateMachine.setPrivacyEvent(null)
            }
            val cleanNote = settings.pinnedNote?.trim()?.takeIf { it.isNotEmpty() }
            stateMachine.setPinnedNote(cleanNote)
            _uiState.value = _uiState.value.copy(pinnedNote = cleanNote)
            recomputeTouchGuardLocked(settings)

            if (!settings.enabled) {
                quickGlanceTimeoutJob?.cancel()
                handoffAutoCollapseJob?.cancel()
                stateMachine.collapseOnly()
            }
            publishLocked()
        }
    }

    fun onForegroundAppChanged(packageName: String?, isFullscreen: Boolean = false) {
        val nextPkg = packageName?.takeIf { it.isNotBlank() } ?: return
        if (isTransientForegroundPackage(nextPkg)) return
        val prevPkg = _uiState.value.foregroundPackage
        val prevFullscreen = _uiState.value.isFullscreenApp
        val settings = SettingsRepository.settings.value
        val effectiveFullscreen = isFullscreen ||
            nextPkg in settings.touchGuardPackages ||
            (nextPkg in knownGameOrVideoPackages && _uiState.value.isLandscape)
        if (prevPkg == nextPkg && prevFullscreen == effectiveFullscreen) return

        var shouldScheduleHandoffCollapse = false

        synchronized(this) {
            _uiState.value = _uiState.value.copy(
                foregroundPackage = nextPkg,
                isFullscreenApp = effectiveFullscreen
            )
            recomputeTouchGuardLocked(settings)

            if (!settings.smartHandoff || !settings.enabled) return

            val current = stateMachine.resolveContent()
            val media = stateMachine.activeMedia
            val timer = stateMachine.activeTimer

            if ((media != null && nextPkg == media.packageName && current is IslandContent.MediaPlayback && stateMachine.userExpanded) ||
                (timer != null && nextPkg == timer.packageName && current is IslandContent.TimerEvent && stateMachine.userExpanded)
            ) {
                handoffAutoCollapseJob?.cancel()
                if (stateMachine.collapseOnly()) {
                    publishLocked()
                }
                return
            }

            val leftMediaApp = prevPkg != null && media != null &&
                prevPkg == media.packageName && media.isPlaying && current is IslandContent.MediaPlayback
            val leftTimerApp = prevPkg != null && timer != null &&
                prevPkg == timer.packageName && timer.isRunning && current is IslandContent.TimerEvent

            if ((leftMediaApp || leftTimerApp) && stateMachine.expandForHandoff()) {
                publishLocked()
                shouldScheduleHandoffCollapse = true
            }
        }

        if (shouldScheduleHandoffCollapse) {
            scheduleHandoffCollapse()
        }
    }

    private fun recomputeTouchGuardLocked(settings: IslandSettings) {
        val state = _uiState.value
        val inGuardApp = state.foregroundPackage != null && state.foregroundPackage in settings.touchGuardPackages
        val active = state.manualTouchGuard ||
            (settings.smartTouchGuard && (state.isFullscreenApp || inGuardApp || (!settings.hideInLandscape && state.isLandscape)))
        if (state.isTouchGuardActive != active) {
            _uiState.value = state.copy(isTouchGuardActive = active)
        }
        if (stateMachine.quickGlance != null) {
            stateMachine.updateQuickGlance(touchGuardLocked = active)
        }
    }

    fun toggleBlockedNotificationPackage(packageName: String) {
        SettingsRepository.update { s ->
            val next = s.blockedNotificationPackages.toMutableSet()
            if (!next.add(packageName)) next.remove(packageName)
            s.copy(blockedNotificationPackages = next)
        }
    }

    fun toggleTouchGuardPackage(packageName: String) {
        SettingsRepository.update { s ->
            val next = s.touchGuardPackages.toMutableSet()
            if (!next.add(packageName)) next.remove(packageName)
            s.copy(touchGuardPackages = next)
        }
    }

    fun toggleManualTouchGuard() {
        synchronized(this) {
            val nextManual = !_uiState.value.manualTouchGuard
            _uiState.value = _uiState.value.copy(manualTouchGuard = nextManual)
            recomputeTouchGuardLocked(SettingsRepository.settings.value)
            publishLocked()
        }
        if (stateMachine.quickGlance != null) {
            scheduleQuickGlanceTimeout()
        }
    }

    fun setManualTouchGuard(enabled: Boolean) {
        synchronized(this) {
            _uiState.value = _uiState.value.copy(manualTouchGuard = enabled)
            recomputeTouchGuardLocked(SettingsRepository.settings.value)
            publishLocked()
        }
    }

    private fun scheduleHandoffCollapse() {
        handoffAutoCollapseJob?.cancel()
        handoffAutoCollapseJob = scope.launch {
            delay(3800L)
            synchronized(this@IslandRepository) {
                if (stateMachine.userExpanded && stateMachine.quickGlance == null) {
                    if (stateMachine.collapseOnly()) {
                        publishLocked()
                    }
                }
            }
        }
    }

    fun updateCutoutMetrics(metrics: CutoutMetrics) {
        _uiState.value = _uiState.value.copy(cutoutMetrics = metrics)
    }

    fun updateBattery(percent: Int, isCharging: Boolean) {
        val clamped = percent.coerceIn(0, 100)
        _uiState.value = _uiState.value.copy(
            batteryPercent = clamped,
            isCharging = isCharging
        )
        if (isCharging || clamped >= 20) {
            lowBatteryAlerted = false
        } else if (clamped <= 15 && !lowBatteryAlerted) {
            lowBatteryAlerted = true
            postCriticalAlert(
                IslandContent.CriticalAlert(
                    key = "sys_low_battery",
                    title = "LOW BATTERY ($clamped%)",
                    message = "Connect charger to maintain 144 Hz Nothing OS performance",
                    badge = "BAT",
                    isSandbox = false
                ),
                autoDismissMs = 5000L
            )
        }
    }

    fun postCriticalAlert(alert: IslandContent.CriticalAlert, autoDismissMs: Long = 8000L) {
        synchronized(this) {
            stateMachine.setCriticalAlert(alert)
            publishLocked()
        }
        if (autoDismissMs > 0L) {
            scope.launch {
                delay(autoDismissMs)
                synchronized(this@IslandRepository) {
                    if (stateMachine.criticalAlert?.key == alert.key) {
                        stateMachine.setCriticalAlert(null)
                        publishLocked()
                    }
                }
            }
        }
    }

    fun postChargingEvent(
        percent: Int,
        isCharging: Boolean,
        isFastCharging: Boolean,
        watts: Float? = null,
        currentMa: Int? = null,
        temperatureC: Float? = null,
        chargeEtaMinutes: Int? = null
    ) {
        updateBattery(percent, isCharging)
        if (!SettingsRepository.settings.value.enableCharging) return
        showTransient(
            IslandContent.ChargingEvent(
                percent = percent.coerceIn(0, 100),
                isCharging = isCharging,
                isFastCharging = isFastCharging || (watts != null && watts >= 15f),
                watts = watts,
                currentMa = currentMa,
                temperatureC = temperatureC,
                chargeEtaMinutes = chargeEtaMinutes
            ),
            durationMs = 4200L
        )
    }

    fun refreshChargingTelemetry(
        percent: Int,
        isCharging: Boolean,
        watts: Float?,
        currentMa: Int?,
        temperatureC: Float?,
        chargeEtaMinutes: Int? = null
    ) {
        synchronized(this) {
            val current = stateMachine.transientSystem as? IslandContent.ChargingEvent ?: return
            stateMachine.setTransientSystem(
                current.copy(
                    percent = percent.coerceIn(0, 100),
                    isCharging = isCharging,
                    isFastCharging = current.isFastCharging || (watts != null && watts >= 15f),
                    watts = watts ?: current.watts,
                    currentMa = currentMa ?: current.currentMa,
                    temperatureC = temperatureC ?: current.temperatureC,
                    chargeEtaMinutes = chargeEtaMinutes ?: current.chargeEtaMinutes
                )
            )
            publishLocked()
        }
    }

    fun postBluetoothEvent(deviceName: String, batteryPercent: Int?, isConnected: Boolean) {
        if (!SettingsRepository.settings.value.enableBluetooth) return
        showTransient(
            IslandContent.BluetoothEvent(
                deviceName = deviceName.ifBlank { "NOTHING EAR" },
                batteryPercent = batteryPercent,
                isConnected = isConnected
            ),
            durationMs = 3500L
        )
    }

    fun postRingerEvent(modeLabel: String) {
        lastKnownSoundMode = modeLabel
        synchronized(this) {
            if (stateMachine.quickGlance != null &&
                System.currentTimeMillis() < suppressRingerTransientUntilMs
            ) {
                stateMachine.updateQuickGlance(torchOn = _uiState.value.isTorchOn, soundModeLabel = modeLabel)
                publishLocked()
                return
            }
        }
        if (!SettingsRepository.settings.value.enableRinger) return
        showTransient(IslandContent.RingerEvent(modeLabel), durationMs = 2600L)
    }

    fun postVolumeEvent(streamLabel: String, percent: Int, isMuted: Boolean) {
        if (System.currentTimeMillis() < suppressVolumeTransientUntilMs) {
            synchronized(this) {
                if (stateMachine.quickGlance != null) {
                    stateMachine.updateQuickGlance(mediaVolumePercent = percent.coerceIn(0, 100))
                    publishLocked()
                }
            }
            return
        }
        if (!SettingsRepository.settings.value.enableVolume) return
        showTransient(
            IslandContent.VolumeEvent(
                streamLabel = streamLabel,
                levelPercent = percent.coerceIn(0, 100),
                isMuted = isMuted
            ),
            durationMs = 1800L
        )
    }

    fun syncDeviceAudioMode(context: Context) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        val label = when (am.ringerMode) {
            AudioManager.RINGER_MODE_SILENT -> "SILENT"
            AudioManager.RINGER_MODE_VIBRATE -> "VIBRATE"
            else -> "RING"
        }
        lastKnownSoundMode = label
        synchronized(this) {
            if (stateMachine.quickGlance != null) {
                stateMachine.updateQuickGlance(torchOn = _uiState.value.isTorchOn, soundModeLabel = label)
                publishLocked()
            }
        }
    }

    fun updateMedia(media: IslandContent.MediaPlayback?) {
        var shouldSchedulePauseIdle = false
        var shouldCancelPauseIdle = false
        synchronized(this) {
            if (media == null || !SettingsRepository.settings.value.enableMedia) {
                stateMachine.setMedia(null)
                dismissedPausedTrackSig = null
                shouldCancelPauseIdle = true
            } else {
                val trackSig = "${media.packageName}|${media.title}|${media.artist}"
                if (media.isPlaying) {
                    dismissedPausedTrackSig = null
                    stateMachine.setMedia(media)
                    shouldCancelPauseIdle = true
                } else {
                    if (trackSig == dismissedPausedTrackSig && stateMachine.activeMedia == null) {
                        return
                    }
                    stateMachine.setMedia(media)
                    shouldSchedulePauseIdle = true
                }
            }
            publishLocked()
        }
        if (shouldCancelPauseIdle) {
            pausedMediaIdleJob?.cancel()
        } else if (shouldSchedulePauseIdle && pausedMediaIdleJob?.isActive != true) {
            schedulePausedMediaIdle()
        }
    }

    private fun schedulePausedMediaIdle() {
        pausedMediaIdleJob?.cancel()
        pausedMediaIdleJob = scope.launch {
            delay(pausedMediaIdleDelayMs)
            synchronized(this@IslandRepository) {
                val m = stateMachine.activeMedia
                if (m != null && !m.isPlaying) {
                    dismissedPausedTrackSig = "${m.packageName}|${m.title}|${m.artist}"
                    stateMachine.setMedia(null)
                    publishLocked()
                }
            }
        }
    }

    fun postNotification(alert: IslandContent.NotificationAlert) {
        if (!SettingsRepository.settings.value.enableNotifications) return
        val hasOtp = alert.otpCode != null && SettingsRepository.settings.value.enableOtpDetection
        val normalizedAlert = if (hasOtp) alert else alert.copy(otpCode = null)
        synchronized(this) {
            stateMachine.setNotification(normalizedAlert)
            publishLocked()
        }

        notificationCollapseJob?.cancel()
        val collapseMs = if (hasOtp) {
            15_000L
        } else {
            (SettingsRepository.settings.value.autoCollapseSeconds.coerceIn(2, 15)) * 1000L
        }
        notificationCollapseJob = scope.launch {
            delay(collapseMs)
            synchronized(this@IslandRepository) {
                val active = stateMachine.activeNotification
                if (active?.key == normalizedAlert.key && (!stateMachine.userExpanded || hasOtp)) {
                    stateMachine.dismissNotificationByKey(normalizedAlert.key)
                    if (hasOtp) stateMachine.collapseOnly()
                    publishLocked()
                }
            }
        }
    }

    fun copyOtpCode(context: Context, key: String, code: String) {
        runCatching {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.setPrimaryClip(ClipData.newPlainText("OTP Code", code))
        }
        notificationCollapseJob?.cancel()
        synchronized(this) {
            stateMachine.dismissNotificationByKey(key)
            stateMachine.collapseOnly()
            publishLocked()
        }
        showTransient(
            IslandContent.RingerEvent(modeLabel = "COPIED $code"),
            durationMs = 1700L
        )
    }

    fun updateDownload(download: IslandContent.DownloadProgress) {
        if (!SettingsRepository.settings.value.enableDownloads) return
        downloadDoneJob?.cancel()
        synchronized(this) {
            val prevSpeed = stateMachine.activeDownload?.takeIf { it.key == download.key }?.speedBytesPerSec
            stateMachine.setDownload(download.copy(speedBytesPerSec = download.speedBytesPerSec ?: prevSpeed))
            publishLocked()
        }
        if (download.isCompleted) {
            networkSpeedJob?.cancel()
            scheduleDownloadDoneDismiss(download.key)
        } else if (!download.isSandbox && SettingsRepository.settings.value.enableNetworkSpeed) {
            ensureNetworkSpeedSampler(download.key)
        }
    }

    private fun ensureNetworkSpeedSampler(targetKey: String) {
        if (networkSpeedJob?.isActive == true) return
        networkSpeedJob = scope.launch {
            var prevRx = runCatching { TrafficStats.getTotalRxBytes() }.getOrDefault(TrafficStats.UNSUPPORTED.toLong())
            var prevMs = System.currentTimeMillis()
            while (isActive) {
                delay(1000L)
                val nowRx = runCatching { TrafficStats.getTotalRxBytes() }.getOrDefault(TrafficStats.UNSUPPORTED.toLong())
                val nowMs = System.currentTimeMillis()
                val dtMs = (nowMs - prevMs).coerceAtLeast(1L)
                val speed = if (prevRx >= 0L && nowRx >= prevRx && prevRx != TrafficStats.UNSUPPORTED.toLong()) {
                    ((nowRx - prevRx) * 1000L) / dtMs
                } else {
                    null
                }
                prevRx = nowRx
                prevMs = nowMs

                synchronized(this@IslandRepository) {
                    val active = stateMachine.activeDownload
                    if (active == null || active.key != targetKey || active.isCompleted || active.isSandbox) {
                        return@launch
                    }
                    if (speed != null) {
                        stateMachine.setDownload(active.copy(speedBytesPerSec = speed))
                        publishLocked()
                    }
                }
            }
        }
    }

    fun completeDownload(key: String, title: String? = null) {
        if (!SettingsRepository.settings.value.enableDownloads) return
        networkSpeedJob?.cancel()
        synchronized(this) {
            val existing = stateMachine.activeDownload ?: return
            if (existing.key != key) return
            stateMachine.setDownload(
                existing.copy(
                    title = title?.takeIf { it.isNotBlank() } ?: existing.title,
                    progress = existing.max.coerceAtLeast(100),
                    max = existing.max.coerceAtLeast(100),
                    isIndeterminate = false,
                    isCompleted = true,
                    speedBytesPerSec = null
                )
            )
            publishLocked()
        }
        scheduleDownloadDoneDismiss(key)
    }

    private fun scheduleDownloadDoneDismiss(key: String) {
        downloadDoneJob?.cancel()
        downloadDoneJob = scope.launch {
            delay(3500L)
            synchronized(this@IslandRepository) {
                if (stateMachine.activeDownload?.key == key && stateMachine.activeDownload?.isCompleted == true) {
                    stateMachine.setDownload(null)
                    publishLocked()
                }
            }
        }
    }

    fun removeNotification(key: String) {
        synchronized(this) {
            val activeDl = stateMachine.activeDownload
            if (activeDl != null && activeDl.key == key && activeDl.isCompleted) {
                // Keep the 3.5s "DONE" state visible even if system clears the download notification
                return
            }
            if (stateMachine.removeByKey(key)) {
                publishLocked()
            }
        }
    }

    fun updateCall(call: IslandContent.ActiveCall?) {
        synchronized(this) {
            if (call != null && !SettingsRepository.settings.value.enableCalls) {
                stateMachine.setActiveCall(null)
            } else {
                stateMachine.setActiveCall(call)
            }
            publishLocked()
        }
    }

    fun updateTimer(timer: IslandContent.TimerEvent?) {
        synchronized(this) {
            if (timer != null && !SettingsRepository.settings.value.enableTimers) {
                stateMachine.setActiveTimer(null)
            } else {
                stateMachine.setActiveTimer(timer)
            }
            publishLocked()
        }
    }

    fun updateNavigation(nav: IslandContent.NavigationEvent?) {
        synchronized(this) {
            if (nav != null && !SettingsRepository.settings.value.enableNavigation) {
                stateMachine.setNavigation(null)
            } else {
                stateMachine.setNavigation(nav)
            }
            publishLocked()
        }
    }

    fun updatePrivacyStatus(
        micActive: Boolean,
        cameraActive: Boolean,
        micStartTimeMs: Long? = null,
        isSandbox: Boolean = false
    ) {
        synchronized(this) {
            if ((!micActive && !cameraActive) || !SettingsRepository.settings.value.enablePrivacyIndicators) {
                if (stateMachine.activePrivacy?.isSandbox == isSandbox || !SettingsRepository.settings.value.enablePrivacyIndicators || !isSandbox) {
                    stateMachine.setPrivacyEvent(null)
                    publishLocked()
                }
                return
            }
            val effectiveMicStart = if (micActive) {
                micStartTimeMs ?: stateMachine.activePrivacy?.micStartTimeMs ?: System.currentTimeMillis()
            } else {
                null
            }
            stateMachine.setPrivacyEvent(
                IslandContent.PrivacyEvent(
                    key = if (isSandbox) "sandbox_privacy" else "sys_privacy",
                    micActive = micActive,
                    cameraActive = cameraActive,
                    micStartTimeMs = effectiveMicStart,
                    isSandbox = isSandbox
                )
            )
            publishLocked()
        }
    }

    fun initTorchMonitor(context: Context) {
        val cm = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return
        resolveTorchCameraId(cm)
        ensureTorchCallbackRegistered(cm)
    }

    fun releaseTorchMonitor(context: Context) {
        val cm = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
        val cb: CameraManager.TorchCallback?
        synchronized(this) {
            cb = persistentTorchCallback
            persistentTorchCallback = null
            torchCallbackRegistered = false
            activeTorchCameraIds.clear()
            recentlyTorchDisabledUntilMs.clear()
        }
        if (cm != null && cb != null) {
            runCatching { cm.unregisterTorchCallback(cb) }
        }
    }

    private fun resolveTorchCameraId(cm: CameraManager): String? {
        torchCameraId?.let { return it }
        val resolved = runCatching {
            cm.cameraIdList.firstOrNull { id ->
                val chars = cm.getCameraCharacteristics(id)
                val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                val facing = chars.get(CameraCharacteristics.LENS_FACING)
                hasFlash && facing == CameraCharacteristics.LENS_FACING_BACK
            } ?: cm.cameraIdList.firstOrNull { id ->
                cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
        }.getOrNull()
        if (resolved != null) {
            torchCameraId = resolved
        }
        return resolved
    }

    fun isTorchUsingCamera(cameraId: String): Boolean {
        val now = System.currentTimeMillis()
        synchronized(this) {
            if (cameraId in activeTorchCameraIds) return true
            val graceUntil = recentlyTorchDisabledUntilMs[cameraId]
            if (graceUntil != null) {
                if (now < graceUntil) return true
                recentlyTorchDisabledUntilMs.remove(cameraId)
            }
            return _uiState.value.isTorchOn && torchCameraId == cameraId
        }
    }

    fun openQuickGlanceOverActive(context: Context? = null) {
        handoffAutoCollapseJob?.cancel()
        val telemetry = context?.let { readQuickHubTelemetry(it) }
        synchronized(this) {
            stateMachine.openQuickGlance(
                torchOn = _uiState.value.isTorchOn,
                soundModeLabel = lastKnownSoundMode,
                mediaVolumePercent = telemetry?.first ?: stateMachine.quickGlance?.mediaVolumePercent ?: 50,
                brightnessPercent = telemetry?.second ?: stateMachine.quickGlance?.brightnessPercent ?: 50,
                canWriteBrightness = telemetry?.third ?: stateMachine.quickGlance?.canWriteBrightness ?: false,
                pinnedNote = _uiState.value.pinnedNote,
                touchGuardLocked = _uiState.value.isTouchGuardActive,
                allowOverActive = true
            )
            publishLocked()
        }
        scheduleQuickGlanceTimeout()
    }

    fun cycleNotification(delta: Int) {
        synchronized(this) {
            if (stateMachine.cycleNotification(delta)) {
                publishLocked()
            }
        }
    }

    fun triggerNotificationAction(actionIndex: Int) {
        val alert = synchronized(this) { stateMachine.activeNotification } ?: return
        if (!alert.isSandbox) {
            notificationDelegate?.triggerNotificationAction(alert.key, actionIndex)
        }
        synchronized(this) {
            stateMachine.dismissNotificationByKey(alert.key)
            stateMachine.collapseOnly()
            publishLocked()
        }
    }

    fun sendNotificationQuickReply(replyText: String) {
        val alert = synchronized(this) { stateMachine.activeNotification } ?: return
        if (!alert.isSandbox) {
            notificationDelegate?.sendQuickReply(alert.key, replyText)
        }
        synchronized(this) {
            stateMachine.dismissNotificationByKey(alert.key)
            stateMachine.collapseOnly()
            publishLocked()
        }
        showTransient(
            IslandContent.RingerEvent(modeLabel = "SENT: ${replyText.take(8)}"),
            durationMs = 1500L
        )
    }

    fun toggleExpansion(context: Context? = null) {
        handoffAutoCollapseJob?.cancel()
        var openedQuickGlance = false
        val telemetry = context?.let { readQuickHubTelemetry(it) }
        synchronized(this) {
            val current = stateMachine.resolveContent()
            if (current is IslandContent.Idle) {
                stateMachine.openQuickGlance(
                    torchOn = _uiState.value.isTorchOn,
                    soundModeLabel = lastKnownSoundMode,
                    mediaVolumePercent = telemetry?.first ?: 50,
                    brightnessPercent = telemetry?.second ?: 50,
                    canWriteBrightness = telemetry?.third ?: false,
                    pinnedNote = _uiState.value.pinnedNote,
                    touchGuardLocked = _uiState.value.isTouchGuardActive
                )
                publishLocked()
                openedQuickGlance = true
            } else if (stateMachine.toggleExpanded()) {
                publishLocked()
                if (stateMachine.resolveContent() !is IslandContent.QuickGlance) {
                    quickGlanceTimeoutJob?.cancel()
                }
            }
        }
        if (openedQuickGlance) {
            scheduleQuickGlanceTimeout()
        }
    }

    fun focusSecondaryMedia() {
        quickGlanceTimeoutJob?.cancel()
        synchronized(this) {
            stateMachine.focusMediaFromSatellite()
            publishLocked()
        }
    }

    fun toggleTorch(context: Context) {
        val cm = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return
        val camId = resolveTorchCameraId(cm) ?: return
        ensureTorchCallbackRegistered(cm)

        val nextTorch = !_uiState.value.isTorchOn
        val applied = runCatching {
            cm.setTorchMode(camId, nextTorch)
            true
        }.getOrDefault(false)
        if (applied) {
            synchronized(this) {
                if (nextTorch) {
                    activeTorchCameraIds.add(camId)
                    recentlyTorchDisabledUntilMs.remove(camId)
                } else {
                    activeTorchCameraIds.remove(camId)
                    recentlyTorchDisabledUntilMs[camId] = System.currentTimeMillis() + 500L
                }
                stateMachine.updateQuickGlance(torchOn = nextTorch)
                _uiState.value = _uiState.value.copy(isTorchOn = nextTorch)
                publishLocked()
            }
            if (nextTorch) {
                onTorchCameraActivatedListener?.invoke(camId)
            }
            scheduleQuickGlanceTimeout()
        }
    }

    private fun ensureTorchCallbackRegistered(cm: CameraManager) {
        synchronized(this) {
            if (torchCallbackRegistered) return
            torchCallbackRegistered = true
        }
        val callback = object : CameraManager.TorchCallback() {
            override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
                var activated = false
                synchronized(this@IslandRepository) {
                    if (enabled) {
                        activeTorchCameraIds.add(cameraId)
                        recentlyTorchDisabledUntilMs.remove(cameraId)
                        if (torchCameraId == null) torchCameraId = cameraId
                        activated = true
                    } else {
                        activeTorchCameraIds.remove(cameraId)
                        recentlyTorchDisabledUntilMs[cameraId] = System.currentTimeMillis() + 500L
                    }
                    val anyTorchOn = activeTorchCameraIds.isNotEmpty()
                    if (_uiState.value.isTorchOn != anyTorchOn) {
                        stateMachine.updateQuickGlance(torchOn = anyTorchOn)
                        _uiState.value = _uiState.value.copy(isTorchOn = anyTorchOn)
                        publishLocked()
                    }
                }
                if (activated) {
                    onTorchCameraActivatedListener?.invoke(cameraId)
                }
            }
        }
        persistentTorchCallback = callback
        runCatching {
            cm.registerTorchCallback(callback, null)
        }.onFailure {
            synchronized(this) {
                torchCallbackRegistered = false
                persistentTorchCallback = null
            }
        }
    }

    fun cycleSoundMode(context: Context) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        val canSilent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            nm?.isNotificationPolicyAccessGranted == true
        } else {
            true
        }
        val nextRinger = when (am.ringerMode) {
            AudioManager.RINGER_MODE_NORMAL -> AudioManager.RINGER_MODE_VIBRATE
            AudioManager.RINGER_MODE_VIBRATE ->
                if (canSilent) AudioManager.RINGER_MODE_SILENT else AudioManager.RINGER_MODE_NORMAL
            else -> AudioManager.RINGER_MODE_NORMAL
        }
        suppressRingerTransientUntilMs = System.currentTimeMillis() + 1500L
        val applied = runCatching {
            am.ringerMode = nextRinger
            true
        }.getOrDefault(false)
        if (applied) {
            val label = when (nextRinger) {
                AudioManager.RINGER_MODE_SILENT -> "SILENT"
                AudioManager.RINGER_MODE_VIBRATE -> "VIBRATE"
                else -> "RING"
            }
            lastKnownSoundMode = label
            synchronized(this) {
                stateMachine.updateQuickGlance(soundModeLabel = label)
                publishLocked()
            }
            scheduleQuickGlanceTimeout()
        }
    }

    fun setMediaVolumeFromQuickHub(context: Context, percent: Int) {
        val clamped = percent.coerceIn(0, 100)
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        val minVol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            am.getStreamMinVolume(AudioManager.STREAM_MUSIC)
        } else {
            0
        }
        val maxVol = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val targetVol = (minVol + ((maxVol - minVol) * (clamped / 100f)).roundToInt()).coerceIn(minVol, maxVol)
        suppressVolumeTransientUntilMs = System.currentTimeMillis() + 700L
        runCatching { am.setStreamVolume(AudioManager.STREAM_MUSIC, targetVol, 0) }
        synchronized(this) {
            stateMachine.updateQuickGlance(mediaVolumePercent = clamped)
            publishLocked()
        }
        scheduleQuickGlanceTimeout()
    }

    fun setBrightnessFromQuickHub(context: Context, percent: Int) {
        val clamped = percent.coerceIn(0, 100)
        if (!PermissionHelper.hasWriteSettingsPermission(context)) {
            synchronized(this) {
                stateMachine.updateQuickGlance(canWriteBrightness = false)
                publishLocked()
            }
            return
        }
        val value255 = (1 + (254f * (clamped / 100f)).roundToInt()).coerceIn(1, 255)
        runCatching {
            Settings.System.putInt(
                context.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS_MODE,
                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
            )
            Settings.System.putInt(
                context.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS,
                value255
            )
        }
        synchronized(this) {
            stateMachine.updateQuickGlance(brightnessPercent = clamped, canWriteBrightness = true)
            publishLocked()
        }
        scheduleQuickGlanceTimeout()
    }

    private fun readQuickHubTelemetry(context: Context): Triple<Int, Int, Boolean> {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val volPct = if (am != null) {
            val minV = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) am.getStreamMinVolume(AudioManager.STREAM_MUSIC) else 0
            val maxV = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            val span = (maxV - minV).coerceAtLeast(1)
            val curV = am.getStreamVolume(AudioManager.STREAM_MUSIC).coerceIn(minV, maxV)
            (((curV - minV) * 100f) / span).roundToInt().coerceIn(0, 100)
        } else {
            50
        }
        val canWrite = PermissionHelper.hasWriteSettingsPermission(context)
        val brtRaw = runCatching {
            Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128)
        }.getOrDefault(128)
        val brtPct = ((brtRaw.coerceIn(0, 255) / 255f) * 100f).roundToInt().coerceIn(0, 100)
        return Triple(volPct, brtPct, canWrite)
    }

    fun startQuickTimer(minutes: Int = 5) {
        quickGlanceTimeoutJob?.cancel()
        isPomodoroSession = false
        val clamped = minutes.coerceIn(1, 60)
        startSandboxTimerLoop(
            totalMs = clamped * 60_000L,
            label = "${clamped}M TIMER",
            isStopwatch = false
        )
    }

    fun startPomodoro(focusMinutes: Int = 25, breakMinutes: Int = 5) {
        quickGlanceTimeoutJob?.cancel()
        isPomodoroSession = true
        pomodoroPhase = "FOCUS"
        startSandboxTimerLoop(
            totalMs = focusMinutes * 60_000L,
            label = "POMO FOCUS",
            isStopwatch = false,
            pomodoroBreakMs = breakMinutes * 60_000L
        )
    }

    fun startQuickStopwatch() {
        quickGlanceTimeoutJob?.cancel()
        isPomodoroSession = false
        startSandboxTimerLoop(
            totalMs = 0L,
            label = "STOPWATCH",
            isStopwatch = true
        )
    }

    fun collapseOnly() {
        quickGlanceTimeoutJob?.cancel()
        handoffAutoCollapseJob?.cancel()
        synchronized(this) {
            if (stateMachine.collapseOnly()) {
                publishLocked()
            }
        }
    }

    private fun scheduleQuickGlanceTimeout() {
        quickGlanceTimeoutJob?.cancel()
        quickGlanceTimeoutJob = scope.launch {
            delay(12_000L)
            synchronized(this@IslandRepository) {
                if (stateMachine.quickGlance != null) {
                    stateMachine.collapseOnly()
                    publishLocked()
                }
            }
        }
    }

    fun collapseOrDismiss() {
        val keyToCancel: String?
        synchronized(this) {
            val current = stateMachine.resolveContent()
            val wasExpanded = stateMachine.userExpanded
            keyToCancel = stateMachine.collapseOrDismiss()
            if (!wasExpanded && current is IslandContent.MediaPlayback && current.isSandbox) {
                sandboxMediaJob?.cancel()
            }
            if (!wasExpanded && current is IslandContent.TimerEvent && current.isSandbox) {
                sandboxTimerJob?.cancel()
                isPomodoroSession = false
            }
            if (!wasExpanded && current is IslandContent.DownloadProgress && current.isSandbox) {
                sandboxDownloadJob?.cancel()
            }
            if (!wasExpanded && current is IslandContent.PinnedNote) {
                SettingsRepository.update { it.copy(pinnedNote = null) }
                _uiState.value = _uiState.value.copy(pinnedNote = null)
            }
            if (!wasExpanded && (current is IslandContent.ChargingEvent || current is IslandContent.BluetoothEvent || current is IslandContent.RingerEvent || current is IslandContent.VolumeEvent)) {
                transientJob?.cancel()
            }
            handoffAutoCollapseJob?.cancel()
            publishLocked()
        }
        if (keyToCancel != null) {
            notificationDelegate?.dismissNotification(keyToCancel)
        }
    }

    // --- Interactive Actions ---

    fun onMediaPlayPause() {
        handoffAutoCollapseJob?.cancel()
        val current: IslandContent.MediaPlayback?
        synchronized(this) {
            current = stateMachine.activeMedia
            if (current != null && current.isSandbox) {
                val nextPlaying = !current.isPlaying
                stateMachine.setMedia(current.copy(isPlaying = nextPlaying))
                publishLocked()
                if (nextPlaying) {
                    pausedMediaIdleJob?.cancel()
                    dismissedPausedTrackSig = null
                } else {
                    schedulePausedMediaIdle()
                }
                return
            }
        }
        if (current != null) {
            mediaDelegate?.togglePlayPause()
        }
    }

    fun onMediaNext() {
        handoffAutoCollapseJob?.cancel()
        pausedMediaIdleJob?.cancel()
        dismissedPausedTrackSig = null
        val current: IslandContent.MediaPlayback?
        synchronized(this) {
            current = stateMachine.activeMedia
            if (current != null && current.isSandbox) {
                val alt = !current.title.contains("Glyphed")
                stateMachine.setMedia(
                    current.copy(
                        title = if (alt) "Glyphed Pulse (Nothing Mix)" else "Phone (4a) Pro Anthem",
                        artist = if (alt) "Nothing Audio Lab" else "Carl & The Dots",
                        positionMs = 0L,
                        albumAccentArgb = if (alt) android.graphics.Color.rgb(56, 189, 248) else android.graphics.Color.rgb(215, 25, 33),
                        isPlaying = true
                    )
                )
                publishLocked()
                return
            }
        }
        if (current != null) {
            mediaDelegate?.skipNext()
        }
    }

    fun onMediaPrevious() {
        handoffAutoCollapseJob?.cancel()
        val current: IslandContent.MediaPlayback?
        synchronized(this) {
            current = stateMachine.activeMedia
            if (current != null && current.isSandbox) {
                stateMachine.setMedia(current.copy(positionMs = 0L, isPlaying = true))
                publishLocked()
                return
            }
        }
        if (current != null) {
            mediaDelegate?.skipPrevious()
        }
    }

    fun onMediaSeek(fraction: Float) {
        handoffAutoCollapseJob?.cancel()
        val current: IslandContent.MediaPlayback?
        val targetMs: Long
        synchronized(this) {
            current = stateMachine.activeMedia ?: return
            targetMs = (current.durationMs * fraction.coerceIn(0f, 1f)).toLong()
            if (current.isSandbox) {
                stateMachine.setMedia(current.copy(positionMs = targetMs))
                publishLocked()
                if (!current.isPlaying) {
                    schedulePausedMediaIdle()
                }
                return
            }
        }
        mediaDelegate?.seekTo(targetMs)
    }

    fun onTimerPauseResume() {
        handoffAutoCollapseJob?.cancel()
        val current: IslandContent.TimerEvent?
        synchronized(this) {
            current = stateMachine.activeTimer
            if (current != null && current.isSandbox) {
                stateMachine.setActiveTimer(current.copy(isRunning = !current.isRunning))
                publishLocked()
                return
            }
        }
        if (current != null) {
            timerDelegate?.togglePauseResume(current.key)
        }
    }

    fun onTimerResetOrDismiss() {
        val current: IslandContent.TimerEvent?
        synchronized(this) {
            current = stateMachine.activeTimer
            if (current != null && current.isSandbox) {
                sandboxTimerJob?.cancel()
                isPomodoroSession = false
                stateMachine.setActiveTimer(null)
                stateMachine.collapseOnly()
                publishLocked()
                return
            }
        }
        if (current != null) {
            timerDelegate?.resetOrDismiss(current.key)
        }
    }

    fun onOpenContentApp() {
        val content = _uiState.value.content
        when (content) {
            is IslandContent.NotificationAlert -> {
                if (!content.isSandbox) {
                    notificationDelegate?.openNotification(content.key, content.packageName)
                }
                synchronized(this) {
                    stateMachine.dismissNotificationByKey(content.key)
                    stateMachine.collapseOnly()
                    publishLocked()
                }
            }
            is IslandContent.DownloadProgress -> {
                if (!content.isSandbox && content.packageName.isNotBlank()) {
                    notificationDelegate?.openNotification(content.key, content.packageName)
                }
                collapseOnly()
            }
            is IslandContent.NavigationEvent -> {
                if (!content.isSandbox) {
                    notificationDelegate?.openNotification(content.key, content.packageName)
                }
                collapseOnly()
            }
            is IslandContent.MediaPlayback -> {
                if (!content.isSandbox) {
                    mediaDelegate?.openMediaApp(content.packageName)
                }
                collapseOnly()
            }
            is IslandContent.ActiveCall -> {
                if (!content.isSandbox) {
                    notificationDelegate?.openNotification(content.key, content.packageName)
                }
                collapseOnly()
            }
            is IslandContent.TimerEvent -> {
                if (!content.isSandbox && content.packageName.isNotBlank()) {
                    mediaDelegate?.openMediaApp(content.packageName)
                }
                collapseOnly()
            }
            else -> collapseOnly()
        }
    }

    // --- Sandbox Engine Hooks (used by TestLabController & Quick Hub) ---

    internal fun startSandboxMediaLoop() {
        sandboxMediaJob?.cancel()
        val demo = IslandContent.MediaPlayback(
            title = "Glyphed Pulse (Nothing Mix)",
            artist = "Nothing Audio Lab",
            packageName = "com.example.nothingisland",
            isPlaying = true,
            positionMs = 42_000L,
            durationMs = 204_000L,
            albumAccentArgb = android.graphics.Color.rgb(56, 189, 248),
            isSandbox = true
        )
        synchronized(this) {
            stateMachine.setMedia(demo)
            publishLocked()
        }

        sandboxMediaJob = scope.launch {
            while (true) {
                if (!_uiState.value.isScreenInteractive) {
                    _uiState.first { it.isScreenInteractive }
                }
                delay(1000L)
                if (!_uiState.value.isScreenInteractive) continue
                synchronized(this@IslandRepository) {
                    val m = stateMachine.activeMedia ?: return@launch
                    if (!m.isSandbox) return@launch
                    if (m.isPlaying) {
                        val nextPos = if (m.positionMs + 1000L >= m.durationMs) 0L else m.positionMs + 1000L
                        stateMachine.setMedia(m.copy(positionMs = nextPos))
                        publishLocked()
                    }
                }
            }
        }
    }

    internal fun startSandboxTimerLoop(
        totalMs: Long = 150_000L,
        label: String = "FOCUS TIMER",
        isStopwatch: Boolean = false,
        pomodoroBreakMs: Long = 5 * 60_000L
    ) {
        sandboxTimerJob?.cancel()
        val initialMs = if (isStopwatch) 0L else totalMs
        val demo = IslandContent.TimerEvent(
            key = if (isPomodoroSession) "sandbox_pomodoro" else "sandbox_timer",
            label = label,
            totalMs = totalMs,
            remainingMs = initialMs,
            isRunning = true,
            isStopwatch = isStopwatch,
            isSandbox = true
        )
        synchronized(this) {
            stateMachine.setActiveTimer(demo)
            publishLocked()
        }

        sandboxTimerJob = scope.launch {
            while (true) {
                if (!_uiState.value.isScreenInteractive) {
                    _uiState.first { it.isScreenInteractive }
                }
                delay(1000L)
                if (!_uiState.value.isScreenInteractive) continue
                var transitionToBreak = false
                synchronized(this@IslandRepository) {
                    val t = stateMachine.activeTimer ?: return@launch
                    if (!t.isSandbox) return@launch
                    if (t.isRunning) {
                        if (t.isStopwatch) {
                            stateMachine.setActiveTimer(t.copy(remainingMs = t.remainingMs + 1000L))
                            publishLocked()
                        } else {
                            val nextRemaining = (t.remainingMs - 1000L).coerceAtLeast(0L)
                            stateMachine.setActiveTimer(
                                t.copy(remainingMs = nextRemaining, isRunning = nextRemaining > 0L)
                            )
                            publishLocked()
                            if (nextRemaining == 0L) {
                                if (isPomodoroSession && pomodoroPhase == "FOCUS") {
                                    pomodoroPhase = "BREAK"
                                    transitionToBreak = true
                                } else {
                                    val alertTitle = if (isPomodoroSession) "POMODORO COMPLETE" else "TIMER FINISHED"
                                    val alertMsg = if (isPomodoroSession) "Break finished — ready for next focus block" else "Focus countdown reached 00:00"
                                    isPomodoroSession = false
                                    stateMachine.setActiveTimer(null)
                                    postCriticalAlert(
                                        IslandContent.CriticalAlert(
                                            key = "sandbox_timer_done",
                                            title = alertTitle,
                                            message = alertMsg,
                                            badge = "00:00",
                                            isSandbox = true
                                        ),
                                        autoDismissMs = 5000L
                                    )
                                    return@launch
                                }
                            }
                        }
                    }
                }
                if (transitionToBreak) {
                    postCriticalAlert(
                        IslandContent.CriticalAlert(
                            key = "sandbox_pomo_break_alert",
                            title = "FOCUS DONE",
                            message = "Starting 5 min Pomodoro break",
                            badge = "BREAK",
                            isSandbox = true
                        ),
                        autoDismissMs = 3000L
                    )
                    startSandboxTimerLoop(
                        totalMs = pomodoroBreakMs,
                        label = "POMO BREAK",
                        isStopwatch = false,
                        pomodoroBreakMs = pomodoroBreakMs
                    )
                    return@launch
                }
            }
        }
    }

    internal fun startSandboxDownloadDemo() {
        sandboxDownloadJob?.cancel()
        val key = "sandbox_download"
        updateDownload(
            IslandContent.DownloadProgress(
                key = key,
                appName = "CHROME",
                title = "NothingOS-4aPro-OTA.zip",
                progress = 12,
                max = 100,
                speedBytesPerSec = 14_800_000L,
                isSandbox = true
            )
        )
        sandboxDownloadJob = scope.launch {
            for (p in 24..96 step 12) {
                delay(450L)
                synchronized(this@IslandRepository) {
                    if (stateMachine.activeDownload?.key != key) return@launch
                    val fakeSpeed = (11_500_000L + (p * 75_000L))
                    stateMachine.setDownload(
                        stateMachine.activeDownload!!.copy(
                            progress = p,
                            isCompleted = false,
                            speedBytesPerSec = fakeSpeed
                        )
                    )
                    publishLocked()
                }
            }
            delay(450L)
            completeDownload(key)
        }
    }

    internal fun simulateAppHandoffDemo() {
        clearHigherOverridesForTransientDemo()
        if (stateMachine.activeMedia == null || stateMachine.activeMedia?.isPlaying == false) {
            startSandboxMediaLoop()
        }
        synchronized(this) {
            stateMachine.collapseOnly()
            _uiState.value = _uiState.value.copy(foregroundPackage = "com.example.nothingisland")
        }
        onForegroundAppChanged("com.nothing.launcher")
    }

    fun clearHigherOverridesForTransientDemo() {
        synchronized(this) {
            stateMachine.setCriticalAlert(null)
            stateMachine.setActiveCall(null)
            stateMachine.setActiveTimer(null)
            stateMachine.setNotification(null)
            stateMachine.setDownload(null)
            publishLocked()
        }
    }

    fun clearAllSandboxAndReset() {
        sandboxMediaJob?.cancel()
        sandboxTimerJob?.cancel()
        sandboxDownloadJob?.cancel()
        downloadDoneJob?.cancel()
        networkSpeedJob?.cancel()
        transientJob?.cancel()
        notificationCollapseJob?.cancel()
        quickGlanceTimeoutJob?.cancel()
        handoffAutoCollapseJob?.cancel()
        pausedMediaIdleJob?.cancel()
        dismissedPausedTrackSig = null
        lowBatteryAlerted = false
        isPomodoroSession = false
        synchronized(this) {
            stateMachine.clearAll()
            val savedNote = SettingsRepository.settings.value.pinnedNote?.trim()?.takeIf { it.isNotEmpty() }
            stateMachine.setPinnedNote(savedNote)
            _uiState.value = _uiState.value.copy(
                foregroundPackage = null,
                isFullscreenApp = false,
                manualTouchGuard = false,
                pinnedNote = savedNote
            )
            recomputeTouchGuardLocked(SettingsRepository.settings.value)
            publishLocked()
        }
    }

    private fun showTransient(event: IslandContent, durationMs: Long) {
        synchronized(this) {
            stateMachine.setTransientSystem(event)
            publishLocked()
        }
        transientJob?.cancel()
        transientJob = scope.launch {
            delay(durationMs)
            synchronized(this@IslandRepository) {
                stateMachine.setTransientSystem(null)
                publishLocked()
            }
        }
    }

    private fun publishLocked() {
        val nextContent = stateMachine.resolveContent()
        val nextExpansion = stateMachine.resolveExpansion(nextContent)
        val nextSecondary = stateMachine.resolveSecondaryMedia(nextContent)
        _uiState.value = _uiState.value.copy(
            content = nextContent,
            expansion = nextExpansion,
            secondaryMedia = nextSecondary
        )
    }
}

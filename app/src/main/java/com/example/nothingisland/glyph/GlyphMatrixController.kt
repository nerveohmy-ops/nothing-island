package com.example.nothingisland.glyph

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import com.example.nothingisland.data.IslandRepository
import com.example.nothingisland.model.GlyphMatrixStatus
import com.example.nothingisland.model.IslandContent
import com.example.nothingisland.model.IslandSettings
import com.example.nothingisland.settings.SettingsRepository
import com.nothing.ketchum.Common
import com.nothing.ketchum.Glyph
import com.nothing.ketchum.GlyphMatrixManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Calendar

/**
 * Safe lifecycle-managed bridge to Nothing's official 13×13 Glyph Matrix SDK
 * (`Nothing-Developer-Programme/GlyphMatrix-Developer-Kit`).
 * Gracefully degrades to [GlyphMatrixStatus.UNAVAILABLE] on non-Nothing hardware or older Android.
 */
object GlyphMatrixController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }

    private var activeConsumers = 0
    @SuppressLint("StaticFieldLeak")
    private var appContext: Context? = null
    @SuppressLint("StaticFieldLeak")
    private var manager: GlyphMatrixManager? = null
    private var serviceConnected = false
    private var isRegistered = false
    private var matrixLength = 13
    private var hasActiveFrame = false
    private var observeJob: Job? = null
    private var renderJob: Job? = null
    private val hardwareTestPulseUntilMs = MutableStateFlow(0L)

    @Synchronized
    fun acquire(context: Context) {
        if (activeConsumers == 0) {
            appContext = context.applicationContext
            initSdkIfSupported(context.applicationContext)
            startObserving()
        }
        activeConsumers++
    }

    @Synchronized
    fun release() {
        if (activeConsumers <= 0) return
        activeConsumers--
        if (activeConsumers == 0) {
            observeJob?.cancel()
            observeJob = null
            renderJob?.cancel()
            renderJob = null
            closeMatrixSafely()
            mainHandler.post {
                runCatching { manager?.unInit() }
            }
            manager = null
            serviceConnected = false
            isRegistered = false
            appContext = null
            IslandRepository.setGlyphStatus(GlyphMatrixStatus.UNAVAILABLE, "STOPPED")
        }
    }

    fun triggerHardwarePulseTest(context: Context) {
        if (activeConsumers == 0) {
            acquire(context)
        } else if (!serviceConnected) {
            initSdkIfSupported(context.applicationContext)
        }
        hardwareTestPulseUntilMs.value = System.currentTimeMillis() + 3500L
    }

    private fun initSdkIfSupported(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            IslandRepository.setGlyphStatus(GlyphMatrixStatus.UNAVAILABLE, "API < 33")
            return
        }
        mainHandler.post {
            try {
                IslandRepository.setGlyphStatus(GlyphMatrixStatus.CONNECTING, "BINDING SERVICE")
                val gm = GlyphMatrixManager.getInstance(context)
                manager = gm
                val callback = object : GlyphMatrixManager.Callback {
                    override fun onServiceConnected(componentName: ComponentName?) {
                        try {
                            val target = if (Common.is23112()) {
                                Glyph.DEVICE_23112
                            } else {
                                Glyph.DEVICE_25111p
                            }
                            var auth = runCatching { gm.register(target) }.getOrDefault(false)
                            if (!auth && target != Glyph.DEVICE_25111p) {
                                auth = runCatching { gm.register(Glyph.DEVICE_25111p) }.getOrDefault(false)
                            }
                            val len = runCatching { Common.getDeviceMatrixLength() }.getOrDefault(13)
                            matrixLength = if (len > 0) len else 13
                            serviceConnected = true
                            isRegistered = auth
                            runCatching { gm.setGlyphMatrixTimeout(false) }

                            val diag = "${matrixLength}x$matrixLength • AUTH=${if (auth) "OK" else "OPEN"}"
                            val status = if (SettingsRepository.settings.value.enableGlyphMatrix) {
                                GlyphMatrixStatus.CONNECTED
                            } else {
                                GlyphMatrixStatus.DISABLED
                            }
                            IslandRepository.setGlyphStatus(status, diag)
                        } catch (t: Throwable) {
                            serviceConnected = false
                            IslandRepository.setGlyphStatus(
                                GlyphMatrixStatus.UNAVAILABLE,
                                t.javaClass.simpleName
                            )
                        }
                    }

                    override fun onServiceDisconnected(componentName: ComponentName?) {
                        serviceConnected = false
                        isRegistered = false
                        hasActiveFrame = false
                        IslandRepository.setGlyphStatus(GlyphMatrixStatus.UNAVAILABLE, "DISCONNECTED")
                    }
                }
                gm.init(callback)
            } catch (t: Throwable) {
                manager = null
                serviceConnected = false
                IslandRepository.setGlyphStatus(GlyphMatrixStatus.UNAVAILABLE, t.javaClass.simpleName)
            }
        }
    }

    private fun startObserving() {
        observeJob?.cancel()
        observeJob = scope.launch {
            combine(
                SettingsRepository.settings,
                IslandRepository.uiState,
                hardwareTestPulseUntilMs
            ) { settings, uiState, testUntil ->
                val activeTest = testUntil > 0L && System.currentTimeMillis() < testUntil
                GlyphLoopInput(
                    settings = settings,
                    contentKey = contentVisualKey(uiState.content),
                    lowPower = uiState.isPowerSaveActive || settings.ecoMode,
                    isRenderable = activeTest || isRenderableContent(uiState.content),
                    testPulseUntilMs = if (activeTest) testUntil else 0L
                )
            }.distinctUntilChangedBy { input ->
                listOf(
                    input.settings.enabled,
                    input.settings.enableGlyphMatrix,
                    input.settings.glyphMatrixBrightness,
                    input.settings.glyphNightModeEnabled,
                    input.settings.glyphNightStartHour,
                    input.settings.glyphNightEndHour,
                    input.lowPower,
                    input.contentKey,
                    input.isRenderable,
                    input.testPulseUntilMs > 0L
                )
            }.collectLatest { input ->
                renderJob?.cancel()
                val settings = input.settings
                if (!settings.enabled || !settings.enableGlyphMatrix) {
                    closeMatrixSafely()
                    if (serviceConnected) {
                        IslandRepository.setGlyphStatus(GlyphMatrixStatus.DISABLED)
                    }
                    return@collectLatest
                }
                if (serviceConnected) {
                    IslandRepository.setGlyphStatus(GlyphMatrixStatus.CONNECTED)
                }

                val isTestActive = System.currentTimeMillis() < input.testPulseUntilMs
                val currentContent = IslandRepository.uiState.value.content
                if (isInNightQuietHours(settings) && !isTestActive && currentContent !is IslandContent.ActiveCall) {
                    closeMatrixSafely()
                    return@collectLatest
                }

                if (!input.isRenderable) {
                    closeMatrixSafely()
                    return@collectLatest
                }

                renderJob = launch {
                    var phase = 0f
                    while (isActive) {
                        val now = System.currentTimeMillis()
                        val testRunning = now < input.testPulseUntilMs
                        val latestState = IslandRepository.uiState.value
                        val frame = if (testRunning) {
                            GlyphMatrixRenderer.renderTestPulseFrame(
                                matrixLength = matrixLength,
                                phase = phase,
                                brightnessPercent = settings.glyphMatrixBrightness
                            )
                        } else {
                            GlyphMatrixRenderer.renderFrame(
                                content = latestState.content,
                                matrixLength = matrixLength,
                                phase = phase,
                                brightnessPercent = settings.glyphMatrixBrightness,
                                spectrumBands = latestState.spectrumBands
                            )
                        }

                        if (frame == null) {
                            closeMatrixSafely()
                            if (!testRunning) break
                        } else {
                            pushFrameSafely(frame)
                        }

                        val stepDelayMs = when {
                            testRunning -> 75L
                            latestState.content is IslandContent.MediaPlayback -> if (input.lowPower) 180L else 85L
                            latestState.content is IslandContent.TimerEvent -> 850L
                            else -> if (input.lowPower) 380L else 180L
                        }
                        delay(stepDelayMs)
                        phase += stepDelayMs / 1000f * 2.4f
                        if (testRunning && System.currentTimeMillis() >= input.testPulseUntilMs) {
                            hardwareTestPulseUntilMs.value = 0L
                        }
                    }
                }
            }
        }
    }

    internal fun isInNightQuietHours(
        settings: IslandSettings,
        hourOfDay: Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    ): Boolean = GlyphMatrixRenderer.isInNightQuietHours(settings, hourOfDay)

    private fun pushFrameSafely(frame: IntArray) {
        val gm = manager ?: return
        if (!serviceConnected) return
        try {
            gm.setAppMatrixFrame(frame)
            hasActiveFrame = true
        } catch (_: Throwable) {
            runCatching {
                gm.setMatrixFrame(frame)
                hasActiveFrame = true
            }
        }
    }

    private fun closeMatrixSafely() {
        if (!hasActiveFrame) return
        val gm = manager ?: return
        hasActiveFrame = false
        try {
            gm.closeAppMatrix()
        } catch (_: Throwable) {
            runCatching { gm.turnOff() }
        }
    }

    private fun isRenderableContent(content: IslandContent): Boolean {
        return (content is IslandContent.MediaPlayback && content.isPlaying) ||
            content is IslandContent.ActiveCall ||
            content is IslandContent.CriticalAlert ||
            content is IslandContent.PrivacyEvent ||
            content is IslandContent.ChargingEvent ||
            content is IslandContent.TimerEvent ||
            content is IslandContent.DownloadProgress ||
            content is IslandContent.NotificationAlert
    }

    private fun contentVisualKey(content: IslandContent): String = when (content) {
        is IslandContent.MediaPlayback -> "media:${content.packageName}:${content.isPlaying}"
        is IslandContent.ActiveCall -> "call:${content.key}"
        is IslandContent.CriticalAlert -> "critical:${content.key}"
        is IslandContent.PrivacyEvent -> "privacy:${content.micActive}:${content.cameraActive}"
        is IslandContent.ChargingEvent -> "charge:${content.isCharging}"
        is IslandContent.TimerEvent -> "timer:${content.key}:${content.isRunning}:${content.isStopwatch}"
        is IslandContent.DownloadProgress -> "dl:${content.key}:${content.isCompleted}:${content.isIndeterminate}"
        is IslandContent.NotificationAlert -> "notif:${content.key}:${content.otpCode != null}"
        else -> content.javaClass.simpleName
    }

    private data class GlyphLoopInput(
        val settings: IslandSettings,
        val contentKey: String,
        val lowPower: Boolean,
        val isRenderable: Boolean,
        val testPulseUntilMs: Long
    )
}

package com.example.nothingisland.glyph

import android.content.ComponentName
import android.content.Context
import android.os.Build
import com.example.nothingisland.data.IslandRepository
import com.example.nothingisland.model.GlyphMatrixStatus
import com.example.nothingisland.model.IslandContent
import com.example.nothingisland.settings.SettingsRepository
import com.nothing.ketchum.Common
import com.nothing.ketchum.Glyph
import com.nothing.ketchum.GlyphMatrixManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Safe lifecycle-managed bridge to Nothing's official 13×13 Glyph Matrix SDK
 * (`Nothing-Developer-Programme/GlyphMatrix-Developer-Kit`).
 * Gracefully degrades to [GlyphMatrixStatus.UNAVAILABLE] on non-Nothing hardware or older Android.
 */
object GlyphMatrixController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private var activeConsumers = 0
    private var appContext: Context? = null
    private var manager: GlyphMatrixManager? = null
    private var serviceConnected = false
    private var matrixLength = 13
    private var hasActiveFrame = false
    private var observeJob: Job? = null
    private var renderJob: Job? = null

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
            runCatching { manager?.unInit() }
            manager = null
            serviceConnected = false
            appContext = null
            IslandRepository.setGlyphStatus(GlyphMatrixStatus.UNAVAILABLE)
        }
    }

    private fun initSdkIfSupported(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            IslandRepository.setGlyphStatus(GlyphMatrixStatus.UNAVAILABLE)
            return
        }
        try {
            IslandRepository.setGlyphStatus(GlyphMatrixStatus.CONNECTING)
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
                        val registered = runCatching { gm.register(target) }.getOrDefault(false)
                        if (!registered && target != Glyph.DEVICE_25111p) {
                            runCatching { gm.register(Glyph.DEVICE_25111p) }
                        }
                        val len = runCatching { Common.getDeviceMatrixLength() }.getOrDefault(13)
                        matrixLength = if (len > 0) len else 13
                        serviceConnected = true
                        val status = if (SettingsRepository.settings.value.enableGlyphMatrix) {
                            GlyphMatrixStatus.CONNECTED
                        } else {
                            GlyphMatrixStatus.DISABLED
                        }
                        IslandRepository.setGlyphStatus(status)
                    } catch (_: Throwable) {
                        serviceConnected = false
                        IslandRepository.setGlyphStatus(GlyphMatrixStatus.UNAVAILABLE)
                    }
                }

                override fun onServiceDisconnected(componentName: ComponentName?) {
                    serviceConnected = false
                    hasActiveFrame = false
                    IslandRepository.setGlyphStatus(GlyphMatrixStatus.UNAVAILABLE)
                }
            }
            gm.init(callback)
        } catch (_: Throwable) {
            manager = null
            serviceConnected = false
            IslandRepository.setGlyphStatus(GlyphMatrixStatus.UNAVAILABLE)
        }
    }

    private fun startObserving() {
        observeJob?.cancel()
        observeJob = scope.launch {
            combine(
                SettingsRepository.settings,
                IslandRepository.uiState
            ) { settings, uiState ->
                Triple(settings, uiState.content, uiState.isPowerSaveActive || settings.ecoMode)
            }.collectLatest { (settings, content, lowPower) ->
                renderJob?.cancel()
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

                val isAnimatable = content is IslandContent.MediaPlayback && content.isPlaying ||
                    content is IslandContent.ActiveCall ||
                    content is IslandContent.CriticalAlert ||
                    content is IslandContent.PrivacyEvent ||
                    content is IslandContent.ChargingEvent ||
                    content is IslandContent.TimerEvent ||
                    content is IslandContent.DownloadProgress

                if (!isAnimatable) {
                    closeMatrixSafely()
                    return@collectLatest
                }

                renderJob = launch {
                    var phase = 0f
                    while (isActive) {
                        val frame = GlyphMatrixRenderer.renderFrame(
                            content = content,
                            matrixLength = matrixLength,
                            phase = phase
                        )
                        if (frame == null) {
                            closeMatrixSafely()
                            break
                        }
                        pushFrameSafely(frame)
                        val stepDelayMs = when {
                            content is IslandContent.MediaPlayback -> if (lowPower) 220L else 120L
                            content is IslandContent.TimerEvent -> 900L
                            else -> if (lowPower) 450L else 220L
                        }
                        delay(stepDelayMs)
                        phase += stepDelayMs / 1000f * 2.2f
                    }
                }
            }
        }
    }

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
}

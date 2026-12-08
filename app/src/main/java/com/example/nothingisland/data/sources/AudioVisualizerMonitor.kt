package com.example.nothingisland.data.sources

import android.content.Context
import android.media.audiofx.Visualizer
import com.example.nothingisland.data.IslandRepository
import com.example.nothingisland.model.IslandContent
import com.example.nothingisland.settings.SettingsRepository
import com.example.nothingisland.util.PermissionHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.hypot
import kotlin.math.pow

/**
 * Real-time FFT audio spectrum analyzer using Android's [Visualizer] on global mix (session 0).
 * Falls back gracefully to synthetic harmonic motion when [android.Manifest.permission.RECORD_AUDIO]
 * is not granted or when DRM/session output yields silent buffers.
 */
object AudioVisualizerMonitor {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private var activeConsumers = 0
    private var appContext: Context? = null
    private var observeJob: Job? = null
    private var visualizer: Visualizer? = null
    private var smoothedBands = FloatArray(10)
    private var runningPeak = 18f
    private var silentFrameStreak = 0
    private var lastEmitMs = 0L

    @Synchronized
    fun acquire(context: Context) {
        if (activeConsumers == 0) {
            appContext = context.applicationContext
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
            releaseVisualizer()
            appContext = null
        }
    }

    fun onPermissionChanged() {
        val state = IslandRepository.uiState.value
        val settings = SettingsRepository.settings.value
        val shouldRun = shouldEnableVisualizer(settings, state.content, state.isScreenInteractive)
        if (shouldRun) {
            startVisualizerIfNeeded()
        } else {
            releaseVisualizer()
        }
    }

    private fun startObserving() {
        observeJob?.cancel()
        observeJob = scope.launch {
            combine(
                SettingsRepository.settings,
                IslandRepository.uiState
            ) { settings, uiState ->
                shouldEnableVisualizer(settings, uiState.content, uiState.isScreenInteractive)
            }.distinctUntilChanged().collectLatest { shouldRun ->
                if (shouldRun) {
                    startVisualizerIfNeeded()
                } else {
                    releaseVisualizer()
                }
            }
        }
    }

    private fun shouldEnableVisualizer(
        settings: com.example.nothingisland.model.IslandSettings,
        content: IslandContent,
        screenInteractive: Boolean
    ): Boolean {
        val isPlaying = (content as? IslandContent.MediaPlayback)?.isPlaying == true ||
            IslandRepository.uiState.value.secondaryMedia?.isPlaying == true
        return settings.enabled &&
            settings.enableAudioVisualizer &&
            isPlaying &&
            (screenInteractive || settings.enableGlyphMatrix)
    }

    @Synchronized
    private fun startVisualizerIfNeeded() {
        val ctx = appContext ?: return
        if (visualizer != null) return
        if (!PermissionHelper.hasRecordAudioPermission(ctx)) {
            IslandRepository.updateAudioSpectrum(emptyList(), 0f, isLiveFft = false)
            return
        }

        runCatching {
            val range = Visualizer.getCaptureSizeRange()
            val captureSize = 128.coerceIn(range[0], range[1])
            val maxRate = Visualizer.getMaxCaptureRate()
            val targetRate = (maxRate / 2).coerceAtLeast(1000)

            val viz = Visualizer(0).apply {
                this.captureSize = captureSize
                setDataCaptureListener(
                    object : Visualizer.OnDataCaptureListener {
                        override fun onWaveFormDataCapture(
                            v: Visualizer?,
                            waveform: ByteArray?,
                            samplingRate: Int
                        ) = Unit

                        override fun onFftDataCapture(
                            v: Visualizer?,
                            fft: ByteArray?,
                            samplingRate: Int
                        ) {
                            if (fft == null || fft.size < 8) return
                            processFft(fft)
                        }
                    },
                    targetRate,
                    false,
                    true
                )
                enabled = true
            }
            visualizer = viz
            silentFrameStreak = 0
        }.onFailure {
            releaseVisualizer()
        }
    }

    private fun processFft(fft: ByteArray) {
        val now = System.currentTimeMillis()
        val settings = SettingsRepository.settings.value
        val minIntervalMs = if (settings.ecoMode || IslandRepository.uiState.value.isPowerSaveActive) 90L else 45L
        if (now - lastEmitMs < minIntervalMs) return
        lastEmitMs = now

        val nBins = fft.size / 2
        if (nBins <= 4) return

        val mags = FloatArray(nBins)
        var maxMag = 0f
        // Bin 0 is DC; bins 1..nBins-1 hold real/imag pairs
        for (k in 1 until nBins) {
            val re = fft[2 * k].toFloat()
            val im = fft[2 * k + 1].toFloat()
            val m = hypot(re, im)
            mags[k] = m
            if (m > maxMag) maxMag = m
        }

        if (maxMag < 0.75f) {
            silentFrameStreak++
            if (silentFrameStreak > 16) {
                IslandRepository.updateAudioSpectrum(emptyList(), 0f, isLiveFft = false)
            }
            return
        }
        silentFrameStreak = 0

        // Smooth AGC peak tracking so quiet and loud tracks both animate cleanly
        runningPeak = maxOf(14f, runningPeak * 0.95f, maxMag)

        val bandCount = 10
        val rawBands = FloatArray(bandCount)
        val maxBin = (nBins - 1).coerceAtLeast(bandCount)
        for (b in 0 until bandCount) {
            val fStart = 1f + (maxBin - 1) * (b.toFloat() / bandCount).pow(1.65f)
            val fEnd = 1f + (maxBin - 1) * ((b + 1).toFloat() / bandCount).pow(1.65f)
            val startIdx = fStart.toInt().coerceIn(1, nBins - 1)
            val endIdx = fEnd.toInt().coerceIn(startIdx, nBins - 1)
            var sum = 0f
            var cnt = 0
            for (k in startIdx..endIdx) {
                sum += mags[k]
                cnt++
            }
            val avg = if (cnt > 0) sum / cnt else 0f
            val normalized = (avg / runningPeak).coerceIn(0f, 1f)
            val curved = normalized.pow(0.68f)
            // Fast attack, smooth release
            smoothedBands[b] = if (curved > smoothedBands[b]) {
                smoothedBands[b] * 0.30f + curved * 0.70f
            } else {
                smoothedBands[b] * 0.68f + curved * 0.32f
            }
            rawBands[b] = smoothedBands[b]
        }

        val bass = ((rawBands[0] * 0.5f) + (rawBands[1] * 0.35f) + (rawBands[2] * 0.15f)).coerceIn(0f, 1f)
        IslandRepository.updateAudioSpectrum(
            bands = rawBands.toList(),
            bassLevel = bass,
            isLiveFft = true
        )
    }

    @Synchronized
    private fun releaseVisualizer() {
        runCatching {
            visualizer?.enabled = false
            visualizer?.release()
        }
        visualizer = null
        smoothedBands = FloatArray(10)
        silentFrameStreak = 0
        IslandRepository.updateAudioSpectrum(emptyList(), 0f, isLiveFft = false)
    }
}

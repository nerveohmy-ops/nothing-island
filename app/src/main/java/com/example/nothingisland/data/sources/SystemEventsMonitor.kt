package com.example.nothingisland.data.sources

import android.Manifest
import android.app.NotificationManager
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.media.AudioRecordingConfiguration
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import androidx.core.content.ContextCompat
import com.example.nothingisland.data.IslandRepository
import com.example.nothingisland.util.PermissionHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Reference-counted system broadcast monitor handling:
 * - Screen interactive state (`ACTION_SCREEN_OFF` / `ACTION_SCREEN_ON` / `ACTION_USER_PRESENT`)
 * - Battery & charging telemetry (`ACTION_BATTERY_CHANGED`, `ACTION_POWER_CONNECTED`, `ACTION_POWER_DISCONNECTED`)
 * - Audio & Bluetooth (`ACTION_HEADSET_PLUG`, `BluetoothDevice.ACTION_ACL_*`, `BluetoothA2dp`)
 * - Ringer & Do Not Disturb (`RINGER_MODE_CHANGED_ACTION`, `ACTION_INTERRUPTION_FILTER_CHANGED`)
 * - Privacy indicators (Mic with live REC timer + debounced Camera filtered by real cameraIdList & persistent TorchCallback)
 */
object SystemEventsMonitor {
    private val monitorScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private var activeConsumers = 0
    private var appContext: Context? = null
    private var lastWasCharging: Boolean? = null
    private var lastRingerMode: Int? = null
    private var lastHeadsetState: Int? = null
    private var lastDndFilter: Int? = null
    private var lastBtSignature: String? = null
    private var lastBtTimeMs: Long = 0L
    private var lastBtConnectedName: String? = null
    private var lastBtConnectMs: Long = 0L
    private val btBatteryByAddress = mutableMapOf<String, Int>()
    private val lastVolumeByStream = mutableMapOf<Int, Int>()
    private var lastVolumeEventMs: Long = 0L

    private var micActive = false
    private var micStartTimeMs: Long? = null
    private var cameraDebouncer: CameraPrivacyDebouncer? = null
    private var audioRecordingCallback: AudioManager.AudioRecordingCallback? = null
    private var cameraAvailabilityCallback: CameraManager.AvailabilityCallback? = null

    private const val CAMERA_DEBOUNCE_MS = 650L

    private val trackedVolumeStreams = intArrayOf(
        AudioManager.STREAM_MUSIC,
        AudioManager.STREAM_RING,
        AudioManager.STREAM_ALARM,
        AudioManager.STREAM_VOICE_CALL
    )

    private const val ACTION_VOLUME_CHANGED = "android.media.VOLUME_CHANGED_ACTION"
    private const val EXTRA_VOLUME_STREAM_TYPE = "android.media.EXTRA_VOLUME_STREAM_TYPE"
    private const val ACTION_BT_BATTERY_CHANGED = "android.bluetooth.device.action.BATTERY_LEVEL_CHANGED"
    private const val EXTRA_BT_BATTERY_LEVEL = "android.bluetooth.device.extra.BATTERY_LEVEL"

    private val systemReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    IslandRepository.setScreenInteractive(false)
                }

                Intent.ACTION_SCREEN_ON,
                Intent.ACTION_USER_PRESENT -> {
                    IslandRepository.setScreenInteractive(true)
                    IslandRepository.syncDeviceAudioMode(context)
                }

                PowerManager.ACTION_POWER_SAVE_MODE_CHANGED -> {
                    val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
                    IslandRepository.setPowerSaveActive(pm?.isPowerSaveMode == true)
                }

                Intent.ACTION_BATTERY_CHANGED -> {
                    val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                    val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
                    val pct = if (level >= 0) (level * 100 / scale) else return
                    val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                    val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
                    val isCharging = plugged != 0 ||
                        status == BatteryManager.BATTERY_STATUS_CHARGING ||
                        status == BatteryManager.BATTERY_STATUS_FULL

                    val telemetry = readBatteryTelemetry(context, intent, isCharging)
                    val isFast = plugged == BatteryManager.BATTERY_PLUGGED_AC ||
                        (telemetry.watts != null && telemetry.watts >= 15f)

                    IslandRepository.updateBattery(pct, isCharging)
                    if (lastWasCharging != null && lastWasCharging != isCharging && isCharging) {
                        IslandRepository.postChargingEvent(
                            percent = pct,
                            isCharging = true,
                            isFastCharging = isFast,
                            watts = telemetry.watts,
                            currentMa = telemetry.currentMa,
                            temperatureC = telemetry.temperatureC,
                            chargeEtaMinutes = telemetry.chargeEtaMinutes
                        )
                    } else if (isCharging) {
                        IslandRepository.refreshChargingTelemetry(
                            percent = pct,
                            isCharging = true,
                            watts = telemetry.watts,
                            currentMa = telemetry.currentMa,
                            temperatureC = telemetry.temperatureC,
                            chargeEtaMinutes = telemetry.chargeEtaMinutes
                        )
                    }
                    lastWasCharging = isCharging
                }

                Intent.ACTION_POWER_CONNECTED -> {
                    val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
                    val pct = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
                        ?: IslandRepository.uiState.value.batteryPercent
                    val stickyIntent = runCatching {
                        context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                    }.getOrNull()
                    val stickyPlugged = stickyIntent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
                    val telemetry = readBatteryTelemetry(context, stickyIntent, isCharging = true)
                    val isFast = stickyPlugged == BatteryManager.BATTERY_PLUGGED_AC ||
                        (telemetry.watts != null && telemetry.watts >= 15f)
                    IslandRepository.postChargingEvent(
                        percent = pct,
                        isCharging = true,
                        isFastCharging = isFast,
                        watts = telemetry.watts,
                        currentMa = telemetry.currentMa,
                        temperatureC = telemetry.temperatureC,
                        chargeEtaMinutes = telemetry.chargeEtaMinutes
                    )
                    lastWasCharging = true
                }

                Intent.ACTION_POWER_DISCONNECTED -> {
                    lastWasCharging = false
                    IslandRepository.updateBattery(
                        IslandRepository.uiState.value.batteryPercent,
                        isCharging = false
                    )
                }

                Intent.ACTION_HEADSET_PLUG -> {
                    val state = intent.getIntExtra("state", -1)
                    if (state == -1) return
                    if (lastHeadsetState == null) {
                        lastHeadsetState = state
                        return
                    }
                    if (lastHeadsetState != state) {
                        lastHeadsetState = state
                        val name = intent.getStringExtra("name")?.takeIf { it.isNotBlank() } ?: "Wired Headset"
                        IslandRepository.postBluetoothEvent(
                            deviceName = name,
                            batteryPercent = null,
                            isConnected = state == 1
                        )
                    }
                }

                BluetoothDevice.ACTION_ACL_CONNECTED -> {
                    if (!PermissionHelper.hasBluetoothConnectPermission(context)) return
                    val device = getBluetoothDeviceExtra(intent) ?: return
                    val name = safeBluetoothDeviceName(context, device)
                    val bat = btBatteryByAddress[device.address]
                    lastBtConnectedName = name
                    lastBtConnectMs = System.currentTimeMillis()
                    emitBluetoothDeduped(deviceName = name, batteryPercent = bat, isConnected = true)
                }

                BluetoothDevice.ACTION_ACL_DISCONNECTED -> {
                    if (!PermissionHelper.hasBluetoothConnectPermission(context)) return
                    val device = getBluetoothDeviceExtra(intent) ?: return
                    val bat = btBatteryByAddress[device.address]
                    emitBluetoothDeduped(
                        deviceName = safeBluetoothDeviceName(context, device),
                        batteryPercent = bat,
                        isConnected = false
                    )
                }

                BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED -> {
                    if (!PermissionHelper.hasBluetoothConnectPermission(context)) return
                    val state = intent.getIntExtra(BluetoothProfile.EXTRA_STATE, -1)
                    if (state != BluetoothProfile.STATE_CONNECTED && state != BluetoothProfile.STATE_DISCONNECTED) return
                    val device = getBluetoothDeviceExtra(intent) ?: return
                    val connected = state == BluetoothProfile.STATE_CONNECTED
                    val name = safeBluetoothDeviceName(context, device)
                    val bat = btBatteryByAddress[device.address]
                    if (connected) {
                        lastBtConnectedName = name
                        lastBtConnectMs = System.currentTimeMillis()
                    }
                    emitBluetoothDeduped(
                        deviceName = name,
                        batteryPercent = bat,
                        isConnected = connected
                    )
                }

                ACTION_BT_BATTERY_CHANGED -> {
                    if (!PermissionHelper.hasBluetoothConnectPermission(context)) return
                    val device = getBluetoothDeviceExtra(intent) ?: return
                    val level = intent.getIntExtra(EXTRA_BT_BATTERY_LEVEL, -1)
                    if (level !in 0..100) return
                    val prev = btBatteryByAddress[device.address]
                    btBatteryByAddress[device.address] = level
                    val name = safeBluetoothDeviceName(context, device)
                    val recentConnect = name == lastBtConnectedName &&
                        System.currentTimeMillis() - lastBtConnectMs < 6000L
                    if (recentConnect || prev == null || abs(prev - level) >= 10) {
                        IslandRepository.postBluetoothEvent(
                            deviceName = name,
                            batteryPercent = level,
                            isConnected = true
                        )
                    }
                }

                AudioManager.RINGER_MODE_CHANGED_ACTION -> {
                    val mode = intent.getIntExtra(AudioManager.EXTRA_RINGER_MODE, -1)
                    if (mode == -1) return
                    if (lastRingerMode == null) {
                        lastRingerMode = mode
                        return
                    }
                    if (lastRingerMode != mode) {
                        lastRingerMode = mode
                        val label = when (mode) {
                            AudioManager.RINGER_MODE_SILENT -> "SILENT"
                            AudioManager.RINGER_MODE_VIBRATE -> "VIBRATE"
                            else -> "RING"
                        }
                        IslandRepository.postRingerEvent(label)
                    }
                }

                NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED -> {
                    val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
                    val current = nm.currentInterruptionFilter
                    if (lastDndFilter == null) {
                        lastDndFilter = current
                        return
                    }
                    if (lastDndFilter != current) {
                        lastDndFilter = current
                        val label = if (current == NotificationManager.INTERRUPTION_FILTER_ALL) {
                            "DND OFF"
                        } else {
                            "DND"
                        }
                        IslandRepository.postRingerEvent(label)
                    }
                }

                ACTION_VOLUME_CHANGED -> {
                    val stream = intent.getIntExtra(EXTRA_VOLUME_STREAM_TYPE, -1)
                    if (stream !in trackedVolumeStreams) return

                    val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
                    val minVol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        am.getStreamMinVolume(stream)
                    } else {
                        0
                    }
                    val maxVol = am.getStreamMaxVolume(stream)
                    val span = (maxVol - minVol).coerceAtLeast(1)
                    val currentVol = am.getStreamVolume(stream).coerceIn(minVol, maxVol)
                    val prevVol = lastVolumeByStream[stream]
                    lastVolumeByStream[stream] = currentVol

                    val now = System.currentTimeMillis()
                    if (prevVol == currentVol && now - lastVolumeEventMs < 400L) return
                    lastVolumeEventMs = now

                    val pct = (((currentVol - minVol) * 100f) / span).roundToInt().coerceIn(0, 100)
                    val muted = currentVol == minVol || am.isStreamMute(stream)
                    val label = when (stream) {
                        AudioManager.STREAM_RING -> "RING"
                        AudioManager.STREAM_ALARM -> "ALARM"
                        AudioManager.STREAM_VOICE_CALL -> "CALL"
                        else -> "MEDIA"
                    }
                    IslandRepository.postVolumeEvent(label, pct, isMuted = muted)
                }
            }
        }
    }

    @Synchronized
    fun acquire(context: Context) {
        if (activeConsumers == 0) {
            val app = context.applicationContext
            appContext = app

            val pm = app.getSystemService(Context.POWER_SERVICE) as? PowerManager
            IslandRepository.setScreenInteractive(pm?.isInteractive ?: true)
            IslandRepository.setPowerSaveActive(pm?.isPowerSaveMode == true)

            // Register persistent TorchCallback immediately so Quick Settings flashlight never triggers camera tally
            IslandRepository.initTorchMonitor(app)
            AudioVisualizerMonitor.acquire(app)
            IslandRepository.onTorchCameraActivatedListener = { camId ->
                cameraDebouncer?.onTorchActivated(camId)
            }

            val am = app.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            if (am != null) {
                for (stream in trackedVolumeStreams) {
                    runCatching { lastVolumeByStream[stream] = am.getStreamVolume(stream) }
                }
                registerPrivacyAudioCallback(am)
            }
            val cm = app.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
            if (cm != null) {
                registerPrivacyCameraCallback(cm)
            }

            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_USER_PRESENT)
                addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
                addAction(Intent.ACTION_BATTERY_CHANGED)
                addAction(Intent.ACTION_POWER_CONNECTED)
                addAction(Intent.ACTION_POWER_DISCONNECTED)
                addAction(Intent.ACTION_HEADSET_PLUG)
                addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
                addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
                addAction(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED)
                addAction(ACTION_BT_BATTERY_CHANGED)
                addAction(AudioManager.RINGER_MODE_CHANGED_ACTION)
                addAction(NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED)
                addAction(ACTION_VOLUME_CHANGED)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                app.registerReceiver(systemReceiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                @Suppress("DEPRECATION")
                app.registerReceiver(systemReceiver, filter)
            }
        }
        activeConsumers++
    }

    @Synchronized
    fun release() {
        if (activeConsumers <= 0) return
        activeConsumers--
        if (activeConsumers == 0) {
            appContext?.let { ctx ->
                runCatching { ctx.unregisterReceiver(systemReceiver) }
                val am = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                audioRecordingCallback?.let { cb -> runCatching { am?.unregisterAudioRecordingCallback(cb) } }
                val cm = ctx.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
                cameraAvailabilityCallback?.let { cb -> runCatching { cm?.unregisterAvailabilityCallback(cb) } }
                IslandRepository.releaseTorchMonitor(ctx)
            }
            AudioVisualizerMonitor.release()
            IslandRepository.onTorchCameraActivatedListener = null
            audioRecordingCallback = null
            cameraAvailabilityCallback = null
            cameraDebouncer?.clear()
            cameraDebouncer = null
            micActive = false
            micStartTimeMs = null
            appContext = null
            lastWasCharging = null
            lastRingerMode = null
            lastHeadsetState = null
            lastDndFilter = null
            lastBtSignature = null
            lastBtTimeMs = 0L
            lastBtConnectedName = null
            lastBtConnectMs = 0L
            btBatteryByAddress.clear()
            lastVolumeEventMs = 0L
            lastVolumeByStream.clear()
        }
    }

    private fun registerPrivacyAudioCallback(am: AudioManager) {
        val cb = object : AudioManager.AudioRecordingCallback() {
            override fun onRecordingConfigChanged(configs: MutableList<AudioRecordingConfiguration>?) {
                val nowMic = !configs.isNullOrEmpty()
                if (micActive != nowMic) {
                    micActive = nowMic
                    micStartTimeMs = if (nowMic) System.currentTimeMillis() else null
                    IslandRepository.updatePrivacyStatus(
                        micActive = micActive,
                        cameraActive = cameraDebouncer?.hasActiveCameras() == true,
                        micStartTimeMs = micStartTimeMs
                    )
                }
            }
        }
        audioRecordingCallback = cb
        runCatching {
            am.registerAudioRecordingCallback(cb, null)
            micActive = am.activeRecordingConfigurations.isNotEmpty()
            micStartTimeMs = if (micActive) System.currentTimeMillis() else null
        }
    }

    private fun registerPrivacyCameraCallback(cm: CameraManager) {
        val validIds = runCatching { cm.cameraIdList.toSet() }.getOrDefault(emptySet())
        val debouncer = CameraPrivacyDebouncer(
            scope = monitorScope,
            debounceMs = CAMERA_DEBOUNCE_MS,
            validCameraIds = validIds,
            isTorchUsingCamera = { camId -> IslandRepository.isTorchUsingCamera(camId) },
            onActiveCamerasChanged = { activeSet ->
                IslandRepository.updatePrivacyStatus(
                    micActive = micActive,
                    cameraActive = activeSet.isNotEmpty(),
                    micStartTimeMs = micStartTimeMs
                )
            }
        )
        cameraDebouncer = debouncer

        val cb = object : CameraManager.AvailabilityCallback() {
            override fun onCameraUnavailable(cameraId: String) {
                debouncer.onCameraUnavailable(cameraId)
            }

            override fun onCameraAvailable(cameraId: String) {
                debouncer.onCameraAvailable(cameraId)
            }
        }
        cameraAvailabilityCallback = cb
        runCatching { cm.registerAvailabilityCallback(cb, null) }
    }

    private data class BatteryTelemetry(
        val watts: Float?,
        val currentMa: Int?,
        val temperatureC: Float?,
        val chargeEtaMinutes: Int?
    )

    private fun readBatteryTelemetry(
        context: Context,
        batteryIntent: Intent?,
        isCharging: Boolean
    ): BatteryTelemetry {
        val tempTenths = batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1) ?: -1
        val tempC = if (tempTenths > 0) (tempTenths / 10f) else null

        val rawVoltage = batteryIntent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1) ?: -1
        val voltageV = when {
            rawVoltage > 100 -> rawVoltage / 1000f
            rawVoltage in 1..20 -> rawVoltage.toFloat()
            else -> 4.0f
        }

        val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val rawCurrent = bm?.let {
            val now = it.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
            if (now != Int.MIN_VALUE && now != 0) now
            else {
                val avg = it.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_AVERAGE)
                if (avg != Int.MIN_VALUE && avg != 0) avg else 0
            }
        } ?: 0

        val absRaw = abs(rawCurrent)
        val currentMa = when {
            absRaw >= 25_000 -> (absRaw / 1000f).roundToInt()
            absRaw in 100..15_000 && isCharging -> absRaw
            absRaw > 0 -> (absRaw / 1000f).roundToInt()
            else -> null
        }?.takeIf { it > 0 }

        val watts = if (isCharging && currentMa != null && currentMa >= 50) {
            ((voltageV * (currentMa / 1000f)) * 10f).roundToInt() / 10f
        } else {
            null
        }
        val etaMinutes = if (isCharging && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching { bm?.computeChargeTimeRemaining() }
                .getOrNull()
                ?.takeIf { it > 0L }
                ?.let { (it / 60_000L).toInt().coerceAtLeast(1) }
        } else {
            null
        }
        return BatteryTelemetry(
            watts = watts,
            currentMa = currentMa,
            temperatureC = tempC,
            chargeEtaMinutes = etaMinutes
        )
    }

    private fun emitBluetoothDeduped(
        deviceName: String,
        batteryPercent: Int? = null,
        isConnected: Boolean
    ) {
        val sig = "$deviceName|$isConnected"
        val now = System.currentTimeMillis()
        if (sig == lastBtSignature && now - lastBtTimeMs < 1500L) return
        lastBtSignature = sig
        lastBtTimeMs = now
        IslandRepository.postBluetoothEvent(
            deviceName = deviceName,
            batteryPercent = batteryPercent,
            isConnected = isConnected
        )
    }

    private fun safeBluetoothDeviceName(context: Context, device: BluetoothDevice): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return "Bluetooth Audio"
        }
        return try {
            device.name?.takeIf { it.isNotBlank() } ?: "Bluetooth Audio"
        } catch (_: SecurityException) {
            "Bluetooth Audio"
        }
    }

    @Suppress("DEPRECATION")
    private fun getBluetoothDeviceExtra(intent: Intent): BluetoothDevice? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        } else {
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
        }
    }
}

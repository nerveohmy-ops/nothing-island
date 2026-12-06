package com.example.nothingisland.data.sources

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Debounces [android.hardware.camera2.CameraManager.AvailabilityCallback] events to suppress
 * transient background camera probes (e.g., Screen Attention or HAL warm-up checks) that never
 * trigger the system privacy indicator. Also filters out non-existent IDs and active torch usage.
 */
class CameraPrivacyDebouncer(
    private val scope: CoroutineScope,
    private val debounceMs: Long = 650L,
    private val validCameraIds: Set<String>,
    private val isTorchUsingCamera: (String) -> Boolean,
    private val onActiveCamerasChanged: (Set<String>) -> Unit
) {
    private val lock = Any()
    private val activeCameraIds = mutableSetOf<String>()
    private val pendingJobs = mutableMapOf<String, Job>()

    fun onCameraUnavailable(cameraId: String) {
        if (cameraId !in validCameraIds) return
        if (isTorchUsingCamera(cameraId)) return

        synchronized(lock) {
            if (cameraId in activeCameraIds) return
            pendingJobs.remove(cameraId)?.cancel()
            val job = scope.launch {
                delay(debounceMs)
                if (isTorchUsingCamera(cameraId)) {
                    synchronized(lock) { pendingJobs.remove(cameraId) }
                    return@launch
                }
                val snapshot: Set<String>?
                synchronized(lock) {
                    pendingJobs.remove(cameraId)
                    snapshot = if (activeCameraIds.add(cameraId)) {
                        activeCameraIds.toSet()
                    } else {
                        null
                    }
                }
                if (snapshot != null) {
                    onActiveCamerasChanged(snapshot)
                }
            }
            pendingJobs[cameraId] = job
        }
    }

    fun onCameraAvailable(cameraId: String) {
        if (cameraId !in validCameraIds) return
        val snapshot: Set<String>?
        synchronized(lock) {
            pendingJobs.remove(cameraId)?.cancel()
            snapshot = if (activeCameraIds.remove(cameraId)) {
                activeCameraIds.toSet()
            } else {
                null
            }
        }
        if (snapshot != null) {
            onActiveCamerasChanged(snapshot)
        }
    }

    fun onTorchActivated(cameraId: String) {
        val snapshot: Set<String>?
        synchronized(lock) {
            pendingJobs.remove(cameraId)?.cancel()
            snapshot = if (activeCameraIds.remove(cameraId)) {
                activeCameraIds.toSet()
            } else {
                null
            }
        }
        if (snapshot != null) {
            onActiveCamerasChanged(snapshot)
        }
    }

    fun hasActiveCameras(): Boolean = synchronized(lock) { activeCameraIds.isNotEmpty() }

    fun clear() {
        synchronized(lock) {
            pendingJobs.values.forEach { it.cancel() }
            pendingJobs.clear()
            activeCameraIds.clear()
        }
    }
}

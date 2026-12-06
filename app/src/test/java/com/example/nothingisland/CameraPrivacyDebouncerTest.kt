package com.example.nothingisland

import com.example.nothingisland.data.sources.CameraPrivacyDebouncer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CameraPrivacyDebouncerTest {

    @Test
    fun shortProbeBelowDebounce_neverTriggersCameraActive() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            var updates = 0
            val debouncer = CameraPrivacyDebouncer(
                scope = scope,
                debounceMs = 120L,
                validCameraIds = setOf("0", "1"),
                isTorchUsingCamera = { false },
                onActiveCamerasChanged = { updates++ }
            )

            debouncer.onCameraUnavailable("0")
            Thread.sleep(40L)
            debouncer.onCameraAvailable("0")
            Thread.sleep(150L)

            assertEquals(0, updates)
            assertFalse(debouncer.hasActiveCameras())
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun sustainedCameraUse_activatesAfterDebounce_andClearsOnAvailable() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val history = mutableListOf<Set<String>>()
            val debouncer = CameraPrivacyDebouncer(
                scope = scope,
                debounceMs = 80L,
                validCameraIds = setOf("0", "1"),
                isTorchUsingCamera = { false },
                onActiveCamerasChanged = { history.add(it) }
            )

            debouncer.onCameraUnavailable("1")
            Thread.sleep(150L)
            assertTrue(debouncer.hasActiveCameras())
            assertEquals(listOf(setOf("1")), history)

            debouncer.onCameraAvailable("1")
            assertFalse(debouncer.hasActiveCameras())
            assertEquals(listOf(setOf("1"), emptySet()), history)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun unknownCameraId_andTorchCamera_areIgnored() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            var torchOn = false
            var updates = 0
            val debouncer = CameraPrivacyDebouncer(
                scope = scope,
                debounceMs = 80L,
                validCameraIds = setOf("0", "1"),
                isTorchUsingCamera = { id -> torchOn && id == "0" },
                onActiveCamerasChanged = { updates++ }
            )

            // Unknown camera ID not in cameraIdList
            debouncer.onCameraUnavailable("99")
            Thread.sleep(140L)
            assertEquals(0, updates)

            // Torch becomes active mid-debounce -> cancels phantom camera event
            debouncer.onCameraUnavailable("0")
            torchOn = true
            debouncer.onTorchActivated("0")
            Thread.sleep(140L)
            assertEquals(0, updates)
            assertFalse(debouncer.hasActiveCameras())
        } finally {
            scope.cancel()
        }
    }
}

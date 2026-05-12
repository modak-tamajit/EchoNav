package com.echonav.presentation.viewmodel

import com.echonav.data.model.AppMode
import com.echonav.data.model.DetectedObject

/**
 * Immutable snapshot of the visible app state.
 */
data class EchoNavUiState(
    val isDetecting: Boolean = false,
    val currentMode: AppMode = AppMode.NAVIGATE,
    val detectedObjects: List<DetectedObject> = emptyList(),
    val lastAnnouncement: String = "",
    val isModelReady: Boolean = false,
    val hasCameraPermission: Boolean = false,
    val hasNotificationPermission: Boolean = true,
    val calibrationProfile: String = "STANDARD",
    val inferenceTimeMs: Long = 0L
)

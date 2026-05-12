package com.echonav.data.model

/**
 * Offline, locally stored navigation calibration.
 *
 * sensitivityScale > 1.0 makes the app warn earlier.
 * centerOffset shifts the collision corridor for tilted or off-center mounting.
 * walkingSpeedMps tunes time-to-collision urgency.
 */
data class NavigationCalibration(
    val profile: CalibrationProfile = CalibrationProfile.STANDARD,
    val sensitivityScale: Float = 1.0f,
    val walkingSpeedMps: Float = 1.2f,
    val centerOffset: Float = 0f
) {
    val announcement: String
        get() = when (profile) {
            CalibrationProfile.CONSERVATIVE -> "Conservative calibration. Earlier warnings."
            CalibrationProfile.STANDARD -> "Standard calibration."
            CalibrationProfile.COMPACT -> "Compact calibration. Fewer side warnings."
        }

    companion object {
        val DEFAULT = NavigationCalibration()

        fun forProfile(profile: CalibrationProfile): NavigationCalibration = when (profile) {
            CalibrationProfile.CONSERVATIVE -> NavigationCalibration(
                profile = profile,
                sensitivityScale = 1.25f,
                walkingSpeedMps = 1.35f,
                centerOffset = 0f
            )
            CalibrationProfile.STANDARD -> DEFAULT
            CalibrationProfile.COMPACT -> NavigationCalibration(
                profile = profile,
                sensitivityScale = 0.85f,
                walkingSpeedMps = 1.0f,
                centerOffset = 0f
            )
        }
    }
}

enum class CalibrationProfile {
    CONSERVATIVE,
    STANDARD,
    COMPACT;

    fun next(): CalibrationProfile = when (this) {
        CONSERVATIVE -> STANDARD
        STANDARD -> COMPACT
        COMPACT -> CONSERVATIVE
    }
}

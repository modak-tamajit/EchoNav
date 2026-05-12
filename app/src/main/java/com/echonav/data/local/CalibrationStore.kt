package com.echonav.data.local

import android.content.Context
import com.echonav.data.model.CalibrationProfile
import com.echonav.data.model.NavigationCalibration

/**
 * Local-only calibration persistence. No network, accounts, or cloud sync.
 */
class CalibrationStore(context: Context) {

    companion object {
        private const val PREFS_NAME = "echonav_calibration"
        private const val KEY_PROFILE = "profile"
        private const val KEY_SENSITIVITY = "sensitivity_scale"
        private const val KEY_WALKING_SPEED = "walking_speed_mps"
        private const val KEY_CENTER_OFFSET = "center_offset"
    }

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(): NavigationCalibration {
        val profile = runCatching {
            CalibrationProfile.valueOf(
                prefs.getString(KEY_PROFILE, CalibrationProfile.STANDARD.name)
                    ?: CalibrationProfile.STANDARD.name
            )
        }.getOrDefault(CalibrationProfile.STANDARD)

        val defaults = NavigationCalibration.forProfile(profile)
        return defaults.copy(
            sensitivityScale = prefs.getFloat(KEY_SENSITIVITY, defaults.sensitivityScale),
            walkingSpeedMps = prefs.getFloat(KEY_WALKING_SPEED, defaults.walkingSpeedMps),
            centerOffset = prefs.getFloat(KEY_CENTER_OFFSET, defaults.centerOffset)
        )
    }

    fun save(calibration: NavigationCalibration) {
        prefs.edit()
            .putString(KEY_PROFILE, calibration.profile.name)
            .putFloat(KEY_SENSITIVITY, calibration.sensitivityScale)
            .putFloat(KEY_WALKING_SPEED, calibration.walkingSpeedMps)
            .putFloat(KEY_CENTER_OFFSET, calibration.centerOffset)
            .apply()
    }

    fun cycleProfile(): NavigationCalibration {
        val next = load().profile.next()
        return NavigationCalibration.forProfile(next).also(::save)
    }
}

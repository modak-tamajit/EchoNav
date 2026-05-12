package com.echonav.services

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import com.echonav.domain.usecase.DirectionEngine

/**
 * Directional and urgent vibration feedback.
 */
class HapticService(context: Context) {

    companion object {
        private const val TAG = "HapticService"

        private val DANGER_PATTERN = longArrayOf(0L, 250L, 100L, 250L, 100L, 250L, 200L)
        private val DANGER_AMPLITUDES = intArrayOf(0, 255, 0, 255, 0, 255, 0)
        private const val DANGER_REPEAT = 0

        private val LEFT_PATTERN = longArrayOf(0L, 60L, 80L, 180L)
        private val LEFT_AMPLITUDES = intArrayOf(0, 180, 0, 220)

        private val RIGHT_PATTERN = longArrayOf(0L, 180L, 80L, 60L)
        private val RIGHT_AMPLITUDES = intArrayOf(0, 220, 0, 180)

        private val APPROACH_LEFT_PATTERN = longArrayOf(0L, 70L, 50L, 120L, 50L, 190L)
        private val APPROACH_RIGHT_PATTERN = longArrayOf(0L, 190L, 50L, 120L, 50L, 70L)
        private val APPROACH_AMPLITUDES = intArrayOf(0, 135, 0, 195, 0, 255)

        private val CLEAR_PATTERN = longArrayOf(0L, 45L, 70L, 45L)
        private val CLEAR_AMPLITUDES = intArrayOf(0, 70, 0, 70)

        private const val AWARENESS_DURATION = 80L
        private const val AWARENESS_AMPLITUDE = 110
    }

    private val vibrator: Vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
        manager.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
    }

    fun danger() {
        if (!vibrator.hasVibrator()) return
        try {
            vibrator.cancel()
            val effect = VibrationEffect.createWaveform(
                DANGER_PATTERN,
                DANGER_AMPLITUDES,
                DANGER_REPEAT
            )
            vibrator.vibrate(effect)
        } catch (e: Exception) {
            Log.w(TAG, "Danger vibration failed: ${e.message}")
        }
    }

    fun directional(zone: DirectionEngine.Zone) {
        if (zone == DirectionEngine.Zone.CENTER) {
            danger()
            return
        }
        if (!vibrator.hasVibrator()) return

        try {
            vibrator.cancel()
            val (pattern, amplitudes) = when (zone) {
                DirectionEngine.Zone.LEFT -> LEFT_PATTERN to LEFT_AMPLITUDES
                DirectionEngine.Zone.RIGHT -> RIGHT_PATTERN to RIGHT_AMPLITUDES
                DirectionEngine.Zone.CENTER -> LEFT_PATTERN to LEFT_AMPLITUDES
            }
            val effect = VibrationEffect.createWaveform(pattern, amplitudes, -1)
            vibrator.vibrate(effect)
        } catch (e: Exception) {
            Log.w(TAG, "Directional vibration failed: ${e.message}")
        }
    }

    fun awareness() {
        if (!vibrator.hasVibrator()) return
        try {
            val effect = VibrationEffect.createOneShot(AWARENESS_DURATION, AWARENESS_AMPLITUDE)
            vibrator.vibrate(effect)
        } catch (e: Exception) {
            Log.w(TAG, "Awareness vibration failed: ${e.message}")
        }
    }

    fun approaching(zone: DirectionEngine.Zone) {
        if (zone == DirectionEngine.Zone.CENTER) {
            danger()
            return
        }
        if (!vibrator.hasVibrator()) return

        try {
            vibrator.cancel()
            val pattern = when (zone) {
                DirectionEngine.Zone.LEFT -> APPROACH_LEFT_PATTERN
                DirectionEngine.Zone.RIGHT -> APPROACH_RIGHT_PATTERN
                DirectionEngine.Zone.CENTER -> APPROACH_LEFT_PATTERN
            }
            val effect = VibrationEffect.createWaveform(pattern, APPROACH_AMPLITUDES, -1)
            vibrator.vibrate(effect)
        } catch (e: Exception) {
            Log.w(TAG, "Approach vibration failed: ${e.message}")
        }
    }

    fun pathClear() {
        if (!vibrator.hasVibrator()) return
        try {
            vibrator.cancel()
            val effect = VibrationEffect.createWaveform(CLEAR_PATTERN, CLEAR_AMPLITUDES, -1)
            vibrator.vibrate(effect)
        } catch (e: Exception) {
            Log.w(TAG, "Path-clear vibration failed: ${e.message}")
        }
    }

    fun stop() = danger()

    fun cancel() {
        vibrator.cancel()
    }
}

package com.echonav.services

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import com.echonav.domain.usecase.DirectionEngine

/**
 * HapticService provides directional vibration feedback for EchoNav.
 *
 * Three feedback levels mapped to risk:
 *   🔴 STOP:       Strong triple pulse — STOP walking immediately.
 *   🟡 DIRECTIONAL: Left/right-weighted pulse — guide user away from obstacle.
 *   🟢 AWARENESS:   Single short buzz — general informational feedback.
 *
 * Directional haptics (Phase 13):
 *   left obstacle  → short-long pattern (feels "left")
 *   right obstacle → long-short pattern (feels "right")
 *   center/stop    → strong triple pulse
 */
class HapticService(context: Context) {

    companion object {
        private const val TAG = "HapticService"

        // 🔴 STOP pattern: three strong rapid pulses
        private val STOP_PATTERN    = longArrayOf(0L, 200L, 80L, 200L, 80L, 200L)
        private val STOP_AMPLITUDES = intArrayOf(0, 255, 0, 255, 0, 255)

        // 🟡 LEFT obstacle pattern: short-long (nudge right)
        private val LEFT_PATTERN    = longArrayOf(0L, 60L, 80L, 180L)
        private val LEFT_AMPLITUDES = intArrayOf(0, 180, 0, 220)

        // 🟡 RIGHT obstacle pattern: long-short (nudge left)
        private val RIGHT_PATTERN    = longArrayOf(0L, 180L, 80L, 60L)
        private val RIGHT_AMPLITUDES = intArrayOf(0, 220, 0, 180)

        // 🟢 Awareness: single short pulse
        private const val AWARENESS_DURATION  = 80L
        private const val AWARENESS_AMPLITUDE = 110
    }

    private val vibrator: Vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
        manager.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
    }

    /**
     * Triggers STOP vibration — strong triple pulse.
     * Used when an obstacle is CRITICALLY close in the center.
     */
    fun stop() {
        if (!vibrator.hasVibrator()) return
        try {
            vibrator.cancel()
            val effect = VibrationEffect.createWaveform(STOP_PATTERN, STOP_AMPLITUDES, -1)
            vibrator.vibrate(effect)
        } catch (e: Exception) {
            Log.w(TAG, "Stop vibration failed: ${e.message}")
        }
    }

    /**
     * Triggers directional vibration based on where the obstacle is.
     * Left obstacle → right-nudge pattern.
     * Right obstacle → left-nudge pattern.
     * Center obstacle → stop pattern.
     */
    fun directional(zone: DirectionEngine.Zone) {
        if (!vibrator.hasVibrator()) return
        try {
            vibrator.cancel()
            val (pattern, amplitudes) = when (zone) {
                DirectionEngine.Zone.LEFT   -> LEFT_PATTERN to LEFT_AMPLITUDES
                DirectionEngine.Zone.RIGHT  -> RIGHT_PATTERN to RIGHT_AMPLITUDES
                DirectionEngine.Zone.CENTER -> STOP_PATTERN to STOP_AMPLITUDES
            }
            val effect = VibrationEffect.createWaveform(pattern, amplitudes, -1)
            vibrator.vibrate(effect)
        } catch (e: Exception) {
            Log.w(TAG, "Directional vibration failed: ${e.message}")
        }
    }

    /**
     * Triggers a short single buzz — used for general awareness.
     */
    fun awareness() {
        if (!vibrator.hasVibrator()) return
        try {
            val effect = VibrationEffect.createOneShot(AWARENESS_DURATION, AWARENESS_AMPLITUDE)
            vibrator.vibrate(effect)
        } catch (e: Exception) {
            Log.w(TAG, "Awareness vibration failed: ${e.message}")
        }
    }

    /**
     * Legacy danger method — maps to stop().
     */
    fun danger() = stop()

    /**
     * Cancels any in-progress vibration.
     */
    fun cancel() {
        vibrator.cancel()
    }
}

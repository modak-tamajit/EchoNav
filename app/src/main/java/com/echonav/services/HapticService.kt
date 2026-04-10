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

        // 🔴 DANGER pattern: strong triple pulse repeated — continuous until cancelled
        // repeat=0 means loop from index 0, giving a continuous urgent buzz
        private val DANGER_PATTERN    = longArrayOf(0L, 250L, 100L, 250L, 100L, 250L, 200L)
        private val DANGER_AMPLITUDES = intArrayOf(0, 255, 0, 255, 0, 255, 0)
        private const val DANGER_REPEAT = 0 // loop from start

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
     * Triggers DANGER vibration — strong repeating pulse until cancelled.
     * Used when a CRITICAL obstacle is detected. Loops continuously so the user
     * feels urgent feedback regardless of how long TTS takes.
     * Caller must call cancel() when the danger has passed.
     */
    fun danger() {
        if (!vibrator.hasVibrator()) return
        try {
            vibrator.cancel()
            val effect = VibrationEffect.createWaveform(
                DANGER_PATTERN, DANGER_AMPLITUDES, DANGER_REPEAT
            )
            vibrator.vibrate(effect)
        } catch (e: Exception) {
            Log.w(TAG, "Danger vibration failed: ${e.message}")
        }
    }

    /**
     * Triggers directional vibration based on where the obstacle is.
     * LEFT obstacle → right-nudge pattern (short-long).
     * RIGHT obstacle → left-nudge pattern (long-short).
     * CENTER obstacle → danger pattern (repeating — calls danger()).
     */
    fun directional(zone: DirectionEngine.Zone) {
        if (zone == DirectionEngine.Zone.CENTER) {
            danger()
            return
        }
        if (!vibrator.hasVibrator()) return
        try {
            vibrator.cancel()
            val (pattern, amplitudes) = when (zone) {
                DirectionEngine.Zone.LEFT  -> LEFT_PATTERN to LEFT_AMPLITUDES
                DirectionEngine.Zone.RIGHT -> RIGHT_PATTERN to RIGHT_AMPLITUDES
                DirectionEngine.Zone.CENTER -> LEFT_PATTERN to LEFT_AMPLITUDES // unreachable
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
     * Legacy alias — maps to danger().
     */
    fun stop() = danger()

    /**
     * Cancels any in-progress vibration.
     */
    fun cancel() {
        vibrator.cancel()
    }
}

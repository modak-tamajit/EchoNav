package com.echonav.domain.usecase

import com.echonav.data.model.DetectedObject

/**
 * Distance Estimator — converts bounding box area into human-friendly distance.
 *
 * Uses bounding box area as a proxy for distance:
 *   Larger area = closer to camera.
 *
 * Four-tier distance system with HUMAN-FRIENDLY output:
 *   > 0.25  →  "very close"     (immediate danger — about to collide)
 *   > 0.12  →  "1 step away"    (1 walking step — react now)
 *   > 0.04  →  "2 to 3 steps ahead"  (moderate — be aware)
 *   ≤ 0.04  →  "far ahead"      (distant — low priority)
 *
 * These thresholds are calibrated for 320×320 model input at walking speed.
 */
class DistanceUseCase {

    companion object {
        const val THRESHOLD_VERY_CLOSE = 0.25f  // Immediate collision danger
        const val THRESHOLD_ONE_STEP   = 0.12f  // ~1 walking step away
        const val THRESHOLD_FEW_STEPS  = 0.04f  // ~2-3 steps ahead
    }

    /**
     * Returns a human-friendly, natural distance label.
     * Designed to feel intuitive for a blind user walking.
     */
    fun execute(obj: DetectedObject): String {
        return when {
            obj.normalizedArea > THRESHOLD_VERY_CLOSE -> "very close"
            obj.normalizedArea > THRESHOLD_ONE_STEP   -> "1 step away"
            obj.normalizedArea > THRESHOLD_FEW_STEPS  -> "2 to 3 steps ahead"
            else                                      -> "far ahead"
        }
    }

    /**
     * Returns true if the object is dangerously close.
     * Used to trigger CRITICAL risk and urgent haptic feedback.
     */
    fun isDanger(obj: DetectedObject): Boolean =
        obj.normalizedArea > THRESHOLD_VERY_CLOSE

    /**
     * Returns true if the object is within warning range (1 step or closer).
     */
    fun isWarning(obj: DetectedObject): Boolean =
        obj.normalizedArea > THRESHOLD_ONE_STEP
}

package com.echonav.domain.usecase

import com.echonav.data.model.DetectedObject

/**
 * Converts bounding-box area into walking-distance bands.
 */
class DistanceUseCase {

    companion object {
        const val THRESHOLD_VERY_CLOSE = 0.25f
        const val THRESHOLD_ONE_STEP = 0.12f
        const val THRESHOLD_FEW_STEPS = 0.04f
    }

    enum class DistanceBand(val label: String, val urgency: Int) {
        FAR("far ahead", 0),
        FEW_STEPS("2 to 3 steps ahead", 1),
        ONE_STEP("1 step away", 2),
        VERY_CLOSE("very close", 3)
    }

    fun execute(obj: DetectedObject): String = estimate(obj).label

    fun estimate(obj: DetectedObject): DistanceBand {
        return when {
            obj.normalizedArea > THRESHOLD_VERY_CLOSE -> DistanceBand.VERY_CLOSE
            obj.normalizedArea > THRESHOLD_ONE_STEP -> DistanceBand.ONE_STEP
            obj.normalizedArea > THRESHOLD_FEW_STEPS -> DistanceBand.FEW_STEPS
            else -> DistanceBand.FAR
        }
    }

    fun isDanger(obj: DetectedObject): Boolean =
        estimate(obj) == DistanceBand.VERY_CLOSE

    fun isWarning(obj: DetectedObject): Boolean =
        estimate(obj).urgency >= DistanceBand.ONE_STEP.urgency
}

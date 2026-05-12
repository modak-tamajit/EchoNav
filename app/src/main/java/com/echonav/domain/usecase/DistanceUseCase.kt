package com.echonav.domain.usecase

import com.echonav.data.model.DetectedObject
import com.echonav.data.model.NavigationCalibration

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

    fun execute(
        obj: DetectedObject,
        calibration: NavigationCalibration
    ): String = estimate(obj, calibration).label

    fun estimate(
        obj: DetectedObject,
        calibration: NavigationCalibration = NavigationCalibration.DEFAULT
    ): DistanceBand {
        val adjustedArea = adjustedArea(obj, calibration)
        return when {
            adjustedArea > THRESHOLD_VERY_CLOSE -> DistanceBand.VERY_CLOSE
            adjustedArea > THRESHOLD_ONE_STEP -> DistanceBand.ONE_STEP
            adjustedArea > THRESHOLD_FEW_STEPS -> DistanceBand.FEW_STEPS
            else -> DistanceBand.FAR
        }
    }

    fun isDanger(obj: DetectedObject): Boolean =
        estimate(obj) == DistanceBand.VERY_CLOSE

    fun isDanger(obj: DetectedObject, calibration: NavigationCalibration): Boolean =
        estimate(obj, calibration) == DistanceBand.VERY_CLOSE

    fun isWarning(obj: DetectedObject): Boolean =
        estimate(obj).urgency >= DistanceBand.ONE_STEP.urgency

    fun criticalAreaFor(
        obj: DetectedObject,
        calibration: NavigationCalibration = NavigationCalibration.DEFAULT
    ): Float = THRESHOLD_VERY_CLOSE / (classAreaWeight(obj.label) * calibration.sensitivityScale)

    private fun adjustedArea(obj: DetectedObject, calibration: NavigationCalibration): Float =
        obj.normalizedArea * classAreaWeight(obj.label) * calibration.sensitivityScale

    private fun classAreaWeight(label: String): Float = when (label.lowercase()) {
        "person" -> 1.0f
        "chair" -> 1.18f
        "table" -> 1.1f
        "couch", "bed" -> 0.85f
        "door" -> 1.25f
        "stairs" -> 1.45f
        "car", "bus", "truck" -> 0.75f
        "bicycle", "motorcycle" -> 0.95f
        "bottle", "cup" -> 2.2f
        else -> 1.0f
    }
}

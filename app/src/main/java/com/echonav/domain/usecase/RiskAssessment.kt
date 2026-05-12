package com.echonav.domain.usecase

import com.echonav.data.model.DetectedObject
import com.echonav.data.model.NavigationCalibration

/**
 * Classifies obstacles into safety levels for navigation.
 */
class RiskAssessment(
    private val distanceUseCase: DistanceUseCase,
    private val directionEngine: DirectionEngine
) {

    enum class RiskLevel {
        CRITICAL,
        WARNING,
        SAFE
    }

    data class RiskResult(
        val level: RiskLevel,
        val obj: DetectedObject,
        val distance: String,
        val distanceBand: DistanceUseCase.DistanceBand,
        val zone: DirectionEngine.Zone
    )

    fun assess(
        obj: DetectedObject,
        calibration: NavigationCalibration = NavigationCalibration.DEFAULT
    ): RiskResult {
        val distanceBand = distanceUseCase.estimate(obj, calibration)
        val distance = distanceBand.label
        val zone = directionEngine.getZone(obj, calibration)

        val distanceLevel = when (distanceBand) {
            DistanceUseCase.DistanceBand.VERY_CLOSE -> RiskLevel.CRITICAL
            DistanceUseCase.DistanceBand.ONE_STEP -> when (zone) {
                DirectionEngine.Zone.CENTER -> RiskLevel.CRITICAL
                else -> RiskLevel.WARNING
            }
            DistanceUseCase.DistanceBand.FEW_STEPS -> when (zone) {
                DirectionEngine.Zone.CENTER -> RiskLevel.WARNING
                else -> RiskLevel.SAFE
            }
            DistanceUseCase.DistanceBand.FAR -> RiskLevel.SAFE
        }

        val motionLevel = when {
            obj.timeToCollisionSeconds != null && obj.timeToCollisionSeconds <= 1.8f ->
                RiskLevel.CRITICAL
            obj.isApproaching && obj.timeToCollisionSeconds != null && obj.timeToCollisionSeconds <= 4.5f ->
                RiskLevel.WARNING
            obj.isApproaching && zone == DirectionEngine.Zone.CENTER ->
                RiskLevel.WARNING
            else -> RiskLevel.SAFE
        }

        val level = listOf(distanceLevel, motionLevel).minBy { it.ordinal }

        return RiskResult(level, obj, distance, distanceBand, zone)
    }

    fun assessAll(
        objects: List<DetectedObject>,
        calibration: NavigationCalibration = NavigationCalibration.DEFAULT
    ): List<RiskResult> =
        objects.map { assess(it, calibration) }.sortedWith(
            compareBy<RiskResult> { it.level.ordinal }
                .thenBy { if (it.zone == DirectionEngine.Zone.CENTER) 0 else 1 }
                .thenBy { it.obj.timeToCollisionSeconds ?: Float.MAX_VALUE }
                .thenByDescending { it.distanceBand.urgency }
                .thenByDescending { it.obj.normalizedArea }
                .thenByDescending { it.obj.confidence }
        )

    fun getOverallRisk(
        objects: List<DetectedObject>,
        calibration: NavigationCalibration = NavigationCalibration.DEFAULT
    ): RiskLevel {
        if (objects.isEmpty()) return RiskLevel.SAFE
        return assessAll(objects, calibration).first().level
    }
}

package com.echonav.domain.usecase

import com.echonav.data.model.DetectedObject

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

    fun assess(obj: DetectedObject): RiskResult {
        val distanceBand = distanceUseCase.estimate(obj)
        val distance = distanceBand.label
        val zone = directionEngine.getZone(obj)

        val level = when (distanceBand) {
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

        return RiskResult(level, obj, distance, distanceBand, zone)
    }

    fun assessAll(objects: List<DetectedObject>): List<RiskResult> =
        objects.map { assess(it) }.sortedWith(
            compareBy<RiskResult> { it.level.ordinal }
                .thenBy { if (it.zone == DirectionEngine.Zone.CENTER) 0 else 1 }
                .thenByDescending { it.distanceBand.urgency }
                .thenByDescending { it.obj.normalizedArea }
                .thenByDescending { it.obj.confidence }
        )

    fun getOverallRisk(objects: List<DetectedObject>): RiskLevel {
        if (objects.isEmpty()) return RiskLevel.SAFE
        return assessAll(objects).first().level
    }
}

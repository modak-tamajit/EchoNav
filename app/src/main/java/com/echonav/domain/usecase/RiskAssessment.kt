package com.echonav.domain.usecase

import com.echonav.data.model.DetectedObject

/**
 * Risk Assessment Engine — classifies detected obstacles by danger level.
 *
 * Three priority levels:
 *   🔴 CRITICAL → "STOP — obstacle very close"
 *   🟡 WARNING  → "Obstacle ahead, move slightly right"
 *   🟢 SAFE     → "Path clear"
 *
 * Risk is computed from: distance + position + object type.
 * A person directly ahead and very close is CRITICAL.
 * A chair far ahead on the side is SAFE.
 */
class RiskAssessment(
    private val distanceUseCase: DistanceUseCase,
    private val directionEngine: DirectionEngine
) {

    enum class RiskLevel {
        CRITICAL, // Immediate danger — stop walking
        WARNING,  // Be cautious — consider changing direction
        SAFE      // No immediate concern
    }

    data class RiskResult(
        val level: RiskLevel,
        val obj: DetectedObject,
        val distance: String,
        val zone: DirectionEngine.Zone
    )

    /**
     * Assesses the risk level of a single detected object.
     */
    fun assess(obj: DetectedObject): RiskResult {
        val distance = distanceUseCase.execute(obj)
        val zone = directionEngine.getZone(obj)

        val level = when {
            // Very close + center = STOP NOW
            distance == "very close" && zone == DirectionEngine.Zone.CENTER ->
                RiskLevel.CRITICAL

            // Very close on sides = still critical (could walk into it)
            distance == "very close" ->
                RiskLevel.CRITICAL

            // 1 step away + center = critical (no time to react)
            distance == "1 step away" && zone == DirectionEngine.Zone.CENTER ->
                RiskLevel.CRITICAL

            // 1 step away on sides = warning
            distance == "1 step away" ->
                RiskLevel.WARNING

            // 2-3 steps ahead + center = warning (approaching)
            distance == "2 to 3 steps ahead" && zone == DirectionEngine.Zone.CENTER ->
                RiskLevel.WARNING

            // 2-3 steps on sides = mild warning
            distance == "2 to 3 steps ahead" ->
                RiskLevel.WARNING

            // Far ahead in center = low warning
            distance == "far ahead" && zone == DirectionEngine.Zone.CENTER ->
                RiskLevel.WARNING

            // Everything else is safe
            else -> RiskLevel.SAFE
        }

        return RiskResult(level, obj, distance, zone)
    }

    /**
     * Assesses all detected objects and returns them sorted by risk level.
     * CRITICAL first, then WARNING, then SAFE.
     */
    fun assessAll(objects: List<DetectedObject>): List<RiskResult> {
        return objects
            .map { assess(it) }
            .sortedBy { it.level.ordinal } // CRITICAL(0) < WARNING(1) < SAFE(2)
    }

    /**
     * Returns the highest risk level from a set of detections.
     * Used to determine the overall scene danger.
     */
    fun getOverallRisk(objects: List<DetectedObject>): RiskLevel {
        if (objects.isEmpty()) return RiskLevel.SAFE
        return objects.minOf { assess(it).level } // min ordinal = highest risk
    }
}

package com.echonav.domain.usecase

import com.echonav.data.model.AppMode
import com.echonav.data.model.DetectedObject
import com.echonav.data.model.NavigationCalibration

/**
 * Produces one actionable guidance message for the current scene.
 */
class GuidanceEngine(
    private val directionEngine: DirectionEngine,
    private val distanceUseCase: DistanceUseCase,
    private val riskAssessment: RiskAssessment
) {

    fun generateSceneGuidance(
        obstacles: List<DetectedObject>,
        mode: AppMode,
        calibration: NavigationCalibration = NavigationCalibration.DEFAULT,
        sceneObjects: List<DetectedObject> = obstacles
    ): NavigationGuidance {
        if (obstacles.isEmpty()) {
            return NavigationGuidance(
                message = directionEngine.findSafePath(sceneObjects, calibration) ?: "Path is clear",
                riskLevel = RiskAssessment.RiskLevel.SAFE,
                isCritical = false
            )
        }

        val risks = riskAssessment.assessAll(obstacles, calibration)
        val topRisk = risks.first()

        val message = when (topRisk.level) {
            RiskAssessment.RiskLevel.CRITICAL -> buildCriticalGuidance(topRisk, mode, calibration)
            RiskAssessment.RiskLevel.WARNING -> buildWarningGuidance(topRisk, sceneObjects, mode, calibration)
            RiskAssessment.RiskLevel.SAFE -> buildSafeGuidance(sceneObjects, calibration)
        }

        return NavigationGuidance(
            message = message,
            riskLevel = topRisk.level,
            isCritical = topRisk.level == RiskAssessment.RiskLevel.CRITICAL
        )
    }

    private fun buildCriticalGuidance(
        risk: RiskAssessment.RiskResult,
        mode: AppMode,
        calibration: NavigationCalibration
    ): String {
        val zone = directionEngine.getZone(risk.obj, calibration)
        return buildString {
            if (zone == DirectionEngine.Zone.CENTER) append("Stop") else append("Caution")
            if (risk.obj.timeToCollisionSeconds != null && risk.obj.timeToCollisionSeconds <= 1.8f) {
                append(", obstacle closing fast")
            } else {
                append(", obstacle very close")
            }
            if (zone != DirectionEngine.Zone.CENTER) append(", ${directionEngine.getAction(risk.obj, calibration)}")
            if (mode == AppMode.EXPLORE) append(" (${mapLabel(risk.obj.label)})")
            append(".")
        }
    }

    private fun buildWarningGuidance(
        topRisk: RiskAssessment.RiskResult,
        sceneObjects: List<DetectedObject>,
        mode: AppMode,
        calibration: NavigationCalibration
    ): String {
        val zone = directionEngine.getZone(topRisk.obj, calibration)
        val safePath = directionEngine.findSafePath(sceneObjects, calibration)
        return buildString {
            if (topRisk.obj.isApproaching) {
                append("Obstacle approaching")
                topRisk.obj.timeToCollisionSeconds?.let { seconds ->
                    append(", ${seconds.toInt().coerceAtLeast(1)} seconds")
                }
            } else {
                append("Obstacle ")
                append(distanceToNatural(topRisk.distance))
            }
            if (zone != DirectionEngine.Zone.CENTER) append(" ${directionEngine.getPosition(topRisk.obj, calibration)}")
            if (zone == DirectionEngine.Zone.CENTER && safePath != null) append(", $safePath")
            else if (zone == DirectionEngine.Zone.CENTER) append(", slow down")
            if (mode == AppMode.EXPLORE) append(" (${mapLabel(topRisk.obj.label)})")
            append(".")
        }
    }

    private fun buildSafeGuidance(
        sceneObjects: List<DetectedObject>,
        calibration: NavigationCalibration
    ): String = directionEngine.findSafePath(sceneObjects, calibration) ?: "Slow down, obstacles all around"

    private fun distanceToNatural(distance: String): String = when (distance) {
        "very close" -> "very close"
        "1 step away" -> "one step away"
        "2 to 3 steps ahead" -> "a few steps ahead"
        "far ahead" -> "in the distance"
        else -> distance
    }

    private fun mapLabel(label: String): String = when (label.lowercase()) {
        "person" -> "person"
        "stairs" -> "steps"
        "car" -> "vehicle"
        "bicycle" -> "bicycle"
        "motorcycle" -> "motorcycle"
        "bus" -> "large vehicle"
        "truck" -> "large vehicle"
        "chair" -> "chair"
        "table" -> "table"
        "couch" -> "furniture"
        "bed" -> "furniture"
        "door" -> "doorway"
        "toilet" -> "restroom"
        "sink" -> "sink"
        "bottle" -> "small object"
        "cup" -> "small object"
        else -> label
    }
}

data class NavigationGuidance(
    val message: String,
    val riskLevel: RiskAssessment.RiskLevel,
    val isCritical: Boolean
)

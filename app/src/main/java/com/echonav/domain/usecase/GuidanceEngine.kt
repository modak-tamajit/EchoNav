package com.echonav.domain.usecase

import com.echonav.data.model.AppMode
import com.echonav.data.model.DetectedObject

/**
 * Guidance Engine — the brain of EchoNav's navigation system.
 *
 * CORE DESIGN SHIFT:
 *   ❌ Old: object → speak label ("Chair detected")
 *   ✅ New: object + position + distance + risk → action ("Stop, obstacle very close")
 *
 * The engine speaks in THREE tiers of urgency:
 *
 *   🔴 CRITICAL: "Stop. Obstacle very close."
 *   🟡 WARNING:  "Obstacle ahead, move right."
 *   🟢 SAFE:     "Path clear." / silence
 *
 * Object names are OPTIONAL and only appended in EXPLORE mode.
 */
class GuidanceEngine(
    private val directionEngine: DirectionEngine,
    private val distanceUseCase: DistanceUseCase,
    private val riskAssessment: RiskAssessment
) {

    /**
     * Generates a complete navigation guidance message for the current scene.
     *
     * This is the PRIMARY output of the entire system. It considers ALL
     * detected objects and produces a single, actionable instruction.
     *
     * @param obstacles All temporally-confirmed, priority-filtered detections.
     * @param mode Current app mode (affects verbosity).
     * @return A NavigationGuidance containing the spoken message and risk level.
     */
    fun generateSceneGuidance(
        obstacles: List<DetectedObject>,
        mode: AppMode
    ): NavigationGuidance {
        // No obstacles → path is clear
        if (obstacles.isEmpty()) {
            return NavigationGuidance(
                message = "Path is clear",
                riskLevel = RiskAssessment.RiskLevel.SAFE,
                isCritical = false
            )
        }

        // Assess risk for all obstacles
        val risks = riskAssessment.assessAll(obstacles)
        val topRisk = risks.first() // Highest risk object

        // Generate the primary guidance message
        val message = when (topRisk.level) {
            RiskAssessment.RiskLevel.CRITICAL -> buildCriticalGuidance(topRisk, mode)
            RiskAssessment.RiskLevel.WARNING  -> buildWarningGuidance(topRisk, risks, mode)
            RiskAssessment.RiskLevel.SAFE     -> buildSafeGuidance(risks, mode)
        }

        return NavigationGuidance(
            message = message,
            riskLevel = topRisk.level,
            isCritical = topRisk.level == RiskAssessment.RiskLevel.CRITICAL
        )
    }

    /**
     * 🔴 CRITICAL guidance — immediate danger, tell user to STOP.
     *
     * Output: "Stop. Obstacle very close." or "Stop. (chair) very close, move right."
     */
    private fun buildCriticalGuidance(
        risk: RiskAssessment.RiskResult,
        mode: AppMode
    ): String {
        val action = directionEngine.getAction(risk.obj)
        val zone = directionEngine.getZone(risk.obj)

        return buildString {
            // Always start with STOP for center obstacles
            if (zone == DirectionEngine.Zone.CENTER) {
                append("Stop")
            } else {
                // Side obstacle — tell them to move away
                append("Caution")
            }

            // Distance context
            append(", obstacle very close")

            // Add direction action if not center
            if (zone != DirectionEngine.Zone.CENTER) {
                append(", $action")
            }

            // Optional: append object name in EXPLORE mode only
            if (mode == AppMode.EXPLORE) {
                val label = mapLabelToNatural(risk.obj.label)
                append(" ($label)")
            }

            append(".")
        }
    }

    /**
     * 🟡 WARNING guidance — approaching obstacle, suggest course correction.
     *
     * Output: "Obstacle ahead, move right." or "Obstacle nearby on your left."
     */
    private fun buildWarningGuidance(
        topRisk: RiskAssessment.RiskResult,
        allRisks: List<RiskAssessment.RiskResult>,
        mode: AppMode
    ): String {
        val position = directionEngine.getPosition(topRisk.obj)
        val safePath = directionEngine.findSafePath(allRisks.map { it.obj })
        val zone = directionEngine.getZone(topRisk.obj)
        val distStr = distanceToNatural(topRisk.distance)

        return buildString {
            // Describe the threat with position
            if (zone == DirectionEngine.Zone.CENTER) {
                append("Obstacle $distStr ahead")
            } else {
                append("Obstacle $distStr $position")
            }

            // Suggest safe path if center is blocked
            if (zone == DirectionEngine.Zone.CENTER && safePath != null) {
                append(", $safePath")
            } else if (zone == DirectionEngine.Zone.CENTER) {
                append(", slow down")
            }

            // Optional label in EXPLORE mode
            if (mode == AppMode.EXPLORE) {
                val label = mapLabelToNatural(topRisk.obj.label)
                append(" ($label)")
            }

            append(".")
        }
    }

    /**
     * 🟢 SAFE guidance — no immediate danger, provide path status.
     *
     * Output: "Continue ahead." or "Path clear." or silence.
     */
    private fun buildSafeGuidance(
        allRisks: List<RiskAssessment.RiskResult>,
        mode: AppMode
    ): String {
        val safePath = directionEngine.findSafePath(allRisks.map { it.obj })
        return safePath ?: "Slow down, obstacles all around"
    }

    /**
     * Converts raw distance labels to more natural, human-friendly phrasing.
     */
    private fun distanceToNatural(distance: String): String {
        return when (distance) {
            "very close"        -> "very close"
            "1 step away"       -> "one step ahead"
            "2 to 3 steps ahead" -> "a few steps ahead"
            "far ahead"         -> "in the distance"
            else                -> distance
        }
    }

    /**
     * Maps raw model labels into user-friendly names.
     * Only used in EXPLORE mode as a parenthetical.
     */
    private fun mapLabelToNatural(label: String): String {
        return when (label.lowercase()) {
            "person"     -> "person"
            "stairs"     -> "steps"
            "car"        -> "vehicle"
            "bicycle"    -> "bicycle"
            "motorcycle" -> "motorcycle"
            "bus"        -> "large vehicle"
            "truck"      -> "large vehicle"
            "chair"      -> "chair"
            "table"      -> "table"
            "couch"      -> "furniture"
            "bed"        -> "furniture"
            "door"       -> "doorway"
            "toilet"     -> "restroom"
            "sink"       -> "sink"
            "bottle"     -> "small object"
            "cup"        -> "small object"
            else         -> label
        }
    }
}

/**
 * The output of the GuidanceEngine per frame.
 *
 * @param message   The spoken guidance string.
 * @param riskLevel The assessed risk level of the scene.
 * @param isCritical Whether this requires immediate TTS interruption.
 */
data class NavigationGuidance(
    val message: String,
    val riskLevel: RiskAssessment.RiskLevel,
    val isCritical: Boolean
)

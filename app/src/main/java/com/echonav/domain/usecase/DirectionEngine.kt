package com.echonav.domain.usecase

import com.echonav.data.model.DetectedObject
import com.echonav.data.model.NavigationCalibration

/**
 * Converts object position into user-relative zones and actions.
 */
class DirectionEngine {

    enum class Zone { LEFT, CENTER, RIGHT }

    companion object {
        private const val LEFT_BOUNDARY = 0.38f
        private const val RIGHT_BOUNDARY = 0.62f
        private const val SIDE_BLOCKED_COST = 0.18f

        private val HAZARD_LABELS = setOf(
            "person", "stairs", "car", "bicycle", "motorcycle", "bus", "truck"
        )
    }

    fun getZone(
        obj: DetectedObject,
        calibration: NavigationCalibration = NavigationCalibration.DEFAULT
    ): Zone {
        val adjustedCenter = (obj.centerX - calibration.centerOffset).coerceIn(0f, 1f)
        return when {
            adjustedCenter < LEFT_BOUNDARY -> Zone.LEFT
            adjustedCenter > RIGHT_BOUNDARY -> Zone.RIGHT
            else -> Zone.CENTER
        }
    }

    fun getPosition(
        obj: DetectedObject,
        calibration: NavigationCalibration = NavigationCalibration.DEFAULT
    ): String {
        return when (getZone(obj, calibration)) {
            Zone.LEFT -> "on your left"
            Zone.CENTER -> "ahead"
            Zone.RIGHT -> "on your right"
        }
    }

    fun getAction(
        obj: DetectedObject,
        calibration: NavigationCalibration = NavigationCalibration.DEFAULT
    ): String {
        return when (getZone(obj, calibration)) {
            Zone.LEFT -> "move right"
            Zone.CENTER -> "stop"
            Zone.RIGHT -> "move left"
        }
    }

    fun findSafePath(
        obstacles: List<DetectedObject>,
        calibration: NavigationCalibration = NavigationCalibration.DEFAULT
    ): String? {
        if (obstacles.isEmpty()) return "Path is clear"

        val leftCost = zoneCost(obstacles, Zone.LEFT, calibration)
        val rightCost = zoneCost(obstacles, Zone.RIGHT, calibration)
        val centerBlocked = obstacles.any {
            getZone(it, calibration) == Zone.CENTER &&
                it.normalizedArea * calibration.sensitivityScale > DistanceUseCase.THRESHOLD_FEW_STEPS
        }

        if (!centerBlocked) return "Continue ahead"

        return when {
            leftCost == 0f && rightCost == 0f ->
                "Move slightly left or right"

            leftCost >= SIDE_BLOCKED_COST && rightCost >= SIDE_BLOCKED_COST ->
                null

            leftCost <= rightCost ->
                if (leftCost == 0f) "Path clear on your left" else "Path clearer on your left"

            else ->
                if (rightCost == 0f) "Path clear on your right" else "Path clearer on your right"
        }
    }

    private fun zoneCost(
        obstacles: List<DetectedObject>,
        zone: Zone,
        calibration: NavigationCalibration
    ): Float =
        obstacles
            .filter { getZone(it, calibration) == zone }
            .sumOf { obstacle ->
                val hazardWeight = if (obstacle.label in HAZARD_LABELS) 1.6 else 1.0
                (obstacle.normalizedArea * hazardWeight * calibration.sensitivityScale).toDouble()
            }
            .toFloat()
}

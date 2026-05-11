package com.echonav.domain.usecase

import com.echonav.data.model.DetectedObject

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

    fun getZone(obj: DetectedObject): Zone {
        return when {
            obj.centerX < LEFT_BOUNDARY -> Zone.LEFT
            obj.centerX > RIGHT_BOUNDARY -> Zone.RIGHT
            else -> Zone.CENTER
        }
    }

    fun getPosition(obj: DetectedObject): String {
        return when (getZone(obj)) {
            Zone.LEFT -> "on your left"
            Zone.CENTER -> "ahead"
            Zone.RIGHT -> "on your right"
        }
    }

    fun getAction(obj: DetectedObject): String {
        return when (getZone(obj)) {
            Zone.LEFT -> "move right"
            Zone.CENTER -> "stop"
            Zone.RIGHT -> "move left"
        }
    }

    fun findSafePath(obstacles: List<DetectedObject>): String? {
        if (obstacles.isEmpty()) return "Path is clear"

        val leftCost = zoneCost(obstacles, Zone.LEFT)
        val rightCost = zoneCost(obstacles, Zone.RIGHT)
        val centerBlocked = obstacles.any {
            getZone(it) == Zone.CENTER && it.normalizedArea > DistanceUseCase.THRESHOLD_FEW_STEPS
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

    private fun zoneCost(obstacles: List<DetectedObject>, zone: Zone): Float =
        obstacles
            .filter { getZone(it) == zone }
            .sumOf { obstacle ->
                val hazardWeight = if (obstacle.label in HAZARD_LABELS) 1.6 else 1.0
                (obstacle.normalizedArea * hazardWeight).toDouble()
            }
            .toFloat()
}

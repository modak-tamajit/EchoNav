package com.echonav.domain.usecase

import com.echonav.data.model.DetectedObject

/**
 * Direction Engine — determines WHERE an obstacle is and WHAT ACTION to take.
 *
 * This is the MOST IMPORTANT module for blind navigation. It transforms raw
 * position data into actionable movement instructions:
 *
 * Screen zones (by normalized X center of bounding box):
 *   0.0 – 0.33  →  LEFT zone
 *   0.33 – 0.67 →  CENTER zone
 *   0.67 – 1.0  →  RIGHT zone
 *
 * Navigation logic:
 *   obstacle LEFT   → "move right"
 *   obstacle CENTER → "stop" / "obstacle ahead"
 *   obstacle RIGHT  → "move left"
 *   clear path      → "path clear"
 */
class DirectionEngine {

    enum class Zone { LEFT, CENTER, RIGHT }

    /**
     * Returns the zone where the object is located.
     */
    fun getZone(obj: DetectedObject): Zone {
        return when {
            obj.centerX < 0.33f -> Zone.LEFT
            obj.centerX > 0.67f -> Zone.RIGHT
            else                -> Zone.CENTER
        }
    }

    /**
     * Returns a positional description for the object.
     * Used when we need to describe WHERE something is.
     */
    fun getPosition(obj: DetectedObject): String {
        return when (getZone(obj)) {
            Zone.LEFT   -> "on your left"
            Zone.CENTER -> "ahead"
            Zone.RIGHT  -> "on your right"
        }
    }

    /**
     * Returns an ACTION instruction based on obstacle position.
     * This is the core navigation-first output.
     *
     * @param obj The obstacle to navigate around.
     * @return An actionable instruction like "move right" or "stop".
     */
    fun getAction(obj: DetectedObject): String {
        return when (getZone(obj)) {
            Zone.LEFT   -> "move right"
            Zone.CENTER -> "stop"
            Zone.RIGHT  -> "move left"
        }
    }

    /**
     * Estimates the safest walking direction based on ALL detected obstacles.
     * This is the basic free-space / path detection system (Phase 8).
     *
     * Logic: Finds the zone with the fewest/no obstacles and recommends it.
     *
     * @param obstacles All confirmed obstacles in the current frame.
     * @return A path guidance string like "Path clear slightly left".
     */
    fun findSafePath(obstacles: List<DetectedObject>): String? {
        if (obstacles.isEmpty()) return "Path is clear"

        val leftObstacles   = obstacles.count { getZone(it) == Zone.LEFT }
        val centerObstacles = obstacles.count { getZone(it) == Zone.CENTER }
        val rightObstacles  = obstacles.count { getZone(it) == Zone.RIGHT }

        // If center is blocked, find the safest direction
        return when {
            // Everything clear
            leftObstacles == 0 && centerObstacles == 0 && rightObstacles == 0 ->
                "Path is clear"

            // Center blocked — guide to clearer side
            centerObstacles > 0 && leftObstacles == 0 && rightObstacles == 0 ->
                "Move slightly left or right"

            centerObstacles > 0 && leftObstacles <= rightObstacles ->
                "Path clear on your left"

            centerObstacles > 0 && rightObstacles < leftObstacles ->
                "Path clear on your right"

            // Center clear but sides blocked
            centerObstacles == 0 ->
                "Continue ahead"

            // Obstacles everywhere — stop
            else -> null // No safe path found
        }
    }
}

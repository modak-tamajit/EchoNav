package com.echonav.domain.usecase

import com.echonav.data.model.DetectedObject

/**
 * Priority Filter — focuses output on navigation-critical obstacles only.
 *
 * Limits output to top [MAX_CRITICAL] items (1–2) to prevent information
 * overload for blind users. A walking person can only react to one or two
 * things at a time.
 *
 * Priority order:
 *   1. Immediate hazards (stairs, vehicles, person) — closest first
 *   2. Indoor obstacles (chair, table, couch) — closest first
 *   3. Everything else — fallback only
 */
class PriorityFilter {

    companion object {
        /** Maximum detections to pass through per frame — keep LOW for clarity */
        private const val MAX_CRITICAL = 2

        /** Highest-priority: obstacles that can cause injury */
        private val HAZARD_LABELS = setOf(
            "person", "stairs", "car", "bicycle", "motorcycle", "bus", "truck"
        )

        /** Medium-priority: obstacles that block the path */
        private val OBSTACLE_LABELS = setOf(
            "chair", "table", "couch", "bed", "door", "toilet", "sink"
        )
    }

    /**
     * Filters and ranks detections for the guidance engine.
     * Returns at most [MAX_CRITICAL] objects, closest hazards first.
     */
    fun filter(detections: List<DetectedObject>): List<DetectedObject> {
        if (detections.isEmpty()) return emptyList()

        // Split into hazards and obstacles
        val hazards = detections.filter { it.label in HAZARD_LABELS }
            .sortedByDescending { it.normalizedArea } // Closest first

        val obstacles = detections.filter { it.label in OBSTACLE_LABELS }
            .sortedByDescending { it.normalizedArea }

        // Combine: hazards first, then obstacles — take only top 2
        val prioritized = (hazards + obstacles).take(MAX_CRITICAL)

        // Fallback: if no known priority objects, use closest general detections
        return prioritized.ifEmpty {
            detections.sortedByDescending { it.normalizedArea }.take(MAX_CRITICAL)
        }
    }
}

package com.echonav.domain.usecase

import com.echonav.data.model.DetectedObject

/**
 * Keeps only the most navigation-relevant objects for guidance.
 */
class PriorityFilter {

    companion object {
        private const val MAX_CRITICAL = 2

        private val HAZARD_LABELS = setOf(
            "person", "stairs", "car", "bicycle", "motorcycle", "bus", "truck"
        )

        private val OBSTACLE_LABELS = setOf(
            "chair", "table", "couch", "bed", "door"
        )
    }

    fun filter(detections: List<DetectedObject>): List<DetectedObject> {
        if (detections.isEmpty()) return emptyList()

        return detections
            .sortedWith(
                compareByDescending<DetectedObject> { navigationScore(it) }
                    .thenByDescending { it.confidence }
            )
            .take(MAX_CRITICAL)
    }

    private fun navigationScore(obj: DetectedObject): Float {
        val labelWeight = when (obj.label) {
            in HAZARD_LABELS -> 1.7f
            in OBSTACLE_LABELS -> 1.25f
            else -> 1.0f
        }

        val centerWeight = when (obj.centerX) {
            in 0.38f..0.62f -> 1.8f
            in 0.28f..0.72f -> 1.25f
            else -> 1.0f
        }

        return (obj.normalizedArea * 100f * labelWeight * centerWeight) + obj.confidence
    }
}

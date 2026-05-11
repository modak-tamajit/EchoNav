package com.echonav.domain.usecase

import com.echonav.data.model.DetectedObject

/**
 * Legacy single-object announcement builder retained for tests and fallback use.
 */
class BuildAnnouncementUseCase(
    private val directionUseCase: DirectionUseCase,
    private val distanceUseCase: DistanceUseCase
) {
    fun execute(obj: DetectedObject): String {
        val direction = directionUseCase.execute(obj)
        val distance = distanceUseCase.execute(obj)
        val label = obj.label.lowercase().replaceFirstChar { it.uppercase() }

        val base = when (distance) {
            "very close" -> "$label $direction, very close."
            "1 step away" -> "$label $direction, one step away."
            "2 to 3 steps ahead" -> "$label $direction, 2 to 3 steps ahead."
            else -> "$label $direction."
        }

        return if (distanceUseCase.isDanger(obj)) "$base Caution." else base
    }
}

package com.echonav.domain.usecase

import com.echonav.data.model.DetectedObject

/**
 * Suppresses routine announcement spam while allowing approaching hazards to
 * break through cooldown immediately.
 */
class FeedbackFilterUseCase {

    companion object {
        private const val COOLDOWN_MS = 4_000L
        private const val APPROACH_COOLDOWN_MS = 1_200L
        private const val FORGET_WINDOW_MS = 10_000L
    }

    private val lastSeenMap = mutableMapOf<String, LastSeen>()

    fun shouldAnnounce(obj: DetectedObject, distance: String): Boolean {
        val now = System.currentTimeMillis()
        val key = trackingKey(obj)
        val previous = lastSeenMap[key]
        val category = when {
            obj.timeToCollisionSeconds != null && obj.timeToCollisionSeconds <= 1.8f -> "critical"
            obj.isApproaching -> "approaching"
            else -> distance
        }

        val shouldAnnounce = when {
            previous == null -> true
            now - previous.timestamp > FORGET_WINDOW_MS -> true
            isMoreUrgent(category, previous.distanceCategory) -> true
            obj.isApproaching && now - previous.timestamp >= APPROACH_COOLDOWN_MS -> true
            now - previous.timestamp < COOLDOWN_MS -> false
            previous.distanceCategory != category -> true
            else -> false
        }

        if (shouldAnnounce) {
            lastSeenMap[key] = LastSeen(timestamp = now, distanceCategory = category)
        }
        pruneOldEntries(now)

        return shouldAnnounce
    }

    fun reset() {
        lastSeenMap.clear()
    }

    private data class LastSeen(
        val timestamp: Long,
        val distanceCategory: String
    )

    private fun trackingKey(obj: DetectedObject): String {
        obj.trackId?.let { return "track:$it" }
        val zone = when {
            obj.centerX < 0.38f -> "left"
            obj.centerX > 0.62f -> "right"
            else -> "center"
        }
        return "${obj.label}:$zone"
    }

    private fun isMoreUrgent(current: String, previous: String): Boolean =
        urgencyRank(current) > urgencyRank(previous)

    private fun urgencyRank(distance: String): Int = when (distance) {
        "very close" -> 3
        "1 step away" -> 2
        "2 to 3 steps ahead" -> 1
        "critical" -> 3
        "approaching" -> 2
        "warning" -> 2
        else -> 0
    }

    private fun pruneOldEntries(now: Long) {
        lastSeenMap.entries.removeAll { (_, seen) ->
            now - seen.timestamp > FORGET_WINDOW_MS * 2
        }
    }
}

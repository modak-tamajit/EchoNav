package com.echonav.domain.usecase

import com.echonav.data.model.DetectedObject
import com.echonav.data.model.NavigationCalibration
import kotlin.math.abs

/**
 * Lightweight offline tracker that links detections across frames and estimates
 * whether an obstacle is moving toward the user.
 */
class ObjectTracker(
    private val distanceUseCase: DistanceUseCase
) {

    companion object {
        private const val MAX_TRACK_AGE_MS = 2_500L
        private const val MIN_IOU_MATCH = 0.12f
        private const val MAX_CENTER_DELTA = 0.22f
        private const val APPROACH_RATE_THRESHOLD = 0.025f
    }

    private val tracks = mutableMapOf<Int, TrackState>()
    private var nextTrackId = 1

    fun track(
        detections: List<DetectedObject>,
        timestampMs: Long,
        calibration: NavigationCalibration
    ): List<DetectedObject> {
        prune(timestampMs)
        val usedTrackIds = mutableSetOf<Int>()

        return detections.map { detection ->
            val matched = findMatch(detection, usedTrackIds)
            val previous = matched?.value
            val trackId = matched?.key ?: nextTrackId++
            usedTrackIds += trackId
            val elapsedSeconds = previous?.let {
                ((timestampMs - it.timestampMs).coerceAtLeast(1L)) / 1_000f
            } ?: 0f

            val approachRate = if (previous != null) {
                (detection.normalizedArea - previous.area) / elapsedSeconds
            } else {
                0f
            }

            val criticalArea = distanceUseCase.criticalAreaFor(detection, calibration)
            val ttc = if (approachRate > 0f && detection.normalizedArea < criticalArea) {
                ((criticalArea - detection.normalizedArea) / approachRate)
                    .coerceIn(0.1f, 30f)
            } else {
                null
            }

            val walkingAdjustedThreshold =
                APPROACH_RATE_THRESHOLD * calibration.walkingSpeedMps.coerceIn(0.6f, 2.0f)
            val isApproaching =
                approachRate > walkingAdjustedThreshold || (ttc != null && ttc <= 4.5f)

            tracks[trackId] = TrackState(
                label = detection.label,
                centerX = detection.centerX,
                area = detection.normalizedArea,
                timestampMs = timestampMs,
                detection = detection
            )

            detection.copy(
                trackId = trackId,
                approachRatePerSecond = approachRate,
                timeToCollisionSeconds = ttc,
                isApproaching = isApproaching
            )
        }
    }

    fun reset() {
        tracks.clear()
        nextTrackId = 1
    }

    private fun findMatch(
        detection: DetectedObject,
        usedTrackIds: Set<Int>
    ): Map.Entry<Int, TrackState>? =
        tracks.entries
            .filter { (trackId, _) -> trackId !in usedTrackIds }
            .filter { (_, track) -> track.label == detection.label }
            .filter { (_, track) ->
                iou(detection, track.detection) >= MIN_IOU_MATCH ||
                    abs(detection.centerX - track.centerX) <= MAX_CENTER_DELTA
            }
            .maxByOrNull { (_, track) -> iou(detection, track.detection) }

    private fun prune(nowMs: Long) {
        tracks.entries.removeAll { (_, track) ->
            nowMs - track.timestampMs > MAX_TRACK_AGE_MS
        }
    }

    private fun iou(a: DetectedObject, b: DetectedObject): Float {
        val left = maxOf(a.boundingBox.left, b.boundingBox.left)
        val top = maxOf(a.boundingBox.top, b.boundingBox.top)
        val right = minOf(a.boundingBox.right, b.boundingBox.right)
        val bottom = minOf(a.boundingBox.bottom, b.boundingBox.bottom)

        val intersection = maxOf(0f, right - left) * maxOf(0f, bottom - top)
        if (intersection == 0f) return 0f

        val union = a.normalizedArea + b.normalizedArea - intersection
        return if (union > 0f) intersection / union else 0f
    }

    private data class TrackState(
        val label: String,
        val centerX: Float,
        val area: Float,
        val timestampMs: Long,
        val detection: DetectedObject
    )
}

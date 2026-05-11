package com.echonav.domain.usecase

import com.echonav.data.model.DetectedObject

/**
 * Confirms detections across recent frames to reduce one-frame noise.
 */
class TemporalFilter {

    companion object {
        private const val WINDOW_SIZE = 5
        private const val REQUIRED_HITS = 2
        private const val IOU_THRESHOLD = 0.15f
    }

    private val frameBuffer = ArrayDeque<List<DetectedObject>>(WINDOW_SIZE)

    fun filter(currentDetections: List<DetectedObject>): List<DetectedObject> {
        if (frameBuffer.size >= WINDOW_SIZE) frameBuffer.removeFirst()
        frameBuffer.addLast(currentDetections)

        if (frameBuffer.size < REQUIRED_HITS) return currentDetections

        return currentDetections.filter { current ->
            val hitCount = frameBuffer.count { pastFrame ->
                pastFrame.any { past ->
                    past.label == current.label &&
                        (iou(current, past) >= IOU_THRESHOLD || sameZone(current, past))
                }
            }
            hitCount >= REQUIRED_HITS
        }
    }

    fun reset() {
        frameBuffer.clear()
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

    private fun sameZone(a: DetectedObject, b: DetectedObject): Boolean =
        zone(a.centerX) == zone(b.centerX)

    private fun zone(centerX: Float): Int = when {
        centerX < 0.38f -> 0
        centerX > 0.62f -> 2
        else -> 1
    }
}

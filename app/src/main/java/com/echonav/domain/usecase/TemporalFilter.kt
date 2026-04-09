package com.echonav.domain.usecase

import com.echonav.data.model.DetectedObject

/**
 * Temporal Smoothing Filter — confirms detections across consecutive frames.
 *
 * Only objects that appear in at least [REQUIRED_HITS] of the last [WINDOW_SIZE]
 * frames are considered "confirmed". This dramatically reduces false positives
 * from single-frame misclassifications.
 *
 * Window: 4 frames, require 3 hits — aggressive filtering for high reliability.
 * A blind user MUST be able to trust every announcement.
 *
 * Performance: O(n) per frame. Uses a pre-sized ring buffer.
 */
class TemporalFilter {

    companion object {
        /** Number of recent frames to track */
        private const val WINDOW_SIZE = 4

        /** Minimum appearances within the window to confirm an object */
        private const val REQUIRED_HITS = 3

        /**
         * IoU threshold to consider two bounding boxes as the "same" object
         * across frames. 0.3 is permissive enough for moving objects.
         */
        private const val IOU_THRESHOLD = 0.3f
    }

    // Ring buffer of recent frame detections
    private val frameBuffer = ArrayDeque<List<DetectedObject>>(WINDOW_SIZE)

    /**
     * Pushes the latest frame's detections and returns only those objects
     * that have been consistently detected across recent frames.
     *
     * @param currentDetections Raw detections from the current frame.
     * @return Temporally-confirmed detections only.
     */
    fun filter(currentDetections: List<DetectedObject>): List<DetectedObject> {
        // Push current frame, evict oldest if at capacity
        if (frameBuffer.size >= WINDOW_SIZE) {
            frameBuffer.removeFirst()
        }
        frameBuffer.addLast(currentDetections)

        // Not enough history yet — return current as-is for responsiveness
        if (frameBuffer.size < REQUIRED_HITS) {
            return currentDetections
        }

        // For each detection in the current frame, count how many previous
        // frames contain a matching detection (same label, overlapping bbox)
        return currentDetections.filter { current ->
            val hitCount = frameBuffer.count { pastFrame ->
                pastFrame.any { past ->
                    past.label == current.label && iou(current, past) >= IOU_THRESHOLD
                }
            }
            hitCount >= REQUIRED_HITS
        }
    }

    /** Resets temporal history. Call when detection is stopped/restarted. */
    fun reset() {
        frameBuffer.clear()
    }

    /**
     * Intersection-over-Union between two detected objects' bounding boxes.
     */
    private fun iou(a: DetectedObject, b: DetectedObject): Float {
        val interLeft   = maxOf(a.boundingBox.left, b.boundingBox.left)
        val interTop    = maxOf(a.boundingBox.top, b.boundingBox.top)
        val interRight  = minOf(a.boundingBox.right, b.boundingBox.right)
        val interBottom = minOf(a.boundingBox.bottom, b.boundingBox.bottom)

        val interArea = maxOf(0f, interRight - interLeft) * maxOf(0f, interBottom - interTop)
        if (interArea == 0f) return 0f

        val areaA = a.boundingBox.width() * a.boundingBox.height()
        val areaB = b.boundingBox.width() * b.boundingBox.height()
        val unionArea = areaA + areaB - interArea

        return if (unionArea > 0f) interArea / unionArea else 0f
    }
}

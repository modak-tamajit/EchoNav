package com.echonav.data.repository

import android.content.Context
import android.graphics.Bitmap
import android.graphics.RectF
import android.util.Log
import com.echonav.data.model.DetectedObject
import com.echonav.data.model.DetectionResult
import org.tensorflow.lite.support.image.ImageProcessor
import org.tensorflow.lite.support.image.TensorImage
import org.tensorflow.lite.support.image.ops.ResizeOp
import org.tensorflow.lite.task.core.BaseOptions
import org.tensorflow.lite.task.vision.detector.Detection
import org.tensorflow.lite.task.vision.detector.ObjectDetector

/**
 * ObjectDetectorRepository wraps TensorFlow Lite Task Vision's ObjectDetector.
 *
 * Architecture note: This is a pure data-layer class. It knows nothing about
 * ViewModel state, TTS, or vibration. It simply accepts a Bitmap and returns
 * a DetectionResult. The ViewModel orchestrates the rest.
 *
 * Model: EfficientDet Lite0 INT8 (quantized, 320×320 input)
 * Bundled in the assets/ folder.
 *
 * PERFORMANCE:
 * - CPU with 4 threads (NNAPI fallback removed — unreliable on many devices).
 * - Input resolution 320×320 — matches model native size exactly.
 * - INT8 quantized — no normalization needed, faster inference.
 * - Typically 30–80ms per frame on mid-range hardware.
 */
class ObjectDetectorRepository(private val context: Context) {

    companion object {
        private const val TAG = "ObjectDetectorRepo"

        // TFLite model filename in assets/ — EfficientDet Lite0 INT8
        private const val MODEL_FILE = "efficientdet_lite0.tflite"

        // Only objects in this set are voiced/haptic — reduces noise
        private val ALLOWED_LABELS = setOf(
            "person", "chair", "door", "couch", "sofa",
            "bed", "toilet", "sink", "table", "dining table",
            "car", "bicycle", "motorcycle", "bus", "truck",
            "bottle", "cup", "obstacle", "wall", "stairs", "step"
        )

        // Minimum confidence to consider a detection valid
        private const val MIN_CONFIDENCE = 0.35f

        // Maximum number of concurrent detections to process
        private const val MAX_RESULTS = 10

        // Model input size — must match the .tflite model exactly
        private const val INPUT_SIZE = 320
    }

    private var objectDetector: ObjectDetector? = null

    // Pre-built image processor — reused across frames (zero allocation)
    private val imageProcessor: ImageProcessor by lazy {
        ImageProcessor.Builder()
            .add(ResizeOp(INPUT_SIZE, INPUT_SIZE, ResizeOp.ResizeMethod.BILINEAR))
            .build()
    }

    // Pre-allocated TensorImage — reused to avoid GC pressure in hot path
    private var reusableTensorImage: TensorImage? = null

    /**
     * Initializes the TFLite ObjectDetector.
     * Call this once from Service init — not on the main thread.
     *
     * @return true if initialization succeeded, false on error.
     */
    fun initialize(): Boolean {
        return try {
            val options = ObjectDetector.ObjectDetectorOptions.builder()
                .setScoreThreshold(MIN_CONFIDENCE)
                .setMaxResults(MAX_RESULTS)
                .setBaseOptions(
                    BaseOptions.builder()
                        .setNumThreads(4) // 4 CPU threads for throughput
                        .build()
                )
                .build()

            objectDetector = ObjectDetector.createFromFileAndOptions(
                context,
                MODEL_FILE,
                options
            )

            // Pre-allocate reusable TensorImage
            reusableTensorImage = TensorImage()

            Log.i(TAG, "ObjectDetector initialized (EfficientDet Lite0 INT8, ${INPUT_SIZE}x${INPUT_SIZE})")
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize ObjectDetector: ${e.message}")
            false
        }
    }

    /**
     * Runs inference on a camera Bitmap.
     *
     * This function is designed to be called on a background thread (via
     * the Service's analysis executor). Never call on the main thread.
     *
     * @param bitmap Camera preview frame. Will be resized internally to INPUT_SIZE.
     * @return DetectionResult containing filtered, mapped detections.
     */
    fun detect(bitmap: Bitmap): DetectionResult {
        val detector = objectDetector ?: return DetectionResult(emptyList(), 0L)

        val startTime = System.currentTimeMillis()

        // Reuse TensorImage to avoid allocation per frame
        val tensorImage = reusableTensorImage ?: TensorImage()
        tensorImage.load(bitmap)
        val processed = imageProcessor.process(tensorImage)

        // Run inference
        val rawResults: List<Detection> = try {
            detector.detect(processed)
        } catch (e: Exception) {
            Log.w(TAG, "Inference error: ${e.message}")
            emptyList()
        }

        val inferenceTime = System.currentTimeMillis() - startTime

        // Map TFLite Detection → our domain model, filter by allowed labels
        val mappedObjects = rawResults
            .mapNotNull { detection ->
                val category = detection.categories.maxByOrNull { it.score } ?: return@mapNotNull null
                val label = category.label.lowercase().trim()

                // Only process labels in our navigation-relevant set
                if (ALLOWED_LABELS.none { label.contains(it) }) return@mapNotNull null

                // TFLite bounding box is in pixel space relative to the INPUT_SIZE.
                // Normalize to [0..1] for resolution-independent logic downstream.
                val box = detection.boundingBox
                val normalizedBox = RectF(
                    (box.left   / INPUT_SIZE.toFloat()).coerceIn(0f, 1f),
                    (box.top    / INPUT_SIZE.toFloat()).coerceIn(0f, 1f),
                    (box.right  / INPUT_SIZE.toFloat()).coerceIn(0f, 1f),
                    (box.bottom / INPUT_SIZE.toFloat()).coerceIn(0f, 1f)
                )

                DetectedObject(
                    label      = formatLabel(label),
                    confidence = category.score,
                    boundingBox = normalizedBox
                )
            }
            .sortedByDescending { it.confidence }

        return DetectionResult(mappedObjects, inferenceTime)
    }

    /**
     * Formats raw model label into natural speech.
     * e.g., "dining table" → "table", "couch" → "couch"
     */
    private fun formatLabel(raw: String): String = when {
        raw.contains("person") || raw.contains("people") -> "person"
        raw.contains("dining table") || raw.contains("table") -> "table"
        raw.contains("couch") || raw.contains("sofa") -> "couch"
        raw.contains("chair") -> "chair"
        raw.contains("door") -> "door"
        raw.contains("car") -> "car"
        raw.contains("bicycle") || raw.contains("bike") -> "bicycle"
        raw.contains("motorcycle") -> "motorcycle"
        raw.contains("bus") -> "bus"
        raw.contains("truck") -> "truck"
        raw.contains("stairs") || raw.contains("step") -> "stairs"
        raw.contains("toilet") -> "toilet"
        raw.contains("sink") -> "sink"
        raw.contains("bed") -> "bed"
        raw.contains("bottle") -> "bottle"
        raw.contains("cup") -> "cup"
        else -> raw
    }

    /**
     * Release TFLite resources. Call when detection is permanently stopped
     * (e.g., Activity onDestroy).
     */
    fun close() {
        objectDetector?.close()
        objectDetector = null
        reusableTensorImage = null
        Log.i(TAG, "ObjectDetector closed")
    }
}

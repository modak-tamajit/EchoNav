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
 * Data-layer wrapper around TensorFlow Lite Task Vision's ObjectDetector.
 *
 * Model: EfficientDet Lite0 INT8, 320x320 input, bundled in assets/.
 */
class ObjectDetectorRepository(private val context: Context) {

    companion object {
        private const val TAG = "ObjectDetectorRepo"
        private const val MODEL_FILE = "efficientdet_lite0.tflite"

        private val ALLOWED_LABELS = setOf(
            "person", "chair", "door", "couch", "sofa",
            "bed", "toilet", "sink", "table", "dining table",
            "car", "bicycle", "motorcycle", "bus", "truck",
            "bottle", "cup", "obstacle", "wall", "stairs", "step"
        )

        private const val MIN_CONFIDENCE = 0.55f
        private const val MAX_RESULTS = 10
        private const val INPUT_SIZE = 320
        private const val MIN_BOX_AREA = 0.005f
    }

    private var objectDetector: ObjectDetector? = null

    private val imageProcessor: ImageProcessor by lazy {
        ImageProcessor.Builder()
            .add(ResizeOp(INPUT_SIZE, INPUT_SIZE, ResizeOp.ResizeMethod.BILINEAR))
            .build()
    }

    private var reusableTensorImage: TensorImage? = null

    fun initialize(): Boolean {
        return try {
            val options = ObjectDetector.ObjectDetectorOptions.builder()
                .setScoreThreshold(MIN_CONFIDENCE)
                .setMaxResults(MAX_RESULTS)
                .setBaseOptions(
                    BaseOptions.builder()
                        .setNumThreads(4)
                        .build()
                )
                .build()

            objectDetector = ObjectDetector.createFromFileAndOptions(context, MODEL_FILE, options)
            reusableTensorImage = TensorImage()

            Log.i(
                TAG,
                "ObjectDetector ready (EfficientDet Lite0 INT8 ${INPUT_SIZE}x$INPUT_SIZE, confidence >= $MIN_CONFIDENCE)"
            )
            true
        } catch (e: Exception) {
            Log.e(TAG, "ObjectDetector init failed: ${e.message}")
            false
        }
    }

    fun detect(bitmap: Bitmap): DetectionResult {
        val detector = objectDetector ?: return DetectionResult(emptyList(), 0L)
        val startTime = System.currentTimeMillis()

        val tensorImage = reusableTensorImage ?: TensorImage()
        tensorImage.load(bitmap)
        val processed = imageProcessor.process(tensorImage)

        val rawResults: List<Detection> = try {
            detector.detect(processed)
        } catch (e: Exception) {
            Log.w(TAG, "Inference error: ${e.message}")
            emptyList()
        }

        val inferenceMs = System.currentTimeMillis() - startTime

        val mappedObjects = rawResults.mapNotNull { detection ->
            val category = detection.categories.maxByOrNull { it.score } ?: return@mapNotNull null
            val label = category.label.lowercase().trim()

            if (ALLOWED_LABELS.none { label.contains(it) }) return@mapNotNull null

            val box = detection.boundingBox
            val normalizedBox = RectF(
                (box.left / INPUT_SIZE.toFloat()).coerceIn(0f, 1f),
                (box.top / INPUT_SIZE.toFloat()).coerceIn(0f, 1f),
                (box.right / INPUT_SIZE.toFloat()).coerceIn(0f, 1f),
                (box.bottom / INPUT_SIZE.toFloat()).coerceIn(0f, 1f)
            )

            val area = normalizedBox.width() * normalizedBox.height()
            if (area < MIN_BOX_AREA) return@mapNotNull null

            DetectedObject(
                label = formatLabel(label),
                confidence = category.score,
                boundingBox = normalizedBox
            )
        }.sortedByDescending { it.confidence }

        return DetectionResult(mappedObjects, inferenceMs)
    }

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

    fun close() {
        objectDetector?.close()
        objectDetector = null
        reusableTensorImage = null
        Log.i(TAG, "ObjectDetector closed")
    }
}

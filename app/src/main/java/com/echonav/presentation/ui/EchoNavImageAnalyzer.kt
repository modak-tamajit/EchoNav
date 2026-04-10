package com.echonav.presentation.ui

import android.util.Log
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.echonav.presentation.viewmodel.EchoNavViewModel
import com.echonav.utils.rotated
import com.echonav.utils.toArgbBitmap

/**
 * EchoNavImageAnalyzer — kept for reference but not wired into the active pipeline.
 * The live camera pipeline runs entirely inside EchoNavService.
 *
 * If you want to move analysis back into the UI layer in future, this class
 * is the correct entry point for a CameraX ImageAnalysis use case.
 */
class EchoNavImageAnalyzer(
    private val viewModel: EchoNavViewModel
) : ImageAnalysis.Analyzer {

    companion object {
        private const val TAG = "ImageAnalyzer"
    }

    override fun analyze(image: ImageProxy) {
        try {
            val bitmap = image
                .toArgbBitmap()
                .rotated(image.imageInfo.rotationDegrees.toFloat())
            viewModel.analyzeFrame(bitmap)
        } catch (e: Exception) {
            Log.w(TAG, "Frame analysis error: ${e.message}")
        } finally {
            image.close()
        }
    }
}

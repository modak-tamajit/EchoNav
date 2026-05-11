package com.echonav.utils

import android.graphics.Bitmap
import android.graphics.Matrix
import androidx.camera.core.ImageProxy
import java.nio.ByteBuffer

/**
 * Utility extensions used throughout EchoNav.
 */

fun ImageProxy.toArgbBitmap(): Bitmap {
    val plane = planes[0]
    val buffer: ByteBuffer = plane.buffer.apply { rewind() }
    val pixelStride = plane.pixelStride
    val rowStride = plane.rowStride
    val rowPadding = rowStride - pixelStride * width

    if (pixelStride == 4 && rowPadding == 0) {
        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
            it.copyPixelsFromBuffer(buffer)
        }
    }

    val paddedWidth = width + (rowPadding / pixelStride)
    val paddedBitmap = Bitmap.createBitmap(paddedWidth, height, Bitmap.Config.ARGB_8888)
    paddedBitmap.copyPixelsFromBuffer(buffer)

    return Bitmap.createBitmap(paddedBitmap, 0, 0, width, height).also {
        if (it !== paddedBitmap) paddedBitmap.recycle()
    }
}

fun Bitmap.rotated(degrees: Float): Bitmap {
    if (degrees == 0f) return this
    val matrix = Matrix().apply { postRotate(degrees) }
    val rotated = Bitmap.createBitmap(this, 0, 0, width, height, matrix, true)
    if (rotated !== this) recycle()
    return rotated
}

fun Float.toOneDecimal(): String = "%.1f".format(this)
fun Float.toConfidencePercent(): String = "${(this * 100).toInt()}%"

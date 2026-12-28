package com.posesathi.camera

import android.graphics.Bitmap
import android.graphics.Matrix
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy

/**
 * Converts RGBA_8888 frames to upright, unmirrored ARGB_8888 bitmaps.
 * Each delivered bitmap belongs to the receiver: it is never reused, changed or recycled here.
 */
internal class FrameAnalyzer(
    private val listener: () -> ((Bitmap, Int) -> Unit)?,
    private val metrics: () -> ((FrameMetrics) -> Unit)?,
    private val onError: (Throwable) -> Unit,
) : ImageAnalysis.Analyzer {

    override fun analyze(image: ImageProxy) {
        try {
            val deliver = image.use { proxy ->
                val target = listener() ?: return
                val start = System.nanoTime()
                val upright = toUpright(proxy.toBitmap(), proxy.imageInfo.rotationDegrees)
                val sample = FrameMetrics(
                    proxy.imageInfo.timestamp, System.nanoTime() - start, upright.width, upright.height,
                )
                Triple(target, upright, sample)
            } // ImageProxy is closed before any consumer code runs
            metrics()?.invoke(deliver.third)
            deliver.first.invoke(deliver.second, 0) // 0 = no further rotation needed
        } catch (e: Exception) {
            onError(e)
        }
    }

    companion object {
        fun toUpright(source: Bitmap, degrees: Int): Bitmap {
            if (degrees % 360 == 0) return source
            val matrix = Matrix().apply { postRotate(degrees.toFloat()) }
            val rotated = Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
            if (rotated !== source) source.recycle() // intermediate only, never delivered
            return rotated
        }
    }
}

package com.posesathi.vision.android

import android.content.Context
import android.graphics.Bitmap
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarker
import java.io.File
import java.io.RandomAccessFile
import java.nio.MappedByteBuffer
import java.nio.channels.FileChannel

/**
 * Checks whether the person's eyes are closed in a single still photo, using MediaPipe's
 * Face Landmarker blendshapes. This optional feature returns null when its model is unavailable.
 */
class FaceBlinkChecker(context: Context, private val closedThreshold: Float = 0.6f) {
    // Keep a direct mapped model buffer alive while MediaPipe holds native references to it.
    private var modelBuffer: MappedByteBuffer? = null
    private val landmarker: FaceLandmarker? = try {
        val file = File(context.filesDir, "$MODEL_DIRECTORY/$MODEL_ASSET")
        val base = if (file.isFile && file.length() > 0L) {
            modelBuffer = RandomAccessFile(file, "r").channel.use { channel ->
                channel.map(FileChannel.MapMode.READ_ONLY, 0, file.length())
            }
            BaseOptions.builder().setModelAssetBuffer(modelBuffer!!).build()
        } else {
            BaseOptions.builder().setModelAssetPath(MODEL_ASSET).build()
        }
        FaceLandmarker.createFromOptions(
            context,
            FaceLandmarker.FaceLandmarkerOptions.builder()
                .setBaseOptions(base)
                .setRunningMode(RunningMode.IMAGE)
                .setNumFaces(1)
                .setOutputFaceBlendshapes(true)
                .build(),
        )
    } catch (_: Exception) {
        // Missing optional model or init failure: report "can't tell", never block capture.
        null
    }

    /** true = confidently closed, false = confidently open, null = unknown/unavailable. */
    fun eyesClosed(bitmap: Bitmap): Boolean? {
        val task = landmarker ?: return null
        return try {
            val result = task.detect(BitmapImageBuilder(bitmap).build())
            val shapes = result.faceBlendshapes().orElse(null)?.firstOrNull() ?: return null
            val left = shapes.firstOrNull { it.categoryName() == "eyeBlinkLeft" }?.score() ?: return null
            val right = shapes.firstOrNull { it.categoryName() == "eyeBlinkRight" }?.score() ?: return null
            left >= closedThreshold && right >= closedThreshold
        } catch (_: Exception) {
            null
        }
    }

    fun close() {
        landmarker?.close()
        modelBuffer = null
    }

    private companion object {
        const val MODEL_ASSET = "face_landmarker.task"
        const val MODEL_DIRECTORY = "posesathi/models"
    }
}

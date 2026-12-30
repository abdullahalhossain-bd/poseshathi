package com.posesathi.vision.android

import android.content.Context
import android.graphics.Bitmap
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarker
import com.posesathi.vision.core.ModelUnavailableException
import java.io.IOException

/**
 * Checks whether the person's eyes are closed in a single still photo, using MediaPipe's
 * Face Landmarker blendshapes (eyeBlinkLeft / eyeBlinkRight). Used only on already-captured
 * burst photos during the quality check (section 20.1's "চোখ বন্ধ?" gate), never on the
 * live preview, so it runs a handful of times per capture rather than every frame.
 *
 * Not verified on a real device or with the actual model file: this environment could not
 * download face_landmarker.task to test against (see fetch_model.sh), so the blendshape
 * threshold below is a starting guess, same spirit as PhotoCoach's PhotoThresholds.
 */
class FaceBlinkChecker(context: Context, private val closedThreshold: Float = 0.6f) {
    private val landmarker: FaceLandmarker? = try {
        val base = BaseOptions.builder().setModelAssetPath(MODEL_ASSET).build()
        checkModel(context, MODEL_ASSET)
        FaceLandmarker.createFromOptions(
            context,
            FaceLandmarker.FaceLandmarkerOptions.builder()
                .setBaseOptions(base)
                .setRunningMode(RunningMode.IMAGE)
                .setNumFaces(1)
                .setOutputFaceBlendshapes(true)
                .build(),
        )
    } catch (e: Exception) {
        // Missing model or init failure: treat as "can't tell", never block capture on this alone.
        null
    }

    /**
     * true = confidently closed, false = confidently open, null = no face found or checker
     * unavailable. Callers should not penalise a shot for null — only for a confirmed true.
     */
    fun eyesClosed(bitmap: Bitmap): Boolean? {
        val landmarker = landmarker ?: return null
        return try {
            val result = landmarker.detect(BitmapImageBuilder(bitmap).build())
            val shapes = result.faceBlendshapes().orElse(null)?.firstOrNull() ?: return null
            val left = shapes.firstOrNull { it.categoryName() == "eyeBlinkLeft" }?.score() ?: return null
            val right = shapes.firstOrNull { it.categoryName() == "eyeBlinkRight" }?.score() ?: return null
            left >= closedThreshold && right >= closedThreshold
        } catch (e: Exception) {
            null
        }
    }

    fun close() = landmarker?.close()

    private fun checkModel(context: Context, path: String) {
        try {
            context.assets.open(path).use { it.read() }
        } catch (e: IOException) {
            throw ModelUnavailableException("model asset '$path' is missing", e)
        }
    }

    private companion object {
        const val MODEL_ASSET = "face_landmarker.task"
    }
}

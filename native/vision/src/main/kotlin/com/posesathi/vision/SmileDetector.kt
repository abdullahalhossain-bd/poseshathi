package com.posesathi.vision

import android.content.Context
import android.graphics.Bitmap
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarker

/** How much the first face smiles, 0..1. Use and close on one thread. Needs an ARGB_8888 bitmap. */
class SmileDetector(private val context: Context) {
    private var landmarker: FaceLandmarker? = null

    /** Null when no face is found. Throws if the model file is missing. */
    fun smile(bitmap: Bitmap): Float? {
        val ready = landmarker ?: FaceLandmarker.createFromOptions(
            context,
            FaceLandmarker.FaceLandmarkerOptions.builder()
                .setBaseOptions(BaseOptions.builder().setModelAssetPath("face_landmarker.task").build())
                .setRunningMode(RunningMode.IMAGE)
                .setNumFaces(1)
                .setOutputFaceBlendshapes(true)
                .build(),
        ).also { landmarker = it }
        val found = ready.detect(BitmapImageBuilder(bitmap).build()).faceBlendshapes()
        if (!found.isPresent) return null
        val face = found.get().firstOrNull() ?: return null
        val smiles = face.filter { it.categoryName().startsWith("mouthSmile") }.map { it.score() }
        return if (smiles.isEmpty()) null else smiles.average().toFloat()
    }

    fun close() {
        landmarker?.close()
        landmarker = null
    }
}

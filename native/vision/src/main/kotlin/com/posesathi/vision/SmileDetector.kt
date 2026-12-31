package com.posesathi.vision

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

/** How much the first face smiles, 0..1. Use and close on one thread. Needs an ARGB_8888 bitmap. */
class SmileDetector(private val context: Context) {
    private var landmarker: FaceLandmarker? = null
    private var modelBuffer: MappedByteBuffer? = null

    /** The model the in-app manager downloaded, or else one bundled in the assets. */
    private fun baseOptions(): BaseOptions {
        val file = File(context.filesDir, "posesathi/models/face_landmarker.task")
        if (!file.isFile || file.length() == 0L) {
            return BaseOptions.builder().setModelAssetPath("face_landmarker.task").build()
        }
        val buffer = RandomAccessFile(file, "r").channel.use { it.map(FileChannel.MapMode.READ_ONLY, 0, file.length()) }
        modelBuffer = buffer
        return BaseOptions.builder().setModelAssetBuffer(buffer).build()
    }

    /** Null when no face is found. Throws if the model file is missing. */
    fun smile(bitmap: Bitmap): Float? {
        val ready = landmarker ?: FaceLandmarker.createFromOptions(
            context,
            FaceLandmarker.FaceLandmarkerOptions.builder()
                .setBaseOptions(baseOptions())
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
        modelBuffer = null
    }
}

package com.posesathi.vision.android

import android.content.Context
import android.graphics.Bitmap
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker
import java.io.File
import java.io.RandomAccessFile
import java.nio.MappedByteBuffer
import java.nio.channels.FileChannel
import kotlin.math.sqrt

/** Optional 21-point hand landmark detector (single image). Returns empty list if model is absent. */
class HandPoseChecker(context: Context, maxHands: Int = 2) {
    private var modelBuffer: MappedByteBuffer? = null
    private val landmarker: HandLandmarker? = try {
        val file = File(context.filesDir, "$MODEL_DIRECTORY/$MODEL_ASSET")
        val base = if (file.isFile && file.length() > 0L) {
            modelBuffer = RandomAccessFile(file, "r").channel.use { channel ->
                channel.map(FileChannel.MapMode.READ_ONLY, 0, file.length())
            }
            BaseOptions.builder().setModelAssetBuffer(modelBuffer!!).build()
        } else {
            BaseOptions.builder().setModelAssetPath(MODEL_ASSET).build()
        }
        HandLandmarker.createFromOptions(
            context,
            HandLandmarker.HandLandmarkerOptions.builder()
                .setBaseOptions(base)
                .setRunningMode(RunningMode.IMAGE)
                .setNumHands(maxHands)
                .build(),
        )
    } catch (_: Exception) {
        null
    }

    /** Normalized 21-point coordinates per detected hand: List<List<Triple<x, y, z>>>. */
    fun detect(bitmap: Bitmap): List<List<Triple<Float, Float, Float>>> {
        val task = landmarker ?: return emptyList()
        return try {
            task.detect(BitmapImageBuilder(bitmap).build()).landmarks().map { hand ->
                hand.map { pt -> Triple(pt.x(), pt.y(), pt.z()) }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    /** Cosine similarity between two 21-point hand shapes (wrist-centered & scale-normalized). */
    fun similarity(a: List<Triple<Float, Float, Float>>, b: List<Triple<Float, Float, Float>>): Float {
        if (a.size != 21 || b.size != 21) return 0f
        fun normalize(h: List<Triple<Float, Float, Float>>): FloatArray {
            val wx = h[0].first; val wy = h[0].second; val wz = h[0].third
            val out = FloatArray(63)
            var norm = 0f
            for (i in 0 until 21) {
                val dx = h[i].first - wx
                val dy = h[i].second - wy
                val dz = h[i].third - wz
                out[i * 3] = dx; out[i * 3 + 1] = dy; out[i * 3 + 2] = dz
                norm += dx * dx + dy * dy + dz * dz
            }
            val scale = sqrt(norm).coerceAtLeast(1e-6f)
            for (i in out.indices) out[i] /= scale
            return out
        }
        val va = normalize(a)
        val vb = normalize(b)
        var dot = 0f
        for (i in va.indices) dot += va[i] * vb[i]
        return dot.coerceIn(0f, 1f)
    }

    fun close() {
        landmarker?.close()
        modelBuffer = null
    }

    private companion object {
        const val MODEL_ASSET = "hand_landmarker.task"
        const val MODEL_DIRECTORY = "posesathi/models"
    }
}

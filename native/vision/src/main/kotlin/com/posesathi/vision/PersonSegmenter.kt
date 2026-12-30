package com.posesathi.vision

import android.content.Context
import android.graphics.Bitmap
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.framework.image.ByteBufferExtractor
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.imagesegmenter.ImageSegmenter
import java.io.File
import java.io.RandomAccessFile
import java.nio.MappedByteBuffer
import java.nio.channels.FileChannel

/** [person] is row by row, 0..1: how sure the model is that each pixel belongs to a person. */
class PersonMask(val width: Int, val height: Int, val person: FloatArray)

/** Offline person/background split. Use and close on one thread. Needs an ARGB_8888 bitmap. */
class PersonSegmenter(private val context: Context) {
    private var segmenter: ImageSegmenter? = null
    // Keep the mapped buffer alive for the complete native task lifetime.
    private var modelBuffer: MappedByteBuffer? = null

    /** Throws if neither an installed optional model nor the bundled asset is available. */
    fun segment(bitmap: Bitmap): PersonMask? {
        val ready = segmenter ?: ImageSegmenter.createFromOptions(
            context,
            ImageSegmenter.ImageSegmenterOptions.builder()
                .setBaseOptions(baseOptions())
                .setRunningMode(RunningMode.IMAGE)
                .setOutputConfidenceMasks(true)
                .setOutputCategoryMask(false)
                .build(),
        ).also { segmenter = it }
        val masks = ready.segment(BitmapImageBuilder(bitmap).build()).confidenceMasks()
        if (!masks.isPresent) return null
        // Person is the last channel, whether the model returns one channel or background + person.
        val mask = masks.get().lastOrNull() ?: return null
        val values = FloatArray(mask.width * mask.height)
        ByteBufferExtractor.extract(mask).asFloatBuffer().get(values)
        return PersonMask(mask.width, mask.height, values)
    }

    private fun baseOptions(): BaseOptions {
        val file = File(context.filesDir, "$MODEL_DIRECTORY/$MODEL")
        if (file.isFile && file.length() > 0L) {
            modelBuffer = RandomAccessFile(file, "r").channel.use { channel ->
                channel.map(FileChannel.MapMode.READ_ONLY, 0, file.length())
            }
            return BaseOptions.builder().setModelAssetBuffer(modelBuffer!!).build()
        }
        // No download is required. Missing optional asset means the caller uses rule-based fallback.
        return BaseOptions.builder().setModelAssetPath(MODEL).build()
    }

    fun close() {
        segmenter?.close()
        segmenter = null
        modelBuffer = null
    }

    private companion object {
        const val MODEL = "selfie_segmenter.tflite"
        const val MODEL_DIRECTORY = "posesathi/models"
    }
}

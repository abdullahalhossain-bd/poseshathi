package com.posesathi.vision

import android.content.Context
import android.graphics.Bitmap
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.framework.image.ByteBufferExtractor
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.imagesegmenter.ImageSegmenter

/** [person] is row by row, 0..1: how sure the model is that each pixel belongs to a person. */
class PersonMask(val width: Int, val height: Int, val person: FloatArray)

/** Offline person/background split. Use and close on one thread. Needs an ARGB_8888 bitmap. */
class PersonSegmenter(private val context: Context) {
    private var segmenter: ImageSegmenter? = null

    /** Throws if the model file is missing or cannot be loaded. */
    fun segment(bitmap: Bitmap): PersonMask? {
        val ready = segmenter ?: ImageSegmenter.createFromOptions(
            context,
            ImageSegmenter.ImageSegmenterOptions.builder()
                .setBaseOptions(BaseOptions.builder().setModelAssetPath(MODEL).build())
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

    fun close() {
        segmenter?.close()
        segmenter = null
    }

    private companion object { const val MODEL = "selfie_segmenter.tflite" }
}

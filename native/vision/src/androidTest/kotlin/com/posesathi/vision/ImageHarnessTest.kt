package com.posesathi.vision

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.posesathi.vision.android.PoseRunningMode
import com.posesathi.vision.android.VisionConfig
import com.posesathi.vision.core.ResultJson
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Reads <externalFiles>/eval_images, writes <externalFiles>/results.json. */
@RunWith(AndroidJUnit4::class)
class ImageHarnessTest {
    @Test fun exportLandmarks() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val root = context.getExternalFilesDir(null)!!
        val files = File(root, "eval_images").listFiles { f -> f.extension.lowercase() in setOf("jpg", "jpeg", "png") }
            ?.sortedBy { it.name }.orEmpty()
        assumeTrue("no images in ${root.path}/eval_images", files.isNotEmpty())

        val rows = mutableListOf<String>()
        EngineSession(context, VisionConfig(runningMode = PoseRunningMode.IMAGE)).use { session ->
            // Warm-up so model loading is not counted in the first image.
            session.run(Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888))
            for (file in files) {
                val bitmap = decodeUpright(file)
                if (bitmap == null) {
                    rows += ResultJson.encode(file.name, null, null, 0, 0, "decode failed")
                    continue
                }
                val (result, error, ms) = session.run(bitmap)
                rows += ResultJson.encode(file.name, result, ms, bitmap.width, bitmap.height, error?.code?.name)
                bitmap.recycle()
            }
        }
        File(root, "results.json").writeText(rows.joinToString(",\n", "[\n", "\n]\n"))
    }

    private fun decodeUpright(file: File): Bitmap? {
        val options = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 }
        val source = BitmapFactory.decodeFile(file.path, options) ?: return null
        val matrix = Matrix()
        when (ExifInterface(file.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
        }
        val upright = Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
        return if (upright.config == Bitmap.Config.ARGB_8888) upright else upright.copy(Bitmap.Config.ARGB_8888, false)
    }
}

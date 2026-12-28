package com.posesathi.vision

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.posesathi.vision.android.PoseRunningMode
import com.posesathi.vision.android.VisionConfig
import com.posesathi.vision.core.VisionErrorCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Real MediaPipe inference. Needs the model asset; the person test also needs person.jpg. */
@RunWith(AndroidJUnit4::class)
class EngineIntegrationTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val image = VisionConfig(runningMode = PoseRunningMode.IMAGE)

    @Test fun blankImageHasNoPose() = EngineSession(context, image).use {
        val (result, error, _) = it.run(Bitmap.createBitmap(480, 640, Bitmap.Config.ARGB_8888))
        assertEquals(null, error)
        assertTrue(result!!.landmarks.isEmpty())
    }

    @Test fun personImageGives33Landmarks() {
        val file = File(context.getExternalFilesDir(null), "person.jpg")
        assumeTrue("push a full-body photo to ${file.path}", file.exists())
        EngineSession(context, image).use {
            val (result, error, _) = it.run(BitmapFactory.decodeFile(file.path))
            assertEquals(null, error)
            assertEquals(33, result!!.landmarks.size)
            assertTrue(result.landmarks.all { l -> l.visibility in 0f..1f })
        }
    }

    @Test fun wrongBitmapFormatIsInvalidInput() = EngineSession(context, image).use {
        val (_, error, _) = it.run(Bitmap.createBitmap(100, 100, Bitmap.Config.RGB_565))
        assertEquals(VisionErrorCode.INVALID_INPUT, error!!.code)
    }

    @Test fun missingModelIsReported() = EngineSession(context, image.copy(modelAssetPath = "absent.task")).use {
        assertEquals(VisionErrorCode.MODEL_UNAVAILABLE, it.awaitError().code)
    }
}

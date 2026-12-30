package com.posesathi.vision.android

import android.content.Context
import android.graphics.Bitmap
import com.posesathi.vision.Landmark
import com.posesathi.vision.core.LandmarkMapper

/** One-off detection on a still photo. Blocking: call off the main thread. */
object PhotoPose {
    fun detect(context: Context, bitmap: Bitmap): List<Landmark> {
        val backend = MediaPipePoseBackend(context, VisionConfig(runningMode = PoseRunningMode.IMAGE), PoseDelegate.CPU)
        return try { LandmarkMapper.map(backend.detect(bitmap, 0)) } finally { backend.close() }
    }
}

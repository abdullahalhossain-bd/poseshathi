package com.posesathi.vision.android

import android.content.Context
import android.graphics.Bitmap
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.core.Delegate
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarker
import com.posesathi.vision.core.ModelUnavailableException
import com.posesathi.vision.core.PoseBackend
import com.posesathi.vision.core.RawLandmark
import java.io.IOException

internal class MediaPipePoseBackend(
    context: Context,
    private val config: VisionConfig,
    delegate: PoseDelegate,
) : PoseBackend<Bitmap> {

    private val landmarker: PoseLandmarker

    init {
        checkModel(context, config.modelAssetPath)
        val base = BaseOptions.builder()
            .setModelAssetPath(config.modelAssetPath)
            .setDelegate(if (delegate == PoseDelegate.GPU) Delegate.GPU else Delegate.CPU)
            .build()
        val options = PoseLandmarker.PoseLandmarkerOptions.builder()
            .setBaseOptions(base)
            .setRunningMode(if (config.runningMode == PoseRunningMode.VIDEO) RunningMode.VIDEO else RunningMode.IMAGE)
            .setNumPoses(1)
            .setMinPoseDetectionConfidence(config.minDetectionConfidence)
            .setMinPosePresenceConfidence(config.minPresenceConfidence)
            .setMinTrackingConfidence(config.minTrackingConfidence)
            .setOutputSegmentationMasks(false)
            .build()
        landmarker = PoseLandmarker.createFromOptions(context, options)
    }

    override fun detect(frame: Bitmap, timestampMs: Long): List<RawLandmark> {
        val image = BitmapImageBuilder(frame).build()
        // The engine only passes strictly increasing timestamps, as VIDEO mode requires.
        // The MPImage is not closed here: closing it would recycle the caller's bitmap.
        val result = if (config.runningMode == PoseRunningMode.VIDEO) {
            landmarker.detectForVideo(image, timestampMs)
        } else {
            landmarker.detect(image)
        }
        val pose = result.landmarks().firstOrNull() ?: return emptyList()
        return pose.map { RawLandmark(it.x(), it.y(), it.z(), it.visibility().orElse(null)) }
    }

    override fun close() = landmarker.close()

    private fun checkModel(context: Context, path: String) {
        val size = try {
            context.assets.open(path).use { it.read() }
        } catch (e: IOException) {
            throw ModelUnavailableException("model asset '$path' is missing", e)
        }
        if (size < 0) throw ModelUnavailableException("model asset '$path' is empty")
    }
}

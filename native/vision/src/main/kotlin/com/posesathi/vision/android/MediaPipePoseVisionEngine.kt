package com.posesathi.vision.android

import android.content.Context
import android.graphics.Bitmap
import com.posesathi.vision.PoseFrameResult
import com.posesathi.vision.PoseVisionEngine
import com.posesathi.vision.core.EngineStats
import com.posesathi.vision.core.ModelUnavailableException
import com.posesathi.vision.core.PoseBackend
import com.posesathi.vision.core.PoseEngineCore
import com.posesathi.vision.core.VisionError
import com.posesathi.vision.core.VisionErrorCode

/**
 * Production [PoseVisionEngine].
 *
 * Bitmap ownership: pass an upright ARGB_8888 bitmap and do not modify or recycle it afterwards;
 * inference is asynchronous and the engine neither copies nor recycles it.
 * Results and most errors arrive on the engine's worker thread, never the main thread by design.
 * Coordinates are raw MediaPipe output: no mirroring, no smoothing.
 */
class MediaPipePoseVisionEngine(
    context: Context,
    private val config: VisionConfig = VisionConfig(),
    private val errorListener: (VisionError) -> Unit = {},
) : PoseVisionEngine {

    private val appContext = context.applicationContext
    private val core = PoseEngineCore(::createBackend, ::problemWith, errorListener)

    val stats: EngineStats get() = core.stats

    override fun start(listener: (PoseFrameResult) -> Unit) = core.start(listener)
    override fun process(bitmap: Bitmap, timestampMs: Long) = core.process(bitmap, timestampMs)
    override fun close() = core.close()

    private fun createBackend(): PoseBackend<Bitmap> {
        if (config.delegate == PoseDelegate.GPU) {
            try {
                return MediaPipePoseBackend(appContext, config, PoseDelegate.GPU)
            } catch (e: ModelUnavailableException) {
                throw e
            } catch (e: Exception) {
                errorListener(VisionError(VisionErrorCode.RESOURCE_UNAVAILABLE, "GPU delegate failed, using CPU", cause = e))
            }
        }
        return MediaPipePoseBackend(appContext, config, PoseDelegate.CPU)
    }

    private fun problemWith(bitmap: Bitmap): String? = when {
        bitmap.isRecycled -> "bitmap is recycled"
        bitmap.width <= 0 || bitmap.height <= 0 -> "bitmap is empty"
        bitmap.config != Bitmap.Config.ARGB_8888 -> "bitmap must be ARGB_8888, got ${bitmap.config}"
        else -> null
    }
}

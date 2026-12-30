package com.posesathi.camera

import android.graphics.Bitmap
import android.net.Uri
import androidx.camera.view.PreviewView
import androidx.lifecycle.LifecycleOwner

/** The documented shared contract. Do not change without team approval. */
interface CameraController {
    fun bind(lifecycleOwner: LifecycleOwner, previewView: PreviewView)
    fun setFrameListener(listener: (Bitmap, rotationDegrees: Int) -> Unit)
    fun setExposureCompensation(value: Int)
    suspend fun captureBurst(count: Int): List<Uri>
}

enum class Lens { FRONT, BACK }

enum class CameraErrorCode { PERMISSION_DENIED, CAMERA_UNAVAILABLE, INIT_FAILED, FRAME_FAILED, CONTROL_FAILED, NOT_READY }

class CameraException(val code: CameraErrorCode, message: String, cause: Throwable? = null) : Exception(message, cause)

sealed class CameraStatus {
    data class Running(val lens: Lens) : CameraStatus()
    object Stopped : CameraStatus()
    data class Failed(val error: CameraException) : CameraStatus()
}

data class FrameMetrics(val sensorTimestampNs: Long, val conversionNs: Long, val width: Int, val height: Int)

/** Additions that leave the shared contract untouched. */
interface ExtendedCameraController : CameraController {
    /** Zooms to [ratio], limited to what the lens allows, and returns the ratio in use. */
    fun setZoom(ratio: Float): Float

    /** Turns the photo flash on or off. Returns whether it is now on; false if the lens has none. */
    fun setFlash(on: Boolean): Boolean
    /** Enables continuous torch illumination, independently of still-photo flash. */
    fun setTorch(on: Boolean): Boolean

    var statusListener: ((CameraStatus) -> Unit)?
    var metricsListener: ((FrameMetrics) -> Unit)?
    /** Suspends until the last bind() succeeds; throws CameraException if it fails. */
    suspend fun awaitReady()
    fun switchLens(lens: Lens)
    /** x and y are 0..1 within the preview view. */
    fun focusAt(x: Float, y: Float)
    fun clearFrameListener()
    fun clearCaptures()
    fun stop()
    fun release()
}

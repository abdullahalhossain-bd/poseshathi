// Copy into android/app. It does NOT register "posesathi/engine": the owner of that
// channel (PoseEngineChannel) forwards calls here, so there is only one handler.
package com.posesathi.camera.bridge

import android.content.Context
import android.view.View
import androidx.camera.view.PreviewView
import androidx.lifecycle.LifecycleOwner
import com.posesathi.camera.CameraException
import com.posesathi.camera.ExtendedCameraController
import com.posesathi.camera.Lens
import com.posesathi.camera.core.BurstCaptureException
import io.flutter.plugin.common.MethodCall
import io.flutter.plugin.common.MethodChannel
import io.flutter.plugin.common.StandardMessageCodec
import io.flutter.plugin.platform.PlatformView
import io.flutter.plugin.platform.PlatformViewFactory
import kotlinx.coroutines.*

class CameraChannel(
    private val camera: ExtendedCameraController,
    private val owner: LifecycleOwner,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var previewView: PreviewView? = null

    /** Register with: registry.registerViewFactory("posesathi/camera_preview", channel.previewFactory) */
    val previewFactory = object : PlatformViewFactory(StandardMessageCodec.INSTANCE) {
        override fun create(context: Context, viewId: Int, args: Any?): PlatformView {
            val view = PreviewView(context).apply {
                implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                scaleType = PreviewView.ScaleType.FIT_CENTER
            }
            previewView = view
            return object : PlatformView {
                override fun getView(): View = view
                override fun dispose() {
                    if (previewView === view) { camera.stop(); previewView = null }
                }
            }
        }
    }

    /** Returns false for methods that are not camera methods. */
    fun handle(call: MethodCall, result: MethodChannel.Result): Boolean {
        when (call.method) {
            "start" -> reply(result) {
                val view = previewView ?: return@reply result.error("NOT_READY", "Preview view not created yet", null)
                camera.bind(owner, view)
                camera.awaitReady()
                // A new camera screen starts at 1x with the flash and torch off.
                camera.setZoom(1f)
                camera.setFlash(false)
                camera.setTorch(false)
                result.success(null)
            }
            "stop" -> reply(result) { camera.stop(); result.success(null) }
            "capture" -> reply(result) {
                val count = call.argument<Int>("count") ?: 3
                result.success(camera.captureBurst(count).map { it.path })
            }
            "camera.switch" -> reply(result) {
                val lens = when (call.argument<String>("lens")) {
                    "front" -> Lens.FRONT
                    "back" -> Lens.BACK
                    else -> throw IllegalArgumentException("lens must be front or back")
                }
                camera.switchLens(lens)
                result.success(null)
            }
            "camera.zoom" -> reply(result) {
                val ratio = requireNotNull(call.argument<Double>("ratio")) { "ratio required" }
                result.success(camera.setZoom(ratio.toFloat()).toDouble())
            }
            "camera.flash" -> reply(result) {
                result.success(camera.setFlash(requireNotNull(call.argument<Boolean>("on")) { "on required" }))
            }
            "camera.torch" -> reply(result) {
                result.success(camera.setTorch(requireNotNull(call.argument<Boolean>("on")) { "on required" }))
            }
            "camera.setExposure" -> reply(result) {
                camera.setExposureCompensation(requireNotNull(call.argument<Int>("value")) { "value required" })
                result.success(null)
            }
            "camera.focus" -> reply(result) {
                val x = requireNotNull(call.argument<Double>("x")) { "x required" }
                val y = requireNotNull(call.argument<Double>("y")) { "y required" }
                camera.focusAt(x.toFloat(), y.toFloat())
                result.success(null)
            }
            "camera.clearCaptures" -> reply(result) { camera.clearCaptures(); result.success(null) }
            else -> return false
        }
        return true
    }

    private fun reply(result: MethodChannel.Result, block: suspend () -> Unit) {
        scope.launch {
            try {
                block()
            } catch (e: BurstCaptureException) {
                val paths = e.captured.map { (it as android.net.Uri).path }
                result.error("CAPTURE_FAILED", e.message, mapOf("captured" to paths, "requested" to e.requested))
            } catch (e: CameraException) {
                result.error(e.code.name, e.message, null)
            } catch (e: CancellationException) {
                throw e
            } catch (e: IllegalArgumentException) {
                result.error("BAD_ARGUMENT", e.message, null)
            } catch (e: Exception) {
                result.error("CAMERA_ERROR", e.message, null)
            }
        }
    }

    fun dispose() { scope.cancel(); camera.release() }
}

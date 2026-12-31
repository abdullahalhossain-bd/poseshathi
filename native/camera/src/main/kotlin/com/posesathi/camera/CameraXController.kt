package com.posesathi.camera

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Looper
import android.view.OrientationEventListener
import androidx.camera.core.*
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.posesathi.camera.core.clampExposure
import com.posesathi.camera.core.runBurst
import com.posesathi.camera.core.surfaceRotationFor
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.Executors
import kotlin.coroutines.cancellation.CancellationException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** All public methods except captureBurst/awaitReady must be called on the main thread. */
class CameraXController(context: Context, initialLens: Lens = Lens.BACK) : ExtendedCameraController {

    private val app = context.applicationContext
    private val mainExecutor = ContextCompat.getMainExecutor(app)
    private val analysisExecutor = Executors.newSingleThreadExecutor()
    private val captureLock = Mutex()
    private val captureDir = File(app.cacheDir, "posesathi_captures")

    @Volatile private var frameListener: ((Bitmap, Int) -> Unit)? = null
    @Volatile override var metricsListener: ((FrameMetrics) -> Unit)? = null
    override var statusListener: ((CameraStatus) -> Unit)? = null

    private var lens = initialLens
    private var exposure = 0
    private var zoom = 1f
    private var flash = false
    private var torch = false
    private var owner: LifecycleOwner? = null
    private var view: PreviewView? = null
    private var provider: ProcessCameraProvider? = null
    private var camera: Camera? = null
    private var preview: Preview? = null
    private var analysis: ImageAnalysis? = null
    private var capture: ImageCapture? = null
    private var ready = CompletableDeferred<Unit>()
    private var generation = 0 // discards callbacks from superseded bind() calls
    private var released = false

    private val orientation = object : OrientationEventListener(app) {
        override fun onOrientationChanged(degrees: Int) {
            val rotation = surfaceRotationFor(degrees) ?: return
            analysis?.targetRotation = rotation
            capture?.targetRotation = rotation
        }
    }

    private val lifecycleObserver = object : DefaultLifecycleObserver {
        override fun onStart(owner: LifecycleOwner) = orientation.enable()
        override fun onStop(owner: LifecycleOwner) = orientation.disable()
        override fun onDestroy(owner: LifecycleOwner) = stop()
    }

    override fun bind(lifecycleOwner: LifecycleOwner, previewView: PreviewView) {
        checkMain()
        check(!released) { "Controller has been released" }
        stop()
        owner = lifecycleOwner
        view = previewView
        val mine = ++generation
        ready = CompletableDeferred()

        if (ContextCompat.checkSelfPermission(app, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            fail(CameraException(CameraErrorCode.PERMISSION_DENIED, "Camera permission not granted"))
            return
        }
        val future = ProcessCameraProvider.getInstance(app)
        future.addListener({
            if (mine != generation) return@addListener
            try {
                provider = future.get()
                startUseCases()
            } catch (e: Exception) {
                fail(e as? CameraException ?: CameraException(CameraErrorCode.INIT_FAILED, "Camera start failed", e))
            }
        }, mainExecutor)
    }

    private fun startUseCases() {
        val provider = provider ?: return
        val owner = owner ?: return
        val view = view ?: return
        val selector = if (lens == Lens.FRONT) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
        if (!provider.hasCamera(selector)) {
            throw CameraException(CameraErrorCode.CAMERA_UNAVAILABLE, "No $lens camera on this device")
        }
        val fourByThree = AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY

        val newPreview = Preview.Builder()
            .setResolutionSelector(ResolutionSelector.Builder().setAspectRatioStrategy(fourByThree).build())
            .build()
        val newAnalysis = ImageAnalysis.Builder()
            .setResolutionSelector(
                ResolutionSelector.Builder()
                    .setAspectRatioStrategy(fourByThree)
                    .setResolutionStrategy(
                        ResolutionStrategy(
                            android.util.Size(640, 480),
                            ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER,
                        )
                    ).build()
            )
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888) // CameraX does YUV conversion
            .build()
        val newCapture = ImageCapture.Builder()
            .setResolutionSelector(ResolutionSelector.Builder().setAspectRatioStrategy(fourByThree).build())
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
            .setFlashMode(if (flash) ImageCapture.FLASH_MODE_ON else ImageCapture.FLASH_MODE_OFF)
            .setJpegQuality(95)
            .build()

        newAnalysis.setAnalyzer(analysisExecutor, FrameAnalyzer(
            listener = { frameListener },
            metrics = { metricsListener },
            onError = { e ->
                mainExecutor.execute {
                    statusListener?.invoke(
                        CameraStatus.Failed(CameraException(CameraErrorCode.FRAME_FAILED, "Frame dropped: ${e.message}", e))
                    )
                }
            },
        ))
        newPreview.setSurfaceProvider(view.surfaceProvider)

        preview = newPreview
        analysis = newAnalysis
        capture = newCapture
        val bound = provider.bindToLifecycle(owner, selector, newPreview, newAnalysis, newCapture)
        camera = bound
        bound.cameraInfo.cameraState.observe(owner) { state ->
            state.error?.let {
                statusListener?.invoke(
                    CameraStatus.Failed(CameraException(CameraErrorCode.CAMERA_UNAVAILABLE, "Camera error ${it.code}", it.cause))
                )
            }
        }
        owner.lifecycle.addObserver(lifecycleObserver)
        applyExposure()
        setZoom(zoom)
        ready.complete(Unit)
        statusListener?.invoke(CameraStatus.Running(lens))
    }

    private fun fail(error: CameraException) {
        ready.completeExceptionally(error)
        unbindUseCases()
        statusListener?.invoke(CameraStatus.Failed(error))
    }

    override suspend fun awaitReady() = ready.await()

    override fun setFrameListener(listener: (Bitmap, rotationDegrees: Int) -> Unit) { frameListener = listener }

    override fun clearFrameListener() { frameListener = null }

    override fun setExposureCompensation(value: Int) {
        checkMain()
        exposure = value // remembered and applied again after every rebind
        applyExposure()
    }

    private fun applyExposure() {
        val bound = camera ?: return
        val state = bound.cameraInfo.exposureState
        if (!state.isExposureCompensationSupported) return
        val range = state.exposureCompensationRange
        val index = clampExposure(exposure, range.lower, range.upper) ?: return
        watch(bound.cameraControl.setExposureCompensationIndex(index), "Exposure")
    }

    override fun setZoom(ratio: Float): Float {
        checkMain()
        zoom = ratio // remembered and applied again after every rebind
        val bound = camera ?: return zoom
        val range = bound.cameraInfo.zoomState.value
        if (range != null) zoom = ratio.coerceIn(range.minZoomRatio, range.maxZoomRatio)
        watch(bound.cameraControl.setZoomRatio(zoom), "Zoom")
        return zoom
    }

    override fun setFlash(on: Boolean): Boolean {
        checkMain()
        flash = on && camera?.cameraInfo?.hasFlashUnit() != false
        capture?.flashMode = if (flash) ImageCapture.FLASH_MODE_ON else ImageCapture.FLASH_MODE_OFF
        return flash
    }

    override fun setTorch(on: Boolean): Boolean {
        checkMain()
        val bound = camera ?: return false
        torch = on && bound.cameraInfo.hasFlashUnit()
        watch(bound.cameraControl.enableTorch(torch), "Torch")
        return torch
    }

    override fun focusAt(x: Float, y: Float) {
        checkMain()
        val bound = camera ?: return
        val target = view ?: return
        val point = target.meteringPointFactory.createPoint(
            x.coerceIn(0f, 1f) * target.width, y.coerceIn(0f, 1f) * target.height,
        )
        val action = FocusMeteringAction.Builder(point).build() // returns to continuous AF after 5 s
        if (bound.cameraInfo.isFocusMeteringSupported(action)) {
            watch(bound.cameraControl.startFocusAndMetering(action), "Focus")
        }
    }

    private fun watch(future: com.google.common.util.concurrent.ListenableFuture<*>, name: String) {
        future.addListener({
            try {
                future.get()
            } catch (e: Exception) {
                if (e.cause !is CameraControl.OperationCanceledException) {
                    statusListener?.invoke(
                        CameraStatus.Failed(CameraException(CameraErrorCode.CONTROL_FAILED, "$name failed", e))
                    )
                }
            }
        }, mainExecutor)
    }

    override fun switchLens(lens: Lens) {
        checkMain()
        if (lens == this.lens) return
        this.lens = lens
        zoom = 1f
        flash = false
        torch = false
        val o = owner ?: return
        val v = view ?: return
        bind(o, v)
    }

    /**
     * Returns app-private file:// URIs. On any failure throws BurstCaptureException,
     * whose `captured` list holds the URIs that did succeed.
     */
    override suspend fun captureBurst(count: Int): List<Uri> = withContext(Dispatchers.Main.immediate) {
        captureLock.withLock {
            val useCase = capture ?: throw CameraException(CameraErrorCode.NOT_READY, "Camera is not running")
            check(captureDir.isDirectory || captureDir.mkdirs()) { "Cannot create capture directory" }
            val saved = mutableListOf<Uri>()
            try {
                runBurst(count) {
                    // Small spacing keeps burst thumbnails from being identical when the subject is still.
                    if (saved.isNotEmpty()) kotlinx.coroutines.delay(120L)
                    // A timeout must be an ordinary failure, or runBurst would treat it as cancellation.
                    val shot = withTimeoutOrNull(SHOT_TIMEOUT_MS) { takeOne(useCase) }
                        ?: throw IOException("Shot timed out after $SHOT_TIMEOUT_MS ms")
                    saved += shot
                    shot
                }
            } catch (e: CancellationException) {
                saved.forEach { uri -> uri.path?.let { File(it).delete() } } // nobody will receive these
                throw e
            }
        }
    }

    private suspend fun takeOne(useCase: ImageCapture): Uri = suspendCancellableCoroutine { cont ->
        val file = File(captureDir, "${UUID.randomUUID()}.jpg")
        val options = ImageCapture.OutputFileOptions.Builder(file).build()
        useCase.takePicture(options, mainExecutor, object : ImageCapture.OnImageSavedCallback {
            override fun onImageSaved(results: ImageCapture.OutputFileResults) {
                when {
                    !cont.isActive -> file.delete() // arrived after timeout or cancellation
                    file.length() > 0 -> cont.resume(Uri.fromFile(file))
                    else -> { file.delete(); cont.resumeWithException(IllegalStateException("Empty photo file")) }
                }
            }

            override fun onError(exception: ImageCaptureException) {
                file.delete()
                if (cont.isActive) cont.resumeWithException(exception)
            }
        })
    }

    override fun clearCaptures() { captureDir.listFiles()?.forEach { it.delete() } }

    private fun unbindUseCases() {
        orientation.disable()
        owner?.let {
            it.lifecycle.removeObserver(lifecycleObserver)
            camera?.cameraInfo?.cameraState?.removeObservers(it)
        }
        analysis?.clearAnalyzer()
        // Unbind only our own use cases, never unbindAll().
        listOfNotNull(preview, analysis, capture).forEach { provider?.unbind(it) }
        preview = null; analysis = null; capture = null; camera = null
    }

    override fun stop() {
        checkMain()
        val wasActive = owner != null
        generation++
        ready.completeExceptionally(CameraException(CameraErrorCode.NOT_READY, "Camera stopped"))
        unbindUseCases()
        owner = null
        view = null
        if (wasActive) statusListener?.invoke(CameraStatus.Stopped)
    }

    override fun release() {
        if (released) return
        stop()
        released = true
        frameListener = null
        metricsListener = null
        statusListener = null
        analysisExecutor.shutdown()
    }

    private fun checkMain() = check(Looper.myLooper() == Looper.getMainLooper()) { "Call on the main thread" }

    private companion object { const val SHOT_TIMEOUT_MS = 10_000L }
}

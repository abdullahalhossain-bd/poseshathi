package com.posesathi.app

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.MediaStore
import android.util.Log
import com.posesathi.camera.CameraXController
import com.posesathi.camera.bridge.CameraChannel
import com.posesathi.coach.FrameConditions
import com.posesathi.coach.PoseDefinition
import com.posesathi.vision.android.PhotoPose
import com.posesathi.pipeline.PoseCatalog
import com.posesathi.pipeline.PosePipeline
import com.posesathi.pipeline.measureLight
import com.posesathi.pipeline.scanBackground
import com.posesathi.pipeline.sharpness
import com.posesathi.vision.PoseFrameResult
import com.posesathi.vision.android.FaceBlinkChecker
import com.posesathi.vision.android.MediaPipePoseVisionEngine
import com.posesathi.vision.core.VisionErrorCode
import io.flutter.plugin.common.BinaryMessenger
import io.flutter.plugin.common.EventChannel
import io.flutter.plugin.common.MethodCall
import io.flutter.plugin.common.MethodChannel
import java.io.File
import kotlinx.coroutines.*

/**
 * Owns "posesathi/engine": camera frames -> vision -> coach -> Flutter.
 * Pipeline and sink are touched on the main thread only.
 */
class PoseEngineChannel(
    context: Context,
    messenger: BinaryMessenger,
    private val camera: CameraXController,
    private val cameraChannel: CameraChannel,
) : MethodChannel.MethodCallHandler, EventChannel.StreamHandler {

    private val app = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val methods = MethodChannel(messenger, "posesathi/engine")
    private val events = EventChannel(messenger, "posesathi/engine/stream")
    private val tilt = TiltSensor(app)
    private val faceChecker = FaceBlinkChecker(app)
    private val vision = MediaPipePoseVisionEngine(app) { error ->
        Log.w(TAG, "${error.code}: ${error.message}", error.cause)
        if (error.code == VisionErrorCode.MODEL_UNAVAILABLE || error.code == VisionErrorCode.MODEL_INIT_FAILED) {
            main.post { running = false; sink?.error(error.code.name, error.message, null) }
        }
    }

    private var pipeline = PosePipeline(PoseCatalog.standing)
    private var poseId = 0
    private var front = false
    private var custom: List<List<Number>>? = null
    private var strictness = 0.5f
    private var confidence = true
    private var sink: EventChannel.EventSink? = null
    private var burst: Deferred<List<String>>? = null
    private var running = false
    /** Newest camera frame: gives the image size and light level for results. */
    @Volatile private var latest: Bitmap? = null

    init {
        methods.setMethodCallHandler(this)
        events.setStreamHandler(this)
    }

    override fun onListen(arguments: Any?, events: EventChannel.EventSink?) { sink = events }
    override fun onCancel(arguments: Any?) { sink = null }

    override fun onMethodCall(call: MethodCall, result: MethodChannel.Result) {
        when (call.method) {
            "start" -> {
                poseId = call.argument<Int>("poseId") ?: 0
                custom = call.argument<List<List<Number>>>("limbs")
                strictness = call.argument<Double>("strictness")?.toFloat() ?: 0.5f
                confidence = call.argument<Boolean>("confidence") ?: true
                // A new camera screen starts on the back lens.
                if (front) { front = false; camera.switchLens(com.posesathi.camera.Lens.BACK) }
                newPipeline(); startVision(); cameraChannel.handle(call, result)
            }
            "stop" -> { stopVision(); cameraChannel.handle(call, result) }
            "capture" -> capture(result)
            "extractPose" -> extractPose(call.argument<String>("path"), result)
            "restart" -> { resetSession(); camera.clearCaptures(); result.success(null) }
            "save" -> save(call.argument<String>("path"), result)
            "camera.switch" -> {
                front = call.argument<String>("lens") == "front"
                newPipeline(); cameraChannel.handle(call, result)
            }
            else -> if (!cameraChannel.handle(call, result)) result.notImplemented()
        }
    }

    /** The front preview is mirrored but analysed frames are not, so the target is flipped. */
    private fun newPipeline() {
        resetSession()
        val pose = custom?.let(PoseCatalog::custom) ?: PoseCatalog.byId(poseId)
        pipeline = PosePipeline(if (front) pose.mirrored() else pose, strictness, confidence)
    }

    private fun startVision() {
        if (!running) {
            running = true
            tilt.start()
            vision.start { frame -> main.post { onPose(frame) } }
        }
        camera.setFrameListener { bitmap, _ -> // camera analysis thread
            latest = bitmap
            vision.process(bitmap, SystemClock.uptimeMillis())
        }
    }

    private fun stopVision() {
        running = false
        tilt.stop()
        camera.clearFrameListener()
        vision.close()
        latest = null
        resetSession()
    }

    private fun resetSession() {
        burst?.cancel()
        burst = null
        pipeline.restart()
    }

    private fun onPose(result: PoseFrameResult) {
        if (!running) return
        val bitmap = latest
        val conditions = if (bitmap == null) FrameConditions(tiltDeg = tilt.degrees) else {
            val light = measureLight(bitmap.width, bitmap.height, bitmap::getPixel, result.landmarks)
            val bg = scanBackground(bitmap.width, bitmap.height, bitmap::getPixel, result.landmarks)
            light.copy(tiltDeg = tilt.degrees, backgroundClutter = bg.clutter, headMerge = bg.headMerge)
        }
        val update = pipeline.onResult(result, bitmap?.width ?: 0, bitmap?.height ?: 0, conditions)
        sink?.success(update.json)
        if (update.startCapture) startBurst()
    }

    private fun startBurst() {
        // Dispatched, not immediate, so that `burst` is assigned before the body can fail.
        burst = scope.async(Dispatchers.Main) {
            try {
                val shots = camera.captureBurst(BURST)
                val ranked = withContext(Dispatchers.Default) { rank(shots) }
                // Every shot had confidently-closed eyes: let the outer catch retake instead of saving one.
                if (ranked.isEmpty()) throw EyesClosedException()
                pipeline.burstDone()
                ranked
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "burst failed", e)
                pipeline.captureFailed()
                burst = null
                throw e
            }
        }
    }

    /** Returns the automatic burst if one is running or done, otherwise acts as the manual shutter. */
    private fun capture(result: MethodChannel.Result) {
        if (burst == null && pipeline.manualCapture()) startBurst()
        val pending = burst ?: return result.error("NOT_READY", "Nothing to capture", null)
        scope.launch {
            try {
                result.success(pending.await())
            } catch (e: CancellationException) {
                result.error("CANCELLED", "Capture cancelled", null)
            } catch (e: Exception) {
                result.error("CAPTURE_FAILED", e.message, null)
            }
        }
    }

    /**
     * Ranks burst shots by sharpness, after dropping any shot whose eyes are confidently
     * closed (FaceBlinkChecker) — unless every shot is, in which case none are dropped and
     * the caller treats an empty result as "retake" instead. Runs off the main thread.
     */
    private fun rank(uris: List<Uri>): List<String> {
        data class Shot(val path: String, val sharpness: Double, val eyesClosed: Boolean?)
        val options = BitmapFactory.Options().apply { inSampleSize = 2 }
        val shots = uris.mapNotNull { uri ->
            val path = uri.path ?: return@mapNotNull null
            val image = BitmapFactory.decodeFile(path, options) ?: return@mapNotNull null
            val closed = faceChecker.eyesClosed(image)
            val pixels = IntArray(image.width * image.height)
            image.getPixels(pixels, 0, image.width, 0, 0, image.width, image.height)
            for (i in pixels.indices) {
                val p = pixels[i]
                pixels[i] = ((p shr 16 and 255) * 299 + (p shr 8 and 255) * 587 + (p and 255) * 114) / 1000
            }
            val sharp = sharpness(pixels, image.width, image.height)
            image.recycle()
            Shot(path, sharp, closed)
        }
        val keep = if (shots.any { it.eyesClosed != true }) shots.filterNot { it.eyesClosed == true } else emptyList()
        return keep.sortedByDescending { it.sharpness }.map { it.path }
    }

    private class EyesClosedException : Exception("Every shot had closed eyes")

    /** Turns a photo into limb angles and outline points. The photo itself is not stored. */
    private fun extractPose(path: String?, result: MethodChannel.Result) {
        if (path == null) return result.error("BAD_ARGUMENT", "path required", null)
        scope.launch {
            try {
                val json = withContext(Dispatchers.Default) { readPose(path) }
                if (json == null) result.error("NO_POSE", "No full pose found", null) else result.success(json)
            } catch (e: Exception) {
                result.error("EXTRACT_FAILED", e.message, null)
            }
        }
    }

    private fun readPose(path: String): String? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        val options = BitmapFactory.Options().apply {
            inSampleSize = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / inSampleSize > 1600) inSampleSize *= 2
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val raw = BitmapFactory.decodeFile(path, options) ?: return null
        val degrees = when (ExifInterface(path).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        val image = if (degrees == 0f) raw
        else Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, Matrix().apply { postRotate(degrees) }, true)
        val landmarks = PhotoPose.detect(app, image)
        val aspect = image.width.toFloat() / image.height
        val pose = PoseDefinition.fromLandmarks("custom", landmarks, aspect) ?: return null
        val limbs = pose.limbs.joinToString(",") { "[${it.from},${it.to},${it.targetDeg}]" }
        val points = landmarks.joinToString(",") { if (it.visibility < 0.5f) "null" else "[${it.x},${it.y}]" }
        return """{"aspect":$aspect,"limbs":[$limbs],"points":[$points]}"""
    }

    /** Copies one captured photo into the gallery. Only files from our capture folder are accepted. */
    private fun save(path: String?, result: MethodChannel.Result) {
        val folder = File(app.cacheDir, "posesathi_captures").canonicalFile
        val source = path?.let { File(it).canonicalFile }
        if (source == null || source.parentFile != folder || !source.isFile) {
            return result.error("BAD_ARGUMENT", "Unknown photo", null)
        }
        scope.launch {
            try {
                withContext(Dispatchers.IO) { copyToGallery(source) }
                result.success(null)
            } catch (e: Exception) {
                result.error("SAVE_FAILED", e.message, null)
            }
        }
    }

    private fun copyToGallery(source: File) {
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "PoseSathi_${System.currentTimeMillis()}.jpg")
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= 29) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/PoseSathi")
            }
        }
        val target = app.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: error("Gallery unavailable")
        try {
            app.contentResolver.openOutputStream(target)!!.use { out -> source.inputStream().use { it.copyTo(out) } }
        } catch (e: Exception) {
            app.contentResolver.delete(target, null, null)
            throw e
        }
    }

    fun dispose() {
        methods.setMethodCallHandler(null)
        events.setStreamHandler(null)
        stopVision()
        faceChecker.close()
        scope.cancel()
    }

    private companion object {
        const val TAG = "PoseSathi"
        const val BURST = 3
    }
}

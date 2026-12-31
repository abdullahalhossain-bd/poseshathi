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
import com.posesathi.pipeline.BackgroundReport
import com.posesathi.pipeline.analyzeBackground
import com.posesathi.pipeline.outlinePixels
import com.posesathi.vision.PersonSegmenter
import com.posesathi.vision.SmileDetector
import com.posesathi.pipeline.PhotoFacts
import com.posesathi.pipeline.judgePhotos
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Executors
import com.posesathi.pipeline.measureLight
import com.posesathi.pipeline.scanBackground
import com.posesathi.pipeline.sharpness
import com.posesathi.vision.PoseFrameResult
import com.posesathi.vision.android.FaceBlinkChecker
import com.posesathi.vision.android.HandPoseChecker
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
    private val handChecker = HandPoseChecker(app)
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
    private var customHeadArm: com.posesathi.coach.HeadArmMeta? = null
    private var strictness = 0.5f
    private var confidence = true
    /** A photo-only pose: advice but no score and no automatic capture. */
    private var guideOnly = false
    /** Off in settings: only the shutter button takes photos. */
    private var autoCapture = true
    /** Waist-up shot: only the arms of the pose are matched. */
    private var half = false
    private var lowAngle = false
    private val smiles = SmileDetector(app)
    private var sink: EventChannel.EventSink? = null
    private var burst: Deferred<List<String>>? = null
    private var running = false
    /** Segmentation is slow, so it runs on its own thread, a few times a second at most. */
    private val segmenter = PersonSegmenter(app)
    private val segmentThread = Executors.newSingleThreadExecutor()
    private var segmenting = false
    private var segmentedAt = 0L
    private var segmenterFailed = false
    private var behind: BackgroundReport? = null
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
                customHeadArm = (call.argument<Map<String, Any?>>("headArm"))?.let { m ->
                    com.posesathi.coach.HeadArmMeta(
                        headPitchRatio = (m["headPitchRatio"] as? Number)?.toFloat(),
                        leftWristToHead = (m["leftWristToHead"] as? Number)?.toFloat(),
                        rightWristToHead = (m["rightWristToHead"] as? Number)?.toFloat(),
                    )
                }
                strictness = call.argument<Double>("strictness")?.toFloat() ?: 0.5f
                confidence = call.argument<Boolean>("confidence") ?: true
                guideOnly = call.argument<Boolean>("guideOnly") ?: false
                autoCapture = call.argument<Boolean>("autoCapture") ?: true
                half = call.argument<Boolean>("half") ?: false
                lowAngle = call.argument<Boolean>("lowAngle") ?: false
                // Each camera screen says which lens it starts on: front for a selfie, else back.
                front = call.argument<String>("lens") == "front"
                camera.switchLens(if (front) com.posesathi.camera.Lens.FRONT else com.posesathi.camera.Lens.BACK)
                newPipeline(); startVision(); cameraChannel.handle(call, result)
            }
            "stop" -> { stopVision(); cameraChannel.handle(call, result) }
            "capture" -> capture(result)
            "extractPose" -> extractPose(call.argument<String>("path"), result)
            "outline" -> outline(call.argument<String>("path"), call.argument<String>("out"), result)
            "deleteFromGallery" -> deleteFromGallery(call.argument<String>("path"), result)
            "suggest" -> suggest(call.argument<List<String>>("paths"), result)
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
        val whole = custom?.let { PoseCatalog.custom(it, customHeadArm) } ?: PoseCatalog.byId(poseId)
        val pose = if (half) whole.upperBody() else whole
        pipeline = PosePipeline(if (front) pose.mirrored() else pose, strictness, confidence, selfie = front, guideOnly = guideOnly, autoCapture = autoCapture, halfBody = half, lowAngle = lowAngle)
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
        behind = null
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
        // The front camera faces the other way, so its up and down are reversed.
        val pitchDown = tilt.pitch?.let { if (front) -it else it }
        val conditions = if (bitmap == null) FrameConditions(tiltDeg = tilt.degrees) else {
            val light = measureLight(bitmap.width, bitmap.height, bitmap::getPixel, result.landmarks)
            updateBackground(bitmap)
            val exact = behind
            if (exact != null) {
                light.copy(tiltDeg = tilt.degrees, backgroundClutter = exact.clutter,
                    headMerge = exact.headMerge, blendsIn = exact.blendsIn)
            } else { // no model or no clear person: the rough landmark-based check
                val bg = scanBackground(bitmap.width, bitmap.height, bitmap::getPixel, result.landmarks)
                light.copy(tiltDeg = tilt.degrees, backgroundClutter = bg.clutter, headMerge = bg.headMerge)
            }
        }
        val update = pipeline.onResult(
            result, bitmap?.width ?: 0, bitmap?.height ?: 0, conditions.copy(pitchDownDeg = pitchDown))
        sink?.success(update.json)
        if (update.startCapture) startBurst()
    }

    private fun updateBackground(bitmap: Bitmap) {
        val now = SystemClock.uptimeMillis()
        if (!running || segmenting || segmenterFailed || now - segmentedAt < SEGMENT_EVERY_MS) return
        val copy = bitmap.copy(Bitmap.Config.ARGB_8888, false) ?: return
        segmenting = true
        segmentedAt = now
        segmentThread.execute {
            val report = runCatching {
                segmenter.segment(copy)?.let { mask ->
                    analyzeBackground(copy.width, copy.height, copy::getPixel, mask.person, mask.width, mask.height)
                }
            }
            copy.recycle()
            main.post {
                segmenting = false
                report.exceptionOrNull()?.let { Log.w(TAG, "background check off", it); segmenterFailed = true }
                behind = if (running) report.getOrNull() else null
            }
        }
    }

    private fun startBurst() {
        // Dispatched, not immediate, so that `burst` is assigned before the body can fail.
        burst = scope.async(Dispatchers.Main) {
            try {
                val shots = camera.captureBurst(BURST)
                val ranked = withContext(segmentThread.asCoroutineDispatcher()) { rank(shots) }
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

    /** Measures each photo and replies with a score and reasons, in the order given. */
    private fun suggest(paths: List<String>?, result: MethodChannel.Result) {
        if (paths == null) return result.error("BAD_ARGUMENT", "paths required", null)
        scope.launch {
            try {
                // The segmenter and smile detector belong to the segment thread.
                val facts = withContext(segmentThread.asCoroutineDispatcher()) { paths.map(::measure) }
                val json = JSONArray()
                for (v in judgePhotos(facts)) {
                    json.put(JSONObject().put("score", v.score).put("good", JSONArray(v.good)).put("bad", JSONArray(v.bad)))
                }
                result.success(json.toString())
            } catch (e: Exception) {
                result.error("SUGGEST_FAILED", e.message, null)
            }
        }
    }

    private fun measure(path: String): PhotoFacts {
        val nothing = PhotoFacts(0.0, null, null, null, null, null)
        val decoded = decodeUpright(path) ?: return nothing
        val image = if (decoded.config == Bitmap.Config.ARGB_8888 && !decoded.isMutable) {
            decoded
        } else {
            val copy = decoded.copy(Bitmap.Config.ARGB_8888, false)
            decoded.recycle()
            copy ?: return nothing
        }
        var small: Bitmap? = null
        try {
            // Sharpness is compared between photos, so measure it at one size.
            val width = 480
            val height = maxOf(3, width * image.height / image.width)
            small = Bitmap.createScaledBitmap(image, width, height, true)
            val pixels = IntArray(width * height)
            small.getPixels(pixels, 0, width, 0, 0, width, height)
            for (i in pixels.indices) {
                val p = pixels[i]
                pixels[i] = ((p shr 16 and 255) * 299 + (p shr 8 and 255) * 587 + (p and 255) * 114) / 1000
            }
            // A missing model only leaves that measurement out.
            val light = runCatching {
                measureLight(image.width, image.height, image::getPixel, PhotoPose.detect(app, image))
            }.getOrNull()
            val background = runCatching {
                segmenter.segment(image)?.let { mask ->
                    analyzeBackground(image.width, image.height, image::getPixel, mask.person, mask.width, mask.height)
                }
            }.getOrNull()
            return PhotoFacts(
                sharpness(pixels, width, height),
                runCatching { faceChecker.eyesClosed(image) }.getOrNull(),
                runCatching { smiles.smile(image) }.getOrNull(),
                light?.faceLuma, light?.backgroundLuma, background,
            )
        } finally {
            if (small != null && small !== image) small.recycle()
            image.recycle()
        }
    }

    /** Writes the outline of the person in a photo to [out] as a transparent PNG, to use as a frame. */
    private fun outline(path: String?, out: String?, result: MethodChannel.Result) {
        if (path == null || out == null) return result.error("BAD_ARGUMENT", "path and out required", null)
        scope.launch {
            try {
                // The segmenter belongs to its own thread.
                val made = withContext(segmentThread.asCoroutineDispatcher()) { writeOutline(path, out) }
                result.success(made)
            } catch (e: Exception) {
                result.error("OUTLINE_FAILED", e.message, null)
            }
        }
    }

    private fun writeOutline(path: String, out: String): Boolean {
        val photo = decodeUpright(path) ?: return false
        val argb = if (photo.config == Bitmap.Config.ARGB_8888 && !photo.isMutable) {
            photo
        } else {
            val copy = photo.copy(Bitmap.Config.ARGB_8888, false)
            photo.recycle()
            copy ?: return false
        }
        var line: Bitmap? = null
        try {
            val mask = segmenter.segment(argb) ?: return false
            val width = 480
            val height = maxOf(1, width * argb.height / argb.width)
            val pixels = outlinePixels(mask.person, mask.width, mask.height, width, height) ?: return false
            line = Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
            File(out).outputStream().use { line.compress(Bitmap.CompressFormat.PNG, 100, it) }
            return true
        } finally {
            line?.recycle()
            argb.recycle()
        }
    }

    private fun decodeUpright(path: String): Bitmap? {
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
        return if (degrees == 0f) raw
        else {
            val rotated = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, Matrix().apply { postRotate(degrees) }, true)
            if (rotated !== raw) raw.recycle()
            rotated
        }
    }

    private fun readPose(path: String): String? {
        val image = decodeUpright(path) ?: return null
        try {
            val landmarks = PhotoPose.detect(app, image)
            val aspect = image.width.toFloat() / image.height
            val pose = PoseDefinition.fromLandmarks("custom", landmarks, aspect) ?: return null
            val limbs = pose.limbs.joinToString(",") { "[${it.from},${it.to},${it.targetDeg}]" }
            val points = landmarks.joinToString(",") { if (it.visibility < 0.5f) "null" else "[${it.x},${it.y}]" }
            val headArmJson = pose.headArm?.let { h ->
                val p = h.headPitchRatio?.takeIf { it.isFinite() }?.toString() ?: "null"
                val lw = h.leftWristToHead?.takeIf { it.isFinite() }?.toString() ?: "null"
                val rw = h.rightWristToHead?.takeIf { it.isFinite() }?.toString() ?: "null"
                """{"headPitchRatio":$p,"leftWristToHead":$lw,"rightWristToHead":$rw}"""
            } ?: "null"
            return """{"aspect":$aspect,"limbs":[$limbs],"points":[$points],"headArm":$headArmJson}"""
        } finally {
            image.recycle()
        }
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

    /**
     * Deletes the gallery copies of a photo kept in the app, and replies with how many went.
     * A copy is one of our PoseSathi_ pictures with exactly the same bytes. Android 10+ only
     * lets the app do this for pictures it saved itself since it was installed.
     */
    private fun deleteFromGallery(path: String?, result: MethodChannel.Result) {
        if (path == null) return result.error("BAD_ARGUMENT", "path required", null)
        scope.launch {
            try {
                result.success(withContext(Dispatchers.IO) { deleteCopies(File(path)) })
            } catch (e: Exception) {
                result.error("DELETE_FAILED", e.message, null)
            }
        }
    }

    private fun deleteCopies(source: File): Int {
        if (!source.isFile) return 0
        val bytes = source.readBytes()
        val images = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val found = mutableListOf<Uri>()
        app.contentResolver.query(
            images,
            arrayOf(MediaStore.Images.Media._ID),
            "${MediaStore.Images.Media.DISPLAY_NAME} LIKE ? AND ${MediaStore.Images.Media.SIZE} = ?",
            arrayOf("PoseSathi_%", bytes.size.toString()),
            null,
        )?.use { rows ->
            while (rows.moveToNext()) found += android.content.ContentUris.withAppendedId(images, rows.getLong(0))
        }
        return found.count { uri ->
            val same = app.contentResolver.openInputStream(uri)?.use { it.readBytes().contentEquals(bytes) } == true
            same && app.contentResolver.delete(uri, null, null) > 0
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
        segmentThread.execute {
            faceChecker.close()
            handChecker.close()
            segmenter.close()
            smiles.close()
        }
        segmentThread.shutdown()
        scope.cancel()
    }

    private companion object {
        const val TAG = "PoseSathi"
        const val BURST = 3
        const val SEGMENT_EVERY_MS = 500L
    }
}

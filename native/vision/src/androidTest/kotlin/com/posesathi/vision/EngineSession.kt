package com.posesathi.vision

import android.content.Context
import android.graphics.Bitmap
import android.os.SystemClock
import com.posesathi.vision.android.MediaPipePoseVisionEngine
import com.posesathi.vision.android.VisionConfig
import com.posesathi.vision.core.VisionError
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** Turns the async engine into one-frame-at-a-time calls for tests and benchmarks. */
class EngineSession(context: Context, config: VisionConfig) : AutoCloseable {
    private val replies = LinkedBlockingQueue<Any>()
    /** Set when the engine fell back from GPU to CPU; kept out of the per-frame replies. */
    @Volatile var warning: VisionError? = null
    val engine = MediaPipePoseVisionEngine(context, config) {
        if (it.message.startsWith("GPU delegate failed")) warning = it else replies.put(it)
    }
    private var timestamp = 0L

    init { engine.start { replies.put(it) } }

    /** Result or error for this frame, with wall-clock time in ms. */
    fun run(bitmap: Bitmap): Triple<PoseFrameResult?, VisionError?, Double> {
        val start = System.nanoTime()
        // VIDEO mode smooths using time, so send real clock values.
        timestamp = maxOf(timestamp + 1, SystemClock.uptimeMillis())
        engine.process(bitmap, timestamp)
        val reply = replies.poll(30, TimeUnit.SECONDS) ?: error("no reply from engine")
        val ms = (System.nanoTime() - start) / 1e6
        return Triple(reply as? PoseFrameResult, reply as? VisionError, ms)
    }

    /** First error not tied to a submitted frame, such as a failed initialization. */
    fun awaitError(): VisionError = replies.poll(30, TimeUnit.SECONDS) as? VisionError ?: error("no error from engine")

    override fun close() = engine.close()
}

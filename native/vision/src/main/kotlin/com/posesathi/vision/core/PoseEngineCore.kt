package com.posesathi.vision.core

import com.posesathi.vision.PoseFrameResult
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

data class EngineStats(
    val accepted: Long = 0,
    val replaced: Long = 0,
    val rejected: Long = 0,
    val detected: Long = 0,
    val noPose: Long = 0,
    val failed: Long = 0,
)

/**
 * Lifecycle and threading, independent of Android so it can be unit tested on the JVM.
 *
 * One worker thread, one pending-frame slot: a newer frame replaces an unprocessed older one.
 * After close() returns, no further result callbacks are delivered. Listeners run on the worker
 * thread while the callback lock is held, so they must return quickly and must not wait on a
 * thread that may be calling close().
 */
class PoseEngineCore<F>(
    private val backendFactory: () -> PoseBackend<F>,
    private val frameProblem: (F) -> String?,
    private val errorListener: (VisionError) -> Unit = {},
    private val executorFactory: () -> ExecutorService = {
        Executors.newSingleThreadExecutor { Thread(it, "pose-vision") }
    },
) {
    private class Frame<F>(val data: F, val timestampMs: Long)

    private class Session<F>(val executor: ExecutorService, val listener: (PoseFrameResult) -> Unit) {
        var backend: PoseBackend<F>? = null // worker thread only
        var pending: Frame<F>? = null // guarded by stateLock
        var draining = false // guarded by stateLock
        var lastTimestampMs: Long? = null // guarded by stateLock
        @Volatile var alive = true
    }

    private val stateLock = Any()
    private val callbackLock = ReentrantLock()
    private var session: Session<F>? = null
    private var counters = EngineStats()

    val stats: EngineStats get() = synchronized(stateLock) { counters }
    val isRunning: Boolean get() = synchronized(stateLock) { session != null }

    fun start(listener: (PoseFrameResult) -> Unit) {
        val duplicate = synchronized(stateLock) {
            if (session != null) {
                true
            } else {
                val s = Session<F>(executorFactory(), listener)
                session = s
                counters = EngineStats()
                s.executor.execute { initialize(s) }
                false
            }
        }
        if (duplicate) report(VisionError(VisionErrorCode.INTERNAL_ERROR, "start() ignored: already running"))
    }

    fun process(frame: F, timestampMs: Long) {
        val problem = frameProblem(frame)
        var error: VisionError? = null
        synchronized(stateLock) {
            val s = session
            val last = s?.lastTimestampMs
            if (s == null) {
                error = VisionError(VisionErrorCode.ENGINE_CLOSED, "engine is not running", timestampMs)
            } else if (problem != null) {
                error = VisionError(VisionErrorCode.INVALID_INPUT, problem, timestampMs)
            } else if (last != null && timestampMs <= last) {
                error = VisionError(VisionErrorCode.INVALID_INPUT, "stale timestamp (last accepted $last)", timestampMs)
            } else {
                s.lastTimestampMs = timestampMs
                if (s.pending != null) counters = counters.copy(replaced = counters.replaced + 1)
                counters = counters.copy(accepted = counters.accepted + 1)
                s.pending = Frame(frame, timestampMs)
                if (!s.draining) {
                    s.draining = true
                    s.executor.execute { drain(s) }
                }
            }
            if (error != null) counters = counters.copy(rejected = counters.rejected + 1)
        }
        error?.let { report(it) }
    }

    /** Idempotent and non-blocking with respect to inference; native resources are freed on the worker. */
    fun close() {
        val s = synchronized(stateLock) {
            val current = session ?: return
            session = null
            current.alive = false
            current.pending = null
            current
        }
        // Wait for a callback already in flight (reentrant if close() is called from it).
        callbackLock.withLock { }
        s.executor.execute { release(s) }
        s.executor.shutdown()
    }

    private fun initialize(s: Session<F>) {
        if (!s.alive) return
        try {
            s.backend = backendFactory()
        } catch (t: Throwable) {
            val code = when (t) {
                is ModelUnavailableException -> VisionErrorCode.MODEL_UNAVAILABLE
                is OutOfMemoryError -> VisionErrorCode.RESOURCE_UNAVAILABLE
                else -> VisionErrorCode.MODEL_INIT_FAILED
            }
            // Drop the dead session so that start() can be retried.
            synchronized(stateLock) {
                if (session === s) session = null
                s.alive = false
                s.pending = null
            }
            s.executor.shutdown()
            report(VisionError(code, t.message ?: t.javaClass.simpleName, cause = t))
        }
    }

    private fun drain(s: Session<F>) {
        while (true) {
            val frame = synchronized(stateLock) {
                val next = if (s.alive) s.pending else null
                s.pending = null
                if (next == null) s.draining = false
                next
            } ?: return
            infer(s, frame)
        }
    }

    private fun infer(s: Session<F>, frame: Frame<F>) {
        val backend = s.backend ?: return
        val landmarks = try {
            LandmarkMapper.map(backend.detect(frame.data, frame.timestampMs))
        } catch (t: Throwable) {
            val code = if (t is OutOfMemoryError) VisionErrorCode.RESOURCE_UNAVAILABLE else VisionErrorCode.INFERENCE_FAILED
            synchronized(stateLock) { counters = counters.copy(failed = counters.failed + 1) }
            if (s.alive) report(VisionError(code, t.message ?: t.javaClass.simpleName, frame.timestampMs, t))
            return
        }
        callbackLock.withLock {
            if (!s.alive) return
            synchronized(stateLock) {
                counters = if (landmarks.isEmpty()) counters.copy(noPose = counters.noPose + 1)
                else counters.copy(detected = counters.detected + 1)
            }
            try {
                s.listener(PoseFrameResult(landmarks, frame.timestampMs))
            } catch (t: Throwable) {
                report(VisionError(VisionErrorCode.INTERNAL_ERROR, "result listener threw", frame.timestampMs, t))
            }
        }
    }

    private fun release(s: Session<F>) {
        try {
            s.backend?.close()
        } catch (t: Throwable) {
            report(VisionError(VisionErrorCode.INTERNAL_ERROR, "backend close failed", cause = t))
        } finally {
            s.backend = null
        }
    }

    private fun report(error: VisionError) {
        // A faulty error listener must not kill the worker thread; there is nowhere else to report it.
        try {
            errorListener(error)
        } catch (t: Throwable) {
            System.err.println("PoseVision: error listener threw ${t.javaClass.name} while handling ${error.code}")
        }
    }
}

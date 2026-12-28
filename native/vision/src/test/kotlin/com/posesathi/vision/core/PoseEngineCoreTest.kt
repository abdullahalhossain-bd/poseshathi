package com.posesathi.vision.core

import com.posesathi.vision.PoseFrameResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

private fun pose(n: Int = 33, visibility: Float? = 0.9f) = List(n) { RawLandmark(0.5f, 0.4f, -0.1f, visibility) }

private class FakeBackend(var answer: (Long) -> List<RawLandmark> = { pose() }) : PoseBackend<String> {
    @Volatile var closed = 0
    override fun detect(frame: String, timestampMs: Long) = answer(timestampMs)
    override fun close() { closed++ }
}

private class Rig(val backend: FakeBackend = FakeBackend(), factory: (() -> PoseBackend<String>)? = null) {
    val results = mutableListOf<PoseFrameResult>()
    val errors = mutableListOf<VisionError>()
    private val executors = mutableListOf<ExecutorService>()
    var created = 0
    val core = PoseEngineCore<String>(
        { created++; factory?.invoke() ?: backend },
        { if (it.isEmpty()) "empty frame" else null },
        { synchronized(errors) { errors += it } },
        { Executors.newSingleThreadExecutor().also { executors += it } },
    )
    fun start() = core.start { synchronized(results) { results += it } }
    /** Waits until everything queued so far on the current worker has run. */
    fun idle() {
        val e = executors.last()
        if (!e.isShutdown) e.submit {}.get(2, TimeUnit.SECONDS) else assertTrue(e.awaitTermination(2, TimeUnit.SECONDS))
    }
    fun send(ts: Long, frame: String = "f") { core.process(frame, ts); idle() }
    fun codes() = synchronized(errors) { errors.map { it.code } }
}

class PoseEngineCoreTest {
    @Test fun successfulDetectionHas33LandmarksAndTimestamp() {
        val r = Rig(); r.start(); r.send(1234)
        assertEquals(1234L, r.results.single().timestampMs)
        assertEquals(33, r.results.single().landmarks.size)
        assertEquals(1L, r.core.stats.detected)
        assertTrue(r.errors.isEmpty())
    }

    @Test fun noPersonGivesEmptyListNotError() {
        val r = Rig(FakeBackend { emptyList() }); r.start(); r.send(5)
        assertTrue(r.results.single().landmarks.isEmpty())
        assertEquals(1L, r.core.stats.noPose)
        assertTrue(r.errors.isEmpty())
    }

    @Test fun missingLandmarksRejectWholeFrame() {
        val r = Rig(FakeBackend { pose(20) }); r.start(); r.send(1)
        assertTrue(r.results.isEmpty())
        assertEquals(listOf(VisionErrorCode.INFERENCE_FAILED), r.codes())
    }

    @Test fun nonFiniteCoordinateRejectsFrame() {
        val bad = pose().toMutableList().also { it[7] = RawLandmark(Float.NaN, 0f, 0f, 1f) }
        val r = Rig(FakeBackend { bad }); r.start(); r.send(1)
        assertTrue(r.results.isEmpty())
        assertEquals(listOf(VisionErrorCode.INFERENCE_FAILED), r.codes())
    }

    @Test fun partialBodyKeepsPerPointVisibility() {
        val partial = pose().mapIndexed { i, p -> if (i >= 23) p.copy(y = 1.4f, visibility = 0.05f) else p }
        val r = Rig(FakeBackend { partial }); r.start(); r.send(1)
        val l = r.results.single().landmarks
        assertEquals(0.05f, l[27].visibility); assertEquals(1.4f, l[27].y); assertEquals(0.9f, l[11].visibility)
    }

    @Test fun visibilityIsAlwaysFiniteAndInRange() {
        val values = listOf(null, Float.NaN, -2f, 3f)
        val odd = pose().mapIndexed { i, p -> if (i < 4) p.copy(visibility = values[i]) else p }
        assertEquals(listOf(0f, 0f, 0f, 1f), LandmarkMapper.map(odd).take(4).map { it.visibility })
    }

    @Test fun invalidInputIsReported() {
        val r = Rig(); r.start(); r.send(1, "")
        assertTrue(r.results.isEmpty())
        assertEquals(listOf(VisionErrorCode.INVALID_INPUT), r.codes())
    }

    @Test fun staleTimestampIsRejected() {
        val r = Rig(); r.start(); r.send(10); r.send(10); r.send(9)
        assertEquals(1, r.results.size)
        assertEquals(2L, r.core.stats.rejected)
    }

    @Test fun newestFrameReplacesWaitingFrame() {
        val entered = CountDownLatch(1); val release = CountDownLatch(1)
        val r = Rig(FakeBackend { if (it == 1L) { entered.countDown(); release.await(2, TimeUnit.SECONDS) }; pose() })
        r.start(); r.core.process("f", 1); assertTrue(entered.await(2, TimeUnit.SECONDS))
        for (ts in 2L..50L) r.core.process("f", ts)
        release.countDown(); r.idle()
        assertEquals(listOf(1L, 50L), r.results.map { it.timestampMs })
        assertEquals(48L, r.core.stats.replaced)
    }

    @Test fun repeatedStartDoesNotReinitialize() {
        val r = Rig(); r.start(); r.start(); r.idle()
        assertEquals(1, r.created)
        assertEquals(listOf(VisionErrorCode.INTERNAL_ERROR), r.codes())
    }

    @Test fun closeReleasesOnceAndProcessAfterCloseReports() {
        val r = Rig(); r.start(); r.idle(); r.core.close(); r.core.close(); r.idle()
        assertEquals(1, r.backend.closed)
        r.core.process("f", 2)
        assertEquals(listOf(VisionErrorCode.ENGINE_CLOSED), r.codes())
        assertTrue(r.results.isEmpty())
    }

    @Test fun noCallbackAfterCloseDuringInference() {
        val entered = CountDownLatch(1); val release = CountDownLatch(1)
        val r = Rig(FakeBackend { entered.countDown(); release.await(2, TimeUnit.SECONDS); pose() })
        r.start(); r.core.process("f", 1); assertTrue(entered.await(2, TimeUnit.SECONDS))
        r.core.close(); release.countDown(); r.idle()
        assertTrue(r.results.isEmpty())
        assertEquals(1, r.backend.closed)
    }

    @Test fun closeFromInsideListenerDoesNotDeadlock() {
        val r = Rig(); val done = CountDownLatch(1)
        r.core.start { r.core.close(); done.countDown() }
        r.core.process("f", 1)
        assertTrue(done.await(2, TimeUnit.SECONDS)); r.idle()
        assertEquals(1, r.backend.closed)
    }

    @Test fun restartAfterCloseAcceptsOlderTimestamps() {
        val r = Rig(); r.start(); r.send(100); r.core.close(); r.idle()
        r.start(); r.send(1)
        assertEquals(listOf(100L, 1L), r.results.map { it.timestampMs })
    }

    @Test fun missingModelIsReportedAndStartCanRetry() {
        var fail = true
        val r = Rig(factory = { if (fail) throw ModelUnavailableException("no model") else FakeBackend() })
        r.start(); r.idle()
        assertEquals(listOf(VisionErrorCode.MODEL_UNAVAILABLE), r.codes())
        assertTrue(!r.core.isRunning)
        fail = false; r.start(); r.send(1)
        assertEquals(1, r.results.size)
    }

    @Test fun initFailureIsReported() {
        val r = Rig(factory = { throw UnsatisfiedLinkError("native") }); r.start(); r.idle()
        assertEquals(listOf(VisionErrorCode.MODEL_INIT_FAILED), r.codes())
    }

    @Test fun inferenceFailureDoesNotStopLaterFrames() {
        val r = Rig(FakeBackend { if (it == 1L) error("boom") else pose() }); r.start(); r.send(1); r.send(2)
        assertEquals(listOf(2L), r.results.map { it.timestampMs })
        assertEquals(1L, r.core.stats.failed)
    }

    @Test fun throwingListenersDoNotKillWorker() {
        var calls = 0
        val e = Executors.newSingleThreadExecutor()
        val core = PoseEngineCore<String>({ FakeBackend() }, { null }, { error("bad error listener") }, { e })
        core.start { calls++; error("bad listener") }
        core.process("f", 1); e.submit {}.get(2, TimeUnit.SECONDS)
        core.process("f", 2); e.submit {}.get(2, TimeUnit.SECONDS)
        assertEquals(2, calls)
    }

    @Test fun percentilesAndEmptySamples() {
        val s = Stats.summarize((1..100).map { it.toDouble() })!!
        assertEquals(50.0, s.medianMs, 0.0); assertEquals(95.0, s.p95Ms, 0.0)
        assertNull(Stats.summarize(emptyList()))
    }

    @Test fun jsonEscapesNamesAndListsAllPoints() {
        val result = PoseFrameResult(LandmarkMapper.map(pose()), 7)
        val json = ResultJson.encode("a\"b.jpg", result, 4.5, 640, 480)
        assertTrue(json.contains("a\\\"b.jpg"))
        assertEquals(33, Regex("\"index\":").findAll(json).count())
    }
}

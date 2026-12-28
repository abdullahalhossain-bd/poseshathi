package com.posesathi.camera

import com.posesathi.camera.core.*
import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.cancellation.CancellationException
import kotlin.coroutines.startCoroutine
import org.junit.Assert.*
import org.junit.Test

private fun <T> await(block: suspend () -> T): T {
    var out: Result<T>? = null
    block.startCoroutine(Continuation(EmptyCoroutineContext) { out = it })
    return out!!.getOrThrow()
}

class CoreTest {
    @Test fun orientationBoundaries() {
        val cases = mapOf(0 to 0, 44 to 0, 45 to 3, 134 to 3, 135 to 2, 224 to 2, 225 to 1, 314 to 1, 315 to 0, 359 to 0)
        cases.forEach { (deg, rot) -> assertEquals("at $deg", rot, surfaceRotationFor(deg)) }
        assertNull(surfaceRotationFor(-1))
    }

    @Test fun exposureClampsAndHandlesUnsupported() {
        assertEquals(4, clampExposure(9, -4, 4))
        assertEquals(-4, clampExposure(-9, -4, 4))
        assertEquals(-2, clampExposure(-2, -4, 4))
        assertNull(clampExposure(1, 0, 0))
    }

    @Test fun burstIsSequential() {
        val order = mutableListOf<Int>()
        assertEquals(listOf(0, 1, 2), await { runBurst(3) { order += it; it } })
        assertEquals(listOf(0, 1, 2), order)
    }

    @Test fun burstRejectsBadCount() {
        for (n in listOf(-1, 0, MAX_BURST + 1)) {
            assertThrows(IllegalArgumentException::class.java) { await { runBurst(n) { it } } }
        }
    }

    @Test fun partialFailureKeepsSavedShotsAndStops() {
        var calls = 0
        val e = assertThrows(BurstCaptureException::class.java) {
            await { runBurst(3) { calls++; if (it == 1) error("disk full"); "shot$it" } }
        }
        assertEquals(listOf<Any>("shot0"), e.captured)
        assertEquals(3, e.requested)
        assertEquals(2, calls)
    }

    @Test fun cancellationIsNotWrapped() {
        assertThrows(CancellationException::class.java) {
            await { runBurst<Int>(2) { throw CancellationException("stop") } }
        }
    }

    @Test fun statsMeasureSteadyStream() {
        val s = FrameStats()
        repeat(31) { s.record(it * 33_000_000L, 5_000_000) }
        val r = s.report()
        assertEquals(30.3, r.fps, 0.1)
        assertEquals(0, r.estimatedDropped)
        assertEquals(0, r.irregularIntervals)
        assertEquals(5.0, r.conversionP95Ms, 0.001)
    }

    @Test fun statsDetectGap() {
        val s = FrameStats()
        listOf(0L, 33, 66, 165, 198).forEach { s.record(it * 1_000_000, 1) }
        val r = s.report()
        assertEquals(2, r.estimatedDropped)
        assertEquals(1, r.irregularIntervals)
    }

    @Test fun statsUseNominalPeriodWhenEveryFrameIsSlow() {
        val s = FrameStats(sensorPeriodNs = 33_000_000)
        repeat(4) { s.record(it * 66_000_000L, 1) }
        assertEquals(3, s.report().estimatedDropped)
    }

    @Test fun statsWindowIsBoundedAndResets() {
        val s = FrameStats(window = 10)
        repeat(100) { s.record(it.toLong(), 1) }
        assertEquals(10, s.report().frames)
        s.reset()
        assertEquals(0, s.report().frames)
        assertEquals(0.0, s.report().fps, 0.0)
    }
}

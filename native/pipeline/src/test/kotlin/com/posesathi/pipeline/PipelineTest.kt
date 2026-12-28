package com.posesathi.pipeline

import com.posesathi.vision.Landmark
import com.posesathi.vision.PoseFrameResult
import org.junit.Assert.*
import org.junit.Test

/** A person standing in the catalog's first pose, on a square frame. */
private fun standing(visibility: Float = 0.9f): List<Landmark> {
    val p = Array(33) { floatArrayOf(0.5f, 0.15f) }
    fun put(i: Int, x: Float, y: Float) { p[i][0] = x; p[i][1] = y }
    put(11, 0.60f, 0.30f); put(12, 0.40f, 0.30f); put(23, 0.56f, 0.55f); put(24, 0.44f, 0.55f)
    for (l in PoseCatalog.standing.limbs) {
        val a = Math.toRadians(l.targetDeg.toDouble())
        put(l.to, p[l.from][0] + 0.12f * Math.cos(a).toFloat(), p[l.from][1] + 0.12f * Math.sin(a).toFloat())
    }
    return p.map { Landmark(it[0], it[1], 0f, visibility) }
}

class PipelineTest {
    private val pipeline = PosePipeline(PoseCatalog.standing)
    private var now = 0L
    private fun frame(): Update { now += 100; return pipeline.onResult(PoseFrameResult(standing(), now), 480, 480) }

    @Test fun matchingPoseRequestsOneCaptureAndEmitsUiJson() {
        val updates = (1..20).map { frame() }
        assertEquals(1, updates.count { it.startCapture })
        assertTrue(updates.first().json.contains("\"state\":\"holding\""))
        assertTrue(updates.first().json.endsWith("\"frameAspect\":1.0}"))
    }

    @Test fun manualShutterWorksOnlyWhileCoaching() {
        assertTrue(pipeline.manualCapture())
        assertFalse(pipeline.manualCapture())
        assertFalse(frame().startCapture)
        pipeline.restart()
        assertTrue(pipeline.manualCapture())
    }

    @Test fun finishedBurstWaitsInReviewUntilRestart() {
        pipeline.manualCapture(); pipeline.burstDone()
        assertTrue(frame().json.contains("\"capturing\""))
        pipeline.restart()
        assertTrue(frame().json.contains("\"holding\""))
    }

    @Test fun darkFrameIsMeasured() {
        val c = measureLight(100, 100, { _, _ -> 0xFF101010.toInt() }, standing())
        assertEquals(16f, c.faceLuma!!, 1f); assertEquals(16f, c.backgroundLuma!!, 1f)
    }

    @Test fun backlightIsSeenAroundTheNose() {
        val c = measureLight(100, 100, { x, y -> if (x in 40..60 && y in 5..25) 0xFF202020.toInt() else -1 }, standing())
        assertTrue(c.backgroundLuma!! - c.faceLuma!! > 100f)
    }

    @Test fun noFaceMeansNoFaceLight() {
        assertNull(measureLight(10, 10, { _, _ -> -1 }, emptyList()).faceLuma)
    }

    /** Only the three landmarks scanBackground actually reads: nose and both ears. */
    private fun headOnly(noseY: Float = 0.3f): List<Landmark> {
        val p = MutableList(33) { Landmark(0f, 0f, 0f, 0f) }
        p[0] = Landmark(0.5f, noseY, 0f, 0.9f)
        p[7] = Landmark(0.42f, noseY, 0f, 0.9f)
        p[8] = Landmark(0.58f, noseY, 0f, 0.9f)
        return p
    }

    @Test fun flatBackgroundHasLowClutterAndNoHeadMerge() {
        val scan = scanBackground(100, 100, { _, _ -> 0xFF808080.toInt() }, headOnly())
        assertEquals(0f, scan.clutter!!, 0.01f)
        assertFalse(scan.headMerge)
    }

    @Test fun busyBackgroundHasMoreClutterThanFlat() {
        // Period-3 blocks: deliberately NOT a multiple of the function's own sampling step
        // (2 here), so the two samples it compares don't always land on the same block and
        // cancel out. A plain checkerboard at exactly the sampling step would do that and
        // under-report clutter — this pattern is chosen to avoid that trap, not to mimic a
        // real photo.
        val busy = scanBackground(100, 100, { x, y -> if ((x / 3 + y / 3) % 2 == 0) 0xFF000000.toInt() else 0xFFFFFFFF.toInt() }, headOnly())
        val flat = scanBackground(100, 100, { _, _ -> 0xFF808080.toInt() }, headOnly())
        assertTrue(busy.clutter!! > flat.clutter!! + 10f)
    }

    @Test fun verticalEdgeAboveHeadIsHeadMerge() {
        // A vertical boundary at x = 50 (dark on the left, bright on the right), same at every
        // height — the pole-behind-the-head case — with the head centred on that same column.
        val scan = scanBackground(100, 100, { x, _ -> if (x < 50) 0xFF000000.toInt() else 0xFFFFFFFF.toInt() }, headOnly(noseY = 0.6f))
        assertTrue(scan.headMerge)
    }

    @Test fun noEdgeAboveHeadIsNotHeadMerge() {
        val scan = scanBackground(100, 100, { _, _ -> 0xFF808080.toInt() }, headOnly(noseY = 0.6f))
        assertFalse(scan.headMerge)
    }

    @Test fun scanBackgroundNeedsNoseAndAnEar() {
        assertNull(scanBackground(100, 100, { _, _ -> 0 }, emptyList()).clutter)
        val noEars = MutableList(33) { Landmark(0f, 0f, 0f, 0f) }.also { it[0] = Landmark(0.5f, 0.3f, 0f, 0.9f) }
        assertNull(scanBackground(100, 100, { _, _ -> 0 }, noEars).clutter)
    }

    @Test fun edgesScoreSharperThanFlat() {
        val flat = IntArray(64) { 128 }
        val edges = IntArray(64) { if ((it % 8 + it / 8) % 2 == 0) 0 else 255 }
        assertEquals(0.0, sharpness(flat, 8, 8), 0.0)
        assertTrue(sharpness(edges, 8, 8) > 1000)
        assertEquals(0.0, sharpness(IntArray(4), 2, 2), 0.0)
    }

    @org.junit.Test fun catalogHasTwentyPosesWithEightLimbs() {
        for (id in 1..20) org.junit.Assert.assertEquals(8, PoseCatalog.byId(id).limbs.size)
        org.junit.Assert.assertEquals("standing", PoseCatalog.byId(0).id)
        // Pose 6 has both arms hanging down, so the left upper arm points downwards.
        org.junit.Assert.assertTrue(PoseCatalog.byId(6).limbs.first { it.name == "left_upper_arm" }.targetDeg in 60f..90f)
    }

    @org.junit.Test fun strictnessMovesThresholds() {
        org.junit.Assert.assertEquals(85f, coachConfig(0.5f).enterScore, 0.01f)
        org.junit.Assert.assertEquals(75f, coachConfig(0.5f).exitScore, 0.01f)
        org.junit.Assert.assertEquals(92f, coachConfig(3f).enterScore, 0.01f)
        org.junit.Assert.assertEquals(78f, coachConfig(0f).enterScore, 0.01f)
    }

    @org.junit.Test fun encouragementDependsOnScore() {
        org.junit.Assert.assertEquals("x", encourage("x", null))
        org.junit.Assert.assertEquals("x", encourage("x", 30f))
        org.junit.Assert.assertTrue(encourage("x", 80f).startsWith("প্রায়"))
    }

    @org.junit.Test fun customPoseNeedsFourKnownLimbs() {
        val rows = listOf(listOf<Number>(11, 13, 90), listOf<Number>(12, 14, 90), listOf<Number>(23, 25, 90), listOf<Number>(24, 26, 90))
        org.junit.Assert.assertEquals(4, PoseCatalog.custom(rows)!!.limbs.size)
        org.junit.Assert.assertNull(PoseCatalog.custom(rows.drop(1)))
        org.junit.Assert.assertNull(PoseCatalog.custom(listOf(listOf<Number>(1, 2, 3))))
    }
}

package com.posesathi.pipeline

import com.posesathi.coach.CoachSession
import com.posesathi.coach.AnglePoseMatcher
import com.posesathi.coach.Stillness
import com.posesathi.vision.Landmark
import com.posesathi.vision.PoseFrameResult
import org.junit.Assert.*
import org.junit.Test

class PhotoScoreTest {
    private val clean = BackgroundReport(10f, false, false)

    @Test fun smilingOpenEyesBeatsClosedEyes() {
        val v = judgePhotos(listOf(
            PhotoFacts(100.0, true, 0f, 120f, 120f, clean),
            PhotoFacts(90.0, false, 0.8f, 120f, 120f, clean)))
        assertTrue(v[1].score > v[0].score)
        assertTrue("চোখ বন্ধ" in v[0].bad)
        assertTrue("সুন্দর হাসি" in v[1].good)
    }

    @Test fun unmeasuredThingsAreNotReported() {
        val v = judgePhotos(listOf(PhotoFacts(1.0, null, null, null, null, null))).single()
        assertTrue(v.good.isEmpty() && v.bad.isEmpty())
    }

    private fun body(x: Float) = List(33) { Landmark(x, 0.3f, 0f, 1f) }

    @Test fun stillnessNeedsTimeWithoutMoving() {
        val s = Stillness()
        for (t in 0..1400 step 100) assertFalse(s.onFrame(body(0.5f), t.toLong()))
        assertTrue(s.onFrame(body(0.5f), 1500))
        assertFalse(s.onFrame(body(0.7f), 1600))
        assertFalse(s.onFrame(emptyList(), 1700))
    }

    private fun run(auto: Boolean): Int {
        val session = CoachSession(AnglePoseMatcher { 0.75f }, PoseCatalog.standing, guideOnly = true, autoMoment = auto)
        val frame = List(33) { Landmark(0.5f, 0.2f, 0f, if (it in listOf(0, 11, 12)) 1f else 0f) }
        return (0..3000 step 100).count { session.onFrame(PoseFrameResult(frame, it.toLong())).startCapture }
    }

    @Test fun guideOnlyCapturesOnceOnlyWhenAutoIsOn() {
        assertEquals(1, run(true))
        assertEquals(0, run(false))
    }
}

package com.posesathi.coach

import com.posesathi.vision.PoseFrameResult
import org.junit.Assert.*
import org.junit.Test

class SessionTest {
    private val session = CoachSession(AnglePoseMatcher { 1f }, STRAIGHT)
    private var now = 0L
    private fun good(c: FrameConditions = FrameConditions()): CoachOutput {
        now += 100
        return session.onFrame(PoseFrameResult(body(), now), c)
    }

    @Test fun captureIsRequestedExactlyOnce() {
        val outputs = (1..20).map { good() }
        assertEquals(1, outputs.count { it.startCapture })
        assertEquals(SessionPhase.CAPTURING, session.phase)
    }

    @Test fun passedQualityGoesToReviewAndStaysThere() {
        repeat(11) { good() }
        session.onBurstFinished(); assertEquals(SessionPhase.QUALITY_CHECK, session.phase)
        session.onQualityChecked(true)
        assertEquals(SessionPhase.REVIEW, good().phase)
    }

    @Test fun failedQualitySearchesAgain() {
        repeat(11) { good() }; session.onBurstFinished(); session.onQualityChecked(false)
        val out = good()
        assertEquals(SessionPhase.COACHING, out.phase); assertSame(CoachState.Holding, out.state)
    }

    @Test fun captureFailureReturnsToCoaching() {
        repeat(11) { good() }; session.onCaptureFailed()
        assertEquals(SessionPhase.COACHING, session.phase)
    }

    @Test fun outOfOrderCallbacksAreIgnored() {
        session.onBurstFinished(); session.onQualityChecked(true)
        assertEquals(SessionPhase.COACHING, session.phase)
    }

    @Test fun badLightBlocksCapture() {
        val dark = FrameConditions(faceLuma = 20f)
        val outputs = (1..20).map { good(dark) }
        assertTrue(outputs.none { it.startCapture })
        assertTrue(outputs.all { it.state is CoachState.Aligning })
    }

    @Test fun lightIsAdvisedBeforeTilt() {
        val coach = PhotoCoach()
        val light = coach.advise(FrameConditions(faceLuma = 20f), body())
        assertEquals(light, coach.advise(FrameConditions(faceLuma = 20f, tiltDeg = 30f), body()))
        assertNotEquals(light, coach.advise(FrameConditions(tiltDeg = 30f), body()))
    }

    @Test fun backlightAndSmallBodyAreAdvised() {
        val coach = PhotoCoach()
        assertNotNull(coach.advise(FrameConditions(faceLuma = 80f, backgroundLuma = 200f), body()))
        assertNotNull(coach.advise(FrameConditions(), body().map { it.copy(y = it.y * 0.3f) }))
        assertNull(coach.advise(FrameConditions(), body()))
    }

    @Test fun uiJsonMatchesFlutterContract() {
        val json = UiStateJson.encode(CoachOutput(CoachState.Aligning("a\"b"), SessionPhase.COACHING, 72.6f, false), body())
        assertTrue(json.startsWith("""{"state":"aligning","hintText":"a\"b","scorePercent":73,"overlayPoints":[["""))
        val idle = UiStateJson.encode(CoachOutput(CoachState.Searching, SessionPhase.COACHING, null, false), emptyList())
        assertEquals("""{"state":"searching","hintText":null,"scorePercent":null,"overlayPoints":[]}""", idle)
    }
}

class FramingTest {
    private val coach = PhotoCoach()

    @org.junit.Test fun cutFeetAreReportedOnlyWhenThePoseNeedsThem() {
        val cut = body().mapIndexed { i, l -> if (i == 27) l.copy(visibility = 0.1f) else l }
        org.junit.Assert.assertEquals(Hints.FEET_CUT, coach.advise(FrameConditions(), cut))
        org.junit.Assert.assertNull(coach.advise(FrameConditions(), cut, feet = emptyList()))
        org.junit.Assert.assertNull(coach.advise(FrameConditions(), cut, feet = listOf(28)))
    }

    @org.junit.Test fun subjectTooLowAsksToTiltDown() {
        val low = body().map { it.copy(y = it.y * 0.8f + 0.3f) }
        org.junit.Assert.assertEquals(Hints.TILT_DOWN, coach.advise(FrameConditions(), low))
    }

    @org.junit.Test fun offCentreTurnsThePhoneTheRightWayForEachCamera() {
        val right = body().map { it.copy(x = it.x + 0.25f) }
        org.junit.Assert.assertEquals(Hints.PAN_RIGHT, coach.advise(FrameConditions(), right))
        org.junit.Assert.assertEquals("ফোনটা একটু বামে ঘোরান", PhotoCoach(selfie = true).advise(FrameConditions(), right))
    }

    @org.junit.Test fun aHandPastTheEdgeIsReported() {
        val cut = body().mapIndexed { i, l -> if (i == 15) l.copy(x = 1.05f) else l }
        org.junit.Assert.assertEquals(Hints.HAND_CUT, coach.advise(FrameConditions(), cut))
    }

    @org.junit.Test fun checklistMarksEachItemOnItsOwn() {
        val good = FrameConditions(faceLuma = 120f, tiltDeg = 0f, backgroundClutter = 5f)
        org.junit.Assert.assertEquals(listOf(true, true, true, true), coach.checklist(good, body()))
        org.junit.Assert.assertEquals(listOf(true, false, true, false),
            coach.checklist(good.copy(tiltDeg = 30f, headMerge = true), body()))
        org.junit.Assert.assertEquals(listOf(null, null, false, null), coach.checklist(FrameConditions(), emptyList()))
    }

    @org.junit.Test fun tippedPhoneIsTurnedIntoAHeightHint() {
        fun at(down: Float) = FrameConditions(tiltDeg = 0f, pitchDownDeg = down)
        org.junit.Assert.assertNull(coach.advise(at(5f), body()))
        org.junit.Assert.assertEquals(Hints.LOWER_TO_WAIST, coach.advise(at(40f), body()))
        org.junit.Assert.assertEquals(Hints.RAISE_TO_WAIST, coach.advise(at(-35f), body()))
        org.junit.Assert.assertEquals(Hints.LOWER_TO_CHEST, coach.advise(at(40f), body(), feet = emptyList()))
        org.junit.Assert.assertEquals(Hints.SELFIE_HIGHER, PhotoCoach(selfie = true).advise(at(-20f), body()))
        org.junit.Assert.assertEquals(false, coach.checklist(at(40f), body())[1])
    }

    @org.junit.Test fun raisedChinIsNoticed() {
        fun face(noseY: Float) = body().mapIndexed { i, l ->
            when (i) { 0 -> l.copy(y = noseY); 7 -> l.copy(x = 0.56f, y = 0.15f); 8 -> l.copy(x = 0.44f, y = 0.15f); else -> l }
        }
        org.junit.Assert.assertNull(coach.advise(FrameConditions(), face(0.16f)))
        org.junit.Assert.assertEquals(Hints.CHIN_DOWN, coach.advise(FrameConditions(), face(0.11f)))
    }

    @org.junit.Test fun aPhotoFrameIsNotFaultedForCutFeet() {
        val cut = body().mapIndexed { i, l -> if (i == 27) l.copy(visibility = 0.1f) else l }
        org.junit.Assert.assertNull(coach.advise(FrameConditions(), cut, emptyList(), judgeFraming = false))
        org.junit.Assert.assertEquals(true, coach.checklist(FrameConditions(), cut, emptyList(), false)[2])
    }
}

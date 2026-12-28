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

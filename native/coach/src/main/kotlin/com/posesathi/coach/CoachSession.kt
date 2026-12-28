package com.posesathi.coach

import com.posesathi.vision.PoseFrameResult

enum class SessionPhase { COACHING, CAPTURING, QUALITY_CHECK, REVIEW }

/** [startCapture] is true on exactly one output per capture. */
data class CoachOutput(val state: CoachState, val phase: SessionPhase, val score: Float?, val startCapture: Boolean)

/**
 * The full loop around the contract's state machine, so CoachState needs no new subclasses.
 * Single threaded: post camera callbacks to the same thread that delivers frames.
 */
class CoachSession(
    private val matcher: PoseMatcher,
    private val target: PoseDefinition,
    private val machine: CoachStateMachine = CoachStateMachine(),
    private val photoCoach: PhotoCoach = PhotoCoach(),
) {
    var phase: SessionPhase = SessionPhase.COACHING
        private set

    fun onFrame(frame: PoseFrameResult, conditions: FrameConditions = FrameConditions()): CoachOutput {
        if (phase != SessionPhase.COACHING) return CoachOutput(CoachState.Capturing, phase, null, false)
        val advice = photoCoach.advise(conditions, frame.landmarks)
        if (advice != null) {
            return CoachOutput(machine.block(advice, frame.timestampMs), phase, null, false)
        }
        val match = matcher.score(frame.landmarks, target)
        val state = machine.onFrame(match, frame.timestampMs)
        val start = state === CoachState.Capturing
        if (start) phase = SessionPhase.CAPTURING
        return CoachOutput(state, phase, match.score, start)
    }

    /** Manual shutter. Returns false unless coaching. */
    fun manualCapture(): Boolean {
        if (phase != SessionPhase.COACHING) return false
        phase = SessionPhase.CAPTURING
        return true
    }

    fun onBurstFinished() {
        if (phase == SessionPhase.CAPTURING) phase = SessionPhase.QUALITY_CHECK
    }

    fun onCaptureFailed() {
        if (phase == SessionPhase.CAPTURING) restart()
    }

    fun onQualityChecked(passed: Boolean) {
        if (phase != SessionPhase.QUALITY_CHECK) return
        if (passed) phase = SessionPhase.REVIEW else restart()
    }

    /** Retake or save: back to coaching from any phase. */
    fun restart() {
        machine.reset()
        phase = SessionPhase.COACHING
    }
}

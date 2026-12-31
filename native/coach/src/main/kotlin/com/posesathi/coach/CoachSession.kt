package com.posesathi.coach

import com.posesathi.vision.PoseFrameResult

enum class SessionPhase { COACHING, CAPTURING, QUALITY_CHECK, REVIEW }

/** [startCapture] is true on exactly one output per capture. */
data class CoachOutput(
    val state: CoachState,
    val phase: SessionPhase,
    val score: Float?,
    val startCapture: Boolean,
    val checks: List<Boolean?> = emptyList(),
)

/**
 * The full loop around the contract's state machine, so CoachState needs no new subclasses.
 * Single threaded: post camera callbacks to the same thread that delivers frames.
 */
class CoachSession(
    private val matcher: PoseMatcher,
    private val target: PoseDefinition,
    private val machine: CoachStateMachine = CoachStateMachine(),
    private val photoCoach: PhotoCoach = PhotoCoach(),
    /** A photo frame with no pose to score: advice only, never an automatic capture. */
    private val guideOnly: Boolean = false,
    /** Lets a guide-only shot capture by itself once the person holds still. */
    private val autoMoment: Boolean = false,
    private val stillness: Stillness = Stillness(),
    private val governor: HintGovernor = HintGovernor(),
) {
    private val feet = target.limbs.map { it.to }.filter { it == 27 || it == 28 }

    var phase: SessionPhase = SessionPhase.COACHING
        private set

    fun onFrame(frame: PoseFrameResult, conditions: FrameConditions = FrameConditions()): CoachOutput {
        if (phase != SessionPhase.COACHING) return CoachOutput(CoachState.Capturing, phase, null, false)
        // The reference photo decides the framing of a guide-only shot, which may well be half-body.
        val needed = if (guideOnly) emptyList() else feet
        val advice = governor.choose(
            photoCoach.problems(conditions, frame.landmarks, needed, !guideOnly), frame.timestampMs)
        val checks = photoCoach.checklist(conditions, frame.landmarks, needed, !guideOnly)
        if (advice != null) {
            stillness.reset()
            return CoachOutput(machine.block(advice, frame.timestampMs), phase, null, false, checks)
        }
        if (guideOnly) {
            machine.reset()
            if (!autoMoment) return CoachOutput(CoachState.Searching, phase, null, false, checks)
            if (stillness.onFrame(frame.landmarks, frame.timestampMs)) {
                phase = SessionPhase.CAPTURING
                return CoachOutput(CoachState.Capturing, phase, null, true, checks)
            }
            val waiting = frame.landmarks.size == 33 &&
                frame.landmarks[0].visibility >= 0.5f &&
                frame.landmarks[11].visibility >= 0.5f &&
                frame.landmarks[12].visibility >= 0.5f
            return CoachOutput(if (waiting) CoachState.Holding else CoachState.Searching, phase, null, false, checks)
        }
        val match = matcher.score(frame.landmarks, target)
        val state = machine.onFrame(match, frame.timestampMs)
        val start = state === CoachState.Capturing
        if (start) phase = SessionPhase.CAPTURING
        return CoachOutput(state, phase, match.score, start, checks)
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
        stillness.reset()
        governor.restart()
        phase = SessionPhase.COACHING
    }
}

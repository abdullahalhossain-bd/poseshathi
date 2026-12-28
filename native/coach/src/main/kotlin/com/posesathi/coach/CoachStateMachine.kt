package com.posesathi.coach

data class CoachConfig(
    val enterScore: Float = 85f,
    val exitScore: Float = 75f,
    val holdMs: Long = 1000,
    val missGraceMs: Long = 300,
    val maxFrameGapMs: Long = 500,
    val minHintMs: Long = 2000,
)

/**
 * Searching = no usable score. Aligning = score seen, not yet there. Holding starts at enterScore
 * and survives down to exitScore (hysteresis). Capturing after holdMs, until reset().
 * Not thread safe: call from one thread. `now` must be a monotonic clock in ms.
 */
class CoachStateMachine(private val config: CoachConfig = CoachConfig()) {
    private var state: CoachState = CoachState.Searching
    private var holdSince = 0L
    private var lastFrame: Long? = null
    private var lastScored = 0L
    private var hintSince = 0L

    fun onFrame(result: MatchResult, now: Long): CoachState {
        if (state === CoachState.Capturing) return state
        val previousFrame = lastFrame
        lastFrame = now
        // Time without frames does not count as holding still.
        val gap = previousFrame != null && (now - previousFrame > config.maxFrameGapMs || now < previousFrame)
        val score = result.score

        if (score == null) {
            if (gap || now - lastScored > config.missGraceMs) state = CoachState.Searching
            return state // never captures on a frame without a score
        }
        lastScored = now

        state = if (state === CoachState.Holding && score >= config.exitScore) {
            if (gap) holdSince = now
            if (now - holdSince >= config.holdMs) CoachState.Capturing else CoachState.Holding
        } else if (score >= config.enterScore) {
            holdSince = now
            CoachState.Holding
        } else {
            aligning(Hints.forJoint(result.worstJoint), now)
        }
        return state
    }

    /** A light or framing problem: show its hint and cancel any hold. */
    fun block(hint: String, now: Long): CoachState {
        if (state === CoachState.Capturing) return state
        lastFrame = now
        lastScored = now
        state = aligning(hint, now)
        return state
    }

    fun reset() {
        state = CoachState.Searching
        lastFrame = null
        lastScored = 0L
    }

    /** Keeps the shown instruction for at least minHintMs. */
    private fun aligning(hint: String, now: Long): CoachState {
        val current = state
        if (current is CoachState.Aligning && (current.hint == hint || now - hintSince < config.minHintMs)) return current
        hintSince = now
        return CoachState.Aligning(hint)
    }
}

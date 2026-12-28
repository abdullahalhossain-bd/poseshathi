package com.posesathi.coach

import com.posesathi.coach.CoachState.*
import org.junit.Assert.*
import org.junit.Test

class StateMachineTest {
    private val m = CoachStateMachine()
    private var now = 0L
    private fun feed(score: Float?, joint: String? = "left_forearm", step: Long = 100): CoachState {
        now += step
        return m.onFrame(MatchResult(score, joint), now)
    }

    @Test fun noScoreStaysSearching() = assertSame(Searching, feed(null))

    @Test fun lowScoreAlignsWithHint() = assertTrue((feed(50f) as Aligning).hint.isNotBlank())

    @Test fun highScoreHoldsThenCapturesAfterOneSecond() {
        assertSame(Holding, feed(90f))
        repeat(9) { assertSame(Holding, feed(90f)) }
        assertSame(Capturing, feed(90f))
        assertSame(Capturing, feed(10f))
    }

    @Test fun flickerAround85DoesNotJump() {
        feed(86f)
        val states = (1..9).map { feed(if (it % 2 == 0) 86f else 84f) }
        assertTrue(states.all { it === Holding })
        assertSame(Capturing, feed(84f))
    }

    @Test fun eightyFourNeverStartsHolding() = repeat(20) { assertTrue(feed(84f) is Aligning) }

    @Test fun dropBelow75ReturnsToAligningAndRestartsTimer() {
        feed(90f); repeat(8) { feed(90f) }
        assertTrue(feed(74f) is Aligning)
        assertSame(Holding, feed(90f))
        assertSame(Holding, feed(90f, step = 400))
    }

    @Test fun briefMissKeepsHolding() {
        feed(90f)
        assertSame(Holding, feed(null)); assertSame(Holding, feed(90f))
    }

    @Test fun longMissReturnsToSearching() {
        feed(90f); repeat(3) { feed(null) }
        assertSame(Searching, feed(null))
    }

    @Test fun neverCapturesOnAMissedFrame() {
        feed(90f); repeat(9) { feed(90f) }
        assertSame(Holding, feed(null))
    }

    @Test fun gapInFramesRestartsHold() {
        feed(90f); feed(90f)
        assertSame(Holding, feed(90f, step = 5000))
    }

    @Test fun hintDoesNotFlipEveryFrame() {
        val first = feed(50f, "left_forearm")
        assertEquals(first, feed(50f, "right_thigh"))
        repeat(19) { feed(50f, "right_thigh") }
        assertNotEquals(first, feed(50f, "right_thigh"))
    }

    @Test fun blockShowsHintAndCancelsHold() {
        feed(90f)
        assertEquals(Aligning("x"), m.block("x", now + 50))
        assertSame(Holding, feed(90f))
    }

    @Test fun resetLeavesCapturing() {
        feed(90f); repeat(10) { feed(90f) }
        m.reset()
        assertSame(Searching, feed(null))
    }
}

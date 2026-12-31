package com.posesathi.coach

import org.junit.Assert.*
import org.junit.Test

class GovernorTest {
    @Test fun anIgnoredHintIsDroppedAndStaysDroppedAfterAPhoto() {
        val g = HintGovernor(patienceMs = 2000)
        val shown = (0..50).map { g.choose(listOf("a"), it * 100L) }
        assertEquals("a", shown.first())
        assertNull(shown.last())
        g.restart()
        assertNull(g.choose(listOf("a"), 9000))
        assertEquals("b", g.choose(listOf("a", "b"), 9100))
    }

    @Test fun aHintDoesNotFlicker() {
        val g = HintGovernor()
        g.choose(listOf("a"), 0)
        assertEquals("a", g.choose(emptyList(), 100))
        assertEquals("a", g.choose(listOf("a"), 200))
        assertNull(g.choose(emptyList(), 900))
    }
}

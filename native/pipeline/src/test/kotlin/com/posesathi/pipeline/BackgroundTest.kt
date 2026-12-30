package com.posesathi.pipeline

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BackgroundTest {
    private val size = 96
    /** A person standing in the lower middle. */
    private fun inside(x: Int, y: Int) = x in 32..63 && y >= 32
    private val mask = FloatArray(size * size) { if (inside(it % size, it / size)) 1f else 0f }
    private fun grey(v: Int) = (v shl 16) or (v shl 8) or v

    private fun report(background: (Int, Int) -> Int, shirt: Int = 20) =
        analyzeBackground(size, size, { x, y -> grey(if (inside(x, y)) shirt else background(x, y)) }, mask, size, size)!!

    @Test fun plainContrastingBackgroundHasNoProblem() {
        val r = report({ _, _ -> 200 })
        assertEquals(BackgroundReport(0f, false, false), r)
    }

    @Test fun darkShirtOnDarkWallBlendsIn() {
        assertTrue(report({ _, _ -> 30 }).blendsIn)
    }

    @Test fun poleAboveTheHeadIsFound() {
        assertTrue(report({ x, _ -> if (x in 46..49) 40 else 200 }).headMerge)
    }

    @Test fun busyBackgroundScoresHigh() {
        assertTrue(report({ x, y -> if ((x / 2 + y / 2) % 2 == 0) 80 else 200 }).clutter > 45f)
    }

    @Test fun noPersonGivesNoReport() {
        assertNull(analyzeBackground(size, size, { _, _ -> 0 }, FloatArray(size * size), size, size))
    }
}

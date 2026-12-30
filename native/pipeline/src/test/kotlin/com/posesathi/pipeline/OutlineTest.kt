package com.posesathi.pipeline

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OutlineTest {
    private val mask = FloatArray(100) { if (it % 10 in 3..6 && it / 10 >= 3) 1f else 0f }

    @Test fun onlyTheBorderOfThePersonIsDrawn() {
        val p = outlinePixels(mask, 10, 10, 10, 10)!!
        assertEquals(-1, p[3 * 10 + 4]) // top of the person
        assertEquals(-1, p[6 * 10 + 3]) // left side
        assertEquals(0, p[6 * 10 + 4]) // inside
        assertEquals(0, p[0]) // background
        assertEquals(0, p[9 * 10 + 4]) // picture edge is not an outline
    }

    @Test fun nobodyGivesNoOutline() = assertNull(outlinePixels(FloatArray(100), 10, 10, 10, 10))
}

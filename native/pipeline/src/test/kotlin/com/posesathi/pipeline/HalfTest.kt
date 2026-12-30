package com.posesathi.pipeline

import com.posesathi.coach.Hints
import com.posesathi.coach.PhotoCoach
import com.posesathi.coach.FrameConditions
import com.posesathi.vision.Landmark
import org.junit.Assert.*
import org.junit.Test

class HalfTest {
    @Test fun halfPoseKeepsOnlyArms() {
        val half = PoseCatalog.byId(3).upperBody()
        assertEquals(4, half.limbs.size)
        assertTrue(half.limbs.all { it.to <= 16 })
    }

    @Test fun feetInAHalfShotAsksToComeCloser() {
        val body = List(33) { Landmark(0.5f, if (it >= 27) 0.9f else if (it == 0) 0.2f else 0.5f, 0f, 1f) }
        val hint = PhotoCoach(halfBody = true).advise(FrameConditions(), body, emptyList())
        assertEquals(Hints.HALF_CLOSER.substringAfter(": "), hint!!.substringAfter(": "))
        assertNotEquals(hint, PhotoCoach().advise(FrameConditions(), body, emptyList()))
    }
}

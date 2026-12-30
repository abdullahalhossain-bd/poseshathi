package com.posesathi.pipeline

import com.posesathi.vision.Landmark
import com.posesathi.vision.PoseFrameResult
import org.junit.Assert.assertTrue
import org.junit.Test

class PhantomTest {
    private fun json(visibility: Float) = PosePipeline(PoseCatalog.standing)
        .onResult(PoseFrameResult(List(33) { Landmark(0.5f, 0.5f, 0f, visibility) }, 1L), 3, 4).json

    @Test fun guessedPointsAreNotSentWhenNobodyIsSeen() {
        assertTrue(json(0.1f).contains("\"overlayPoints\":[]"))
        assertTrue(!json(0.9f).contains("\"overlayPoints\":[]"))
    }
}

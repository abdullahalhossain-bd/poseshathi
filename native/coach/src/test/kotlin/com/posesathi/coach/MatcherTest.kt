package com.posesathi.coach

import org.junit.Assert.*
import org.junit.Test

class MatcherTest {
    private val matcher = AnglePoseMatcher { 1f }

    @Test fun exactPoseScores100() = assertEquals(100f, matcher.score(body(), STRAIGHT).score!!, 0.01f)

    @Test fun oneLimbOffBy45IsAveragedAndNamed() {
        val r = matcher.score(body(mapOf("left_forearm" to 45f)), STRAIGHT)
        assertEquals(100f * (1 - 45f / 8 / 90), r.score!!, 0.05f)
        assertEquals("left_forearm", r.worstJoint)
    }

    @Test fun hugeErrorClampsToZero() =
        assertEquals(0f, matcher.score(body(SEGMENTS.associate { it.first to 270f }), STRAIGHT).score!!, 0f)

    @Test fun angleWrapsAround() {
        val target = PoseDefinition("t", listOf(Limb("left_upper_arm", 11, 13, -175f)))
        val r = matcher.score(body(mapOf("left_upper_arm" to 175f)), target)
        assertEquals(100f * (1 - 10f / 90), r.score!!, 0.05f)
    }

    @Test fun portraitFrameUsesAspectRatio() {
        val tall = 9f / 16f
        val points = body(mapOf("left_forearm" to 45f), aspect = tall)
        val target = PoseDefinition("t", listOf(Limb("left_forearm", 13, 15, 45f)))
        assertEquals(100f, AnglePoseMatcher { tall }.score(points, target).score!!, 0.05f)
    }

    @Test fun tooManyHiddenLimbsGivesNoScore() {
        val hidden = body().mapIndexed { i, l -> if (i >= 25) l.copy(visibility = 0.1f) else l }
        assertNull(matcher.score(hidden, STRAIGHT).score)
    }

    @Test fun missingOrShortLandmarksGiveNoScore() {
        assertEquals(MatchResult(null, null), matcher.score(emptyList(), STRAIGHT))
        assertNull(matcher.score(body().take(20), STRAIGHT).score)
    }

    @Test fun unknownImageSizeGivesNoScore() = assertNull(AnglePoseMatcher { 0f }.score(body(), STRAIGHT).score)

    @Test fun mirroredPoseSwapsSides() {
        val target = PoseDefinition("t", listOf(Limb("left_upper_arm", 11, 13, 30f))).mirrored()
        assertEquals(Limb("right_upper_arm", 12, 14, 150f), target.limbs.single())
    }

    @Test fun poseExtractedFromPhotoMatchesItself() {
        val points = body(mapOf("left_upper_arm" to 20f, "right_shin" to 110f))
        val target = PoseDefinition.fromLandmarks("mine", points, 1f)!!
        assertEquals(8, target.limbs.size)
        assertEquals(100f, matcher.score(points, target).score!!, 0.05f)
    }

    @Test fun photoWithoutVisibleBodyGivesNoPose() =
        assertNull(PoseDefinition.fromLandmarks("x", body(visibility = 0.1f), 1f))
}

package com.posesathi.coach

import com.posesathi.vision.Landmark

interface PoseMatcher {
    fun score(landmarks: List<Landmark>, target: PoseDefinition): MatchResult
}

data class MatchResult(val score: Float?, val worstJoint: String?)

sealed class CoachState {
    object Searching : CoachState()
    data class Aligning(val hint: String) : CoachState()
    object Holding : CoachState()
    object Capturing : CoachState()
}

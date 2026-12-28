package com.posesathi.vision

/** One MediaPipe landmark. x/y are normalized to the input image and may fall outside 0..1. */
data class Landmark(val x: Float, val y: Float, val z: Float, val visibility: Float)

/** [landmarks] holds exactly 33 entries, or is empty when no person was detected. */
data class PoseFrameResult(val landmarks: List<Landmark>, val timestampMs: Long)

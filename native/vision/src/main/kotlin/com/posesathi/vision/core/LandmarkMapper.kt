package com.posesathi.vision.core

import com.posesathi.vision.Landmark

object LandmarkMapper {
    const val LANDMARK_COUNT = 33

    /**
     * Empty input stays empty. Anything other than 33 finite points is rejected as a whole,
     * so callers never see partial or invented coordinates.
     */
    fun map(raw: List<RawLandmark>): List<Landmark> {
        if (raw.isEmpty()) return emptyList()
        require(raw.size == LANDMARK_COUNT) { "expected $LANDMARK_COUNT landmarks, got ${raw.size}" }
        return raw.mapIndexed { i, p ->
            require(p.x.isFinite() && p.y.isFinite() && p.z.isFinite()) { "non-finite coordinate at $i" }
            val v = p.visibility?.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f
            Landmark(p.x, p.y, p.z, v)
        }
    }
}

package com.posesathi.coach

import com.posesathi.vision.Landmark
import kotlin.math.atan2

/** Direction of the segment from landmark [from] to [to], in degrees, image coordinates (y down). */
data class Limb(val name: String, val from: Int, val to: Int, val targetDeg: Float, val weight: Float = 1f)

data class PoseDefinition(val id: String, val limbs: List<Limb>) {
    init {
        require(limbs.isNotEmpty()) { "pose '$id' has no limbs" }
        require(limbs.all { it.from in 0..32 && it.to in 0..32 && it.targetDeg.isFinite() && it.weight > 0f }) {
            "pose '$id' has an invalid limb"
        }
    }

    /** Restricts matching to visible arm segments for waist-up framing. */
    fun upperBody(): PoseDefinition {
        val arms = limbs.filter { it.from in 11..16 && it.to in 11..16 }
        return if (arms.isEmpty()) this else copy(limbs = arms)
    }

    /** Left/right flipped version of the pose. */
    fun mirrored(): PoseDefinition = copy(limbs = limbs.map {
        var deg = 180f - it.targetDeg
        if (deg > 180f) deg -= 360f
        Limb(swapName(it.name), swapIndex(it.from), swapIndex(it.to), deg, it.weight)
    })

    companion object {
        private val STANDARD = listOf(
            Triple("left_upper_arm", 11, 13), Triple("right_upper_arm", 12, 14),
            Triple("left_forearm", 13, 15), Triple("right_forearm", 14, 16),
            Triple("left_thigh", 23, 25), Triple("right_thigh", 24, 26),
            Triple("left_shin", 25, 27), Triple("right_shin", 26, 28),
        )
        private const val MIN_LIMBS = 4

        /** Body landmarks 11..32 come in left (odd) / right (even) pairs. */
        private fun swapIndex(i: Int) = if (i < 11) i else if (i % 2 == 1) i + 1 else i - 1

        private fun swapName(name: String) = when {
            name.startsWith("left_") -> "right_" + name.removePrefix("left_")
            name.startsWith("right_") -> "left_" + name.removePrefix("right_")
            else -> name
        }

        /** Builds a private pose from a photo's landmarks; null if too little of the body is visible. */
        fun fromLandmarks(id: String, landmarks: List<Landmark>, aspect: Float): PoseDefinition? {
            if (landmarks.size != 33 || !(aspect > 0f)) return null
            val limbs = STANDARD.mapNotNull { (name, from, to) ->
                segmentDeg(landmarks[from], landmarks[to], aspect)?.let { Limb(name, from, to, it) }
            }
            return if (limbs.size < MIN_LIMBS) null else PoseDefinition(id, limbs)
        }
    }
}

internal const val MIN_VISIBILITY = 0.5f

/** Angle in pixel-proportional space, or null when either end is not visible. */
internal fun segmentDeg(a: Landmark, b: Landmark, aspect: Float): Float? {
    if (a.visibility < MIN_VISIBILITY || b.visibility < MIN_VISIBILITY) return null
    return Math.toDegrees(atan2((b.y - a.y).toDouble(), ((b.x - a.x) * aspect).toDouble())).toFloat()
}

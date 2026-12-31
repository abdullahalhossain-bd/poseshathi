package com.posesathi.coach

import com.posesathi.vision.Landmark
import kotlin.math.atan2

/** Direction of the segment from landmark [from] to [to], in degrees, image coordinates (y down). */
data class Limb(val name: String, val from: Int, val to: Int, val targetDeg: Float, val weight: Float = 1f)

/** Optional upper-body geometry for head-down, hand-on-hair, and hand-on-face poses. */
data class HeadArmMeta(
    val headPitchRatio: Float? = null,
    val leftWristToHead: Float? = null,
    val rightWristToHead: Float? = null,
) {
    fun mirrored() = copy(leftWristToHead = rightWristToHead, rightWristToHead = leftWristToHead)

    companion object {
        fun fromLandmarks(landmarks: List<Landmark>, aspect: Float): HeadArmMeta? {
            if (landmarks.size != 33 || !(aspect > 0f)) return null
            val ls = landmarks[11]; val rs = landmarks[12]
            if (ls.visibility < MIN_VISIBILITY || rs.visibility < MIN_VISIBILITY) return null
            val shoulderW = kotlin.math.hypot(((ls.x - rs.x) * aspect).toDouble(), (ls.y - rs.y).toDouble()).toFloat()
            if (shoulderW < 0.05f) return null
            val sMidX = (ls.x + rs.x) / 2f
            val sMidY = (ls.y + rs.y) / 2f

            // Estimate head center using visible nose/ears, or slightly above shoulder midpoint when face is hidden.
            val headPts = listOf(landmarks[0], landmarks[7], landmarks[8]).filter { it.visibility >= MIN_VISIBILITY }
            val headX = if (headPts.isNotEmpty()) headPts.map { it.x }.average().toFloat() else sMidX
            val headY = if (headPts.isNotEmpty()) headPts.map { it.y }.average().toFloat() else (sMidY - shoulderW * 0.45f)

            val pitchRatio = if (landmarks[0].visibility >= MIN_VISIBILITY) {
                (landmarks[0].y - sMidY) / shoulderW
            } else null

            fun distToHead(i: Int): Float? {
                val p = landmarks[i]
                if (p.visibility < MIN_VISIBILITY) return null
                return kotlin.math.hypot(((p.x - headX) * aspect).toDouble(), (p.y - headY).toDouble()).toFloat() / shoulderW
            }

            val lw = distToHead(15)
            val rw = distToHead(16)
            return if (pitchRatio == null && lw == null && rw == null) null else HeadArmMeta(pitchRatio, lw, rw)
        }
    }
}

data class PoseDefinition(val id: String, val limbs: List<Limb>, val headArm: HeadArmMeta? = null) {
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
    }, headArm = headArm?.mirrored())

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
            return if (limbs.size < MIN_LIMBS) null else PoseDefinition(id, limbs, HeadArmMeta.fromLandmarks(landmarks, aspect))
        }
    }
}

internal const val MIN_VISIBILITY = 0.5f

/** Angle in pixel-proportional space, or null when either end is not visible. */
internal fun segmentDeg(a: Landmark, b: Landmark, aspect: Float): Float? {
    if (a.visibility < MIN_VISIBILITY || b.visibility < MIN_VISIBILITY) return null
    return Math.toDegrees(atan2((b.y - a.y).toDouble(), ((b.x - a.x) * aspect).toDouble())).toFloat()
}

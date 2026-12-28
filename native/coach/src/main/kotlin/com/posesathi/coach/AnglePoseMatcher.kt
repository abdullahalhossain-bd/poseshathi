package com.posesathi.coach

import com.posesathi.vision.Landmark
import kotlin.math.abs

/**
 * score = 100 * (1 - weighted mean angle error / 90), floor 0 (project plan, sections 5 and 15).
 *
 * @param imageAspect width / height of the analysed bitmap. Normalized x and y have different
 * scales, so angles are wrong without it, and the landmark contract does not carry it.
 */
class AnglePoseMatcher(private val imageAspect: () -> Float) : PoseMatcher {
    override fun score(landmarks: List<Landmark>, target: PoseDefinition): MatchResult {
        val aspect = imageAspect()
        if (landmarks.size != 33 || !(aspect > 0f)) return NONE
        var error = 0f
        var used = 0f
        var worst: String? = null
        var worstError = 1f // differences under a degree are not worth a hint
        for (limb in target.limbs) {
            val angle = segmentDeg(landmarks[limb.from], landmarks[limb.to], aspect) ?: continue
            val diff = abs((angle - limb.targetDeg + 540f) % 360f - 180f)
            error += diff * limb.weight
            used += limb.weight
            if (diff * limb.weight > worstError) {
                worstError = diff * limb.weight
                worst = limb.name
            }
        }
        val total = target.limbs.sumOf { it.weight.toDouble() }.toFloat()
        if (used < total * MIN_COVERAGE) return NONE
        return MatchResult((100f * (1f - error / used / 90f)).coerceIn(0f, 100f), worst)
    }

    private companion object {
        const val MIN_COVERAGE = 0.7f
        val NONE = MatchResult(null, null)
    }
}

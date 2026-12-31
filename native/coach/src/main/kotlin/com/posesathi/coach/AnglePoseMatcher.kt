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
        var baseScore = (100f * (1f - error / used / 90f)).coerceIn(0f, 100f)
        val want = target.headArm
        if (want != null) {
            val got = HeadArmMeta.fromLandmarks(landmarks, aspect)
            if (got != null) {
                var penalty = 0f
                var worstExtra: String? = null
                var worstExtraAmt = 0f
                fun check(delta: Float, threshold: Float, hintKey: String) {
                    val over = (delta - threshold).coerceAtLeast(0f)
                    if (over > 0f) {
                        val pts = (over * 22f).coerceAtMost(20f)
                        penalty += pts
                        if (pts > worstExtraAmt) { worstExtraAmt = pts; worstExtra = hintKey }
                    }
                }
                if (want.leftWristToHead != null && got.leftWristToHead != null) {
                    check(abs(got.leftWristToHead - want.leftWristToHead), 0.35f, "left_hand_head")
                }
                if (want.rightWristToHead != null && got.rightWristToHead != null) {
                    check(abs(got.rightWristToHead - want.rightWristToHead), 0.35f, "right_hand_head")
                }
                if (want.headPitchRatio != null && got.headPitchRatio != null) {
                    val diff = got.headPitchRatio - want.headPitchRatio
                    if (abs(diff) > 0.25f) {
                        check(abs(diff), 0.25f, if (diff < 0f) "head_down" else "head_up")
                    }
                }
                baseScore = (baseScore - penalty).coerceIn(0f, 100f)
                if (worstExtra != null && worstExtraAmt >= 10f) worst = worstExtra
            }
        }
        return MatchResult(baseScore, worst)
    }

    private companion object {
        const val MIN_COVERAGE = 0.7f
        val NONE = MatchResult(null, null)
    }
}

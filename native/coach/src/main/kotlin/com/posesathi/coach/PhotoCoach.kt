package com.posesathi.coach

import com.posesathi.vision.Landmark

/**
 * Luma values are 0..255 means measured by the camera side. Null means not measured.
 * [backgroundClutter] and [headMerge] come from [com.posesathi.pipeline.scanBackground] — a
 * plain edge-contrast check, not real scene/object understanding (see that function's doc).
 */
data class FrameConditions(
    val faceLuma: Float? = null,
    val backgroundLuma: Float? = null,
    val tiltDeg: Float? = null,
    val backgroundClutter: Float? = null,
    val headMerge: Boolean = false,
)

/** Starting values, not tested on real devices. */
data class PhotoThresholds(
    val minFaceLuma: Float = 60f,
    val maxBacklightDifference: Float = 60f,
    val maxTiltDeg: Float = 8f,
    val minBodyHeight: Float = 0.4f,
    /** How far the subject's centre may sit from the frame's horizontal middle, as a
     * fraction of frame width, before asking them to move. Centred, not rule-of-thirds:
     * true composition (where to stand relative to the background) needs scene
     * understanding this app does not have yet (roadmap section 16/20.1, V2). */
    val maxCenterOffset: Float = 0.18f,
    /** Untested guess, same as the thresholds above: the mean edge-contrast scanBackground
     * returns for a background to count as "busy" and prompt a move. */
    val maxBackgroundClutter: Float = 28f,
)

/** One instruction at a time: light, then framing, then left/right centring, then pose. */
class PhotoCoach(private val t: PhotoThresholds = PhotoThresholds()) {
    fun advise(conditions: FrameConditions, landmarks: List<Landmark>): String? {
        val face = conditions.faceLuma
        val background = conditions.backgroundLuma
        val tilt = conditions.tiltDeg
        if (face != null && background != null && background - face > t.maxBacklightDifference) return Hints.BACKLIGHT
        if (face != null && face < t.minFaceLuma) return Hints.MORE_LIGHT
        if (tilt != null && kotlin.math.abs(tilt) > t.maxTiltDeg) return Hints.LEVEL_PHONE
        if (landmarks.size != 33) return null
        val nose = landmarks[0]
        if (nose.visibility >= MIN_VISIBILITY && nose.y < 0.02f) return Hints.STEP_BACK
        val ankles = listOf(landmarks[27], landmarks[28])
        if (ankles.all { it.visibility >= MIN_VISIBILITY } && nose.visibility >= MIN_VISIBILITY &&
            ankles.maxOf { it.y } - nose.y < t.minBodyHeight
        ) return Hints.COME_CLOSER
        if (nose.visibility >= MIN_VISIBILITY) {
            val offset = nose.x - 0.5f // normalised: 0 = left edge, 1 = right edge
            if (offset > t.maxCenterOffset) return Hints.MOVE_LEFT
            if (offset < -t.maxCenterOffset) return Hints.MOVE_RIGHT
        }
        if (conditions.headMerge) return Hints.HEAD_MERGE
        if (conditions.backgroundClutter != null && conditions.backgroundClutter > t.maxBackgroundClutter) {
            return Hints.BUSY_BACKGROUND
        }
        return null
    }
}

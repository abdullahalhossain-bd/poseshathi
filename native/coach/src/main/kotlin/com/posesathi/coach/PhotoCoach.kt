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
    /** The person's outline is close in colour to what is behind it. */
    val blendsIn: Boolean = false,
    /** How far the lens in use points below level; negative means it points up. */
    val pitchDownDeg: Float? = null,
)

/** Starting values, not tested on real devices. */
data class PhotoThresholds(
    val minFaceLuma: Float = 60f,
    val maxBacklightDifference: Float = 60f,
    val maxTiltDeg: Float = 12f,
    val minBodyHeight: Float = 0.4f,
    /** How far the subject's centre may sit from the frame's horizontal middle, as a
     * fraction of frame width, before asking them to move. Centred, not rule-of-thirds:
     * true composition (where to stand relative to the background) needs scene
     * understanding this app does not have yet (roadmap section 16/20.1, V2). */
    val maxCenterOffset: Float = 0.18f,
    /** Untested guess: a nose lower than this leaves too much empty space above the head. */
    val maxNoseY: Float = 0.4f,
    /** Untested guess, same as the thresholds above: the mean edge-contrast scanBackground
     * returns for a background to count as "busy" and prompt a move. */
    val maxBackgroundClutter: Float = 45f,
    /** Untested guesses. A full-body shot works best with the phone near waist height and level. */
    val maxFullBodyPitch: Float = 25f,
    val maxHalfBodyPitch: Float = 30f,
    val maxSelfiePitchUp: Float = 10f,
    val maxSelfiePitchDown: Float = 30f,
    /** Nose this far above the ears, as a share of the ear-to-ear width, reads as chin up. */
    val maxNoseAboveEars: Float = 0.15f,
)

/** One instruction at a time: light, then framing, then left/right centring, then pose. */
class PhotoCoach(private val t: PhotoThresholds = PhotoThresholds(), private val selfie: Boolean = false,
    /** A waist-up shot was asked for, so feet in the picture mean the phone is too far. */
    private val halfBody: Boolean = false,
    /** Low-angle motorcycle/full-vehicle shot: phone held lower looking slightly up, farther back. */
    private val lowAngle: Boolean = false,
) {
    /** [feet] lists the ankle landmarks the pose needs; empty for upper-body poses. */
    fun advise(
        conditions: FrameConditions, landmarks: List<Landmark>, feet: List<Int> = listOf(27, 28),
        judgeFraming: Boolean = true,
    ): String? = problems(conditions, landmarks, feet, judgeFraming).firstOrNull()

    /** Everything wrong with the frame, most important first. */
    fun problems(
        conditions: FrameConditions, landmarks: List<Landmark>, feet: List<Int> = listOf(27, 28),
        judgeFraming: Boolean = true,
    ): List<String> {
        val person = landmarks.size == 33
        val found = listOfNotNull(
            light(conditions), height(conditions, feet), level(conditions),
            if (person && judgeFraming) framing(landmarks, feet) else null,
            if (person) chin(landmarks) else null,
            if (person) background(conditions) else null,
        )
        // A selfie has one person doing both jobs, so no role label.
        return if (selfie) found.map { it.substringAfter(": ") } else found
    }

    /** Live checklist: light, phone level, framing, background. Null means not measured yet. */
    fun checklist(
        conditions: FrameConditions, landmarks: List<Landmark>, feet: List<Int> = listOf(27, 28),
        judgeFraming: Boolean = true,
    ): List<Boolean?> {
        val person = landmarks.size == 33
        // Framing needs the body in view: face, and hips too when the pose uses the feet.
        val inView = person && (listOf(0) + if (feet.isEmpty()) emptyList() else listOf(23, 24))
            .all { landmarks[it].visibility >= MIN_VISIBILITY }
        return listOf(
            conditions.faceLuma?.let { light(conditions) == null },
            conditions.tiltDeg?.let { level(conditions) == null && height(conditions, feet) == null },
            inView && (!judgeFraming || framing(landmarks, feet) == null),
            conditions.backgroundClutter?.let { background(conditions) == null },
        )
    }

    /** The phone's height cannot be measured, so it is guessed from how far the phone is tipped. */
    private fun height(conditions: FrameConditions, feet: List<Int>): String? {
        val down = conditions.pitchDownDeg ?: return null
        if (selfie) return when {
            down < -t.maxSelfiePitchUp -> Hints.SELFIE_HIGHER
            down > t.maxSelfiePitchDown -> Hints.SELFIE_LOWER
            else -> null
        }
        if (lowAngle && !selfie) return when {
            down > 5f -> Hints.BIKE_CROUCH
            down < -25f -> Hints.TILT_DOWN
            else -> null
        }
        val fullBody = feet.isNotEmpty()
        val limit = if (fullBody) t.maxFullBodyPitch else t.maxHalfBodyPitch
        return when {
            down > limit -> if (fullBody) Hints.LOWER_TO_WAIST else Hints.LOWER_TO_CHEST
            down < -limit -> if (fullBody) Hints.RAISE_TO_WAIST else Hints.RAISE_TO_CHEST
            else -> null
        }
    }

    /** A rough read of a raised chin, only for a face turned towards the camera. */
    private fun chin(landmarks: List<Landmark>): String? {
        val nose = landmarks[0]
        val left = landmarks[7]
        val right = landmarks[8]
        if (listOf(nose, left, right).any { it.visibility < MIN_VISIBILITY }) return null
        if (nose.x <= minOf(left.x, right.x) || nose.x >= maxOf(left.x, right.x)) return null
        val above = (left.y + right.y) / 2 - nose.y
        return if (above > kotlin.math.abs(left.x - right.x) * t.maxNoseAboveEars) Hints.CHIN_DOWN else null
    }

    private fun light(conditions: FrameConditions): String? {
        val face = conditions.faceLuma
        val background = conditions.backgroundLuma
        if (face != null && background != null && background - face > t.maxBacklightDifference) return Hints.BACKLIGHT
        if (face != null && face < t.minFaceLuma) return Hints.MORE_LIGHT
        return null
    }

    private fun level(conditions: FrameConditions): String? {
        val tilt = conditions.tiltDeg
        return if (tilt != null && kotlin.math.abs(tilt) > t.maxTiltDeg) Hints.LEVEL_PHONE else null
    }

    private fun framing(landmarks: List<Landmark>, feet: List<Int>): String? {
        val nose = landmarks[0]
        if (nose.visibility >= MIN_VISIBILITY && nose.y < 0.02f) return Hints.STEP_BACK
        // Elbow in the picture but its wrist past the edge: the hand is cut off.
        if (listOf(13 to 15, 14 to 16).any { (elbow, wrist) ->
                landmarks[elbow].visibility >= MIN_VISIBILITY && landmarks[elbow].x in 0f..1f &&
                    landmarks[wrist].visibility >= MIN_VISIBILITY &&
                    // In a waist-up shot hands hanging below the frame are normal.
                    (landmarks[wrist].x !in 0.01f..0.99f || (feet.isNotEmpty() && landmarks[wrist].y > 0.99f))
            }
        ) return Hints.HAND_CUT
        val ankles = listOf(landmarks[27], landmarks[28])
        // Hips seen but an ankle unseen or at the bottom edge: the feet are out of the picture.
        val hipsSeen = listOf(landmarks[23], landmarks[24]).all { it.visibility >= MIN_VISIBILITY }
        if (halfBody && ankles.all { it.visibility >= MIN_VISIBILITY && it.y in 0f..1f }) return Hints.HALF_CLOSER
        if (hipsSeen && feet.any { landmarks[it].visibility < MIN_VISIBILITY || landmarks[it].y > (if (lowAngle) 0.95f else 0.98f) }) {
            return if (lowAngle) Hints.BIKE_STEP_BACK else Hints.FEET_CUT
        }
        val minHeight = if (lowAngle) 0.25f else t.minBodyHeight
        if (ankles.all { it.visibility >= MIN_VISIBILITY } && nose.visibility >= MIN_VISIBILITY &&
            ankles.maxOf { it.y } - nose.y < minHeight
        ) return Hints.COME_CLOSER
        val noseLimit = if (lowAngle) 0.55f else t.maxNoseY
        if (nose.visibility >= MIN_VISIBILITY && nose.y > noseLimit) return Hints.TILT_DOWN
        if (nose.visibility >= MIN_VISIBILITY) {
            val offset = nose.x - 0.5f // normalised: 0 = left edge, 1 = right edge
            // Subject on the right of the frame: the rear camera turns right to centre them.
            // The front camera's analysed image is not mirrored, so there it is the other way.
            if (offset > t.maxCenterOffset) return if (selfie) Hints.PAN_LEFT else Hints.PAN_RIGHT
            if (offset < -t.maxCenterOffset) return if (selfie) Hints.PAN_RIGHT else Hints.PAN_LEFT
        }
        return null
    }

    private fun background(conditions: FrameConditions): String? {
        if (conditions.headMerge) return Hints.HEAD_MERGE
        if (conditions.blendsIn) return Hints.BLENDS_IN
        if (conditions.backgroundClutter != null && conditions.backgroundClutter > t.maxBackgroundClutter) {
            return Hints.BUSY_BACKGROUND
        }
        return null
    }
}

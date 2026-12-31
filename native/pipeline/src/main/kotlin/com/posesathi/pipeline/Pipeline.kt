package com.posesathi.pipeline

import com.posesathi.coach.*
import com.posesathi.vision.Landmark
import com.posesathi.vision.PoseFrameResult

data class Update(val json: String, val startCapture: Boolean)

/** strictness 0..1; 0.5 keeps the plan's thresholds (enter 85, exit 75). */
fun coachConfig(strictness: Float): CoachConfig {
    val enter = 78f + 14f * if (strictness.isNaN()) 0.5f else strictness.coerceIn(0f, 1f)
    return CoachConfig(enterScore = enter, exitScore = enter - 10f)
}

/** Confidence mode: encouragement only where the score supports it. */
fun encourage(hint: String, score: Float?): String = when {
    score == null || score < 50f -> hint
    score < 75f -> "ভালো হচ্ছে। $hint"
    else -> "প্রায় হয়ে গেছে! $hint"
}

object PoseCatalog {
    private val limbNames = mapOf(
        (11 to 13) to "left_upper_arm", (12 to 14) to "right_upper_arm",
        (13 to 15) to "left_forearm", (14 to 16) to "right_forearm",
        (23 to 25) to "left_thigh", (24 to 26) to "right_thigh",
        (25 to 27) to "left_shin", (26 to 28) to "right_shin",
    )

    /** Rows of [from, to, degrees] saved by the app; null if they do not make a usable pose. */
    fun custom(rows: List<List<Number>>, headArm: HeadArmMeta? = null): PoseDefinition? {
        val limbs = rows.mapNotNull { row ->
            if (row.size != 3 || !row[2].toFloat().isFinite()) return@mapNotNull null
            val from = row[0].toInt()
            val to = row[1].toInt()
            limbNames[from to to]?.let { Limb(it, from, to, row[2].toFloat()) }
        }
        return if (limbs.size < 4) null else PoseDefinition("custom", limbs, headArm)
    }

    // Same points as assets/poses/*.svg, so the coach scores the outline the user sees.
    // Each row: elbow and wrist of the arm drawn on the image left, then on the image right.
    private val arms = listOf(
        "40 175 75 210 160 175 125 210", "45 180 45 245 170 70 135 30", "100 165 140 150 100 180 60 160",
        "35 160 20 225 165 160 180 225", "60 185 90 230 160 150 120 75", "50 185 55 250 150 185 145 250",
        "30 70 65 30 170 70 135 30",
    )
    private val legs = listOf("76 325 70 420 126 325 136 420", "92 325 120 420 112 325 80 420", "80 325 78 420 150 315 135 405")

    /** Pose [id] 1..20 of the app's library; any other id gives [standing]. */
    fun byId(id: Int): PoseDefinition {
        if (id !in 1..20) return standing
        val a = arms[(id - 1) % 7].split(" ").map(String::toFloat)
        val l = legs[(id - 1) % 3].split(" ").map(String::toFloat)
        fun limb(name: String, from: Int, to: Int, x0: Float, y0: Float, x1: Float, y1: Float) = Limb(
            name, from, to, Math.toDegrees(kotlin.math.atan2((y1 - y0).toDouble(), (x1 - x0).toDouble())).toFloat())
        // Facing the camera, the person's right side is on the image left.
        return PoseDefinition("pose$id", listOf(
            limb("right_upper_arm", 12, 14, 70f, 105f, a[0], a[1]), limb("right_forearm", 14, 16, a[0], a[1], a[2], a[3]),
            limb("left_upper_arm", 11, 13, 130f, 105f, a[4], a[5]), limb("left_forearm", 13, 15, a[4], a[5], a[6], a[7]),
            limb("right_thigh", 24, 26, 85f, 232f, l[0], l[1]), limb("right_shin", 26, 28, l[0], l[1], l[2], l[3]),
            limb("left_thigh", 23, 25, 115f, 232f, l[4], l[5]), limb("left_shin", 25, 27, l[4], l[5], l[6], l[7]),
        ))
    }

    /** Placeholder until the pose library exists: standing, arms slightly away from the body. */
    val standing = PoseDefinition(
        "standing",
        listOf(
            Limb("left_upper_arm", 11, 13, 80f), Limb("right_upper_arm", 12, 14, 100f),
            Limb("left_forearm", 13, 15, 85f), Limb("right_forearm", 14, 16, 95f),
            Limb("left_thigh", 23, 25, 87f), Limb("right_thigh", 24, 26, 93f),
            Limb("left_shin", 25, 27, 90f), Limb("right_shin", 26, 28, 90f),
        ),
    )
}

/** Android-free glue between Vision results and the Coach session. Use from one thread. */
class PosePipeline(
    target: PoseDefinition,
    strictness: Float = 0.5f,
    private val confidence: Boolean = false,
    selfie: Boolean = false,
    guideOnly: Boolean = false,
    autoCapture: Boolean = true,
    halfBody: Boolean = false,
    lowAngle: Boolean = false,
) {
    private var aspect = 0.75f
    private val session = CoachSession(
        AnglePoseMatcher { aspect }, target,
        // Switched off, the hold never becomes long enough to capture.
        CoachStateMachine(coachConfig(strictness).let { if (autoCapture) it else it.copy(holdMs = Long.MAX_VALUE) }),
        PhotoCoach(selfie = selfie, halfBody = halfBody, lowAngle = lowAngle), guideOnly, autoMoment = autoCapture)
    private var plain: String? = null
    private var shown = ""

    fun onResult(frame: PoseFrameResult, width: Int, height: Int, light: FrameConditions = FrameConditions()): Update {
        // With nobody there the model can still guess points, even outside the picture. Without
        // both shoulders or both hips clearly seen, treat the frame as empty.
        val seen = frame.landmarks.size == 33 && listOf(11 to 12, 23 to 24).any { (a, b) ->
            listOf(frame.landmarks[a], frame.landmarks[b]).all { it.visibility >= 0.5f && it.x in 0f..1f && it.y in 0f..1f }
        }
        val result = if (seen) frame else frame.copy(landmarks = emptyList())
        if (width > 0 && height > 0) aspect = width.toFloat() / height
        var out = session.onFrame(result, light)
        val state = out.state
        if (confidence && state is CoachState.Aligning) {
            // The wording is fixed while the hint stays, so the voice does not repeat it.
            if (state.hint != plain) { plain = state.hint; shown = encourage(state.hint, out.score) }
            out = out.copy(state = CoachState.Aligning(shown))
        } else plain = null
        // frameAspect is an extra field so the UI can letterbox the overlay like the preview.
        // roll and pitch let the UI show the phone's lean while the person corrects it.
        val lean = listOfNotNull(light.tiltDeg?.let { "\"roll\":$it" }, light.pitchDownDeg?.let { "\"pitch\":$it" })
            .joinToString("") { ",$it" }
        val json = UiStateJson.encode(out, result.landmarks).dropLast(1) + ",\"frameAspect\":$aspect$lean}"
        return Update(json, out.startCapture)
    }

    fun manualCapture() = session.manualCapture()

    fun burstDone() {
        session.onBurstFinished()
        // The only quality gate so far is choosing the sharpest shot, so a finished burst passes.
        session.onQualityChecked(true)
    }

    fun captureFailed() = session.onCaptureFailed()
    fun restart() = session.restart()
}

private fun luma(argb: Int) =
    0.299f * (argb shr 16 and 255) + 0.587f * (argb shr 8 and 255) + 0.114f * (argb and 255)

/** Sparse sampling: whole frame for background, a small square around the nose for the face. */
fun measureLight(width: Int, height: Int, argb: (Int, Int) -> Int, landmarks: List<Landmark>): FrameConditions {
    fun mean(x0: Int, y0: Int, x1: Int, y1: Int): Float? {
        val step = maxOf(1, maxOf(x1 - x0, y1 - y0) / 32)
        var sum = 0f
        var n = 0
        for (y in maxOf(0, y0) until minOf(height, y1) step step) {
            for (x in maxOf(0, x0) until minOf(width, x1) step step) {
                sum += luma(argb(x, y)); n++
            }
        }
        return if (n == 0) null else sum / n
    }
    val nose = landmarks.firstOrNull()?.takeIf { it.visibility >= 0.5f && it.x in 0f..1f && it.y in 0f..1f }
    val half = maxOf(1, width * 15 / 200)
    val face = when {
        nose != null -> {
            val cx = (nose.x * width).toInt()
            val cy = (nose.y * height).toInt()
            mean(cx - half, cy - half, cx + half, cy + half)
        }
        // Fallback when face is covered or looking down: sample upper-torso / head zone from shoulders.
        landmarks.size == 33 && landmarks[11].visibility >= 0.5f && landmarks[12].visibility >= 0.5f -> {
            val cx = (((landmarks[11].x + landmarks[12].x) / 2f) * width).toInt()
            val cy = ((((landmarks[11].y + landmarks[12].y) / 2f) - 0.08f).coerceIn(0f, 1f) * height).toInt()
            mean(cx - half, cy - half, cx + half, cy + half)
        }
        else -> mean(width / 3, height / 5, width * 2 / 3, height / 2)
    }
    return FrameConditions(faceLuma = face, backgroundLuma = mean(0, 0, width, height))
}

/**
 * Background-awareness, done with plain edge contrast rather than scene understanding (the
 * app has no object/scene recognition model) — so this catches two specific, common beginner
 * mistakes, not composition in general:
 *
 * - [clutter]: the area around the subject is visually busy (lots of local contrast), which
 *   usually reads worse than a plain or softly-varying background.
 * - [headMerge]: a strong, roughly-vertical edge runs through the column directly above the
 *   subject's head — the classic "pole growing out of the head" mistake.
 *
 * True rule-of-thirds (asking the subject to stand off-centre) is deliberately not attempted
 * here: the app's ghost overlay is drawn centred on screen, so moving the subject off it would
 * fight the pose-matching the rest of the coach is built around. This stays a background check,
 * not a repositioning rule.
 *
 * Both measures are a byte-difference proxy for "how much detail/contrast is here", the same
 * spirit as [sharpness] below, not a true Sobel/Laplacian edge map — deliberately cheap enough
 * to run every frame, same cost class as [measureLight].
 */
data class BackgroundScan(val clutter: Float?, val headMerge: Boolean)

fun scanBackground(width: Int, height: Int, argb: (Int, Int) -> Int, landmarks: List<Landmark>): BackgroundScan {
    if (width <= 0 || height <= 0 || landmarks.size != 33) return BackgroundScan(null, false)
    fun visible(i: Int) = landmarks[i].visibility >= 0.5f // same threshold as measureLight below; MIN_VISIBILITY is internal to :coach
    val nose = landmarks[0]
    val ears = listOfNotNull(landmarks[7].takeIf { visible(7) }, landmarks[8].takeIf { visible(8) })
    if (!visible(0) || ears.isEmpty()) return BackgroundScan(null, false)
    val headHalfWidth = (ears.maxOf { kotlin.math.abs(it.x - nose.x) } * 1.4f).coerceIn(0.04f, 0.25f)
    val headTopY = (nose.y - headHalfWidth * 1.6f).coerceIn(0f, 1f) // rough: head is roughly as tall as wide

    fun luma(x: Int, y: Int) = (0.299f * (argb(x, y) shr 16 and 255) +
        0.587f * (argb(x, y) shr 8 and 255) + 0.114f * (argb(x, y) and 255))

    // Clutter: mean local contrast sampled in a ring outside the body's rough bounding box.
    val bodyLeft = (nose.x - headHalfWidth * 2.5f).coerceIn(0f, 1f) * width
    val bodyRight = (nose.x + headHalfWidth * 2.5f).coerceIn(0f, 1f) * width
    var clutterSum = 0f
    var clutterN = 0
    val step = maxOf(2, width / 80)
    var y = step
    while (y < height - step) {
        var x = step
        while (x < width - step) {
            if (x.toFloat() !in bodyLeft..bodyRight) { // outside the subject, i.e. background
                val dx = luma(x + step, y) - luma(x - step, y)
                val dy = luma(x, y + step) - luma(x, y - step)
                clutterSum += kotlin.math.abs(dx) + kotlin.math.abs(dy)
                clutterN++
            }
            x += step
        }
        y += step
    }
    val clutter = if (clutterN == 0) null else clutterSum / clutterN

    // Head-merge: a vertical object (pole, door edge) shows as a left-right contrast step that
    // holds steady as height changes — so scan for *horizontal* gradient at each height level,
    // not vertical. (A horizontal gradient at fixed x, checked across many y, is what a vertical
    // edge running through that column looks like; the reverse would instead catch a horizon
    // line, which is not the mistake this is for.)
    val headX = (nose.x * width).toInt().coerceIn(step, width - step - 1)
    val topY = (headTopY * height).toInt()
    var merge = false
    if (topY > step * 3) {
        var strongSteps = 0
        var ty = step
        while (ty < topY - step) {
            if (kotlin.math.abs(luma(headX + step, ty) - luma(headX - step, ty)) > HEAD_MERGE_EDGE) strongSteps++
            ty += step
        }
        merge = strongSteps >= (topY / step) * HEAD_MERGE_RUN_FRACTION
    }
    return BackgroundScan(clutter, merge)
}

private const val HEAD_MERGE_EDGE = 40f
private const val HEAD_MERGE_RUN_FRACTION = 0.5f

/** Variance of the Laplacian: higher means sharper. Only for ranking shots of one burst. */
fun sharpness(gray: IntArray, width: Int, height: Int): Double {
    if (width < 3 || height < 3) return 0.0
    var sum = 0.0
    var squares = 0.0
    var n = 0
    for (y in 1 until height - 1) for (x in 1 until width - 1) {
        val i = y * width + x
        val v = (4 * gray[i] - gray[i - 1] - gray[i + 1] - gray[i - width] - gray[i + width]).toDouble()
        sum += v; squares += v * v; n++
    }
    val mean = sum / n
    return squares / n - mean * mean
}

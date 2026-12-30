package com.posesathi.coach

import com.posesathi.vision.Landmark
import kotlin.math.abs

/**
 * The "good moment" for a shot with no pose to score: the face and shoulders have stayed put
 * for [holdMs]. The limits are starting guesses, not tested on a phone.
 */
class Stillness(private val holdMs: Long = 1500, private val maxMove: Float = 0.025f, private val maxGapMs: Long = 500) {
    private var anchor: List<Landmark>? = null
    private var since = 0L
    private var last = 0L

    fun onFrame(landmarks: List<Landmark>, now: Long): Boolean {
        val points = if (landmarks.size == 33) listOf(0, 11, 12).map { landmarks[it] } else emptyList()
        if (points.isEmpty() || points.any { it.visibility < 0.5f }) {
            reset()
            return false
        }
        val from = anchor
        if (from == null || now - last > maxGapMs || points.indices.any {
                abs(points[it].x - from[it].x) > maxMove || abs(points[it].y - from[it].y) > maxMove
            }
        ) {
            anchor = points
            since = now
        }
        last = now
        return now - since >= holdMs
    }

    fun reset() { anchor = null }
}

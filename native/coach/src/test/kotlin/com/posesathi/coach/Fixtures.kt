package com.posesathi.coach

import com.posesathi.vision.Landmark
import kotlin.math.cos
import kotlin.math.sin

/** A 33-point person whose 8 limbs point in the given directions. */
fun body(angles: Map<String, Float> = emptyMap(), aspect: Float = 1f, visibility: Float = 0.9f): List<Landmark> {
    val p = Array(33) { floatArrayOf(0.5f, 0.15f) }
    fun put(i: Int, x: Float, y: Float) { p[i][0] = x; p[i][1] = y }
    put(11, 0.60f, 0.30f); put(12, 0.40f, 0.30f); put(23, 0.56f, 0.55f); put(24, 0.44f, 0.55f)
    for ((name, from, to) in SEGMENTS) {
        val a = Math.toRadians((angles[name] ?: 90f).toDouble())
        put(to, p[from][0] + (0.12f * cos(a).toFloat()) / aspect, p[from][1] + 0.12f * sin(a).toFloat())
    }
    return p.map { Landmark(it[0], it[1], 0f, visibility) }
}

val SEGMENTS = listOf(
    Triple("left_upper_arm", 11, 13), Triple("right_upper_arm", 12, 14),
    Triple("left_forearm", 13, 15), Triple("right_forearm", 14, 16),
    Triple("left_thigh", 23, 25), Triple("right_thigh", 24, 26),
    Triple("left_shin", 25, 27), Triple("right_shin", 26, 28),
)

val STRAIGHT = PoseDefinition("straight", SEGMENTS.map { Limb(it.first, it.second, it.third, 90f) })

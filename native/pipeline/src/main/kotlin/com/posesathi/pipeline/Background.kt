package com.posesathi.pipeline

import kotlin.math.abs

/** What is behind the person. The limits below are starting guesses, not tested on a phone. */
data class BackgroundReport(val clutter: Float, val headMerge: Boolean, val blendsIn: Boolean)

/**
 * [person] is a [maskWidth] x [maskHeight] mask over the same picture as [argb]. Null when there
 * is no clear person, or no background left to judge.
 */
fun analyzeBackground(
    width: Int, height: Int, argb: (Int, Int) -> Int,
    person: FloatArray, maskWidth: Int, maskHeight: Int,
): BackgroundReport? {
    if (width <= 0 || height <= 0 || maskWidth <= 0 || person.size != maskWidth * maskHeight) return null
    // Work on a small grid, so the cost does not depend on the camera resolution.
    val w = 96
    val h = (96L * height / width).toInt().coerceIn(32, 256)
    val color = IntArray(w * h) { argb((it % w) * width / w, (it / w) * height / h) }
    val isPerson = BooleanArray(w * h) {
        person[(it / w) * maskHeight / h * maskWidth + (it % w) * maskWidth / w] >= 0.5f
    }
    val personCount = isPerson.count { it }
    if (personCount < w * h / 50 || personCount > w * h * 9 / 10) return null

    fun luma(i: Int) = 0.299f * (color[i] shr 16 and 255) + 0.587f * (color[i] shr 8 and 255) + 0.114f * (color[i] and 255)
    fun difference(a: Int, b: Int) = abs((color[a] shr 16 and 255) - (color[b] shr 16 and 255)) +
        abs((color[a] shr 8 and 255) - (color[b] shr 8 and 255)) + abs((color[a] and 255) - (color[b] and 255))

    // Clutter: mean contrast between neighbouring background pixels only.
    var sum = 0f
    var n = 0
    for (y in 1 until h - 1) for (x in 1 until w - 1) {
        val i = y * w + x
        if (isPerson[i] || isPerson[i - 1] || isPerson[i + 1] || isPerson[i - w] || isPerson[i + w]) continue
        sum += abs(luma(i + 1) - luma(i - 1)) + abs(luma(i + w) - luma(i - w))
        n++
    }
    if (n < w * h / 20) return null

    // Head merge: an upright edge (pole, door frame) in the background right above the head.
    var merge = false
    val top = isPerson.indexOfFirst { it } / w
    if (top > h / 12) {
        var first = w
        var last = -1
        for (y in top until minOf(h, top + h / 20 + 1)) for (x in 0 until w) if (isPerson[y * w + x]) {
            first = minOf(first, x)
            last = maxOf(last, x)
        }
        merge = (maxOf(2, first)..minOf(w - 3, last)).any { x ->
            (0 until top).count { y -> abs(luma(y * w + x + 1) - luma(y * w + x - 1)) > 45f } > top * 6 / 10
        }
    }

    // Blending in: along the outline, the colour just inside is close to the colour just outside.
    var edges = 0
    var close = 0
    for (y in 0 until h) for (x in 3 until w - 3) {
        val i = y * w + x
        if (isPerson[i] == isPerson[i + 1]) continue
        edges++
        if (difference(i - 2, i + 3) < 60) close++
    }
    return BackgroundReport(sum / n, merge, edges >= 20 && close > edges / 2)
}

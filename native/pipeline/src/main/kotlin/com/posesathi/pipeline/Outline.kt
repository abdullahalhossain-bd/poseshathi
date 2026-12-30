package com.posesathi.pipeline

/**
 * ARGB pixels of a [width] x [height] picture that is transparent except for a white line around
 * the person in the mask. Null when there is no clear person.
 */
fun outlinePixels(person: FloatArray, maskWidth: Int, maskHeight: Int, width: Int, height: Int): IntArray? {
    if (width <= 0 || height <= 0 || maskWidth <= 0 || person.size != maskWidth * maskHeight) return null
    val inside = largestBlob(width, BooleanArray(width * height) {
        person[(it / width) * maskHeight / height * maskWidth + (it % width) * maskWidth / width] >= 0.5f
    })
    if (inside.count { it } < width * height / 50) return null
    val t = maxOf(1, width / 160)
    return IntArray(width * height) { i ->
        val x = i % width
        val y = i / width
        // On the line: a person pixel with background within t pixels. The picture's edge is not background.
        val edge = inside[i] && ((x >= t && !inside[i - t]) || (x < width - t && !inside[i + t]) ||
            (y >= t && !inside[i - t * width]) || (y < height - t && !inside[i + t * width]))
        if (edge) -1 else 0
    }
}

/** Keeps only the biggest connected area, so stray patches in the background are not framed. */
private fun largestBlob(width: Int, on: BooleanArray): BooleanArray {
    val label = IntArray(on.size)
    val stack = IntArray(on.size)
    var best = 0
    var bestSize = 0
    var next = 0
    for (start in on.indices) {
        if (!on[start] || label[start] != 0) continue
        next++
        var size = 0
        var top = 0
        fun visit(i: Int) {
            if (on[i] && label[i] == 0) { label[i] = next; stack[top++] = i }
        }
        visit(start)
        while (top > 0) {
            val i = stack[--top]
            size++
            if (i % width > 0) visit(i - 1)
            if (i % width < width - 1) visit(i + 1)
            if (i >= width) visit(i - width)
            if (i < on.size - width) visit(i + width)
        }
        if (size > bestSize) { best = next; bestSize = size }
    }
    return BooleanArray(on.size) { best != 0 && label[it] == best }
}

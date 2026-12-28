package com.posesathi.vision.core

import kotlin.math.ceil

data class LatencySummary(val count: Int, val meanMs: Double, val medianMs: Double, val p95Ms: Double, val maxMs: Double)

object Stats {
    /** Nearest-rank percentiles. Returns null for no samples so that nothing is reported as measured. */
    fun summarize(samplesMs: List<Double>): LatencySummary? {
        if (samplesMs.isEmpty()) return null
        val s = samplesMs.sorted()
        fun rank(p: Double) = s[(ceil(p * s.size).toInt() - 1).coerceIn(0, s.size - 1)]
        return LatencySummary(s.size, s.average(), rank(0.5), rank(0.95), s.last())
    }
}

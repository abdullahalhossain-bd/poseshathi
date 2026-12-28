package com.posesathi.camera.core

data class FrameReport(
    val frames: Int,
    val fps: Double,
    val medianIntervalMs: Double,
    val maxIntervalMs: Double,
    /** Estimated from sensor timestamp gaps; CameraX does not report drops itself. */
    val estimatedDropped: Int,
    /** Intervals longer than 1.5 x the median. */
    val irregularIntervals: Int,
    val conversionP50Ms: Double,
    val conversionP95Ms: Double,
)

/**
 * Rolling window of frame timings. [sensorPeriodNs] is the camera's nominal frame period;
 * without it, the shortest observed gap is used, which under-counts drops if every frame is slow.
 */
class FrameStats(private val window: Int = 1800, private val sensorPeriodNs: Long? = null) {
    private val stamps = ArrayDeque<Long>()
    private val costs = ArrayDeque<Long>()

    @Synchronized
    fun record(sensorTimestampNs: Long, conversionNs: Long) {
        stamps.addLast(sensorTimestampNs)
        costs.addLast(conversionNs)
        if (stamps.size > window) { stamps.removeFirst(); costs.removeFirst() }
    }

    @Synchronized
    fun reset() { stamps.clear(); costs.clear() }

    @Synchronized
    fun report(): FrameReport {
        val gaps = stamps.toList().zipWithNext { a, b -> b - a }.filter { it > 0 }.sorted()
        val cost = costs.sorted()
        fun ms(ns: Long) = ns / 1_000_000.0
        fun pct(list: List<Long>, p: Double) =
            if (list.isEmpty()) 0.0 else ms(list[((list.size - 1) * p).toInt()])
        val span = if (stamps.size > 1) stamps.last() - stamps.first() else 0L
        val period = sensorPeriodNs ?: gaps.firstOrNull() ?: 0L
        val median = if (gaps.isEmpty()) 0L else gaps[gaps.size / 2]
        return FrameReport(
            frames = stamps.size,
            fps = if (span > 0) (stamps.size - 1) * 1e9 / span else 0.0,
            medianIntervalMs = ms(median),
            maxIntervalMs = ms(gaps.lastOrNull() ?: 0L),
            estimatedDropped = if (period <= 0) 0 else
                gaps.sumOf { maxOf(0L, (it + period / 2) / period - 1) }.toInt(),
            irregularIntervals = gaps.count { it > median * 3 / 2 },
            conversionP50Ms = pct(cost, 0.50),
            conversionP95Ms = pct(cost, 0.95),
        )
    }
}

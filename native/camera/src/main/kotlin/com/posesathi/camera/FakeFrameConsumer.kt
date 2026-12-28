package com.posesathi.camera

import com.posesathi.camera.core.FrameReport
import com.posesathi.camera.core.FrameStats
import java.util.concurrent.atomic.AtomicInteger

/** Stands in for Vision: counts and times frames, runs no ML. */
class FakeFrameConsumer(private val stats: FrameStats = FrameStats()) {
    private val delivered = AtomicInteger()
    val deliveredCount: Int get() = delivered.get()

    fun attach(camera: ExtendedCameraController) {
        camera.metricsListener = { stats.record(it.sensorTimestampNs, it.conversionNs) }
        camera.setFrameListener { bitmap, _ ->
            delivered.incrementAndGet()
            bitmap.recycle() // this consumer owns the bitmap
        }
    }

    fun report(): FrameReport = stats.report()
}

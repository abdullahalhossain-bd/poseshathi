package com.posesathi.vision.core

/** Raw detector output before validation. visibility is null when the detector did not report it. */
data class RawLandmark(val x: Float, val y: Float, val z: Float, val visibility: Float?)

/** All methods are called on the engine's single worker thread. */
interface PoseBackend<F> {
    /** Returns an empty list when no person is found. */
    fun detect(frame: F, timestampMs: Long): List<RawLandmark>
    fun close()
}

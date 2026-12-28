package com.posesathi.camera.core

/** Maps OrientationEventListener degrees to Surface.ROTATION_* (0..3). Returns null if unknown. */
fun surfaceRotationFor(deviceDegrees: Int): Int? = when {
    deviceDegrees < 0 -> null
    deviceDegrees % 360 in 45..134 -> 3   // ROTATION_270
    deviceDegrees % 360 in 135..224 -> 2  // ROTATION_180
    deviceDegrees % 360 in 225..314 -> 1  // ROTATION_90
    else -> 0
}

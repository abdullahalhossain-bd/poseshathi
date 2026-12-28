package com.posesathi.camera.core

/** Returns the index to apply, or null when the device has no exposure compensation. */
fun clampExposure(requested: Int, lower: Int, upper: Int): Int? =
    if (lower == 0 && upper == 0) null else requested.coerceIn(lower, upper)

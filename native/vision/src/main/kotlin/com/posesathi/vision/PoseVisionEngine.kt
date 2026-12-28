package com.posesathi.vision

import android.graphics.Bitmap

interface PoseVisionEngine {
    fun start(listener: (PoseFrameResult) -> Unit)
    fun process(bitmap: Bitmap, timestampMs: Long)
    fun close()
}

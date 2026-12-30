package com.posesathi.vision.android

enum class PoseDelegate { CPU, GPU }

/** VIDEO tracks across camera frames; IMAGE treats every bitmap independently (evaluation sets). */
enum class PoseRunningMode { VIDEO, IMAGE }

data class VisionConfig(
    val modelAssetPath: String = "pose_landmarker_lite.task",
    val delegate: PoseDelegate = PoseDelegate.CPU,
    val runningMode: PoseRunningMode = PoseRunningMode.VIDEO,
    val minDetectionConfidence: Float = 0.5f,
    val minPresenceConfidence: Float = 0.5f,
    val minTrackingConfidence: Float = 0.5f,
)

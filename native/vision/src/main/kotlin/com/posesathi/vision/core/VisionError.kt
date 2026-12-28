package com.posesathi.vision.core

enum class VisionErrorCode {
    MODEL_UNAVAILABLE,
    MODEL_INIT_FAILED,
    INVALID_INPUT,
    INFERENCE_FAILED,
    /** Reserved. A frame without a person is a normal result (empty list), not an error callback. */
    NO_POSE_DETECTED,
    RESOURCE_UNAVAILABLE,
    ENGINE_CLOSED,
    INTERNAL_ERROR,
}

data class VisionError(
    val code: VisionErrorCode,
    val message: String,
    val timestampMs: Long? = null,
    val cause: Throwable? = null,
)

class ModelUnavailableException(message: String, cause: Throwable? = null) : Exception(message, cause)

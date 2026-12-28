package com.posesathi.vision.core

import com.posesathi.vision.PoseFrameResult

/** Small dependency-free JSON writer for harness output and Coach fixtures. */
object ResultJson {
    fun encode(image: String, result: PoseFrameResult?, processingTimeMs: Double?, width: Int, height: Int, error: String? = null): String {
        val points = result?.landmarks.orEmpty().mapIndexed { i, l ->
            """{"index":$i,"x":${l.x},"y":${l.y},"z":${l.z},"visibility":${l.visibility}}"""
        }
        return buildString {
            append("{\"image\":").append(quote(image))
            append(",\"imageWidth\":").append(width).append(",\"imageHeight\":").append(height)
            append(",\"timestampMs\":").append(result?.timestampMs ?: "null")
            append(",\"detected\":").append(points.isNotEmpty())
            append(",\"landmarks\":[").append(points.joinToString(",")).append(']')
            append(",\"processingTimeMs\":").append(processingTimeMs ?: "null")
            append(",\"error\":").append(error?.let(::quote) ?: "null")
            append('}')
        }
    }

    fun quote(s: String): String = buildString {
        append('"')
        for (c in s) when {
            c == '"' || c == '\\' -> append('\\').append(c)
            c < ' ' -> append("\\u%04x".format(c.code))
            else -> append(c)
        }
        append('"')
    }
}

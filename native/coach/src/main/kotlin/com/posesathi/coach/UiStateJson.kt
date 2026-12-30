package com.posesathi.coach

import com.posesathi.vision.Landmark
import kotlin.math.roundToInt

/** PoseUiState payload for the Flutter EventChannel. Points are raw normalized [x, y]; UI mirrors and crops. */
object UiStateJson {
    fun encode(output: CoachOutput, landmarks: List<Landmark>): String {
        val name = when (output.state) {
            CoachState.Searching -> "searching"
            is CoachState.Aligning -> "aligning"
            CoachState.Holding -> "holding"
            CoachState.Capturing -> "capturing"
        }
        val hint = (output.state as? CoachState.Aligning)?.hint?.let(::quote) ?: "null"
        val score = output.score?.roundToInt()?.toString() ?: "null"
        val points = landmarks.joinToString(",") { "[${it.x},${it.y}]" }
        val checks = if (output.checks.isEmpty()) "" else ""","checks":[${output.checks.joinToString(",")}]"""
        return """{"state":"$name","hintText":$hint,"scorePercent":$score,"overlayPoints":[$points]$checks}"""
    }

    private fun quote(s: String): String = buildString {
        append('"')
        for (c in s) when {
            c == '"' || c == '\\' -> append('\\').append(c)
            c < ' ' -> append("\\u%04x".format(c.code))
            else -> append(c)
        }
        append('"')
    }
}

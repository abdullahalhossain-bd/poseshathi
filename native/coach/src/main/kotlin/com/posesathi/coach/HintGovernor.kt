package com.posesathi.coach

/**
 * Keeps advice from nagging. A hint does not flicker away and back, and one the person has not
 * followed for [patienceMs] in total is dropped until a new camera screen: it may be impossible
 * where they are, or the measurement may be wrong. Call from one thread.
 */
class HintGovernor(private val patienceMs: Long = 12000, private val clearMs: Long = 600) {
    private val shownFor = HashMap<String, Long>()
    private var active: String? = null
    private var seenAt = 0L
    private var last: Long? = null

    /** [problems] is in priority order; the result is the one to show, or null to let them be. */
    fun choose(problems: List<String>, now: Long): String? {
        val step = last?.let { (now - it).coerceIn(0, 500) } ?: 0
        last = now
        val open = problems.filter { (shownFor[it] ?: 0) < patienceMs }
        val current = active
        val next = when {
            current != null && (shownFor[current] ?: 0) >= patienceMs -> open.firstOrNull()
            current != null && current in problems -> { seenAt = now; current }
            // Gone for only a moment: keep showing it.
            current != null && now - seenAt < clearMs -> current
            else -> open.firstOrNull()
        }
        if (next != current) seenAt = now
        active = next
        if (next != null) shownFor[next] = (shownFor[next] ?: 0) + step
        return next
    }

    /** After a photo: what was given up on stays given up. */
    fun restart() {
        active = null
        last = null
    }
}

package com.posesathi.camera.core

import kotlin.coroutines.cancellation.CancellationException

const val MAX_BURST = 10

/** Thrown when any shot fails. [captured] holds the shots that were saved successfully. */
class BurstCaptureException(
    val requested: Int,
    val captured: List<Any>,
    cause: Throwable,
) : Exception("Burst failed after ${captured.size}/$requested shots: ${cause.message}", cause)

/** Takes [count] shots strictly one after another and stops at the first failure. */
suspend fun <T : Any> runBurst(count: Int, shoot: suspend (index: Int) -> T): List<T> {
    require(count in 1..MAX_BURST) { "count must be in 1..$MAX_BURST, was $count" }
    val done = ArrayList<T>(count)
    for (i in 0 until count) {
        try {
            done += shoot(i)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw BurstCaptureException(count, done.toList(), e)
        }
    }
    return done
}

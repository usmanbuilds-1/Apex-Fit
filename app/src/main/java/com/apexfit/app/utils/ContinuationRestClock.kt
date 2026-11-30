package com.apexfit.app.utils

/**
 * A locally observed rest interval. Both endpoints must come from the
 * same in-memory monotonic clock. Never recover an unobserved endpoint
 * from a wall-clock timestamp or treat lifting time as rest.
 */
internal object ContinuationRestClock {
    fun elapsedSeconds(startMs: Long, endMs: Long): Int? {
        if (startMs < 0L || endMs < startMs) return null
        val seconds = (endMs - startMs) / 1000L
        return seconds.takeIf { it in 0L..3600L }?.toInt()
    }
}

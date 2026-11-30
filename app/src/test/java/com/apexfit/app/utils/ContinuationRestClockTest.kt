package com.apexfit.app.utils

import org.junit.Assert.*
import org.junit.Test

class ContinuationRestClockTest {
    @Test fun elapsedUsesMonotonicEndpointsAndWholeObservedSeconds() {
        assertEquals(20, ContinuationRestClock.elapsedSeconds(1234L, 22234L))
        assertEquals(0, ContinuationRestClock.elapsedSeconds(1234L, 1999L))
        assertEquals(3600, ContinuationRestClock.elapsedSeconds(0L, 3_600_999L))
    }

    @Test fun invalidOrOutOfRangeIntervalsAreNotFabricatedOrClamped() {
        assertNull(ContinuationRestClock.elapsedSeconds(-1L, 1000L))
        assertNull(ContinuationRestClock.elapsedSeconds(5000L, 1000L))
        assertNull(ContinuationRestClock.elapsedSeconds(0L, 3_601_000L))
        assertNull(ContinuationRestClock.elapsedSeconds(0L, Long.MAX_VALUE))
    }
}

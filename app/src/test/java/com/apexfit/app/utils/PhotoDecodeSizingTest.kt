package com.apexfit.app.utils

import org.junit.Assert.*
import org.junit.Test

class PhotoDecodeSizingTest {
    @Test fun usesLargestPowerOfTwoSampleThatPreservesDisplayResolution() {
        assertEquals(4, PhotoDecodeSizing.sampleForDisplay(2048, 1024, 512))
        assertEquals(4, PhotoDecodeSizing.sampleForDisplay(1024, 2048, 512))
        assertEquals(2, PhotoDecodeSizing.sampleForDisplay(2048, 2048, 513))
        assertEquals(1, PhotoDecodeSizing.sampleForDisplay(480, 240, 512))
        assertEquals(1, PhotoDecodeSizing.sampleForDisplay(2048, 1024, 2048))
    }
    @Test fun noUpscalingOrUnderresolutionFromIntegerRounding() {
        for (width in listOf(1, 31, 480, 511, 512, 1025, 2048, 50000)) {
            for (target in listOf(1, 32, 128, 256, 512, 2048)) {
                val sample = PhotoDecodeSizing.sampleForDisplay(width, 1, target)
                assertTrue(sample > 0 && sample and (sample - 1) == 0)
                if (width >= target) assertTrue(width / sample >= target)
                assertTrue(width.toLong() / (sample.toLong() * 2) < target)
            }
        }
        assertTrue(runCatching { PhotoDecodeSizing.sampleForDisplay(0, 10, 5) }.isFailure)
    }
}

package com.apexfit.app.utils

/** Largest power-of-two sample that preserves the requested longest-edge resolution.
 * Use actual pixel bounds, not dp, and never upscale a small original.
 */
internal object PhotoDecodeSizing {
    fun sampleForDisplay(width: Int, height: Int, targetLongestEdge: Int): Int {
        require(width > 0 && height > 0 && targetLongestEdge > 0)
        val longest = maxOf(width, height)
        var sample = 1
        while (longest.toLong() / (sample.toLong() * 2) >= targetLongestEdge) sample *= 2
        return sample
    }
}

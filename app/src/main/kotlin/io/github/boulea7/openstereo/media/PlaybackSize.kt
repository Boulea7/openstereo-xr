// OPENSTEREO-VENDOR: from pico-space-pro-kit examples/stereo-viewer @ 9e9a46cba8776debb04727265efb6d02314850a3 (MIT, Copyright (c) 2026 Boulea7); package relocated; logic unchanged.
package io.github.boulea7.openstereo.media

/** Selects a video frame's long edge from measured processing time, excluding scheduled idle time. */
internal class PlaybackSize {
    private val sizes = intArrayOf(256, 320, 384, 448, 512, 640)
    private var level = 2
    val edge: Int get() = sizes[level]

    private val samples = IntArray(8)
    private var count = 0
    private var cursor = 0
    private var skipFirst = true
    private var fastWindows = 0
    private var slowWindows = 0
    private var promotionCost = 0.0
    private val retryBelow = DoubleArray(sizes.size) { Double.POSITIVE_INFINITY }

    fun reset() {
        level = 2
        promotionCost = 0.0
        retryBelow.fill(Double.POSITIVE_INFINITY)
        clearWindow()
    }

    fun record(elapsedMs: Long) {
        if (elapsedMs <= 0L) return
        if (skipFirst) {
            skipFirst = false
            return
        }
        samples[cursor] = elapsedMs.coerceAtMost(250L).toInt()
        cursor = (cursor + 1) % samples.size
        if (count < samples.size) count++
        if (count < samples.size) return

        var total = 0
        var fastest = Int.MAX_VALUE
        var slowest = 0
        var late = 0
        for (ms in samples) {
            total += ms
            fastest = minOf(fastest, ms)
            slowest = maxOf(slowest, ms)
            if (ms * 24 > 1000) late++
        }
        val mean = (total - fastest - slowest).toDouble() / (samples.size - 2)
        val overBudget = late >= 3 && mean > 1000.0 / 24
        slowWindows = if (overBudget) minOf(5, slowWindows + 1) else 0
        if (level > 0 && overBudget && (late >= 5 || slowWindows == 5)) {
            // A failed promotion should not repeat every few seconds on the same stream.
            if (promotionCost > 0.0) retryBelow[level - 1] = promotionCost * 0.82
            promotionCost = 0.0
            level--
            clearWindow()
            return
        }
        if (level == sizes.lastIndex) return
        val edgeRatio = sizes[level].toDouble() / sizes[level + 1]
        val headroom = minOf(27.0, 36.0 * edgeRatio * edgeRatio, retryBelow[level])
        fastWindows = if (late <= 1 && mean < headroom) fastWindows + 1 else 0
        // 25 consecutive overlapping eight-frame windows cover 32 distinct frames.
        if (fastWindows >= 25) {
            promotionCost = mean
            level++
            clearWindow()
        }
    }

    private fun clearWindow() {
        count = 0
        cursor = 0
        fastWindows = 0
        slowWindows = 0
        skipFirst = true
    }
}

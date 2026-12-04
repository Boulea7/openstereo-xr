package io.github.boulea7.openstereo.core

import kotlin.math.ceil

internal data class InferenceStats(val p50Ms: Long, val p95Ms: Long, val depthFps: Float)

internal class InferenceWindow {
    private val samples = ArrayDeque<Pair<Long, Long>>()

    fun clear() = samples.clear()

    fun add(finishedMs: Long, elapsedMs: Long): InferenceStats {
        if (samples.size == 30) samples.removeFirst()
        samples.addLast(finishedMs to elapsedMs)
        val ordered = samples.map { it.second }.sorted()
        fun percentile(p: Double) = ordered[ceil(p * ordered.size).toInt() - 1]
        val span = finishedMs - samples.first().first
        val fps = if (span > 0) 1000f * (samples.size - 1) / span else 0f
        return InferenceStats(percentile(.5), percentile(.95), fps)
    }
}

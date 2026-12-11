package com.brojac5246.joydance

import java.util.ArrayDeque

internal data class ScoringBatch(
    val timestamp: Long,
    val samples: List<JoyConAcceleration>,
)

internal class ScoringDataBuffer {
    private val samples = ArrayDeque<JoyConAcceleration>()
    private var nextTimestamp = 0L

    @Synchronized
    fun reset() {
        samples.clear()
        nextTimestamp = 0L
    }

    @Synchronized
    fun clear() {
        samples.clear()
    }

    @Synchronized
    fun addAll(newSamples: List<JoyConAcceleration>) {
        samples.addAll(newSamples)
    }

    @Synchronized
    fun takeBatch(maxSamples: Int): ScoringBatch? {
        require(maxSamples > 0) { "maxSamples must be positive" }
        if (samples.isEmpty()) return null

        val batchSamples = ArrayList<JoyConAcceleration>(minOf(samples.size, maxSamples))
        repeat(minOf(samples.size, maxSamples)) {
            batchSamples += samples.removeFirst()
        }
        val batch = ScoringBatch(nextTimestamp, batchSamples)
        nextTimestamp += batchSamples.size
        return batch
    }
}

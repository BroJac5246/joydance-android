package com.brojac5246.joydance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ScoringDataBufferTest {
    @Test
    fun batchesSamplesWithContinuousSampleTimestamps() {
        val buffer = ScoringDataBuffer()
        val samples = (0..11).map { JoyConAcceleration(it.toDouble(), 0.0, 1.0) }
        buffer.addAll(samples)

        val firstBatch = buffer.takeBatch(10)!!
        val secondBatch = buffer.takeBatch(10)!!

        assertEquals(0L, firstBatch.timestamp)
        assertEquals(10, firstBatch.samples.size)
        assertEquals(10L, secondBatch.timestamp)
        assertEquals(listOf(samples[10], samples[11]), secondBatch.samples)
        assertNull(buffer.takeBatch(10))
    }

    @Test
    fun resetRestartsTimestampAndClearDiscardsPendingSamples() {
        val buffer = ScoringDataBuffer()
        buffer.addAll(listOf(JoyConAcceleration(1.0, 2.0, 3.0)))
        assertEquals(0L, buffer.takeBatch(10)!!.timestamp)
        buffer.addAll(listOf(JoyConAcceleration(4.0, 5.0, 6.0)))
        buffer.reset()
        buffer.addAll(listOf(JoyConAcceleration(7.0, 8.0, 9.0)))

        assertEquals(0L, buffer.takeBatch(10)!!.timestamp)
        buffer.addAll(listOf(JoyConAcceleration(1.0, 2.0, 3.0)))
        buffer.clear()
        assertNull(buffer.takeBatch(10))
    }
}

package dev.smartalarm.watch.motionsensing

import org.junit.Assert.assertEquals
import org.junit.Test

class EpochAggregatorTest {
    private val t0 = 1_765_500_000_000L - 1_765_500_000_000L % 60_000 // a minute boundary
    private val epochs = mutableListOf<Epoch>()
    private val agg = EpochAggregator { epochs += it }

    private fun still(at: Long) = agg.add(at, 0f, 6f, 7.757f) // tilted wrist, ‖a‖ ≈ g
    private fun moving(at: Long) = agg.add(at, 0f, 0f, 11f)   // ‖a‖ − g ≈ 1.2 m/s²

    @Test
    fun stillSamplesGiveZeroActivity() {
        repeat(10) { still(t0 + it * 100L) }
        agg.flush()
        assertEquals(listOf(Epoch(t0, 0)), epochs)
    }

    @Test
    fun halfMovingSamplesGive500() {
        repeat(5) { still(t0 + it * 100L) }
        repeat(5) { moving(t0 + 500 + it * 100L) }
        agg.flush()
        assertEquals(listOf(Epoch(t0, 500)), epochs)
    }

    @Test
    fun sampleFromNextMinuteClosesEpochAlignedToMinute() {
        still(t0 + 30_000)
        moving(t0 + 59_999)
        assertEquals(emptyList<Epoch>(), epochs)

        still(t0 + 60_000)
        assertEquals(listOf(Epoch(t0, 500)), epochs)
    }

    @Test
    fun minutesWithoutSamplesProduceNoEpoch() {
        still(t0)
        moving(t0 + 3 * 60_000 + 5)
        agg.flush()
        assertEquals(listOf(Epoch(t0, 0), Epoch(t0 + 3 * 60_000, 1000)), epochs)
    }

    @Test
    fun flushClosesPartialEpochOnceAndIsNoOpWhenEmpty() {
        agg.flush()
        moving(t0 + 10)
        agg.flush()
        agg.flush()
        assertEquals(listOf(Epoch(t0, 1000)), epochs)
    }
}

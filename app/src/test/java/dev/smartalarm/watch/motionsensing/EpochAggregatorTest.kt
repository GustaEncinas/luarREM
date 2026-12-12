package dev.smartalarm.watch.motionsensing

import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Test

class EpochAggregatorTest {
    private val t0 = 1_765_500_000_000L - 1_765_500_000_000L % 60_000 // a minute boundary
    private val epochs = mutableListOf<Epoch>()
    private val agg = EpochAggregator { epochs += it }

    private fun still(at: Long) = agg.add(at, 0f, 6f, 7.757f)  // tilted wrist, ‖a‖ ≈ g
    private fun turned(at: Long) = agg.add(at, 0f, 7.757f, 6f) // same ‖a‖, ≈ 2.5 m/s² away from still

    @Test
    fun stillSamplesGiveZeroActivity() {
        repeat(10) { still(t0 + it * 100L) }
        agg.flush()
        assertEquals(listOf(Epoch(t0, 0)), epochs)
    }

    @Test
    fun slowRotationWithConstantMagnitude_countsAsMovement() {
        // Wrist rolling over: ‖a‖ stays exactly g, but gravity turns 9° per sample in the y–z plane.
        val g = 9.80665
        repeat(10) {
            val rad = Math.toRadians(9.0 * it)
            agg.add(t0 + it * 100L, 0f, (g * sin(rad)).toFloat(), (g * cos(rad)).toFloat())
        }
        agg.flush()
        assertEquals(listOf(Epoch(t0, 900)), epochs) // every sample but the first moved
    }

    @Test
    fun halfMovingSamplesGive500() {
        repeat(5) { still(t0 + it * 100L) }
        // Alternating poses: each of these 5 differs from the sample before it.
        repeat(5) { if (it % 2 == 0) turned(t0 + 500 + it * 100L) else still(t0 + 500 + it * 100L) }
        agg.flush()
        assertEquals(listOf(Epoch(t0, 500)), epochs)
    }

    @Test
    fun firstSampleOfRunIsNotCountedAsMoved() {
        agg.add(t0, 0f, 0f, 30f) // a hard jolt, but there is nothing to compare it with
        agg.flush()
        assertEquals(listOf(Epoch(t0, 0)), epochs)
    }

    @Test
    fun previousSampleCarriesAcrossEpochBoundary() {
        still(t0 + 59_900)
        turned(t0 + 60_000) // only sample of the new minute, compared with the last one of the old
        agg.flush()
        assertEquals(listOf(Epoch(t0, 0), Epoch(t0 + 60_000, 1000)), epochs)
    }

    @Test
    fun sampleFromNextMinuteClosesEpochAlignedToMinute() {
        still(t0 + 30_000)
        turned(t0 + 59_999)
        assertEquals(emptyList<Epoch>(), epochs)

        still(t0 + 60_000)
        assertEquals(listOf(Epoch(t0, 500)), epochs)
    }

    @Test
    fun minutesWithoutSamplesProduceNoEpoch() {
        still(t0)
        turned(t0 + 3 * 60_000 + 5)
        agg.flush()
        assertEquals(listOf(Epoch(t0, 0), Epoch(t0 + 3 * 60_000, 1000)), epochs)
    }

    @Test
    fun flushClosesPartialEpochOnceAndIsNoOpWhenEmpty() {
        agg.flush()
        still(t0 + 10)
        turned(t0 + 20)
        agg.flush()
        agg.flush()
        assertEquals(listOf(Epoch(t0, 500)), epochs)
    }
}

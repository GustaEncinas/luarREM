package dev.smartalarm.watch.wakealarm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WaveformTest {
    private val w = rampWaveform()

    @Test
    fun `timings and amplitudes pair up and repeat index is inside them`() {
        assertEquals(w.timings.size, w.amplitudes.size)
        assertTrue(w.repeat in w.timings.indices)
    }

    @Test
    fun `ramp lasts about 60 s before the repeating part`() {
        assertTrue(w.timings.take(w.repeat).sum() in 55_000L..65_000L)
    }

    @Test
    fun `pulses rise from soft to max and never go down`() {
        val pulses = w.amplitudes.filterIndexed { i, _ -> i < w.repeat && i % 2 == 0 }
        assertTrue(pulses.first() in 1..254)
        assertEquals(255, pulses.last())
        assertTrue(pulses.zipWithNext().all { (a, b) -> b >= a })
    }

    @Test
    fun `pauses between pulses are silent`() {
        assertTrue(w.amplitudes.filterIndexed { i, _ -> i % 2 == 1 }.all { it == 0 })
    }

    @Test
    fun `repeating part is a max pulse then a pause`() {
        assertEquals(listOf(255, 0), w.amplitudes.drop(w.repeat))
        assertTrue(w.timings.drop(w.repeat).all { it > 0 })
    }
}

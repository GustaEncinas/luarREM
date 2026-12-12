package dev.smartalarm.watch.motionsensing

import kotlin.math.abs
import kotlin.math.sqrt

/** Standard gravity, m/s². */
const val GRAVITY = 9.80665f

/**
 * A sample counts as "moved" when |‖a‖ − g| exceeds this, in m/s².
 * Calibration knob: tune against real-night CSVs.
 */
const val MOVEMENT_THRESHOLD = 0.3f

/**
 * Pure (no android.*) accelerometer → per-minute [Epoch] aggregation.
 * Epoch = wall-clock minute; it closes when a sample from a later minute arrives or on [flush].
 * Minutes with no samples produce no epoch.
 */
class EpochAggregator(private val onEpoch: (Epoch) -> Unit) {
    private var startMillis = 0L
    private var total = 0
    private var moved = 0

    fun add(wallMillis: Long, x: Float, y: Float, z: Float) {
        val minute = wallMillis - wallMillis.mod(60_000L)
        if (total > 0 && minute != startMillis) flush()
        startMillis = minute
        total++
        if (abs(sqrt(x * x + y * y + z * z) - GRAVITY) > MOVEMENT_THRESHOLD) moved++
    }

    /** Closes the current epoch, if any. Safe to call repeatedly. */
    fun flush() {
        if (total == 0) return
        val epoch = Epoch(startMillis, moved * 1000 / total)
        total = 0
        moved = 0
        onEpoch(epoch) // after the reset, so a callback that calls flush() again is a no-op
    }
}

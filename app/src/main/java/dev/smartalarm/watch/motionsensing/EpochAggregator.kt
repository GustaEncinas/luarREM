package dev.smartalarm.watch.motionsensing

import kotlin.math.sqrt

/**
 * A sample counts as "moved" when ‖a_t − a_{t−1}‖ (vector change since the previous sample) exceeds this, in m/s².
 * Catches jolts and posture/orientation changes alike. Calibration knob: tune against real-night CSVs.
 */
const val MOVEMENT_THRESHOLD = 0.3f

/**
 * Pure (no android.*) accelerometer → per-minute [Epoch] aggregation.
 * activity = ‰ of samples that differ from the previous one by more than [MOVEMENT_THRESHOLD]; the very first
 * sample has no previous and never counts, and the previous sample carries across epochs.
 * Epoch = wall-clock minute; it closes when a sample from a later minute arrives or on [flush].
 * Minutes with no samples produce no epoch.
 */
class EpochAggregator(private val onEpoch: (Epoch) -> Unit) {
    private var startMillis = 0L
    private var total = 0
    private var moved = 0
    private var hasPrev = false
    private var px = 0f
    private var py = 0f
    private var pz = 0f

    fun add(wallMillis: Long, x: Float, y: Float, z: Float) {
        val minute = wallMillis - wallMillis.mod(60_000L)
        if (total > 0 && minute != startMillis) flush()
        startMillis = minute
        total++
        val dx = x - px
        val dy = y - py
        val dz = z - pz
        if (hasPrev && sqrt(dx * dx + dy * dy + dz * dz) > MOVEMENT_THRESHOLD) moved++
        hasPrev = true
        px = x
        py = y
        pz = z
    }

    /** Closes the current epoch, if any. Safe to call repeatedly. Keeps the previous sample. */
    fun flush() {
        if (total == 0) return
        val epoch = Epoch(startMillis, moved * 1000 / total)
        total = 0
        moved = 0
        onEpoch(epoch) // after the reset, so a callback that calls flush() again is a no-op
    }
}

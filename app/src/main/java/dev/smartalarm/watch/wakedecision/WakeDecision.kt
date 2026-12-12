package dev.smartalarm.watch.wakedecision

import dev.smartalarm.watch.motionsensing.Epoch

// ponytail: thresholds are initial guesses, calibrate with real CSV nights.
data class WakeConfig(
    val windowMillis: Long = 30 * 60_000L, // window before the ceiling
    val stillMax: Int = 10,                // per-mille: "still" epoch
    val moveMin: Int = 50,                 // per-mille: light-sleep movement / micro-arousal
    val onsetStillEpochs: Int = 15,        // consecutive still epochs = fell asleep
)

object WakeDecision {
    private const val EPOCH_MILLIS = 60_000L

    /** Start of the first run of [WakeConfig.onsetStillEpochs] gap-free still epochs, or null. */
    fun sleepOnset(epochs: List<Epoch>, cfg: WakeConfig = WakeConfig()): Long? {
        var runStart = 0
        for (i in epochs.indices) {
            val e = epochs[i]
            val contiguous = i > runStart && e.startMillis == epochs[i - 1].startMillis + EPOCH_MILLIS
            if (e.activity > cfg.stillMax) { runStart = i + 1; continue }
            if (!contiguous) runStart = i
            if (i - runStart + 1 >= cfg.onsetStillEpochs) return epochs[runStart].startMillis
        }
        return null
    }

    /** Inside [ceiling - window, ceiling), after onset, and the last epoch (in window) shows movement. */
    fun shouldWakeNow(
        epochs: List<Epoch>, nowMillis: Long, ceilingMillis: Long, cfg: WakeConfig = WakeConfig(),
    ): Boolean {
        val windowStart = ceilingMillis - cfg.windowMillis
        if (nowMillis < windowStart || nowMillis >= ceilingMillis) return false
        val last = epochs.lastOrNull() ?: return false
        return last.startMillis >= windowStart && last.activity >= cfg.moveMin &&
            sleepOnset(epochs, cfg) != null
    }
}

package dev.smartalarm.watch.wakealarm

// Calibration knobs for the wake-up vibration (tune on the wrist, not here).
private const val RAMP_MILLIS = 60_000L
private const val PULSE_ON_MILLIS = 800L
private const val PULSE_OFF_MILLIS = 400L
private const val MIN_AMPLITUDE = 40
private const val MAX_AMPLITUDE = 255

/** Arguments for `VibrationEffect.createWaveform(timings, amplitudes, repeat)`. */
internal class Waveform(val timings: LongArray, val amplitudes: IntArray, val repeat: Int)

/**
 * On/off pulses whose amplitude rises linearly from soft to max over ~[RAMP_MILLIS], then one max
 * pulse + pause that repeats until cancelled. Pauses are 0 so each pulse starts/ends at zero, as the
 * haptics guide recommends. On a motor without amplitude control every pulse plays at max
 * (https://developer.android.com/develop/ui/views/haptics/custom-haptic-effects#pattern_with_fallback),
 * which is still a valid alarm, so no separate fallback pattern.
 */
internal fun rampWaveform(): Waveform {
    val steps = (RAMP_MILLIS / (PULSE_ON_MILLIS + PULSE_OFF_MILLIS)).toInt()
    val size = 2 * steps + 2 // ramp pulses+pauses, then the repeating max pulse+pause
    val timings = LongArray(size) { if (it % 2 == 0) PULSE_ON_MILLIS else PULSE_OFF_MILLIS }
    val amplitudes = IntArray(size) {
        if (it % 2 == 1) 0
        else MIN_AMPLITUDE + (MAX_AMPLITUDE - MIN_AMPLITUDE) * minOf(it / 2, steps - 1) / (steps - 1)
    }
    return Waveform(timings, amplitudes, repeat = 2 * steps)
}

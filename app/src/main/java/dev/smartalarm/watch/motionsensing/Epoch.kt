package dev.smartalarm.watch.motionsensing

/**
 * One minute of wrist movement. Shared contract between motion-sensing (producer)
 * and wake-decision (consumer) — see spec/SPEC-motion-sensing.md.
 *
 * @property startMillis wall-clock start of the epoch (epoch millis, aligned to the minute).
 * @property activity per-mille (0..1000) of accelerometer samples in this epoch whose
 *   |‖a‖ − g| exceeded the movement threshold. Rate-independent by construction.
 */
data class Epoch(val startMillis: Long, val activity: Int)

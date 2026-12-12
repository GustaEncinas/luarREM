package dev.smartalarm.watch.sleepsession

import java.time.LocalTime
import java.time.ZonedDateTime

/** Stored ceiling when there is no session. */
internal const val NO_SESSION = 0L

/** After a reboot, a ceiling missed by less than this still rings (late); older ones are dropped. */
internal const val LATE_RING_MILLIS = 10 * 60_000L

/**
 * Next occurrence of [time] strictly after [now], in [now]'s zone: today, or tomorrow if it is
 * now or already past. Built from the date (not now + 1 day) so a DST gap on one day doesn't leak
 * into the next; a time inside a gap is shifted forward by the gap (ZonedDateTime's rule).
 */
internal fun nextCeiling(now: ZonedDateTime, time: LocalTime): ZonedDateTime {
    val today = now.toLocalDate().atTime(time).atZone(now.zone)
    return if (today.isAfter(now)) today else now.toLocalDate().plusDays(1).atTime(time).atZone(now.zone)
}

internal enum class BootAction { RESUME, RING, CLEAR }

/** What BOOT_COMPLETED does with the saved [ceilingMillis] ([NO_SESSION] = none) at [nowMillis]. */
internal fun bootAction(ceilingMillis: Long, nowMillis: Long): BootAction = when {
    nowMillis < ceilingMillis -> BootAction.RESUME
    nowMillis - ceilingMillis < LATE_RING_MILLIS -> BootAction.RING
    else -> BootAction.CLEAR
}

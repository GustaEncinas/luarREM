package dev.smartalarm.watch.sleepsession

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.edit
import dev.smartalarm.watch.wakealarm.WakeAlarm
import dev.smartalarm.watch.wakedecision.WakeConfig
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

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

/** What the boot broadcasts do with the saved [ceilingMillis] ([NO_SESSION] = none) at [nowMillis]. */
internal fun bootAction(ceilingMillis: Long, nowMillis: Long): BootAction = when {
    nowMillis < ceilingMillis -> BootAction.RESUME
    nowMillis - ceilingMillis < LATE_RING_MILLIS -> BootAction.RING
    else -> BootAction.CLEAR
}

/** [millis] as local wall-clock text, e.g. pattern "HH:mm". */
internal fun local(millis: Long, pattern: String): String =
    Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern(pattern))

/**
 * Session state in SharedPreferences, the source of truth for the screen, the service and the boot
 * receiver: the ceiling (present = session active), the last picked time and a debug-only window.
 */
object SleepSession {
    private const val KEY_CEILING = "ceiling"
    private const val KEY_TIME = "time_of_day_s"
    private const val KEY_DEBUG_WINDOW = "debug_window_min"

    // Device-protected: BootReceiver reads it on LOCKED_BOOT_COMPLETED, before the first unlock.
    // https://developer.android.com/privacy-and-security/direct-boot
    private fun prefs(c: Context) =
        c.createDeviceProtectedStorageContext().getSharedPreferences("sleep_session", Context.MODE_PRIVATE)

    fun ceiling(c: Context): Long = prefs(c).getLong(KEY_CEILING, NO_SESSION)

    /** Last picked ceiling time, 06:00 the first time. */
    fun lastTime(c: Context): LocalTime =
        LocalTime.ofSecondOfDay(prefs(c).getInt(KEY_TIME, 6 * 3600).toLong())

    /** WakeConfig() unless this session was started with a debug window (see MainActivity). */
    fun wakeConfig(c: Context): WakeConfig {
        val debugMin = prefs(c).getInt(KEY_DEBUG_WINDOW, 0)
        return if (debugMin > 0) WakeConfig(windowMillis = debugMin * 60_000L, onsetStillEpochs = 1) else WakeConfig()
    }

    /** "Dormir". The ceiling alarm comes first, so it exists whatever fails after it. */
    fun start(c: Context, time: LocalTime, debugWindowMin: Int) {
        val ceiling = nextCeiling(ZonedDateTime.now(), time).toInstant().toEpochMilli()
        WakeAlarm.schedule(c, ceiling)
        prefs(c).edit {
            putLong(KEY_CEILING, ceiling)
            putInt(KEY_TIME, time.toSecondOfDay())
            putInt(KEY_DEBUG_WINDOW, debugWindowMin)
        }
        c.startForegroundService(Intent(c, SleepSessionService::class.java))
    }

    /** "Cancelar": with wake-alarm's "Parar", the only paths that remove the ceiling alarm. */
    fun cancel(c: Context) {
        WakeAlarm.cancel(c)
        clear(c)
        c.stopService(Intent(c, SleepSessionService::class.java))
    }

    fun clear(c: Context) = prefs(c).edit { remove(KEY_CEILING).remove(KEY_DEBUG_WINDOW) }
}

/**
 * Alarms are wiped when the device shuts down
 * (https://developer.android.com/develop/background-work/services/alarms#boot), so re-arm the saved
 * ceiling and restart recording; a ceiling missed while off rings late (< 10 min) or is dropped.
 * BOOT_COMPLETED may start foreground services, and `health` is not among the types Android 15
 * blocks from it: https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start#background-start-restriction-exemptions
 * https://developer.android.com/about/versions/15/behavior-changes-15#fgs-boot-completed
 *
 * With a screen lock BOOT_COMPLETED only arrives after the first unlock, so the alarm part also runs
 * on LOCKED_BOOT_COMPLETED (direct-boot-aware receiver, wake-alarm components and session prefs).
 * Recording writes credential-encrypted files, so it starts only on BOOT_COMPLETED, which repeats the
 * alarm part harmlessly (same PendingIntent replaces the alarm).
 * https://developer.android.com/privacy-and-security/direct-boot
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val unlocked = intent.action == Intent.ACTION_BOOT_COMPLETED
        if (!unlocked && intent.action != Intent.ACTION_LOCKED_BOOT_COMPLETED) return
        val ceiling = SleepSession.ceiling(context)
        when (bootAction(ceiling, System.currentTimeMillis())) {
            BootAction.RESUME -> {
                WakeAlarm.schedule(context, ceiling) // first, as in start()
                if (unlocked) context.startForegroundService(Intent(context, SleepSessionService::class.java))
            }
            BootAction.RING -> {
                WakeAlarm.ringNow(context)
                SleepSession.clear(context)
            }
            BootAction.CLEAR -> SleepSession.clear(context)
        }
    }
}

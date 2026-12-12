package dev.smartalarm.watch.wakealarm

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.ForegroundServiceStartNotAllowedException
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.os.PowerManager

/** The ring silences itself after this long without "Parar". */
internal const val RING_TIMEOUT_MILLIS = 10 * 60_000L

object WakeAlarm {
    // Lint only knows SCHEDULE_EXACT_ALARM; alarm-clock apps may declare USE_EXACT_ALARM instead,
    // granted at install and not revocable, so no canScheduleExactAlarms() check is needed.
    // https://developer.android.com/develop/background-work/services/alarms#exact-permission-declare
    /** Agenda (ou reagenda, substituindo) o alarme em [atMillis] via AlarmManager.setAlarmClock. */
    @SuppressLint("MissingPermission")
    fun schedule(context: Context, atMillis: Long) {
        // Exact even in Doze, and the fired alarm may start a foreground service from the background:
        // https://developer.android.com/reference/android/app/AlarmManager#setAlarmClock(android.app.AlarmManager.AlarmClockInfo,%20android.app.PendingIntent)
        // Same PendingIntent every time, so a new call replaces the previous alarm.
        val show = PendingIntent.getActivity(
            context, 0,
            context.packageManager.getLaunchIntentForPackage(context.packageName)
                ?: Intent(context, AlarmActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE,
        )
        context.getSystemService(AlarmManager::class.java)
            .setAlarmClock(AlarmManager.AlarmClockInfo(atMillis, show), alarmIntent(context))
    }

    /** Cancela o alarme agendado. Não para um alarme que já está tocando. */
    fun cancel(context: Context) {
        context.getSystemService(AlarmManager::class.java).cancel(alarmIntent(context))
    }

    /** Cancela o agendado e começa a tocar imediatamente (antecipação). */
    fun ringNow(context: Context) {
        cancel(context)
        try {
            startRinging(context) // allowed while the app is visible / has a FGS started while visible
        } catch (_: ForegroundServiceStartNotAllowedException) {
            // Background (e.g. the session service was restarted by the system): go through an exact
            // alarm, which is exempt from the FGS start restriction. AlarmManager clamps it ~5 s ahead.
            // https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start#background-start-restriction-exemptions
            schedule(context, System.currentTimeMillis())
        }
    }

    internal fun startRinging(context: Context) {
        // AlarmManager only holds its wake lock during onReceive; keep the CPU up until the service
        // takes over (released in AlarmService.onDestroy).
        // https://developer.android.com/reference/android/app/AlarmManager
        wakeLock(context).acquire(RING_TIMEOUT_MILLIS + 60_000L)
        context.startForegroundService(Intent(context, AlarmService::class.java))
    }

    private var wakeLock: PowerManager.WakeLock? = null

    @Synchronized
    internal fun wakeLock(context: Context): PowerManager.WakeLock = wakeLock
        ?: context.getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "SmartAlarm:ring")
            .apply { setReferenceCounted(false) }
            .also { wakeLock = it }

    private fun alarmIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context, 0, Intent(context, AlarmReceiver::class.java), PendingIntent.FLAG_IMMUTABLE,
    )
}

/** Fired by the alarm clock; vibration starts here, independent of any Activity. */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = WakeAlarm.startRinging(context)
}

/**
 * adb hook for the on-device checks, e.g.
 * `adb shell am broadcast -n dev.smartalarm.watch/.wakealarm.DebugReceiver -a schedule --ei in_seconds 120`
 * (actions: schedule, cancel, ring_now). Only holders of DUMP (the adb shell) can send it
 * (android:permission in the manifest), and it does nothing in a non-debuggable build.
 */
class DebugReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if ((context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) == 0) return
        when (intent.action) {
            "schedule" -> WakeAlarm.schedule(
                context, System.currentTimeMillis() + intent.getIntExtra("in_seconds", 120) * 1000L,
            )
            "cancel" -> WakeAlarm.cancel(context)
            "ring_now" -> WakeAlarm.ringNow(context)
        }
    }
}

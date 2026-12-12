package dev.smartalarm.watch.wakealarm

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.VibratorManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.smartalarm.watch.R

private const val ACTION_STOP = "dev.smartalarm.watch.wakealarm.STOP"
private const val CHANNEL_ID = "wake_alarm"
private const val NOTIFICATION_ID = 1

/**
 * Rings: vibrates, shows the alarm notification and opens [AlarmActivity]. Runs as a
 * `systemExempted` foreground service, the type allowed for apps holding USE_EXACT_ALARM:
 * https://developer.android.com/develop/background-work/services/fgs/service-types#system-exempted
 * Stops on "Parar" (activity or notification action), which also cancels the scheduled ceiling, or
 * after [RING_TIMEOUT_MILLIS], which leaves it, so an early ring that times out still gets the ceiling.
 */
class AlarmService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private val vibrator by lazy { getSystemService(VibratorManager::class.java).defaultVibrator }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            WakeAlarm.cancel(this) // "Parar" = woke up: the ceiling goes too (the timeout below does not)
            stopSelf()
            return START_NOT_STICKY
        }
        startForeground(NOTIFICATION_ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED)
        // (Re)start the timeout on every ring request: the ceiling firing during an early ring rings a
        // full RING_TIMEOUT_MILLIS from the ceiling. startRinging re-acquired the wake lock just before,
        // with a fresh timeout, so it covers the extension.
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed({ stopSelf() }, RING_TIMEOUT_MILLIS)
        if (ringing) return START_NOT_STICKY // ringNow / another alarm while ringing: no duplicate
        ringing = true
        val w = rampWaveform()
        // USAGE_ALARM: background apps must declare an alarm/ringtone usage to vibrate.
        // https://developer.android.com/reference/android/os/Vibrator#vibrate(android.os.VibrationEffect,%20android.os.VibrationAttributes)
        vibrator.vibrate(
            VibrationEffect.createWaveform(w.timings, w.amplitudes, w.repeat),
            VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM),
        )
        // Wear OS has no full-screen intents, so start the screen directly. Background activity
        // starts are only allowed with SYSTEM_ALERT_WINDOW granted, once, via
        // `adb shell appops set dev.smartalarm.watch SYSTEM_ALERT_WINDOW allow`; without it this
        // is silently blocked and the notification ("Parar" action, tap opens this screen) is the UI.
        // https://developer.android.com/training/wearables/notifications
        // https://developer.android.com/guide/components/activities/secure-bal#exceptions
        startActivity(Intent(this, AlarmActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        vibrator.cancel()
        ringing = false
        stopForeground(STOP_FOREGROUND_REMOVE)
        WakeAlarm.wakeLock(this).release()
        super.onDestroy()
    }

    private fun notification(): Notification {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Alarme", NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(null, null) // the service does the vibrating; the channel adds nothing
                enableVibration(false)
            },
        )
        val stop = PendingIntent.getService(
            this, 0, Intent(this, AlarmService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE,
        )
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, AlarmActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_moon)
            .setContentTitle("Alarme")
            .setCategory(Notification.CATEGORY_ALARM)
            .setOngoing(true)
            .setContentIntent(open)
            .addAction(Notification.Action.Builder(null as Icon?, "Parar", stop).build())
            .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    companion object {
        /** Compose state so [AlarmActivity] closes itself when the ring ends, whatever ended it. */
        var ringing by mutableStateOf(false)
            private set
    }
}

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

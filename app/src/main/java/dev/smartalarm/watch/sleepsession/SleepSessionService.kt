package dev.smartalarm.watch.sleepsession

import android.app.ForegroundServiceStartNotAllowedException
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.util.Log
import dev.smartalarm.watch.R
import dev.smartalarm.watch.motionsensing.Epoch
import dev.smartalarm.watch.motionsensing.MotionRecorder
import dev.smartalarm.watch.wakealarm.WakeAlarm
import dev.smartalarm.watch.wakedecision.WakeConfig
import dev.smartalarm.watch.wakedecision.WakeDecision
import java.io.File

private const val TAG = "SleepSession"
private const val CHANNEL_ID = "sleep_session"
private const val NOTIFICATION_ID = 2 // wake-alarm's AlarmService uses 1

/** Epochs from a night CSV (`start_iso,start_millis,activity`); the header and malformed lines are skipped. */
internal fun parseEpochs(lines: List<String>): List<Epoch> = lines.mapNotNull { line ->
    val f = line.split(',')
    val start = f.getOrNull(1)?.toLongOrNull()
    val activity = f.getOrNull(2)?.toIntOrNull()
    if (f.size == 3 && start != null && activity != null) Epoch(start, activity) else null
}

/**
 * The night: records motion and, for each epoch (in order, as the batches arrive), asks
 * [WakeDecision] whether to ring early ([WakeAlarm.ringNow], which leaves the ceiling alarm in place).
 * Never touches the ceiling alarm. Reads the session from [SleepSession], so a system restart
 * (START_REDELIVER_INTENT) or a boot restart resumes with the same ceiling.
 *
 * Foreground type `health` ("long-running use cases to support apps in the fitness category"); its
 * prerequisite is met by declaring HIGH_SAMPLING_RATE_SENSORS (normal, install-time), so no runtime
 * grant is needed and it may start from BOOT_COMPLETED (not in the Android 15 restricted list):
 * https://developer.android.com/develop/background-work/services/fgs/service-types#health
 * https://developer.android.com/about/versions/15/behavior-changes-15#fgs-boot-completed
 */
class SleepSessionService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private var recorder: MotionRecorder? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private val epochs = mutableListOf<Epoch>()
    private var ceiling = NO_SESSION
    private var cfg = WakeConfig()
    private var asleep = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ceiling = SleepSession.ceiling(this)
        try {
            startForeground(
                NOTIFICATION_ID, notification("Dormindo · alarme até ${local(ceiling, "HH:mm")}"),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH,
            )
        } catch (e: ForegroundServiceStartNotAllowedException) {
            // A restart from the background can be refused (Android 12+). Without a foreground
            // service there are no sensor events, so tonight is ceiling-only; that alarm is untouched
            // and the session stays saved so the screen still shows it.
            // https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start
            Log.w(TAG, "not allowed to go foreground; ceiling alarm only", e)
            stopSelf()
            return START_NOT_STICKY
        }
        if (System.currentTimeMillis() >= ceiling) { // cancelled meanwhile, or already over
            end()
            return START_NOT_STICKY
        }
        if (recorder == null) startRecording()
        // Ends the session at the ceiling even if no epoch ever arrives (onEpoch also checks).
        // ponytail: Handler delays run on uptime, which stops in deep sleep, so this may fire late; it is
        // only cleanup (the alarm itself is AlarmManager). An exact alarm here if a late end ever matters.
        // https://developer.android.com/reference/android/os/Handler#postDelayed(java.lang.Runnable,%20long)
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed({ end() }, ceiling - System.currentTimeMillis())
        // Process killed → restarted with the last intent; the ceiling comes from SleepSession anyway.
        // https://developer.android.com/reference/android/app/Service#START_REDELIVER_INTENT
        return START_REDELIVER_INTENT
    }

    private fun startRecording() {
        cfg = SleepSession.wakeConfig(this)
        // Named after the ceiling (the morning it belongs to): stable across restarts, so they append.
        val csv = File(filesDir, "nights/${local(ceiling, "yyyy-MM-dd_HHmm")}.csv")
        // A restart (crash, reboot) resumes the night instead of recomputing the onset from zero.
        epochs.clear()
        if (csv.exists()) epochs += parseEpochs(csv.readLines())
        recorder = MotionRecorder(this, csv, ::onEpoch).apply { start() }
        val sensors = getSystemService(SensorManager::class.java)
        if (sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER, true) == null) {
            // ponytail: no wake-up accelerometer, so MotionRecorder fell back to one whose FIFO
            // overflows while the CPU sleeps; keep the CPU up all night (battery) until the ceiling.
            // Drop this once the start log shows wakeUp=true on the watch.
            wakeLock = getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "SmartAlarm:session")
                .apply {
                    setReferenceCounted(false)
                    acquire(ceiling - System.currentTimeMillis() + 60_000L)
                }
        }
    }

    private fun onEpoch(epoch: Epoch) {
        if (recorder == null) return // the final flush inside MotionRecorder.stop()
        epochs += epoch
        val now = System.currentTimeMillis()
        when {
            now >= ceiling -> end() // the ceiling alarm is already ringing on its own
            WakeDecision.shouldWakeNow(epochs, now, ceiling, cfg) -> {
                WakeAlarm.ringNow(this)
                end()
            }
            !asleep -> WakeDecision.sleepOnset(epochs, cfg)?.let {
                asleep = true
                getSystemService(NotificationManager::class.java)
                    .notify(NOTIFICATION_ID, notification("Dormindo desde ${local(it, "HH:mm")}"))
            }
        }
    }

    private fun end() {
        handler.removeCallbacksAndMessages(null)
        stopRecording()
        SleepSession.clear(this)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun stopRecording() {
        val r = recorder ?: return
        recorder = null // before stop(): its final flush re-enters onEpoch, which must ignore it
        r.stop()
        wakeLock?.release()
    }

    override fun onDestroy() { // also the "Cancelar" path (stopService)
        handler.removeCallbacksAndMessages(null)
        stopRecording()
        super.onDestroy()
    }

    private fun notification(text: String): Notification {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Sessão de sono", NotificationManager.IMPORTANCE_LOW),
        )
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_moon)
            .setContentTitle(text)
            .setContentIntent(open) // tap → screen with "Cancelar"
            .setOngoing(true)
            .build()
    }
}

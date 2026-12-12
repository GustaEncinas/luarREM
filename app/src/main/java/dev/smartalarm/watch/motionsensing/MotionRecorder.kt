package dev.smartalarm.watch.motionsensing

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import java.io.File
import java.io.IOException
import java.time.Instant

/** ~10 Hz requested; only a hint, the HAL often delivers faster (activity is a ratio, so rate-independent). */
const val SAMPLING_PERIOD_US = 100_000

/** Max time samples may sit in the hardware FIFO before delivery. Battery vs decision lag knob. */
const val MAX_REPORT_LATENCY_US = 120_000_000

/**
 * Thin Android adapter: batched accelerometer → [EpochAggregator] → CSV line + [onEpoch].
 * Not a Service: sleep-session's foreground service keeps the process alive (Android 9+ delivers
 * no continuous-sensor events to background apps). Call start/stop from the main thread.
 */
class MotionRecorder(context: Context, private val csvFile: File, private val onEpoch: (Epoch) -> Unit) {
    private val sensorManager = context.getSystemService(SensorManager::class.java)
    private var running = false
    private var wallOffsetMillis = 0L

    private val aggregator = EpochAggregator { epoch ->
        appendCsv("${Instant.ofEpochMilli(epoch.startMillis)},${epoch.startMillis},${epoch.activity}\n")
        onEpoch(epoch)
    }

    private val listener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            if (!running) return // already-queued events can still arrive after unregister
            val v = event.values
            aggregator.add(wallOffsetMillis + event.timestamp / 1_000_000, v[0], v[1], v[2])
        }

        override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) {}
    }

    fun start() {
        if (running) return
        // Wake-up variant wakes the AP when the FIFO fills instead of dropping the oldest samples.
        val sensor = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER, true)
            // ponytail: non-wake-up fallback drops samples once the FIFO fills while the AP sleeps;
            // hold a PARTIAL_WAKE_LOCK in sleep-session if the start log shows wakeUp=false.
            ?: sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER, false)
        if (sensor == null) {
            Log.e(TAG, "no accelerometer; recording nothing (ceiling alarm unaffected)")
            return
        }
        csvFile.parentFile?.mkdirs()
        if (csvFile.length() == 0L) appendCsv("start_iso,start_millis,activity\n") // append: service restart reuses the file
        // event.timestamp shares SystemClock.elapsedRealtimeNanos()'s base (since boot, incl. deep sleep).
        // ponytail: offset fixed at start, so a mid-night wall-clock change shifts epochs by that delta; recompute per batch if it matters.
        wallOffsetMillis = System.currentTimeMillis() - SystemClock.elapsedRealtime()
        running = sensorManager.registerListener(
            listener, sensor, SAMPLING_PERIOD_US, MAX_REPORT_LATENCY_US, Handler(Looper.getMainLooper()),
        )
        Log.i(TAG, "accel=${sensor.name} wakeUp=${sensor.isWakeUpSensor} fifoMax=${sensor.fifoMaxEventCount} registered=$running")
    }

    fun stop() {
        if (!running) return
        running = false
        sensorManager.unregisterListener(listener)
        // ponytail: samples still in the hardware FIFO (≤ MAX_REPORT_LATENCY_US) are dropped; SensorManager.flush() + SensorEventListener2 if the tail matters.
        aggregator.flush()
    }

    // Open-append-close per line: each epoch is handed to the OS (survives process death) before onEpoch runs,
    // and there is no long-lived handle to close in stop().
    private fun appendCsv(text: String) = try {
        csvFile.appendText(text)
    } catch (e: IOException) {
        Log.w(TAG, "CSV write failed: $csvFile", e) // calibration log only; the decision path keeps going
    }

    private companion object {
        const val TAG = "MotionRecorder"
    }
}

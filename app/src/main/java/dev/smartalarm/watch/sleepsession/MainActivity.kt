package dev.smartalarm.watch.sleepsession

import android.Manifest
import android.content.pm.ApplicationInfo
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TimePicker
import androidx.wear.compose.material3.TimePickerType
import dev.smartalarm.watch.AppTheme
import java.time.LocalTime

private const val DEBUG_WINDOW_EXTRA = "debug_window_min"

/**
 * Launcher screen (also wake-alarm's "show intent"). No session: ceiling time + "Dormir".
 * Session: "Alarme até HH:MM · janela N min" + "Cancelar". State comes from [SleepSession].
 *
 * Debug builds only: `--ei debug_window_min N` on the launch intent shrinks the next session's window
 * (and onset to 1 still epoch) for on-device tests; any other session uses WakeConfig(). Read only on a
 * fresh launch and kept with rememberSaveable (survives config changes and process death), so a
 * recreated activity neither loses it nor re-reads the intent; zeroed once that session starts.
 * https://developer.android.com/develop/ui/compose/state
 */
class MainActivity : ComponentActivity() {
    private var ceiling by mutableLongStateOf(NO_SESSION)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val fresh = savedInstanceState == null
        setContent { AppTheme { Screen(fresh) } }
    }

    override fun onResume() {
        super.onResume()
        ceiling = SleepSession.ceiling(this) // the service may have ended the session meanwhile
    }

    @Composable
    private fun Screen(fresh: Boolean) {
        var time by remember { mutableStateOf(SleepSession.lastTime(this)) }
        var debugWindowMin by rememberSaveable {
            val debuggable = (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
            mutableIntStateOf(if (fresh && debuggable) intent.getIntExtra(DEBUG_WINDOW_EXTRA, 0) else 0)
        }
        var picking by remember { mutableStateOf(false) }
        var denied by remember { mutableStateOf(false) }
        // Already granted → returns true at once, no dialog.
        // https://developer.android.com/develop/ui/views/notifications/notification-permission
        // https://developer.android.com/training/permissions/requesting#allow-system-manage-request-code
        val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            denied = !it
            if (it) {
                start(time, debugWindowMin)
                debugWindowMin = 0 // the next session from this screen uses WakeConfig()
            }
        }

        if (picking) {
            // Full-screen picker with its own confirm button.
            // https://developer.android.com/reference/kotlin/androidx/wear/compose/material3/TimePicker.composable
            TimePicker(
                initialTime = time,
                onTimePicked = { time = it; picking = false },
                timePickerType = TimePickerType.HoursMinutes24H,
            )
            return
        }
        Column(
            Modifier.fillMaxSize().padding(horizontal = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (ceiling > System.currentTimeMillis()) {
                val windowMin = SleepSession.wakeConfig(this@MainActivity).windowMillis / 60_000
                Text("Alarme até ${local(ceiling, "HH:mm")} · janela $windowMin min", textAlign = TextAlign.Center)
                Button(
                    onClick = { SleepSession.cancel(this@MainActivity); ceiling = NO_SESSION },
                    label = { Text("Cancelar") },
                )
                return@Column
            }
            if (!Settings.canDrawOverlays(this@MainActivity)) { // wake-alarm needs it to open its screen
                Hint("Alarme só vibra: a tela precisa de appops SYSTEM_ALERT_WINDOW")
            }
            if (denied) Hint("Sem permissão de notificação não dá para iniciar")
            if (debugWindowMin > 0) Hint("Debug: janela $debugWindowMin min")
            Button(
                onClick = { picking = true },
                label = { Text("Teto") },
                secondaryLabel = { Text(time.toString()) }, // ISO "HH:mm" when seconds are 0
            )
            Button(
                onClick = { askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS) },
                label = { Text("Dormir") },
            )
        }
    }

    @Composable
    private fun Hint(text: String) =
        Text(text, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)

    private fun start(time: LocalTime, debugWindowMin: Int) {
        SleepSession.start(this, time, debugWindowMin)
        ceiling = SleepSession.ceiling(this)
    }
}

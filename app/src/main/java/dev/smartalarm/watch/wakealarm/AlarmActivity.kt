package dev.smartalarm.watch.wakealarm

import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TextButton
import androidx.wear.compose.material3.TextButtonDefaults

/**
 * Alarm screen: one big "Parar". Only UI; the ringing lives in [AlarmService].
 * Shown over the lock screen with the screen turned on via the manifest's
 * android:showWhenLocked / android:turnScreenOn
 * (https://developer.android.com/reference/android/app/Activity#setTurnScreenOn(boolean)).
 */
class AlarmActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Keep the screen on while ringing (bounded by the ring timeout, which closes this activity).
        // https://developer.android.com/develop/background-work/background-tasks/awake/screen-on
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent {
            val ringing = AlarmService.ringing
            LaunchedEffect(ringing) { if (!ringing) finish() }
            MaterialTheme {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    TextButton(
                        onClick = {
                            WakeAlarm.cancel(this@AlarmActivity) // "Parar" = woke up: the ceiling goes too
                            stopService(Intent(this@AlarmActivity, AlarmService::class.java))
                            finish()
                        },
                        modifier = Modifier.fillMaxSize(0.7f),
                        colors = TextButtonDefaults.filledTextButtonColors(),
                    ) {
                        Text("Parar", style = TextButtonDefaults.largeButtonTextStyle)
                    }
                }
            }
        }
    }
}

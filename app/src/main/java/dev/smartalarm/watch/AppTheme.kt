package dev.smartalarm.watch

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.colorResource
import androidx.wear.compose.material3.ColorScheme
import androidx.wear.compose.material3.MaterialTheme

/** Wear Material 3 defaults, with the launcher icon's amber as the accent (buttons, picker confirm). */
@Composable
fun AppTheme(content: @Composable () -> Unit) = MaterialTheme(
    colorScheme = ColorScheme(
        primary = colorResource(R.color.sunrise_amber),
        primaryDim = colorResource(R.color.sunrise_amber_dim), // TimePicker confirm button
        onPrimary = colorResource(R.color.night_blue),
    ),
    content = content,
)

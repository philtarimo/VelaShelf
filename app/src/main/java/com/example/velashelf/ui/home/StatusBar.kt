package com.example.velashelf.ui.home

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.example.velashelf.data.WeatherNow
import com.example.velashelf.ui.components.TvFocus
import com.example.velashelf.ui.theme.GlassFill
import com.example.velashelf.ui.theme.Ink
import com.example.velashelf.ui.theme.TextPrimary
import com.example.velashelf.ui.theme.TextSecondary
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** tvOS-style top-right status: clock, date and a subtle settings gear. */
@Composable
fun StatusBar(
    onSettings: () -> Unit,
    modifier: Modifier = Modifier,
    showClock: Boolean = true,
    weather: WeatherNow? = null,
) {
    val (time, date) = rememberClock()

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        if (weather != null) {
            Text(
                "${weather.temperature}°",
                style = MaterialTheme.typography.headlineMedium,
                color = TextPrimary,
                modifier = Modifier.padding(end = 4.dp),
            )
        }
        if (showClock) {
            Column(horizontalAlignment = Alignment.End) {
                Text(time, style = MaterialTheme.typography.headlineMedium, color = TextPrimary)
                Text(date, style = MaterialTheme.typography.labelMedium, color = TextSecondary)
            }
        }
        Surface(
            onClick = onSettings,
            modifier = Modifier.size(48.dp),
            shape = ClickableSurfaceDefaults.shape(CircleShape),
            scale = TvFocus.scale(1.12f),
            glow = TvFocus.glow(14.dp),
            border = TvFocus.border(CircleShape),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = GlassFill,
                contentColor = TextSecondary,
                focusedContainerColor = Color.White,
                focusedContentColor = Ink,
            ),
        ) {
            Icon(
                Icons.Filled.Settings,
                contentDescription = "Settings",
                modifier = Modifier.align(Alignment.Center).padding(2.dp).size(26.dp),
            )
        }
    }
}

/** The current time and date as display text (e.g. "9:15" and "Saturday, November 14"). */
@Composable
internal fun rememberClock(): ClockText {
    val context = LocalContext.current
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            value = System.currentTimeMillis()
            delay(1000 - value % 1000)
        }
    }
    // Re-read on every tick (cheap) so changing the system 12/24-hour setting applies right away.
    val is24h = DateFormat.is24HourFormat(context)
    val timeFormat = remember(is24h) { SimpleDateFormat(if (is24h) "H:mm" else "h:mm", Locale.getDefault()) }
    val dateFormat = remember { SimpleDateFormat("EEEE, MMMM d", Locale.getDefault()) }
    val periodFormat = remember { SimpleDateFormat("a", Locale.getDefault()) }
    val date = Date(now)
    return ClockText(
        time = timeFormat.format(date),
        date = dateFormat.format(date),
        period = if (is24h) null else periodFormat.format(date),
        hour = Calendar.getInstance().apply { timeInMillis = now }.get(Calendar.HOUR_OF_DAY),
    )
}

/** [period] is AM / PM, or null on a 24-hour clock; [hour] is 0-23. */
internal data class ClockText(val time: String, val date: String, val period: String?, val hour: Int)

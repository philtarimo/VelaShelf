package com.example.velashelf.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.example.velashelf.data.WeatherNow
import com.example.velashelf.data.WeatherPlace
import com.example.velashelf.data.WeatherPrefs
import com.example.velashelf.ui.components.GlassButton
import com.example.velashelf.ui.components.GlassCard
import com.example.velashelf.ui.components.GlassRow
import com.example.velashelf.ui.components.SectionHeader
import com.example.velashelf.ui.components.TvTextField
import com.example.velashelf.ui.components.requestFocusSafely
import com.example.velashelf.ui.theme.TextPrimary
import com.example.velashelf.ui.theme.TextSecondary
import kotlinx.coroutines.launch

/** Choose the city whose weather shows on the Home Screen, the unit, or turn weather off. */
@Composable
fun WeatherScreen(
    prefs: WeatherPrefs,
    current: WeatherNow?,
    /** Returns matching cities, or null when the search service couldn't be reached. */
    search: suspend (String) -> List<WeatherPlace>?,
    onPick: (WeatherPlace) -> Unit,
    onFahrenheit: (Boolean) -> Unit,
    onTurnOff: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val first = remember { FocusRequester() }
    var query by rememberSaveable { mutableStateOf("") }
    var results by remember { mutableStateOf<List<WeatherPlace>>(emptyList()) }
    var message by remember { mutableStateOf<String?>(null) }
    var searching by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { first.requestFocusSafely() }

    fun runSearch() {
        val q = query.trim()
        if (q.length < 2 || searching) return
        searching = true
        message = null
        scope.launch {
            val found = search(q)
            searching = false
            results = found.orEmpty()
            message = when {
                found == null -> "Couldn't reach the weather service. Check the internet connection."
                found.isEmpty() -> "No city found for \"$q\"."
                else -> null
            }
        }
    }

    val unit = if (prefs.fahrenheit) "°F" else "°C"

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 80.dp, vertical = 56.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        Column {
            Text("Weather", style = MaterialTheme.typography.displaySmall, color = TextPrimary)
            Text(
                when {
                    prefs.place == null -> "Off. Choose a city to show its weather on the Home Screen."
                    current == null -> "${prefs.place} · loading…"
                    else -> "${prefs.place} · ${current.temperature}$unit ${current.summary}"
                },
                style = MaterialTheme.typography.bodyLarge,
                color = TextSecondary,
            )
        }

        Column {
            SectionHeader("City")
            GlassCard(Modifier.fillMaxWidth()) {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    TvTextField(
                        value = query,
                        onValueChange = { query = it.take(60) },
                        placeholder = "City name, e.g. Seattle",
                        focusRequester = first,
                        onDone = { runSearch() },
                        modifier = Modifier.weight(1f),
                    )
                    GlassButton(
                        if (searching) "Searching…" else "Search",
                        icon = Icons.Filled.Search,
                        enabled = !searching && query.trim().length >= 2,
                        onClick = { runSearch() },
                    )
                }
                message?.let {
                    Spacer(Modifier.height(12.dp))
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                }
                if (results.isNotEmpty()) Spacer(Modifier.height(12.dp))
                results.forEach { place ->
                    GlassRow(
                        title = place.name,
                        subtitle = place.region.ifBlank { null },
                        icon = Icons.Filled.Place,
                        onClick = {
                            onPick(place)
                            results = emptyList()
                            query = ""
                            message = "Showing weather for ${place.name}."
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        Column {
            SectionHeader("Options")
            GlassCard(Modifier.fillMaxWidth(), padding = PaddingValues(12.dp)) {
                GlassRow(
                    title = if (prefs.fahrenheit) "Units: Fahrenheit" else "Units: Celsius",
                    subtitle = "Press OK to switch to ${if (prefs.fahrenheit) "Celsius" else "Fahrenheit"}",
                    icon = Icons.Filled.Refresh,
                    onClick = { onFahrenheit(!prefs.fahrenheit) },
                    modifier = Modifier.fillMaxWidth(),
                )
                if (prefs.place != null) {
                    GlassRow(
                        title = "Turn Off Weather",
                        subtitle = "Remove the weather from the Home Screen",
                        icon = Icons.Filled.Close,
                        destructive = true,
                        onClick = {
                            onTurnOff()
                            message = null
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
        Text(
            "Weather data by Open-Meteo.com. Only the chosen city's coordinates are sent.",
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary,
        )
    }
}

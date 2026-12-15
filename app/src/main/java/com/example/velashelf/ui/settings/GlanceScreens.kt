package com.example.velashelf.ui.settings

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.example.velashelf.LauncherViewModel
import com.example.velashelf.data.Forecast
import com.example.velashelf.data.Sky
import com.example.velashelf.glance.ConnectionSource
import com.example.velashelf.glance.ScoresSource
import com.example.velashelf.ui.components.ChoiceDialog
import com.example.velashelf.ui.components.GlassButton
import com.example.velashelf.ui.components.GlassCard
import com.example.velashelf.ui.components.GlassDialog
import com.example.velashelf.ui.components.TextEntryDialog
import com.example.velashelf.ui.components.TvTextField
import com.example.velashelf.ui.components.requestFocusSafely
import com.example.velashelf.ui.theme.TextPrimary
import com.example.velashelf.ui.theme.TextSecondary
import com.example.velashelf.ui.theme.TextTertiary
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private class FeedPreset(val name: String, val url: String)

private val FEEDS = listOf(
    FeedPreset("BBC News", "https://feeds.bbci.co.uk/news/rss.xml"),
    FeedPreset("NPR News", "https://feeds.npr.org/1001/rss.xml"),
    FeedPreset("The Guardian World", "https://www.theguardian.com/world/rss"),
    FeedPreset("The Verge", "https://www.theverge.com/rss/index.xml"),
    FeedPreset("NASA Breaking News", "https://www.nasa.gov/news-release/feed/"),
)

/** Choose the glances shown along the top of Home, and manage reminders. */
@Composable
fun GlancesScreen(
    vm: LauncherViewModel,
    /** Asks for Bluetooth permission; true if already granted. */
    requestBluetooth: () -> Boolean,
    requestNotifications: () -> Unit,
) {
    val prefs by vm.glances.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var mediaMessage by remember { mutableStateOf<String?>(null) }
    // Re-checked on coming back from the TV's Notification access page.
    var mediaOn by remember { mutableStateOf(vm.nowPlayingSource.hasAccess) }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    androidx.compose.runtime.DisposableEffect(lifecycle) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) mediaOn = vm.nowPlayingSource.hasAccess
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    var editTeam by remember { mutableStateOf(false) }
    var pickFeed by remember { mutableStateOf(false) }
    var customFeed by remember { mutableStateOf(false) }
    var addReminder by remember { mutableStateOf(false) }
    val timeFormat = remember { DateFormat.getTimeFormat(context) }
    val dayFormat = remember { SimpleDateFormat("EEE d MMM", Locale.getDefault()) }

    SettingsPage("Glances", "Small live panels along the top of Home. Weather has its own page.") { first ->
        SettingsSection("Now Playing") {
            ToggleRow(
                "Show What's Playing",
                prefs.nowPlaying,
                { on ->
                    vm.updateGlances { it.copy(nowPlaying = on) }
                    if (on && !mediaOn) {
                        scope.launchMedia(vm) { mediaMessage = it }
                    }
                },
                subtitle = (if (mediaOn) null else mediaMessage)
                    ?: if (mediaOn) "Music, podcasts and casts, with play / pause" else "Needs media access: turning this on opens the TV's Notification access",
                modifier = Modifier.focusRequester(first),
            )
        }
        SettingsSection("Connection") {
            ToggleRow(
                "Show Network & Bluetooth",
                prefs.connection,
                { on ->
                    vm.updateGlances { it.copy(connection = on) }
                    if (on) requestBluetooth()
                },
                subtitle = if (prefs.connection && !ConnectionSource.bluetoothAllowed(context)) "Allow Bluetooth access to see connected devices" else "Wi-Fi or Ethernet, and Bluetooth devices",
            )
        }
        SettingsSection("Scores") {
            ToggleRow("Show Scores", prefs.scores, { on -> vm.updateGlances { it.copy(scores = on) } }, subtitle = "Live and recent games, refreshed every minute while a game is on")
            OptionRow(
                "League",
                ScoresSource.LEAGUES,
                ScoresSource.league(prefs.league),
                { it.title },
                { league -> vm.updateGlances { it.copy(league = league.key) } },
                enabled = prefs.scores,
            )
            ActionRow(
                "Follow a Team",
                { editTeam = true },
                subtitle = prefs.team.ifBlank { "All games" },
                icon = Icons.Filled.Edit,
                enabled = prefs.scores,
            )
        }
        SettingsSection("Headlines") {
            ToggleRow("Show Headlines", prefs.headlines, { on -> vm.updateGlances { it.copy(headlines = on) } })
            ActionRow(
                "News Source",
                { pickFeed = true },
                subtitle = FEEDS.firstOrNull { it.url == prefs.feedUrl }?.name ?: prefs.feedUrl.ifBlank { "Choose a feed" },
                icon = Icons.Filled.Edit,
                enabled = prefs.headlines,
            )
        }
        SettingsSection("Reminders") {
            Text(
                "A reminder pops up on Home and as a notification at the time you set.",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
                modifier = Modifier.padding(horizontal = 12.dp),
            )
            ActionRow("Add a Reminder", { addReminder = true }, icon = Icons.Filled.Add)
            prefs.reminders.forEach { reminder ->
                ActionRow(
                    reminder.text,
                    { vm.removeReminder(reminder.id) },
                    subtitle = "${dayFormat.format(Date(reminder.at))} · ${timeFormat.format(Date(reminder.at))} · Press OK to delete",
                    icon = Icons.Filled.Delete,
                )
            }
        }
    }

    if (editTeam) {
        TextEntryDialog(
            title = "Follow a Team",
            initial = prefs.team,
            placeholder = "Team abbreviation, e.g. LAL, KC, ARS",
            message = "Leave it empty to see every game in the league.",
            onDismiss = { editTeam = false },
            onSave = { team ->
                editTeam = false
                vm.updateGlances { it.copy(team = team.trim().uppercase()) }
            },
        )
    }
    if (pickFeed) {
        val custom = FeedPreset("Another Feed…", "")
        ChoiceDialog(
            title = "News Source",
            options = FEEDS + custom,
            label = { it.name },
            subtitle = { it.url.ifBlank { "Type the address of any RSS or Atom feed" } },
            selected = FEEDS.firstOrNull { it.url == prefs.feedUrl },
            onDismiss = { pickFeed = false },
            onPick = { feed ->
                pickFeed = false
                if (feed === custom) customFeed = true else vm.updateGlances { it.copy(feedUrl = feed.url, headlines = true) }
            },
        )
    }
    if (customFeed) {
        TextEntryDialog(
            title = "Feed Address",
            initial = prefs.feedUrl,
            placeholder = "https://…/rss.xml",
            onDismiss = { customFeed = false },
            onSave = { url ->
                customFeed = false
                if (url.startsWith("http")) vm.updateGlances { it.copy(feedUrl = url.trim(), headlines = true) }
            },
        )
    }
    if (addReminder) {
        ReminderDialog(
            onDismiss = { addReminder = false },
            onSave = { text, at ->
                addReminder = false
                vm.addReminder(text, at)
                requestNotifications()
            },
        )
    }
}

private fun kotlinx.coroutines.CoroutineScope.launchMedia(vm: LauncherViewModel, report: (String) -> Unit) {
    launch { report(vm.turnOnMediaAccess() ?: "Media access is on.") }
}

/** What to be reminded of, and when (the next time that clock time comes round). */
@Composable
private fun ReminderDialog(onDismiss: () -> Unit, onSave: (String, Long) -> Unit) {
    val context = LocalContext.current
    val now = remember { Calendar.getInstance() }
    // Start half an hour from now, on a 5-minute boundary.
    val start = remember { (now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE) + 30).let { (it / 5 * 5) % 1440 } }
    var minuteOfDay by remember { mutableIntStateOf(start) }
    var text by remember { mutableStateOf("") }
    val field = remember { FocusRequester() }
    LaunchedEffect(Unit) { field.requestFocusSafely() }

    val target = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, minuteOfDay / 60)
        set(Calendar.MINUTE, minuteOfDay % 60)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
        if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_YEAR, 1)
    }
    val tomorrow = target.get(Calendar.DAY_OF_YEAR) != now.get(Calendar.DAY_OF_YEAR)
    val timeText = DateFormat.getTimeFormat(context).format(target.time)

    GlassDialog("Add a Reminder", onDismiss, width = 620, top = true) {
        TvTextField(
            value = text,
            onValueChange = { text = it.take(80) },
            placeholder = "What should I remind you about?",
            focusRequester = field,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(18.dp))
        Text(
            "${if (tomorrow) "Tomorrow" else "Today"} at $timeText",
            style = MaterialTheme.typography.headlineMedium,
            color = TextPrimary,
        )
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Hour", style = MaterialTheme.typography.labelLarge, color = TextSecondary, modifier = Modifier.width(64.dp))
            GlassButton("−", onClick = { minuteOfDay = (minuteOfDay - 60 + 1440) % 1440 }, modifier = Modifier.width(72.dp))
            GlassButton("+", onClick = { minuteOfDay = (minuteOfDay + 60) % 1440 }, modifier = Modifier.width(72.dp))
            Spacer(Modifier.width(24.dp))
            Text("Minutes", style = MaterialTheme.typography.labelLarge, color = TextSecondary, modifier = Modifier.width(80.dp))
            GlassButton("−5", onClick = { minuteOfDay = (minuteOfDay - 5 + 1440) % 1440 }, modifier = Modifier.width(80.dp))
            GlassButton("+5", onClick = { minuteOfDay = (minuteOfDay + 5) % 1440 }, modifier = Modifier.width(80.dp))
        }
        Spacer(Modifier.height(20.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            GlassButton("Save Reminder", onClick = { onSave(text, target.timeInMillis) }, icon = Icons.Filled.Add)
            GlassButton("Cancel", onClick = onDismiss)
        }
    }
}

/** Twelve hours and seven days of weather for the saved city. */
@Composable
fun ForecastScreen(vm: LauncherViewModel, onOpenWeatherSettings: () -> Unit) {
    val context = LocalContext.current
    val prefs by vm.weatherPrefs.collectAsStateWithLifecycle()
    val forecast by produceState<Forecast?>(null, prefs) { value = vm.forecast() }
    val hourFormat = remember { SimpleDateFormat(if (DateFormat.is24HourFormat(context)) "H:mm" else "h a", Locale.getDefault()) }
    val dayFormat = remember { SimpleDateFormat("EEEE", Locale.getDefault()) }
    val unit = if (prefs.fahrenheit) "°F" else "°C"

    SettingsPage(prefs.place ?: "Weather", if (forecast == null) "Loading the forecast…" else "Next 12 hours and the week ahead, in $unit") { first ->
        val f = forecast
        if (f != null) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(vertical = 6.dp)) {
                items(f.hours) { hour ->
                    GlassCard(Modifier.width(112.dp), padding = PaddingValues(14.dp)) {
                        Text(hourFormat.format(Date(hour.time)), style = MaterialTheme.typography.labelMedium, color = TextSecondary)
                        Text(skyGlyph(hour.sky, hour.isDay), style = MaterialTheme.typography.headlineMedium)
                        Text("${hour.temperature}°", style = MaterialTheme.typography.titleLarge, color = TextPrimary)
                    }
                }
            }
            SettingsSection("This Week") {
                f.days.forEachIndexed { i, day ->
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(if (i == 0) "Today" else dayFormat.format(Date(day.date)), style = MaterialTheme.typography.titleMedium, color = TextPrimary, modifier = Modifier.width(170.dp))
                        Text(skyGlyph(day.sky, true), style = MaterialTheme.typography.titleLarge, modifier = Modifier.width(56.dp))
                        Column(Modifier.weight(1f)) {
                            Text(day.summary, style = MaterialTheme.typography.bodyLarge, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            day.rainChance?.takeIf { it > 0 }?.let { Text("$it% chance of rain", style = MaterialTheme.typography.bodyMedium, color = TextTertiary) }
                        }
                        Text("${day.high}°", style = MaterialTheme.typography.titleLarge, color = TextPrimary, modifier = Modifier.width(64.dp))
                        Text("${day.low}°", style = MaterialTheme.typography.titleLarge, color = TextTertiary, modifier = Modifier.width(64.dp))
                    }
                }
            }
        }
        ActionRow("Weather Settings", onOpenWeatherSettings, subtitle = "Change city or units", icon = Icons.Filled.Edit, modifier = Modifier.focusRequester(first))
    }
}

private fun skyGlyph(sky: Sky, day: Boolean) = when (sky) {
    Sky.CLEAR -> if (day) "☀" else "☾"
    Sky.PARTLY -> "⛅"
    Sky.CLOUDY -> "☁"
    Sky.FOG -> "〰"
    Sky.RAIN -> "☂"
    Sky.SNOW -> "❄"
    Sky.STORM -> "⚡"
}

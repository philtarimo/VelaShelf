package com.example.velashelf.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Place
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.example.velashelf.LauncherViewModel
import com.example.velashelf.data.WeatherPlace
import com.example.velashelf.ui.components.GlassButton
import com.example.velashelf.ui.components.GlassRow
import com.example.velashelf.ui.components.TvTextField
import com.example.velashelf.ui.components.requestFocusSafely
import com.example.velashelf.ui.theme.Accent
import com.example.velashelf.ui.theme.TextPrimary
import com.example.velashelf.ui.theme.TextSecondary
import com.example.velashelf.ui.theme.TextTertiary
import kotlinx.coroutines.launch

private enum class Step { WELCOME, NAME, FAVORITES, WEATHER, HOME_APP, ACCESS, DONE }

/**
 * The first time VelaShelf starts: a few quiet pages, one choice each, that set up what Home
 * can't find out by itself. Every page can be skipped, and it can be run again from System.
 */
@Composable
fun SetupScreen(vm: LauncherViewModel, onFinish: () -> Unit) {
    var step by rememberSaveable { mutableStateOf(Step.WELCOME) }
    fun next() {
        step = Step.entries[(step.ordinal + 1).coerceAtMost(Step.entries.lastIndex)]
    }
    fun finish() {
        vm.markSetupDone()
        onFinish()
    }
    BackHandler {
        if (step == Step.WELCOME) finish() else step = Step.entries[step.ordinal - 1]
    }

    Box(Modifier.fillMaxSize().padding(horizontal = 96.dp, vertical = 64.dp), contentAlignment = Alignment.Center) {
        Column(Modifier.widthIn(max = 1100.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            when (step) {
                Step.WELCOME -> WelcomePage(onStart = ::next, onSkip = ::finish)
                Step.NAME -> NamePage(vm, onNext = ::next)
                Step.FAVORITES -> FavoritesPage(vm, onNext = ::next)
                Step.WEATHER -> WeatherPage(vm, onNext = ::next)
                Step.HOME_APP -> HomeAppPage(vm, onNext = ::next)
                Step.ACCESS -> AccessPage(vm, onNext = ::next)
                Step.DONE -> DonePage(onFinish = ::finish)
            }
            if (step != Step.WELCOME && step != Step.DONE) {
                Spacer(Modifier.height(40.dp))
                Dots(step.ordinal - 1, Step.entries.size - 2)
            }
        }
    }
}

@Composable
private fun Heading(title: String, body: String) {
    Text(title, style = MaterialTheme.typography.displaySmall, color = TextPrimary, textAlign = TextAlign.Center)
    Spacer(Modifier.height(14.dp))
    Text(body, style = MaterialTheme.typography.titleMedium, color = TextSecondary, textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 820.dp))
    Spacer(Modifier.height(36.dp))
}

/** The page's buttons: the main one first (and focused when the page opens). */
@Composable
private fun Buttons(primary: String, onPrimary: () -> Unit, secondary: String? = null, onSecondary: () -> Unit = {}, focusFirst: Boolean = true) {
    val first = remember { FocusRequester() }
    if (focusFirst) LaunchedEffect(primary) { first.requestFocusSafely() }
    Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        GlassButton(primary, onClick = onPrimary, modifier = Modifier.focusRequester(first))
        if (secondary != null) GlassButton(secondary, onClick = onSecondary)
    }
}

@Composable
private fun Dots(current: Int, count: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        repeat(count) { i ->
            Box(Modifier.size(if (i == current) 10.dp else 8.dp).clip(CircleShape).background(if (i == current) Accent else TextTertiary))
        }
    }
}

@Composable
private fun WelcomePage(onStart: () -> Unit, onSkip: () -> Unit) {
    Heading("Welcome to VelaShelf", "A calm home for your TV. A few quick choices and you're set; each one can be changed later in Settings.")
    Buttons("Get Started", onStart, "Skip Setup", onSkip)
}

@Composable
private fun NamePage(vm: LauncherViewModel, onNext: () -> Unit) {
    val profiles by vm.profiles.collectAsStateWithLifecycle()
    val me = profiles.active
    var name by rememberSaveable { mutableStateOf(me.name.takeUnless { it == "Me" }.orEmpty()) }
    val field = remember { FocusRequester() }
    LaunchedEffect(Unit) { field.requestFocusSafely() }
    Heading("What should we call you?", "Your name goes on your viewer circle. Others in the house can have their own, with their own Home, later.")
    TvTextField(
        value = name,
        onValueChange = { name = it.take(20) },
        placeholder = "Your name",
        focusRequester = field,
        onDone = {},
        modifier = Modifier.width(520.dp),
    )
    Spacer(Modifier.height(28.dp))
    Buttons("Next", {
        if (name.isNotBlank()) vm.updateProfile(me.id) { it.copy(name = name.trim()) }
        onNext()
    }, focusFirst = false)
}

@Composable
private fun FavoritesPage(vm: LauncherViewModel, onNext: () -> Unit) {
    val home by vm.homeState.collectAsStateWithLifecycle()
    val pinned = home.dock.map { it.id }.toSet()
    val apps = home.all.filter { it.isInstalledApp && it.id !in home.hidden }.sortedBy { it.label.lowercase() }
    Heading("Pick your favorite apps", "They sit in the first row on Home, in the order you pick them. Choose as many as you like.")
    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        modifier = Modifier.fillMaxWidth().heightIn(max = 380.dp),
        contentPadding = PaddingValues(8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(apps, key = { it.id }) { app ->
            GlassRow(app.label, onClick = { vm.togglePin(app.id) }, trailing = { CheckMark(app.id in pinned) }, modifier = Modifier.fillMaxWidth())
        }
    }
    Spacer(Modifier.height(28.dp))
    Buttons("Next", onNext, focusFirst = false)
}

@Composable
private fun WeatherPage(vm: LauncherViewModel, onNext: () -> Unit) {
    val scope = rememberCoroutineScope()
    var query by rememberSaveable { mutableStateOf("") }
    var results by remember { mutableStateOf<List<WeatherPlace>>(emptyList()) }
    var message by remember { mutableStateOf<String?>(null) }
    val field = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    LaunchedEffect(Unit) { field.requestFocusSafely() }
    fun search() {
        val q = query.trim()
        if (q.length < 2) return
        scope.launch {
            val found = vm.searchPlaces(q)
            results = found.orEmpty().take(3)
            message = when {
                found == null -> "Couldn't reach the weather service. You can choose a city later in Settings."
                found.isEmpty() -> "No city found for \"$q\"."
                else -> null
            }
        }
    }
    Heading("Where are you?", "For the weather in the corner of Home. Only the city goes to the weather service.")
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        TvTextField(
            value = query, onValueChange = { query = it.take(60) }, placeholder = "City name", focusRequester = field, onDone = ::search,
            // Right goes on to the buttons, as in Search; the on-screen keyboard has its own arrows.
            modifier = Modifier.width(460.dp).onPreviewKeyEvent { event ->
                event.type == KeyEventType.KeyDown && event.key == Key.DirectionRight && focusManager.moveFocus(FocusDirection.Right)
            },
        )
        GlassButton("Search", onClick = ::search)
        // Beside the field, so the way past this page never drops below the results.
        GlassButton("No Weather", onClick = onNext)
    }
    Spacer(Modifier.height(16.dp))
    Column(Modifier.width(680.dp)) {
        results.forEach { place ->
            GlassRow(place.name, subtitle = place.region, icon = Icons.Filled.Place, onClick = {
                vm.setWeatherPlace(place)
                onNext()
            }, modifier = Modifier.fillMaxWidth())
        }
        message?.let { Text(it, style = MaterialTheme.typography.bodyLarge, color = TextSecondary) }
    }
}

@Composable
private fun HomeAppPage(vm: LauncherViewModel, onNext: () -> Unit) {
    var isDefault by remember { mutableStateOf(vm.isDefaultHome()) }
    // Back from Android's own page: did they choose VelaShelf?
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) isDefault = vm.isDefaultHome() }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    if (isDefault) {
        Heading("VelaShelf is your Home", "The remote's Home button brings you here. If another home screen ever comes back, the stock one can be switched off in Settings › System.")
        Buttons("Next", onNext)
    } else {
        Heading("Make VelaShelf your Home", "So the remote's Home button opens VelaShelf. Android shows its own page: choose VelaShelf there, then come back.")
        Buttons("Choose VelaShelf", { vm.openHomeSettings() }, "Not Now", onNext)
    }
}

@Composable
private fun AccessPage(vm: LauncherViewModel, onNext: () -> Unit) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var connected by remember { mutableStateOf(vm.shell.approved) }
    Heading(
        "Let VelaShelf see your shows",
        "With Device Access, Home shows where you are in your apps' series, Control Center shows what's playing, and updates install by themselves. " +
            "It uses the TV's own debugging service: turn on USB debugging (or Network debugging) in Developer options, choose Connect, then Always allow.",
    )
    if (connected) {
        Text("Connected.", style = MaterialTheme.typography.titleMedium, color = Accent)
        Spacer(Modifier.height(24.dp))
        Buttons("Next", onNext)
    } else {
        message?.let {
            Text(it, style = MaterialTheme.typography.bodyLarge, color = TextSecondary, textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 820.dp))
            Spacer(Modifier.height(20.dp))
        }
        Buttons(
            if (busy) "Waiting for the TV…" else "Connect",
            {
                if (!busy) {
                    busy = true
                    scope.launch {
                        val error = vm.connectShell()
                        // One step on: Now Playing's media access comes with it.
                        if (error == null) vm.grantMediaAccess()
                        message = error
                        connected = error == null
                        busy = false
                    }
                }
            },
            "Not Now", onNext,
        )
    }
}

@Composable
private fun DonePage(onFinish: () -> Unit) {
    Heading(
        "You're all set",
        "The gear at the top of Home opens Control Center: sleep timer, screensaver, inputs and Settings. The magnifier searches everything. " +
            "Hold OK on an app for more choices.",
    )
    Buttons("Go to Home", onFinish)
    Spacer(Modifier.height(12.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        androidx.tv.material3.Icon(Icons.Filled.Check, contentDescription = null, tint = Accent, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text("Run this again any time from Settings › System.", style = MaterialTheme.typography.bodyMedium, color = TextTertiary)
    }
}

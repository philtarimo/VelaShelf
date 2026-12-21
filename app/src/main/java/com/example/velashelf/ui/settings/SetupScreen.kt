package com.example.velashelf.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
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
import androidx.compose.ui.focus.focusProperties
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
import com.example.velashelf.BuildConfig
import com.example.velashelf.ui.components.rememberAccessibilityConsent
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
import androidx.compose.ui.platform.LocalContext
import com.example.velashelf.remote.RemoteKeyService
import com.example.velashelf.remote.HomeTakeover

private enum class Step { WELCOME, NAME, FAVORITES, WEATHER, HOME_APP, MEDIA, LOOK, DONE }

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

    // A 1080p TV is only 540dp tall: the page gets the full height, and a long list (Favorites)
    // takes only what's left, so its way on never falls off the bottom.
    Box(Modifier.fillMaxSize().padding(horizontal = 96.dp, vertical = 40.dp), contentAlignment = Alignment.Center) {
        Column(
            Modifier.widthIn(max = 1100.dp).fillMaxWidth().fillMaxHeight(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            when (step) {
                Step.WELCOME -> WelcomePage(onStart = ::next, onSkip = ::finish)
                Step.NAME -> NamePage(vm, onNext = ::next)
                Step.FAVORITES -> FavoritesPage(vm, onNext = ::next)
                Step.WEATHER -> WeatherPage(vm, onNext = ::next)
                Step.HOME_APP -> HomeAppPage(vm, onNext = ::next)
                Step.MEDIA -> MediaPage(vm, onNext = ::next)
                Step.LOOK -> LookPage(vm, onNext = ::next)
                Step.DONE -> DonePage(onFinish = ::finish)
            }
            if (step != Step.WELCOME && step != Step.DONE) {
                Spacer(Modifier.height(28.dp))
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
    Spacer(Modifier.height(28.dp))
}

/** The page's buttons: the main one first (and focused when the page opens). */
@Composable
private fun Buttons(
    primary: String,
    onPrimary: () -> Unit,
    secondary: String? = null,
    onSecondary: () -> Unit = {},
    third: String? = null,
    onThird: () -> Unit = {},
    focusFirst: Boolean = true,
) {
    val first = remember { FocusRequester() }
    if (focusFirst) LaunchedEffect(primary) { first.requestFocusSafely() }
    Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        GlassButton(primary, onClick = onPrimary, modifier = Modifier.focusRequester(first))
        if (secondary != null) GlassButton(secondary, onClick = onSecondary)
        if (third != null) GlassButton(third, onClick = onThird)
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
    val focusManager = LocalFocusManager.current
    LaunchedEffect(Unit) { field.requestFocusSafely() }
    Heading("What should we call you?", "Your name goes on your viewer circle. Others in the house can have their own, with their own Home, later.")
    TvTextField(
        value = name,
        onValueChange = { name = it.take(20) },
        placeholder = "Your name",
        focusRequester = field,
        // The keyboard's tick closes it and lands on Next.
        onDone = { focusManager.moveFocus(FocusDirection.Down) },
        modifier = Modifier.width(520.dp),
    )
    Spacer(Modifier.height(28.dp))
    Buttons("Next", {
        if (name.isNotBlank()) vm.updateProfile(me.id) { it.copy(name = name.trim()) }
        onNext()
    }, focusFirst = false)
}

@Composable
private fun ColumnScope.FavoritesPage(vm: LauncherViewModel, onNext: () -> Unit) {
    val home by vm.homeState.collectAsStateWithLifecycle()
    val pinned = home.dock.map { it.id }.toSet()
    val apps = home.all.filter { it.isInstalledApp && it.id !in home.hidden }.sortedBy { it.label.lowercase() }
    val firstApp = remember { FocusRequester() }
    val next = remember { FocusRequester() }
    // Focus starts on the first app; with no apps to pick, on Next.
    LaunchedEffect(apps.isEmpty()) { (if (apps.isEmpty()) next else firstApp).requestFocusSafely() }
    Heading(
        "Pick your favorite apps",
        "They sit in the first row on Home, in the order you pick them. Up to ${home.favoriteSlots}, one for each box in the row.",
    )
    // Next sits beside the list, not under it: Right from any app reaches it, however many apps
    // there are, and it stays on screen while the list scrolls.
    Row(
        Modifier.fillMaxWidth().weight(1f, fill = false),
        horizontalArrangement = Arrangement.spacedBy(24.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            itemsIndexed(apps, key = { _, app -> app.id }) { i, app ->
                GlassRow(
                    app.label,
                    onClick = { vm.togglePin(app.id) },
                    trailing = { CheckMark(app.id in pinned) },
                    modifier = Modifier.fillMaxWidth()
                        .then(if (i == 0) Modifier.focusRequester(firstApp) else Modifier)
                        .focusProperties { if (i % 3 == 2 || i == apps.lastIndex) right = next },
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            GlassButton("Next", onClick = onNext, modifier = Modifier.focusRequester(next))
            Spacer(Modifier.height(10.dp))
            // Out of the row's boxes; a pinned folder counts too, so this is the row as a whole.
            Text(
                if (home.favoritesFull) "${pinned.size} of ${home.favoriteSlots} · Full" else "${pinned.size} of ${home.favoriteSlots}",
                style = MaterialTheme.typography.bodyMedium,
                color = TextTertiary,
            )
        }
    }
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
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var isDefault by remember { mutableStateOf(vm.isDefaultHome()) }
    var serviceOn by remember { mutableStateOf(RemoteKeyService.isEnabled(context)) }
    // Went to Accessibility and came back with the service still off: the switch likely flipped back.
    var tried by remember { mutableStateOf(false) }
    var leftForAccessibility by remember { mutableStateOf(false) }
    // Back from Android's own page: did they turn VelaShelf on?
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                isDefault = vm.isDefaultHome()
                serviceOn = RemoteKeyService.isEnabled(context)
                if (leftForAccessibility && !serviceOn && HomeTakeover.CAN_BE_RESTRICTED) tried = true
                leftForAccessibility = false
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val turnOn = rememberAccessibilityConsent {
        leftForAccessibility = true
        scope.launch { vm.turnOnAccessibility() }
    }
    when {
        serviceOn -> {
            Heading("VelaShelf is your Home", "The remote's Home button, and turning on the TV, bring you here. You can change this in Settings › Start-up & Access.")
            Buttons("Next", onNext)
        }
        // Android flips the switch back off for apps installed from a file until this is allowed.
        tried -> {
            Heading("One more step", HomeTakeover.BLOCKED_HELP)
            Buttons("Open App Info", { HomeTakeover.openAppInfo(context) }, "Open Accessibility", turnOn, "Not Now", onNext)
        }
        // Google TV reports VelaShelf as the default yet still opens its own home screen.
        isDefault -> {
            Heading(
                "VelaShelf is your Home",
                "On Google TV the Home button still opens Google's home screen. If it does, turn on VelaShelf in Accessibility and it opens here instead.",
            )
            Buttons("Next", onNext, "Open Accessibility", turnOn)
        }
        else -> {
            Heading(
                "Make VelaShelf your Home",
                "Turn on VelaShelf in Accessibility, then come back. The Home button, and turning on the TV, will open VelaShelf instead of the TV's own home screen. Nothing on screen is read.",
            )
            Buttons("Open Accessibility", turnOn, "Not Now", onNext)
        }
    }
}

/**
 * Media access, for Now Playing: switched on in the TV's own Notification access page, no
 * debugging needed. Where the TV hides that page, the next step (Device Access) brings it.
 */
@Composable
private fun MediaPage(vm: LauncherViewModel, onNext: () -> Unit) {
    val media = rememberMediaAccess(vm)
    val context = LocalContext.current
    Heading(
        "Show what's playing",
        "Home and the screensaver can show the song, podcast or show playing, with play and pause. In the TV's Notification access, " +
            "turn on VelaShelf Now Playing, then come back. VelaShelf only looks at what's playing, never your notifications.",
    )
    if (media.on) {
        Text("Media access is on.", style = MaterialTheme.typography.titleMedium, color = Accent)
        Spacer(Modifier.height(24.dp))
        Buttons("Next", onNext)
    } else {
        val note = when {
            media.blocked -> MEDIA_BLOCKED_HELP
            // The settings rows say "Select this"; here it's a button.
            media.message == MEDIA_STILL_OFF -> "VelaShelf Now Playing is still off. Choose Open Notification Access to try again."
            else -> media.message
        }
        note?.let {
            Text(it, style = MaterialTheme.typography.bodyLarge, color = TextSecondary, textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 820.dp))
            Spacer(Modifier.height(20.dp))
        }
        if (media.blocked) {
            Buttons(
                "Open App Info", { HomeTakeover.openAppInfo(context) },
                "Open Notification Access", { media.request() },
                "Not Now", onNext,
            )
        } else {
            Buttons("Open Notification Access", { media.request() }, "Not Now", onNext)
        }
    }
}

// Device Access isn't a setup step: it needs Developer options, and TVs that only offer Wireless
// debugging can't use it, so it waits in Settings › Start-up & Access for whoever wants it.

/** Shown when Developer options isn't unlocked yet, so About opened in its place. */
internal const val DEVELOPER_OPTIONS_LOCKED =
    "Developer options isn't on yet. In About, select Build seven times, then come back and choose Developer Options again."

/**
 * How Home looks, from a few ready-made looks shown as small previews. Picking one applies it at
 * once; Next keeps whatever is chosen (the current look if none is picked).
 */
@Composable
private fun LookPage(vm: LauncherViewModel, onNext: () -> Unit) {
    val look by vm.appearance.collectAsStateWithLifecycle()
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { first.requestFocusSafely() }
    Heading("Choose a look", "Pick one to start with. Every part of it can be changed later in Settings › Appearance.")
    LookPicker(look, { preset -> vm.updateLook { preset.applyTo(it) } }, firstFocus = first, cardWidth = 196.dp)
    Spacer(Modifier.height(12.dp))
    Buttons("Next", onNext, focusFirst = false)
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

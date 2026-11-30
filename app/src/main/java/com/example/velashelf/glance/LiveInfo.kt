package com.example.velashelf.glance

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.util.Log
import android.util.Xml
import androidx.core.content.ContextCompat
import com.example.velashelf.data.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser

data class ConnectionInfo(val network: String, val online: Boolean, val bluetooth: String?)

/** Network type and Bluetooth state, read on demand (cheap; Home polls it while visible). */
object ConnectionSource {

    fun read(context: Context): ConnectionInfo {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = runCatching { cm.getNetworkCapabilities(cm.activeNetwork) }.getOrNull()
        val network = when {
            caps == null -> "Offline"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile data"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
            else -> "Connected"
        }
        val online = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
        return ConnectionInfo(network, online, bluetooth(context))
    }

    /** Needs BLUETOOTH_CONNECT on Android 12+; until it's granted, Bluetooth isn't shown. */
    fun bluetoothAllowed(context: Context): Boolean =
        Build.VERSION.SDK_INT < 31 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    private fun bluetooth(context: Context): String? = runCatching {
        if (Build.VERSION.SDK_INT >= 31 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
        ) return null
        val adapter = (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter ?: return null
        if (!adapter.isEnabled) return "Bluetooth off"
        // HID_HOST (remotes, keyboards, game pads) is profile 4; it isn't public API on every version.
        val connected = listOf(BluetoothProfile.A2DP, BluetoothProfile.HEADSET, 4).count { profile ->
            runCatching { adapter.getProfileConnectionState(profile) == BluetoothAdapter.STATE_CONNECTED }.getOrDefault(false)
        }
        if (connected > 0) "Bluetooth · $connected connected" else "Bluetooth on"
    }.onFailure { Log.d("ConnectionSource", "bluetooth: ${it.message}") }.getOrNull()
}

data class League(val key: String, val title: String, val path: String)

data class Game(
    val away: String,
    val awayScore: String,
    val home: String,
    val homeScore: String,
    val status: String,
    val live: Boolean,
)

/** Scores from ESPN's public scoreboard feed (no account needed). */
object ScoresSource {
    val LEAGUES = listOf(
        League("nba", "NBA", "basketball/nba"),
        League("wnba", "WNBA", "basketball/wnba"),
        League("nfl", "NFL", "football/nfl"),
        League("ncaaf", "College Football", "football/college-football"),
        League("mlb", "MLB", "baseball/mlb"),
        League("nhl", "NHL", "hockey/nhl"),
        League("mls", "MLS", "soccer/usa.1"),
        League("epl", "Premier League", "soccer/eng.1"),
        League("laliga", "LaLiga", "soccer/esp.1"),
        League("ucl", "Champions League", "soccer/uefa.champions"),
    )

    fun league(key: String) = LEAGUES.firstOrNull { it.key == key } ?: LEAGUES.first()

    /** Today's games, the followed [team]'s first (or only theirs when it's playing). */
    suspend fun games(leagueKey: String, team: String): List<Game>? = withContext(Dispatchers.IO) {
        runCatching {
            val json = JSONObject(Http.getString("https://site.api.espn.com/apis/site/v2/sports/${league(leagueKey).path}/scoreboard"))
            val events = json.optJSONArray("events") ?: return@runCatching emptyList()
            val games = (0 until events.length()).mapNotNull { i ->
                val event = events.getJSONObject(i)
                val competition = event.optJSONArray("competitions")?.optJSONObject(0) ?: return@mapNotNull null
                val teams = competition.optJSONArray("competitors") ?: return@mapNotNull null
                var home: JSONObject? = null
                var away: JSONObject? = null
                for (t in 0 until teams.length()) {
                    val c = teams.getJSONObject(t)
                    if (c.optString("homeAway") == "home") home = c else away = c
                }
                if (home == null || away == null) return@mapNotNull null
                val status = event.optJSONObject("status")?.optJSONObject("type")
                Game(
                    away = away.optJSONObject("team")?.optString("abbreviation").orEmpty(),
                    awayScore = away.optString("score"),
                    home = home.optJSONObject("team")?.optString("abbreviation").orEmpty(),
                    homeScore = home.optString("score"),
                    status = status?.optString("shortDetail").orEmpty(),
                    live = status?.optString("state") == "in",
                )
            }
            val followed = team.trim().uppercase()
            if (followed.isEmpty()) games.sortedByDescending { it.live }
            else games.filter { it.home.equals(followed, true) || it.away.equals(followed, true) }
                .ifEmpty { games.sortedByDescending { it.live } }
        }.onFailure { Log.w("ScoresSource", "scores failed", it) }.getOrNull()
    }
}

/** Headlines from any RSS or Atom feed. */
object HeadlinesSource {
    suspend fun titles(url: String): List<String>? = withContext(Dispatchers.IO) {
        runCatching {
            val bytes = Http.getBytes(url, maxBytes = 4 * 1024 * 1024)
            val parser = Xml.newPullParser().apply { setInput(bytes.inputStream(), null) }
            val titles = ArrayList<String>()
            var inItem = false
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT && titles.size < 20) {
                if (event == XmlPullParser.START_TAG) {
                    when (parser.name) {
                        "item", "entry" -> inItem = true
                        "title" -> if (inItem) parser.nextText().trim().takeIf { it.isNotEmpty() }?.let { titles += it }
                    }
                } else if (event == XmlPullParser.END_TAG && (parser.name == "item" || parser.name == "entry")) {
                    inItem = false
                }
                event = parser.next()
            }
            titles
        }.onFailure { Log.w("HeadlinesSource", "feed failed: $url", it) }.getOrNull()
    }
}

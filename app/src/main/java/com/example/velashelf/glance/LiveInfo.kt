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


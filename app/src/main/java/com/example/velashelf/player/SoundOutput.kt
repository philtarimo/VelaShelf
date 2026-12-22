package com.example.velashelf.player

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat

/** How long the TV's sound is left to settle after a change before Live TV tunes again. */
private const val SETTLE_MS = 1_500L

/** After the screen comes on: HDMI and the TV's sound chip can take a few seconds to wake. */
private const val WAKE_SETTLE_MS = 3_000L

/**
 * A number that goes up each time the TV's sound output changes: a soundbar or receiver on HDMI
 * (ARC/eARC) coming or going, headphones, Bluetooth, or the screen waking up.
 *
 * A player keeps the sound output it opened with. If the TV switches outputs underneath it (as it
 * does while waking, when the soundbar answers a few seconds after the picture), that player can
 * stay silent, or keep the old output's delay and put the voice out of step with the lips, until
 * it's opened again. Live TV keys its stream on this number so it opens again on the settled output.
 */
@Composable
fun rememberSoundOutputChanges(): Int {
    val context = LocalContext.current
    var changes by remember { mutableIntStateOf(0) }
    DisposableEffect(context) {
        val audioManager = context.getSystemService(AudioManager::class.java)
        val handler = Handler(Looper.getMainLooper())
        val bump = Runnable { changes++ }
        fun changed(settle: Long) {
            handler.removeCallbacks(bump)
            handler.postDelayed(bump, settle)
        }

        // Registering reports the outputs already there; only a real difference counts.
        fun outputs(): Set<Int> = audioManager?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            ?.map { it.id }?.toSet().orEmpty()
        var known = outputs()
        val callback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) = check()
            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) = check()
            fun check() {
                val now = outputs()
                if (now != known) {
                    known = now
                    changed(SETTLE_MS)
                }
            }
        }
        audioManager?.registerAudioDeviceCallback(callback, handler)

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (isInitialStickyBroadcast) return
                when (intent.action) {
                    Intent.ACTION_SCREEN_ON -> changed(WAKE_SETTLE_MS)
                    AudioManager.ACTION_HDMI_AUDIO_PLUG -> changed(SETTLE_MS)
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(AudioManager.ACTION_HDMI_AUDIO_PLUG)
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)

        onDispose {
            handler.removeCallbacks(bump)
            audioManager?.unregisterAudioDeviceCallback(callback)
            runCatching { context.unregisterReceiver(receiver) }
        }
    }
    return changes
}

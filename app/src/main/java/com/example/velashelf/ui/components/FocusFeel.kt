package com.example.velashelf.ui.components

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.SystemClock
import android.view.KeyEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * Which way the viewer last moved with the remote: -1 left, 1 right, 0 up or down. A newly
 * focused tile swings in from that side and its shine sweeps the same way, so moving across
 * Home feels like one continuous motion.
 */
object FocusMotion {
    var direction by mutableIntStateOf(1)
        private set

    private var movedAt = 0L

    /**
     * True when focus just moved because the viewer pressed a direction. Focus that Home puts
     * back by itself (returning from an app, after an edit) shouldn't swing in.
     */
    val viewerMoved: Boolean get() = SystemClock.uptimeMillis() - movedAt < 400

    fun note(event: KeyEvent) {
        if (event.action != KeyEvent.ACTION_DOWN) return
        direction = when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> -1
            KeyEvent.KEYCODE_DPAD_RIGHT -> 1
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> 0
            else -> return
        }
        movedAt = SystemClock.uptimeMillis()
    }
}

/**
 * A soft tick for moving and selecting with the remote (off unless the viewer turns it on). It's
 * a 30 ms tone made in memory, so there's no sound file, and it's quiet enough to sit under
 * whatever else is playing.
 */
object FocusClicks {
    private const val RATE = 44100
    private var track: AudioTrack? = null

    fun play(event: KeyEvent) {
        if (event.action != KeyEvent.ACTION_DOWN || event.repeatCount > 0) return
        val select = when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> false
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> true
            else -> return
        }
        runCatching {
            val t = track ?: build().also { track = it }
            t.stop()
            t.reloadStaticData()
            // Select sounds a touch lower than moving.
            t.setPlaybackRate(if (select) (RATE * 0.8f).toInt() else RATE)
            t.play()
        }
    }

    private fun build(): AudioTrack {
        val samples = RATE * 30 / 1000
        val pcm = ShortArray(samples) { i ->
            val time = i / RATE.toDouble()
            // A 1.7 kHz tone that dies away fast: a tick, not a beep.
            (sin(2 * PI * 1700 * time) * exp(-time * 160) * 0.16 * Short.MAX_VALUE).toInt().toShort()
        }
        return AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build(),
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build(),
            )
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(samples * 2)
            .build()
            .also { it.write(pcm, 0, samples) }
    }
}

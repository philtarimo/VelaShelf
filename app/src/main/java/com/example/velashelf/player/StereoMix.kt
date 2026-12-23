package com.example.velashelf.player

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import kotlin.math.roundToInt

/**
 * Live TV's Stereo compatibility: surround sound (5.1 on many antenna channels) mixed down to two
 * channels, for TVs and speakers that stay silent with more. Inside Media3, so the TV's own lip
 * sync (tunneled playback) still keeps the voice on the lips, which VLC's stereo output couldn't.
 *
 * Centre and surrounds go in 3 dB down and the low-frequency channel is left out, as stereo
 * downmixes usually do; the sum is scaled so a loud centre alone can't clip. Mono and stereo pass
 * through untouched.
 */
@OptIn(UnstableApi::class)
internal class StereoMix : BaseAudioProcessor() {
    private var gains = FloatArray(0)

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        // Media3 hands processors 16-bit sound unless float output is on, which Stereo keeps off.
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) return AudioProcessor.AudioFormat.NOT_SET
        gains = stereoGains(inputAudioFormat.channelCount) ?: return AudioProcessor.AudioFormat.NOT_SET
        return AudioProcessor.AudioFormat(inputAudioFormat.sampleRate, 2, C.ENCODING_PCM_16BIT)
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val channels = inputAudioFormat.channelCount
        val frames = inputBuffer.remaining() / (2 * channels)
        val output = replaceOutputBuffer(frames * 4)
        repeat(frames) {
            var left = 0f
            var right = 0f
            for (c in 0 until channels) {
                val sample = inputBuffer.getShort().toFloat()
                left += sample * gains[2 * c]
                right += sample * gains[2 * c + 1]
            }
            output.putShort(clip(left))
            output.putShort(clip(right))
        }
        // Any odd bytes left over (there shouldn't be) are dropped, so the stream never stalls.
        inputBuffer.position(inputBuffer.limit())
        output.flip()
    }

    override fun onReset() {
        gains = FloatArray(0)
    }
}

private fun clip(value: Float): Short = value.roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()

private const val DOWN_3DB = 0.70710677f

/**
 * Left and right gains for each input channel, in Android's channel order for that count (as Media3
 * lays sound out for the TV), or null to leave the sound as it is (mono, stereo, or a count with
 * no standard layout).
 */
internal fun stereoGains(channels: Int): FloatArray? {
    // L, R, C, LFE, Ls/Rs and back as left/right/both pairs.
    val fl = floatArrayOf(1f, 0f)
    val fr = floatArrayOf(0f, 1f)
    val centre = floatArrayOf(DOWN_3DB, DOWN_3DB)
    val lfe = floatArrayOf(0f, 0f)
    val sl = floatArrayOf(DOWN_3DB, 0f)
    val sr = floatArrayOf(0f, DOWN_3DB)
    val backCentre = floatArrayOf(0.5f, 0.5f)
    val layout = when (channels) {
        3 -> listOf(fl, fr, centre)
        4 -> listOf(fl, fr, sl, sr)
        5 -> listOf(fl, fr, centre, sl, sr)
        6 -> listOf(fl, fr, centre, lfe, sl, sr)
        7 -> listOf(fl, fr, centre, lfe, sl, sr, backCentre)
        8 -> listOf(fl, fr, centre, lfe, sl, sr, sl, sr)
        else -> return null
    }
    // Scaled so the front and centre together reach full level at most.
    val scale = 1f / (1f + DOWN_3DB)
    return FloatArray(channels * 2) { layout[it / 2][it % 2] * scale }
}

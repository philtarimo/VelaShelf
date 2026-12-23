package com.example.velashelf.player

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StereoMixTest {
    private fun mix(channels: Int, vararg frames: ShortArray): List<Pair<Short, Short>> {
        val mix = StereoMix()
        mix.configure(AudioProcessor.AudioFormat(48_000, channels, C.ENCODING_PCM_16BIT))
        mix.flush()
        val input = ByteBuffer.allocateDirect(frames.size * channels * 2).order(ByteOrder.nativeOrder())
        frames.forEach { f -> f.forEach { input.putShort(it) } }
        input.flip()
        mix.queueInput(input)
        val out = mix.output
        return List(out.remaining() / 4) { out.getShort() to out.getShort() }
    }

    @Test
    fun `mono and stereo pass through`() {
        assertNull(stereoGains(1))
        assertNull(stereoGains(2))
        val mix = StereoMix()
        val out = mix.configure(AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT))
        assertEquals(AudioProcessor.AudioFormat.NOT_SET, out)
        assertFalse(mix.isActive)
    }

    @Test
    fun `five point one comes out as two channels`() {
        val mix = StereoMix()
        val out = mix.configure(AudioProcessor.AudioFormat(48_000, 6, C.ENCODING_PCM_16BIT))
        assertEquals(2, out.channelCount)
        assertTrue(mix.isActive)
    }

    @Test
    fun `centre goes to both sides, fronts to their own, LFE left out`() {
        // L, R, C, LFE, Ls, Rs
        val (centre) = mix(6, shortArrayOf(0, 0, 10_000, 0, 0, 0))
        assertEquals(centre.first, centre.second)
        assertTrue(centre.first > 0)
        val (left) = mix(6, shortArrayOf(10_000, 0, 0, 0, 0, 0))
        assertTrue(left.first > 0)
        assertEquals(0, left.second.toInt())
        val (lfe) = mix(6, shortArrayOf(0, 0, 0, 30_000, 0, 0))
        assertEquals(0 to 0, lfe.first.toInt() to lfe.second.toInt())
    }

    @Test
    fun `loud front and centre together never wrap around`() {
        val (loud) = mix(6, shortArrayOf(Short.MAX_VALUE, Short.MAX_VALUE, Short.MAX_VALUE, 0, Short.MAX_VALUE, Short.MAX_VALUE))
        assertTrue(loud.first > 30_000)
        assertTrue(loud.second > 30_000)
        val (quiet) = mix(6, shortArrayOf(Short.MIN_VALUE, Short.MIN_VALUE, Short.MIN_VALUE, 0, Short.MIN_VALUE, Short.MIN_VALUE))
        assertTrue(quiet.first < -30_000)
    }

    @Test
    fun `every frame is kept`() {
        val out = mix(6, *Array(100) { shortArrayOf(1000, 2000, 0, 0, 0, 0) })
        assertEquals(100, out.size)
    }
}

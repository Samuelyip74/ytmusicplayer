package com.example.ytmusicplayer

import com.example.ytmusicplayer.karaoke.VoiceGain
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceGainTest {
    @Test fun lowNoiseFadesDuringPausesAndVoiceReturnsImmediately() {
        val gain = VoiceGain()
        val output = ShortArray(80)
        val voice = ShortArray(80) { 250 }
        val noise = ShortArray(80) { 30 }
        repeat(200) { gain.process(voice, output, 80) }
        gain.process(noise, output, 80)
        assertTrue(output.last() > 30)
        repeat(100) { gain.process(noise, output, 80) }
        assertTrue(output.last() in 1..10)
        gain.process(voice, output, 80)
        assertTrue(output.last() > 3000)
    }

    @Test fun silenceRemainsSilent() {
        val output = ShortArray(80) { 123 }
        assertEquals(0, VoiceGain().process(ShortArray(80), output, 80))
        assertArrayEquals(ShortArray(80), output)
    }

    @Test fun loudNotesAfterQuietInputDoNotOverflow() {
        val gain = VoiceGain()
        val output = ShortArray(80)
        val quiet = ShortArray(80) { 100 }
        repeat(200) { gain.process(quiet, output, 80) }
        val loud = shortArrayOf(Short.MIN_VALUE, Short.MAX_VALUE)
        assertEquals(32768, gain.process(loud, output, 2))
        assertArrayEquals(loud, output.copyOf(2))
    }
}

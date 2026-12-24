package com.example.ytmusicplayer.karaoke

import kotlin.math.abs

/** One instance per mic session. Each block is about 5 ms of mono PCM. */
internal class VoiceGain {
    private var gain = 1f
    private var holdBlocks = 0
    private var level = 1f

    fun process(input: ShortArray, output: ShortArray, count: Int): Int {
        var peak = 0
        for (i in 0 until count) peak = maxOf(peak, abs(input[i].toInt()))
        // Reduce gain immediately for loud notes. Recover slowly between syllables.
        val target = (18000f / maxOf(1, peak)).coerceIn(1f, 16f)
        val start = minOf(gain, target)
        gain = if (peak < SIGNAL) start else start + (target - start) * 0.025f
        // Leave short gaps between syllables alone. Fade down the noise floor during
        // longer pauses instead of holding the previous vocal boost indefinitely.
        if (peak >= SIGNAL) holdBlocks = 30
        else if (holdBlocks > 0) holdBlocks--
        val from = minOf(level, start)
        level = if (holdBlocks > 0) gain else from + (0.25f - from) * 0.12f
        val step = (level - from) / count
        for (i in 0 until count) output[i] = (input[i] * (from + step * i)).toInt().toShort()
        return peak
    }

    companion object {
        const val SIGNAL = 64
    }
}

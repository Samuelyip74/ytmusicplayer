package com.example.ytmusicplayer

import com.example.ytmusicplayer.karaoke.*
import org.junit.Assert.assertEquals
import org.junit.Test

class LyricsTest {
    @Test fun timelineHandlesIntroDuplicateTimesGapsAndBackwardSeek() {
        val lines = linesFor(listOf(Cue(5000, "End"), Cue(100, "一"), Cue(100, "二"),
            Cue(-1, "bad"), Cue(800, ""), Cue(1100, "三")))
        assertEquals(listOf("一", "二", "三"), lines[0].map { it.text })
        assertEquals(-1, lines.lineAt(99))
        assertEquals(0, lines.lineAt(100))
        assertEquals(1, lines.first().activeAt(100))
        assertEquals(-1, lines.first().activeAt(4900))
        assertEquals(1, lines.lineAt(5000))
        assertEquals(0, lines.lineAt(4999))
        assertEquals(-1, linesFor(emptyList()).lineAt(0))
    }

    @Test fun paraformerKeepsChineseTimingAndGroupsEnglishSubwords() {
        val tokens = paraformerTokens(arrayOf("早", "good", "morn@@", "ing", "安"))
        val words = timedWords(tokens, floatArrayOf(0f, .25f, .5f, .75f, 1f), 1500, emptyMap())
        assertEquals(listOf(Cue(0, "早"), Cue(250, " good"), Cue(500, " morning"), Cue(1000, "安")), words)
    }

    @Test fun automaticModeKeepsCoverageWhenTheSecondModelMissesAPhrase() {
        val full = listOf(Cue(100, "早"), Cue(500, "上"), Cue(3000, "好"))
        assertEquals(full, chooseMandarin(full, full.take(1), automatic = true))
        assertEquals(full, chooseMandarin(full, emptyList(), automatic = false))
        assertEquals(full, chooseMandarin(full.take(2), full, automatic = true))
        assertEquals(full, chooseMandarin(full, full.reversed(), automatic = false))
    }

    @Test fun boundaryJitterDoesNotDropOrDuplicateTheWord() {
        val cues = mutableListOf(Cue(11500, "早"), Cue(12060, "上"), Cue(12500, "好"))
        mergeWindow(cues, listOf(Cue(11560, "早"), Cue(11940, "上"), Cue(12560, "好")), 8000, 16000)
        assertEquals("早上好", cues.joinToString("") { it.text })
    }

    @Test fun missingCharactersAreRestoredAndRepeatsSurvive() {
        val cues = mutableListOf(Cue(9700, "一"), Cue(9900, "一"), Cue(10500, "三"))
        mergeWindow(cues, listOf(Cue(9710, "一"), Cue(9910, "一"), Cue(10200, "二"), Cue(10510, "三")), 8000, 16000)
        assertEquals("一一二三", cues.joinToString("") { it.text })
        assertEquals(cues.sortedBy { it.ms }, cues)
    }

    @Test fun quietAudioIsBoostedButSilenceIsSkipped() {
        val quiet = FloatArray(16000) { 0.001f }
        assertEquals(true, levelSpeech(quiet))
        assertEquals(0.1f, quiet[100], 0.001f)
        assertEquals(false, levelSpeech(FloatArray(16000)))
    }

    @Test fun shortOverflowIsGroupedWithThePreviousPhrase() {
        val cues = List(13) { Cue(it * 300L, "字") }
        val lines = linesFor(cues)
        assertEquals(cues, lines.flatten())
        assertEquals(listOf(6, 7), lines.map { it.size })
    }

    @Test fun simplifiedHanUsesCodePointsAndDividesSharedIntervals() {
        val result = timedWords(arrayOf("開門", "𠀀"), floatArrayOf(0.5f, 1.5f), 2000,
            mapOf("開" to "开", "門" to "门"))
        assertEquals(listOf(Cue(500, "开"), Cue(1000, "门"), Cue(1500, "𠀀")), result)
    }

    @Test fun englishSubwordsUseTheFirstTimestamp() {
        val result = timedWords(arrayOf("▁open", "ing", "▁time", "!"),
            floatArrayOf(0.25f, 0.5f, 1f, 1.2f), 2000, emptyMap())
        assertEquals(listOf(Cue(250, "opening"), Cue(1000, " time!")), result)
    }

    @Test fun seekingAndLongPausesClearHighlight() {
        val cues = listOf(Cue(400, "早"), Cue(700, "上"), Cue(4000, "好"))
        assertEquals(2, linesFor(cues).size)
        assertEquals(-1, cues.activeAt(399))
        assertEquals(1, cues.activeAt(700))
        assertEquals(-1, cues.activeAt(3000))
        assertEquals(0, cues.activeAt(400))
    }
}

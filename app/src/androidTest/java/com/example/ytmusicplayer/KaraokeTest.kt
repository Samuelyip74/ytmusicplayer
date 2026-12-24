package com.example.ytmusicplayer

import androidx.test.platform.app.InstrumentationRegistry
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.ReturnCode
import com.example.ytmusicplayer.karaoke.Cue
import com.example.ytmusicplayer.karaoke.KaraokeEngine
import com.example.ytmusicplayer.karaoke.LYRICS_FILE
import com.google.gson.Gson
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class KaraokeTest {
    @Test fun retainsQuietMandarinSpeech() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val dir = File(context.cacheDir, "quiet-test").apply { mkdirs() }
        try {
            val input = File(dir, "input.wav")
            instrumentation.context.assets.open("zh.wav").use { sample ->
                input.outputStream().use { sample.copyTo(it) }
            }
            val mp3 = File(dir, "quiet.mp3")
            val session = FFmpegKit.executeWithArguments(arrayOf(
                "-y", "-i", input.path, "-af", "volume=0.004", "-ar", "44100", "-ac", "2", mp3.path
            ))
            assertTrue(ReturnCode.isSuccess(session.returnCode))
            val stages = mutableListOf<String>()
            KaraokeEngine(context).process(mp3, dir) { stages.add(it) }
            assertTrue(stages.toString(), "Paraformer · 100%" in stages)
            val cues = Gson().fromJson(File(dir, LYRICS_FILE).readText(), Array<Cue>::class.java)
            android.util.Log.i("KaraokeTest", "Quiet speech produced ${cues.size} cues")
            assertTrue("Only ${cues.size} cues survived", cues.size >= 10)
            val text = cues.joinToString("") { it.text }
            android.util.Log.i("KaraokeTest", "Quiet Mandarin: $text")
            assertTrue(text, "早上九点至下午五点" in text)
            assertTrue(cues.toList().zipWithNext().all { (a, b) -> a.ms <= b.ms })
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun separatesAndTimesMandarinSpeech() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val dir = File(context.cacheDir, "karaoke-test").apply { mkdirs() }
        try {
            val source = File(dir, "speech.wav")
            instrumentation.context.assets.open("zh.wav").use { sample ->
                source.outputStream().use { sample.copyTo(it) }
            }
            val mp3 = File(dir, "sample.mp3")
            val session = FFmpegKit.executeWithArguments(arrayOf(
                "-y", "-stream_loop", "4", "-i", source.path, "-ac", "2", "-ar", "44100", mp3.path
            ))
            assertTrue(ReturnCode.isSuccess(session.returnCode))
            KaraokeEngine(context).process(mp3, dir) { android.util.Log.i("KaraokeTest", it) }
            for (stem in listOf("voice", "backing")) assertTrue(File(dir, "$stem.mp3").length() > 1024)
            val json = File(dir, LYRICS_FILE).readText()
            val cues = Gson().fromJson(json, Array<Cue>::class.java)
            android.util.Log.i("KaraokeTest", "Repeated speech produced ${cues.size} cues")
            assertTrue("Expected five phrases", cues.size >= 60)
            val text = cues.joinToString("") { it.text }
            assertTrue(text, Regex("早上九点至下午五点").findAll(text).count() == 5)
            assertTrue(cues.first().ms < cues.last().ms)
            assertTrue(cues.last().ms > 20_000)
            assertTrue(cues.toList().zipWithNext().all { (a, b) -> a.ms <= b.ms })
            assertTrue(cues.any { it.text.length == 1 && it.text[0] in '一'..'鿿' })
            val vocalTime = File(dir, "voice.mp3").lastModified()
            val work = File(dir, "work").apply { mkdirs() }
            KaraokeEngine(context).refresh(dir, work, "sense-zh") {}
            val baseline = Gson().fromJson(File(dir, LYRICS_FILE).readText(), Array<Cue>::class.java)
            val stages = mutableListOf<String>()
            KaraokeEngine(context).refresh(dir, work, "zh") { stages.add(it) }
            assertTrue(stages.toString(), "Paraformer · 100%" in stages)
            val updated = Gson().fromJson(File(dir, LYRICS_FILE).readText(), Array<Cue>::class.java)
            assertTrue(updated.size >= 60)
            val refreshed = updated.joinToString("") { it.text }
            android.util.Log.i("KaraokeTest", "SenseVoice: " + baseline.joinToString("") { it.text })
            android.util.Log.i("KaraokeTest", "Paraformer: $refreshed")
            assertTrue(refreshed, Regex("早上九点至下午五点").findAll(refreshed).count() == 5)
            assertTrue(File(dir, "voice.mp3").lastModified() == vocalTime)
        } finally {
            dir.deleteRecursively()
        }
    }
}

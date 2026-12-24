package com.example.ytmusicplayer

import androidx.test.platform.app.InstrumentationRegistry
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.ReturnCode
import com.example.ytmusicplayer.karaoke.SingingTake
import com.example.ytmusicplayer.karaoke.VoiceGain
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt

class SingingTakeTest {
    @Test fun quietSpeechSurvivesSavingAndMixing() {
        val test = InstrumentationRegistry.getInstrumentation()
        val app = test.targetContext
        val sample = File.createTempFile("quiet", ".wav", app.cacheDir)
        val bed = File(app.cacheDir, sample.name + ".wav")
        val raw = File(app.cacheDir, sample.name + ".pcm")
        fun takes() = SingingTake.files(app).filter { it.name.contains(sample.name) }
        fun convert(file: File, vararg options: String) {
            val result = FFmpegKit.executeWithArguments(arrayOf("-y", "-loglevel", "error", "-i", file.path, *options))
            assertTrue(result.output, ReturnCode.isSuccess(result.returnCode))
        }
        fun decode(file: File): ShortArray {
            convert(file, "-ac", "1", "-ar", "16000", "-f", "s16le", raw.path)
            val pcm = ByteBuffer.wrap(raw.readBytes()).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
            return ShortArray(pcm.remaining()).also { pcm.get(it) }
        }
        // The backing starts late so only the microphone can contribute in this window.
        fun rms(data: ShortArray) = sqrt((0 until 32000).sumOf { data[it].toDouble() * data[it] } / 32000)
        try {
            test.context.assets.open("zh.wav").use { input -> sample.outputStream().use { input.copyTo(it) } }
            convert(sample, "-af", "adelay=3000:all=1", bed.path)
            val speech = decode(sample)
            val quiet = ShortArray(speech.size) { (speech[it] / 24).toShort() }
            val gain = VoiceGain()
            val voice = ShortArray(80)
            val take = SingingTake(app, sample.name, bed, 0)
            for (start in 0..quiet.size - 80 step 80) {
                val peak = gain.process(quiet.copyOfRange(start, start + 80), voice, 80)
                take.append(voice, 80, 16000, peak)
            }
            take.finish()
            for (i in 1..100) {
                if (takes().size == 2) break
                Thread.sleep(100)
            }
            assertTrue(rms(quiet) > 0)
            for (ext in listOf("wav", "mp3")) {
                val saved = decode(takes().single { it.extension == ext })
                android.util.Log.i("Sing", "Quiet speech RMS ${rms(quiet)} -> $ext ${rms(saved)}")
                assertTrue(rms(saved) > rms(quiet) * 5)
            }
        } finally {
            takes().forEach { it.delete() }
            listOf(sample, bed, raw).forEach { it.delete() }
        }
    }
}

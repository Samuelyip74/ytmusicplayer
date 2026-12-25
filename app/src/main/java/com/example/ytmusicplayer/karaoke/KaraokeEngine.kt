package com.example.ytmusicplayer.karaoke

import android.content.Context
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.ReturnCode
import com.google.gson.Gson
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineParaformerModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineSenseVoiceModelConfig
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

internal const val LYRICS_FILE = "lyrics-v3.json"

internal class KaraokeEngine(private val context: Context) {
    private val models = File(context.noBackupFilesDir, "models-v1")

    private fun install(paraformer: Boolean = false) {
        models.mkdirs()
        for (name in context.assets.list("karaoke").orEmpty()) {
            if (name.startsWith("paraformer-") != paraformer) continue
            val file = File(models, name)
            if (file.isFile) continue
            if (name.endsWith(".onnx")) context.assets.openFd("karaoke/$name").use { descriptor ->
                check(models.usableSpace > descriptor.length + 64_000_000) { "Free storage for $name" }
            }
            val part = File(models, "$name.tmp")
            context.assets.open("karaoke/$name").use { input ->
                part.outputStream().use { input.copyTo(it) }
            }
            check(part.renameTo(file)) { "Cannot install model" }
        }
    }

    private fun convert(vararg args: String) {
        val session = FFmpegKit.executeWithArguments(arrayOf("-y", "-loglevel", "error", *args))
        check(ReturnCode.isSuccess(session.returnCode)) { "Audio conversion failed" }
    }

    fun process(source: File, dir: File, status: (String) -> Unit) {
        status("Loading local models")
        if (!models.isDirectory) check(dir.usableSpace > 350_000_000) { "Free more storage for models" }
        install()
        val mix = File(dir, "mix.raw")
        val speech = File(dir, "speech.raw")
        val format = arrayOf("-f", "s16le", "-ac", "2", "-ar", "44100")
        status("Decoding audio")
        convert("-i", source.path, "-vn", *format, mix.path)
        check(mix.length() > 0) { "No audio found" }
        check(dir.usableSpace > mix.length() * 2 + 250_000_000) { "Free more storage" }
        Spleeter().separate(models, dir) { status("Separating vocals · $it%") }
        mix.delete()
        status("Saving tracks")
        for (stem in listOf("voice", "backing")) {
            val raw = File(dir, "$stem.raw")
            if (stem == "voice") {
                convert(*format, "-i", raw.path, "-ac", "1", "-ar", "16000", "-f", "s16le", speech.path)
            }
            convert(*format, "-i", raw.path, "-b:a", "192k", File(dir, "$stem.mp3").path)
            raw.delete()
        }
        val cues = transcribe(speech, "auto", status)
        speech.delete()
        File(dir, LYRICS_FILE).writeText(Gson().toJson(cues))
    }

    fun refresh(dir: File, work: File, language: String, status: (String) -> Unit) {
        install()
        val speech = File(work, "speech.raw")
        convert("-i", File(dir, "voice.mp3").path, "-ac", "1", "-ar", "16000", "-f", "s16le", speech.path)
        val cues = transcribe(speech, language, status)
        check(cues.isNotEmpty()) { "No words detected. Previous lyrics kept." }
        val updated = File(work, LYRICS_FILE)
        updated.writeText(Gson().toJson(cues))
        val previous = File(dir, LYRICS_FILE)
        if (previous.isFile) previous.copyTo(File(dir, "$LYRICS_FILE.bak"), overwrite = true)
        check(updated.renameTo(previous)) { "Cannot update lyrics" }
    }

    private fun transcribe(file: File, language: String, status: (String) -> Unit): List<Cue> {
        val simplified = File(models, "TSCharacters.txt").readLines().filter { '\t' in it }
            .associate { it.substringBefore('\t') to it.substringAfter('\t').substringBefore(' ') }
        val senseVoice = OfflineModelConfig(
            senseVoice = OfflineSenseVoiceModelConfig(
                model = File(models, "model.int8.onnx").path, language = if (language == "sense-zh") "zh" else language,
                useInverseTextNormalization = false
            ),
            tokens = File(models, "tokens.txt").path, numThreads = 2
        )
        val windows = mutableListOf<Window>()
        recognize(file, senseVoice, simplified, "SenseVoice", status) { start, end, lang, words ->
            val mandarin = language == "zh" || (language == "auto" && lang.trim('<', '|', '>') == "zh")
            windows.add(Window(start, end, mandarin, words))
        }
        // Release the first native session before loading the Mandarin model.
        val candidates = windows.filter { it.mandarin }.associateBy { it.start }
        if (candidates.isNotEmpty()) {
            try {
                status("Loading Paraformer")
                install(paraformer = true)
                val model = OfflineModelConfig(
                    paraformer = OfflineParaformerModelConfig(model = File(models, "paraformer-model.int8.onnx").path),
                    tokens = File(models, "paraformer-tokens.txt").path, numThreads = 2
                )
                var accepted = 0
                recognize(file, model, simplified, "Paraformer", status, candidates.keys) { start, _, _, words ->
                    val window = candidates.getValue(start)
                    window.words = chooseMandarin(window.words, words, language == "auto")
                    if (window.words === words && words.isNotEmpty()) accepted++
                }
                if (accepted > 0) status("Paraformer · 100%")
                else if (language == "zh") error("No timed Mandarin detected. Previous lyrics kept.")
            } catch (e: Exception) {
                if (language == "zh") throw e
                android.util.Log.w("Karaoke", "Using SenseVoice after Paraformer failed", e)
            }
        }
        val cues = mutableListOf<Cue>()
        var previousEnd = 0L
        for (window in windows) {
            mergeWindow(cues, window.words.map { it.copy(ms = window.start + it.ms) }, window.start, previousEnd)
            previousEnd = window.end
        }
        return cues
    }

    private data class Window(val start: Long, val end: Long, val mandarin: Boolean, var words: List<Cue>)

    private fun recognize(
        file: File, config: OfflineModelConfig, simplified: Map<String, String>,
        name: String, status: (String) -> Unit, selected: Set<Long>? = null,
        accept: (Long, Long, String, List<Cue>) -> Unit
    ) {
        val recognizer = OfflineRecognizer(config = OfflineRecognizerConfig(modelConfig = config))
        try {
            RandomAccessFile(file, "r").use { input ->
                val duration = input.length() / 32 // 16 kHz, two bytes per sample
                // Each interior phrase is heard in two different contexts.
                var previousEnd = 0L
                for (from in 0L until duration step 8_000L) {
                    if (previousEnd == duration) break
                    val end = minOf(duration, from + 16_000)
                    previousEnd = end
                    if (selected != null && from !in selected) continue
                    status("$name · ${100 * from / duration}%")
                    input.seek(from * 32)
                    val bytes = ByteArray(((end - from) * 32).toInt())
                    input.readFully(bytes)
                    val pcm = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                    val samples = FloatArray(pcm.remaining()) { pcm.get() / 32768f }
                    if (!levelSpeech(samples)) continue
                    val stream = recognizer.createStream()
                    try {
                        stream.acceptWaveform(samples, 16000)
                        recognizer.decode(stream)
                        val result = recognizer.getResult(stream)
                        if (selected != null && result.tokens.isNotEmpty() && result.timestamps.size != result.tokens.size) {
                            // Keep the timed first pass if this window has no reliable alignment.
                            continue
                        }
                        val tokens = if (selected == null) result.tokens else paraformerTokens(result.tokens)
                        val words = timedWords(tokens, result.timestamps, end - from, simplified)
                        accept(from, end, result.lang, words)
                    } finally {
                        stream.release()
                    }
                }
            }
        } finally {
            recognizer.release()
        }
    }
}

/** Smooth gain changes on the recognition copy only. Leave near-silence alone. */
internal fun levelSpeech(samples: FloatArray): Boolean {
    val block = 8000 // half a second at 16 kHz
    val peaks = FloatArray((samples.size + block - 1) / block)
    for (i in samples.indices) peaks[i / block] = maxOf(peaks[i / block], abs(samples[i]))
    if (peaks.none { it > 0.0001f }) return false
    fun gain(i: Int): Float {
        val peak = maxOf(peaks[i], peaks.getOrNull(i - 1) ?: 0f, peaks.getOrNull(i + 1) ?: 0f)
        return if (peak <= 0.0001f) 1f else (0.7f / peak).coerceIn(1f, 100f)
    }
    var startGain = gain(0)
    for (i in peaks.indices) {
        val endGain = gain(minOf(i + 1, peaks.lastIndex))
        for (j in i * block until minOf(samples.size, (i + 1) * block)) {
            samples[j] *= startGain + (endGain - startGain) * (j % block) / block
        }
        startGain = endGain
    }
    return true
}

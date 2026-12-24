package com.example.ytmusicplayer.karaoke

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import org.jtransforms.fft.FloatFFT_1D
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sqrt

private const val FFT = 4096
private const val HOP = 1024
private const val FRAMES = 512
private const val BINS = 1024
private const val MARGIN = 16 * HOP
private const val BLOCK = FRAMES * HOP - 2 * MARGIN
private const val STRIDE = 4 // two signed 16-bit samples

/** Stereo 44.1 kHz PCM. Keep context on both sides of each retained block. */
internal class Spleeter {
    private val runtime = OrtEnvironment.getEnvironment()
    private val fft = FloatFFT_1D(FFT.toLong())
    private val hann = FloatArray(FFT) { (0.5 - 0.5 * cos(2 * PI * it / FFT)).toFloat() }
    private val spectrum = FloatArray(FFT)
    private val magnitude = FloatArray(2 * FRAMES * BINS)
    private val backing = FloatArray(magnitude.size)
    private val voice = FloatArray(magnitude.size)

    fun separate(models: File, dir: File, progress: (Int) -> Unit) {
        OrtSession.SessionOptions().use { options ->
            options.setIntraOpNumThreads(2)
            fun session(name: String) = runtime.createSession(File(models, "$name.fp16.onnx").path, options)
            session("vocals").use { vocals ->
                session("accompaniment").use { music ->
                    RandomAccessFile(File(dir, "mix.raw"), "r").use { input ->
                        val total = input.length() / STRIDE
                        val bytes = ByteArray((FRAMES * HOP + FFT) * STRIDE)
                        val samples = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                        val mix = FloatArray(bytes.size / 2)
                        val output = FloatArray(mix.size)
                        File(dir, "voice.raw").outputStream().use { vocalFile ->
                            File(dir, "backing.raw").outputStream().use { musicFile ->
                                var start = 0L
                                while (start < total) {
                                    progress((100 * start / total).toInt())
                                    val count = minOf(total - start, BLOCK.toLong()).toInt()
                                    val pad = if (start == 0L) MARGIN * STRIDE else 0
                                    bytes.fill(0)
                                    input.seek(maxOf(0L, start - MARGIN) * STRIDE)
                                    input.readFully(bytes, pad, minOf(bytes.size - pad.toLong(), input.length() - input.filePointer).toInt())
                                    for (i in mix.indices) mix[i] = samples[i] / 32768f
                                    predict(mix, output, vocals, music)
                                    for (stem in 0..1) {
                                        for (i in 0 until count * 2) {
                                            val j = MARGIN * 2 + i
                                            val value = if (stem == 0) output[j] else mix[j] - output[j]
                                            samples.put(i, (value * 32768).toInt().coerceIn(-32768, 32767).toShort())
                                        }
                                        (if (stem == 0) vocalFile else musicFile).write(bytes, 0, count * STRIDE)
                                    }
                                    start += count
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun transform(mix: FloatArray, base: Int) {
        for (i in spectrum.indices) spectrum[i] = mix[base + i * 2] * hann[i]
        fft.realForward(spectrum)
        spectrum[1] = 0f // packed Nyquist bin
    }

    private fun predict(mix: FloatArray, output: FloatArray, vocals: OrtSession, music: OrtSession) {
        for (channel in 0..1) for (frame in 0 until FRAMES) {
            transform(mix, frame * HOP * 2 + channel)
            val offset = (channel * FRAMES + frame) * BINS
            for (i in 0 until BINS) {
                val re = spectrum[i * 2]
                val im = spectrum[i * 2 + 1]
                magnitude[offset + i] = sqrt(re * re + im * im)
            }
        }
        OnnxTensor.createTensor(runtime, FloatBuffer.wrap(magnitude), longArrayOf(2, 1, 512, 1024)).use { tensor ->
            fun run(session: OrtSession, dest: FloatArray) {
                session.run(mapOf(session.inputNames.first() to tensor)).use {
                    (it[0] as OnnxTensor).floatBuffer.get(dest)
                }
            }
            run(vocals, voice)
            run(music, backing)
        }
        output.fill(0f)
        for (channel in 0..1) for (frame in 0 until FRAMES) {
            val base = frame * HOP * 2 + channel
            transform(mix, base)
            spectrum.fill(0f, BINS * 2)
            val offset = (channel * FRAMES + frame) * BINS
            for (i in 0 until BINS) {
                val v = voice[offset + i]
                val b = backing[offset + i]
                val mask = v * v / (v * v + b * b + 1e-10f)
                spectrum[i * 2] *= mask
                spectrum[i * 2 + 1] *= mask
            }
            fft.realInverse(spectrum, true)
            // Four overlapping squared Hann windows sum to 1.5.
            for (i in spectrum.indices) output[base + i * 2] += spectrum[i] * hann[i] / 1.5f
        }
    }
}

package com.example.ytmusicplayer.karaoke

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioRouting
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean

/** Android mixes this short PCM stream with ExoPlayer on the media output. */
internal class LiveMic {
    private var job: Job? = null
    @Volatile var volume = 0.6f
    @Volatile var inputLevel = 0
        private set
    @Volatile var quiet = false
        private set
    @Volatile var source = "Mic"
        private set
    @Volatile var monitoring = false
    @Volatile var take: SingingTake? = null

    fun start(scope: CoroutineScope, onStarted: (Boolean) -> Unit, onFailure: (String) -> Unit) {
        stop()
        job = scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    // A quick toggle must not open a second recorder during cleanup.
                    deviceLock.withLock {
                        inputLevel = 0
                        quiet = false
                        source = "Mic"
                        monitor { bluetooth -> launch(Dispatchers.Main) { onStarted(bluetooth) } }
                    }
                }
            } catch (e: Exception) {
                if (isActive) {
                    android.util.Log.w("LiveMic", "Monitoring stopped", e)
                    onFailure(if (e is java.io.IOException) "Recording interrupted. Check available storage."
                        else if (e is RouteChanged) "Audio output changed. Live mic is off."
                        else "Microphone unavailable. Check permission or close other recording apps.")
                }
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
    }

    private class RouteChanged : Exception()

    @SuppressLint("MissingPermission") // Sing requests RECORD_AUDIO before starting the job.
    private fun openInput(rate: Int, size: Int) =
        AudioRecord(MediaRecorder.AudioSource.MIC, rate, AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT, size)

    private fun CoroutineScope.monitor(onStarted: (Boolean) -> Unit) {
        val rate = AudioTrack.getNativeOutputSampleRate(android.media.AudioManager.STREAM_MUSIC)
            .takeIf { it in 16000..96000 } ?: 48000
        val encoding = AudioFormat.ENCODING_PCM_16BIT
        val inputSize = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, encoding)
        val outputSize = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, encoding)
        check(inputSize > 0 && outputSize > 0)
        val samples = ShortArray(rate / 200) // 5 ms, mono
        val voice = ShortArray(samples.size)
        val gain = VoiceGain()
        var quietSamples = 0
        val input = openInput(rate, maxOf(inputSize, samples.size * 4))
        var echo: AcousticEchoCanceler? = null
        var suppressor: NoiseSuppressor? = null
        try {
            check(input.state == AudioRecord.STATE_INITIALIZED)
            val output = AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                .setAudioFormat(AudioFormat.Builder().setSampleRate(rate).setEncoding(encoding)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
                // Reserve room for slower routes, but start with just two blocks queued.
                .setBufferSizeInBytes(maxOf(outputSize, samples.size * 8))
                .build()
            val changed = AtomicBoolean()
            var initialRoute: Int? = null
            val listener = AudioRouting.OnRoutingChangedListener { routing ->
                val id = routing.routedDevice?.id
                if (initialRoute == null) initialRoute = id
                else if (id != initialRoute) changed.set(true)
            }
            try {
                if (!isActive) return
                output.setVolume(0f)
                output.setBufferSizeInFrames(samples.size * 2)
                output.play()
                val route = output.routedDevice
                initialRoute = route?.id
                output.addOnRoutingChangedListener(listener, Handler(Looper.getMainLooper()))
                val bluetooth = when (route?.type) {
                    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
                    AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_BLE_SPEAKER,
                    AudioDeviceInfo.TYPE_BLE_BROADCAST -> true
                    else -> false
                }
                // The effect is optional and attached only to the microphone session.
                suppressor = runCatching {
                    if (NoiseSuppressor.isAvailable()) NoiseSuppressor.create(input.audioSessionId) else null
                }.getOrNull()
                runCatching { suppressor?.enabled = true }
                // Keep echo control for speakers.
                val headphones = when (route?.type) {
                    AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
                    AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_BLE_HEADSET -> true
                    // A2DP can also be an external speaker.
                    else -> false
                }
                if (!headphones) {
                    echo = runCatching {
                        if (AcousticEchoCanceler.isAvailable()) AcousticEchoCanceler.create(input.audioSessionId) else null
                    }.getOrNull()
                    runCatching { echo?.enabled = true }
                }
                val limit = when (route?.type) {
                    null, AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> 0.25f
                    else -> 1f
                }
                input.startRecording()
                check(input.recordingState == AudioRecord.RECORDSTATE_RECORDING)
                onStarted(bluetooth)
                android.util.Log.d("LiveMic", "Source ${input.audioSource}, output ${route?.type}, buffer ${output.bufferSizeInFrames} frames")
                var underruns = output.underrunCount
                var blocks = 0
                var applied = -1f
                while (isActive) {
                    val count = input.read(samples, 0, samples.size, AudioRecord.READ_BLOCKING)
                    check(count > 0)
                    if (changed.get()) throw RouteChanged()
                    if (blocks % 100 == 0) {
                        source = when (input.routedDevice?.type) {
                            AudioDeviceInfo.TYPE_BUILTIN_MIC -> "Phone mic"
                            AudioDeviceInfo.TYPE_BLUETOOTH_SCO, AudioDeviceInfo.TYPE_BLE_HEADSET -> "Bluetooth mic"
                            AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_USB_HEADSET -> "Headset mic"
                            else -> "Mic"
                        }
                    }
                    val peak = gain.process(samples, voice, count)
                    quietSamples = if (peak < VoiceGain.SIGNAL) minOf(rate * 2, quietSamples + count) else 0
                    quiet = quietSamples >= rate * 2
                    inputLevel = maxOf(inputLevel * 98 / 100, (100 * kotlin.math.sqrt(peak / 32768.0)).toInt())
                    take?.append(voice, count, rate, peak)
                    val level = if (monitoring) volume.coerceIn(0f, 1f) * limit else 0f
                    if (level != applied) {
                        output.setVolume(level)
                        applied = level
                    }
                    // Never accumulate a delayed voice backlog when the output stalls.
                    // Keep the phone speaker on unboosted samples to limit feedback.
                    val monitor = if (limit < 1f) samples else voice
                    if (isActive) check(output.write(monitor, 0, count, AudioTrack.WRITE_NON_BLOCKING) >= 0)
                    // Give a device that cannot sustain the short queue another block of headroom.
                    if (++blocks % 100 == 0) {
                        val now = output.underrunCount
                        if (now - underruns >= 2 && output.bufferSizeInFrames < output.bufferCapacityInFrames) {
                            output.setBufferSizeInFrames(minOf(output.bufferCapacityInFrames,
                                output.bufferSizeInFrames + samples.size))
                        }
                        underruns = now
                    }
                }
            } finally {
                output.removeOnRoutingChangedListener(listener)
                output.release()
            }
        } finally {
            runCatching { suppressor?.release() }
            echo?.release()
            input.release()
        }
    }

    private companion object {
        val deviceLock = Mutex()
    }
}

package com.example.ytmusicplayer.karaoke

import android.content.Context
import android.os.SystemClock
import android.widget.Toast
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.ReturnCode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/** One continuous section of the local instrumental. Capture stops at a seek or pause. */
internal class SingingTake(
    private val app: Context,
    private val title: String,
    private val backing: File,
    private val positionMs: Long
) {
    private val started = SystemClock.elapsedRealtime()
    private val date = SimpleDateFormat("yyyy-MM-dd HH.mm.ss", Locale.US).format(Date())
    private val name = "$date - " + title.replace(Regex("""[\\/:*?"<>|\p{Cntrl}]"""), "_").take(48) +
        " - " + UUID.randomUUID().toString().take(8)
    private val pending = File(directory(app), "$name.part")
    private var output: RandomAccessFile? = null
    private var rate = 0
    private var offsetMs = 0L
    private var stopped = false
    private var signalSamples = 0L
    private val buffer = ByteBuffer.allocate(2048).order(ByteOrder.LITTLE_ENDIAN)
    private val shorts = buffer.asShortBuffer()
    @Volatile var durationMs = 0L
        private set

    // Only the capture thread writes samples. Finalization takes the same lock after detachment.
    @Synchronized
    fun append(samples: ShortArray, count: Int, sampleRate: Int, inputPeak: Int) {
        if (stopped) return
        if (inputPeak >= VoiceGain.SIGNAL) signalSamples += count
        if (output == null) {
            rate = sampleRate
            offsetMs = positionMs + (SystemClock.elapsedRealtime() - started - count * 1000L / rate).coerceAtLeast(0)
            pending.parentFile!!.mkdirs()
            output = RandomAccessFile(pending, "rw")
            output!!.seek(44)
        }
        val file = checkNotNull(output)
        shorts.position(0)
        shorts.put(samples, 0, count)
        file.write(buffer.array(), 0, count * 2)
        durationMs = (file.filePointer - 44) * 500 / rate
    }

    @Synchronized
    private fun closeVoice(): File? {
        stopped = true
        val file = output ?: return null
        file.use {
            val bytes = (it.length() - 44).toInt()
            val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
                .put("RIFF".toByteArray()).putInt(bytes + 36).put("WAVEfmt ".toByteArray())
                .putInt(16).putShort(1).putShort(1).putInt(rate).putInt(rate * 2)
                .putShort(2).putShort(16).put("data".toByteArray()).putInt(bytes)
            it.seek(0)
            it.write(header.array())
        }
        val voice = File(directory(app), "$name - Voice.wav")
        check(pending.renameTo(voice))
        return voice
    }

    fun finish() {
        // Let the file finish saving even when the singer navigates away.
        saves.launch {
            val voice = try {
                closeVoice()
            } catch (e: Exception) {
                android.util.Log.e("Sing", "Cannot save voice", e)
                notify("Unable to save recording. Check available storage.")
                return@launch
            }
            if (voice == null) {
                notify("No microphone audio captured.")
                return@launch
            }
            val mixed = File(directory(app), "$name - Mix.mp3")
            val temp = File(directory(app), "$name.mix")
            val success = try {
                val session = FFmpegKit.executeWithArguments(arrayOf(
                    "-y", "-loglevel", "error", "-i", voice.path,
                    "-ss", String.format(Locale.US, "%.3f", offsetMs / 1000.0), "-i", backing.path,
                    "-filter_complex", "[1:a]volume=0.55[bed];[0:a]volume=1.2[v];" +
                        "[v][bed]amix=inputs=2:duration=first:normalize=0,alimiter=limit=0.95:latency=1[out]",
                    "-map", "[out]", "-metadata", "title=$title", "-b:a", "192k", "-f", "mp3", temp.path
                ))
                ReturnCode.isSuccess(session.returnCode) && temp.length() > 0 && temp.renameTo(mixed)
            } catch (e: Exception) {
                android.util.Log.w("Sing", "Cannot mix recording", e)
                false
            } finally {
                temp.delete()
            }
            notify(when {
                signalSamples < rate / 10 -> "Mic input was very low or silent. Check mic access and try singing closer to the phone."
                success -> "Voice and mix saved in Recordings"
                else -> "Voice saved. Could not create mix."
            })
        }
    }

    private suspend fun notify(message: String) = withContext(Dispatchers.Main) {
        Toast.makeText(app, message, Toast.LENGTH_LONG).show()
    }

    companion object {
        private val saves = CoroutineScope(Dispatchers.IO + SupervisorJob())
        fun directory(context: Context) = File(context.noBackupFilesDir, "sing-recordings")
        fun files(context: Context) = directory(context).listFiles().orEmpty()
            .filter { it.extension == "wav" || it.extension == "mp3" }.sortedByDescending { it.name }
    }
}

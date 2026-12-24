package com.example.ytmusicplayer.karaoke

import android.Manifest
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.widget.SeekBar
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.withResumed
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import com.bumptech.glide.Glide
import com.example.ytmusicplayer.PlaylistPlayerManager
import com.example.ytmusicplayer.R
import com.example.ytmusicplayer.databinding.FragmentKaraokeBinding
import com.google.gson.Gson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class KaraokeFragment : Fragment(R.layout.fragment_karaoke) {
    private val mint = Color.parseColor("#65E6CC")
    private val slate = Color.parseColor("#30444F")
    private val player get() = requireNotNull(PlaylistPlayerManager.getPlayer())
    private val mic = LiveMic()
    private var micUi: FragmentKaraokeBinding? = null
    private var backingItem: MediaItem? = null
    private var requestedItem: MediaItem? = null
    private var requestRecording = false
    private var waitingToRecord = false
    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val requested = requestedItem
        val record = requestRecording
        requestedItem = null
        if (requested == null || requested !== backingItem || requested !== player.currentMediaItem) return@registerForActivityResult
        if (!granted) message("Allow microphone access to record or monitor your voice.")
        else viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.lifecycle.withResumed {
                if (requested === backingItem && requested === player.currentMediaItem) {
                    if (record) recordSong() else if (player.isPlaying) micUi?.liveMic?.isChecked = true
                }
            }
        }
    }
    private val playbackListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (!isPlaying) stopMic()
            else if (waitingToRecord) recordSong()
            micUi?.liveMic?.isEnabled = isPlaying
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int
        ) {
            if (mic.take != null) stopRecording()
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (!playWhenReady) stopMic()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            stopMic()
            requestedItem = null
            backingItem = null
            micUi?.micControls?.isVisible = false
        }
    }

    private fun message(text: String) = Toast.makeText(requireContext(), text, Toast.LENGTH_LONG).show()

    private fun hasPermission(item: MediaItem, record: Boolean): Boolean {
        if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.RECORD_AUDIO)
            == PackageManager.PERMISSION_GRANTED) return true
        requestedItem = item
        requestRecording = record
        permission.launch(Manifest.permission.RECORD_AUDIO)
        return false
    }

    private fun startInput() {
        mic.start(viewLifecycleOwner.lifecycleScope, onStarted = { bluetooth ->
            if (mic.monitoring) message(if (bluetooth) "Live mic on. Bluetooth may delay your voice."
                else "Live mic on. Use headphones to reduce feedback.")
            else message("Recording. Turn on Live mic to hear yourself.")
        }) { error ->
            stopMic()
            message(error)
        }
    }

    private fun recordSong() {
        val ui = micUi ?: return
        val item = backingItem ?: return
        if (item !== player.currentMediaItem || !isResumed || !hasPermission(item, true)) return
        if (!player.isPlaying) {
            if (player.playbackState == Player.STATE_ENDED) player.seekTo(0)
            waitingToRecord = true
            ui.record.text = "Cancel"
            player.play()
            return
        }
        waitingToRecord = false
        val backing = File(requireNotNull(item.localConfiguration?.uri?.path))
        mic.take = SingingTake(requireContext().applicationContext,
            item.mediaMetadata.displayTitle?.toString() ?: "Sing", backing, player.currentPosition)
        ui.record.text = "■ 0:00"
        if (!mic.monitoring) startInput()
    }

    private fun stopRecording() {
        waitingToRecord = false
        val take = mic.take
        mic.take = null
        micUi?.record?.text = "● Record"
        if (!mic.monitoring) mic.stop()
        take?.finish()
    }

    private fun stopMic() {
        mic.monitoring = false
        stopRecording()
        micUi?.liveMic?.isChecked = false
    }

    override fun onPause() {
        stopMic()
        super.onPause()
    }

    override fun onDestroyView() {
        PlaylistPlayerManager.removeListener(playbackListener)
        stopMic()
        micUi = null
        requestedItem = null
        backingItem = null
        super.onDestroyView()
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val ui = FragmentKaraokeBinding.bind(view)
        micUi = ui
        PlaylistPlayerManager.addListener(playbackListener)
        ui.record.setOnClickListener {
            if (mic.take != null || waitingToRecord) stopRecording() else recordSong()
        }
        ui.recordings.setOnClickListener {
            player.pause()
            RecordingsDialog().show(childFragmentManager, "recordings")
        }
        ui.micLevel.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onStartTrackingTouch(bar: SeekBar) = Unit
            override fun onStopTrackingTouch(bar: SeekBar) = Unit
            override fun onProgressChanged(bar: SeekBar, progress: Int, user: Boolean) {
                mic.volume = progress / 100f
            }
        })
        ui.liveMic.setOnCheckedChangeListener { toggle, enabled ->
            ui.micLevel.isEnabled = enabled
            val item = backingItem
            if (!enabled) {
                mic.monitoring = false
                if (mic.take == null) mic.stop()
            } else if (item == null || item !== player.currentMediaItem || !player.isPlaying || !isResumed ||
                !hasPermission(item, false)) {
                toggle.isChecked = false
            } else {
                mic.volume = ui.micLevel.progress / 100f
                mic.monitoring = true
                if (mic.take == null) startInput()
            }
        }
        val lyricsAdapter = LyricsAdapter(ui.lyrics) { player.seekTo(it) }
        val app = requireContext().applicationContext
        ui.automatic.isChecked = KaraokeLibrary.automatic(app)
        ui.automatic.setOnCheckedChangeListener { _, enabled ->
            KaraokeLibrary.setAutomatic(app, enabled)
        }
        ui.prev.setOnClickListener { player.seekToPreviousMediaItem() }
        ui.next.setOnClickListener { player.seekToNextMediaItem() }
        ui.play.setOnClickListener {
            if (player.playWhenReady && player.playbackState != Player.STATE_ENDED) player.pause()
            else {
                if (player.playbackState == Player.STATE_ENDED) player.seekTo(0)
                player.play()
            }
        }
        ui.seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onStartTrackingTouch(bar: SeekBar) = Unit
            override fun onStopTrackingTouch(bar: SeekBar) {
                player.seekTo(bar.progress.toLong())
                lyricsAdapter.follow()
            }
            override fun onProgressChanged(bar: SeekBar, value: Int, user: Boolean) = Unit
        })
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                var item: MediaItem? = null
                var dir: File? = null
                var lines: List<List<Cue>>? = null
                var revision = -1L
                var lastProgress: String? = null
                var lastState = ""
                var lastTime = ""
                var lastPlaying: Boolean? = null
                while (true) {
                    ui.inputRow.isVisible = mic.monitoring || mic.take != null
                    if (ui.inputRow.isVisible) {
                        ui.inputMeter.progress = mic.inputLevel
                        val label = if (mic.quiet) "${mic.source} · Very low input" else mic.source
                        if (ui.inputLabel.text != label) ui.inputLabel.text = label
                    }
                    mic.take?.let {
                        val elapsed = "■ ${clock(it.durationMs)}"
                        if (ui.record.text.toString() != elapsed) ui.record.text = elapsed
                    }
                    val current = player.currentMediaItem
                    if (item !== current || lastPlaying == null) {
                        item = current
                        val source = current?.localConfiguration?.tag as? File
                        dir = source?.let { KaraokeLibrary.directory(app, it) }
                        lines = null
                        revision = -1L
                        lastProgress = null
                        ui.retranscribe.isEnabled = true
                        ui.retranscribe.isVisible = false
                        ui.retranscribe.setOnClickListener {
                            if (source == null) return@setOnClickListener
                            AlertDialog.Builder(requireContext())
                                .setTitle("Recognize vocals again")
                                .setItems(arrayOf("Automatic · Detect language", "Mandarin · Paraformer",
                                    "Mandarin · SenseVoice", "Cantonese · 粤语", "English")) { _, index ->
                                    val language = listOf("auto", "zh", "sense-zh", "yue", "en")[index]
                                    KaraokeLibrary.enqueue(app, source, priority = true, language = language)
                                }
                                .show()
                        }
                        lastState = ""
                        ui.title.text = current?.mediaMetadata?.displayTitle ?: "Select a downloaded song"
                        Glide.with(view).load(current?.mediaMetadata?.artworkUri)
                            .placeholder(R.drawable.ic_music_placeholder).into(ui.artwork)
                        ui.prepare.setOnClickListener {
                            if (source != null) KaraokeLibrary.enqueue(app, source, priority = true)
                        }
                        lyricsAdapter.submit(emptyList())
                        ui.emptyLyrics.isVisible = true
                        for (button in listOf(ui.original, ui.backing)) {
                            button.isEnabled = false
                            button.isSelected = false
                            button.backgroundTintList = ColorStateList.valueOf(slate)
                            button.imageTintList = ColorStateList.valueOf(Color.LTGRAY)
                        }
                        ui.prepare.isVisible = false
                        ui.currentLine.text = ""
                        ui.status.text = ""
                        ui.prev.isEnabled = player.hasPreviousMediaItem()
                        ui.next.isEnabled = player.hasNextMediaItem()
                        ui.play.isEnabled = current != null
                    }
                    val playing = player.playWhenReady && player.playbackState != Player.STATE_ENDED
                    if (playing != lastPlaying) {
                        lastPlaying = playing
                        ui.play.setImageResource(if (playing) R.drawable.ic_pause else R.drawable.ic_play)
                        ui.play.contentDescription = if (playing) "Pause" else "Play"
                    }
                    val duration = player.duration.coerceAtLeast(0)
                    if (!ui.seek.isPressed) {
                        ui.seek.max = duration.toInt()
                        ui.seek.progress = player.currentPosition.toInt()
                    }
                    val ms = ui.seek.progress.toLong()
                    val time = "${clock(ms)}   /   ${clock(duration)}"
                    if (time != lastTime) {
                        ui.clock.text = time
                        lastTime = time
                    }

                    val folder = dir
                    if (folder != null && revision != KaraokeLibrary.revision(folder) && folder.isDirectory) {
                        revision = KaraokeLibrary.revision(folder)
                        lastState = ""
                        lines = withContext(Dispatchers.IO) {
                            runCatching {
                                val file = listOf(LYRICS_FILE, "lyrics-v2.json", "lyrics.json")
                                    .map { File(folder, it) }.first { it.isFile }
                                val json = file.readText()
                                linesFor(Gson().fromJson(json, Array<Cue>::class.java).toList())
                            }.getOrDefault(emptyList())
                        }
                        if (current !== player.currentMediaItem) continue
                        lyricsAdapter.submit(lines)
                        ui.emptyLyrics.isVisible = lines.isEmpty()
                        bindModes(ui, requireNotNull(current), folder)
                        ui.retranscribe.isVisible = true
                        ui.retranscribe.text = "Redo lyrics"
                    }
                    if (folder != null && lines != null) {
                        val progress = KaraokeLibrary.status(folder)
                        if (progress != lastProgress) {
                            lastProgress = progress
                            ui.retranscribe.isEnabled = progress == null || progress.startsWith("Failed") || progress == "Queued"
                            ui.retranscribe.text = when {
                                progress == null -> "Redo lyrics"
                                progress == "Queued" -> "Update lyrics next"
                                progress.startsWith("Failed") -> "$progress · Retry"
                                else -> progress
                            }
                        }
                    }
                    val lyrics = lines
                    if (lyrics.isNullOrEmpty()) {
                        val state = when {
                            folder == null -> "Choose a local MP3 from a playlist"
                            lyrics != null -> "No lyrics detected"
                            else -> KaraokeLibrary.status(folder) ?: "Prepare this song to sing"
                        }
                        if (lastState != state) {
                            lastState = state
                            ui.currentLine.text = state
                            ui.prepare.isVisible = state.startsWith("Failed") || state == "Prepare this song to sing" || state == "Queued"
                            ui.prepare.text = when {
                                state.startsWith("Failed") -> "Retry"
                                state == "Queued" -> "Prepare next"
                                else -> "Prepare this song"
                            }
                            ui.status.text = if (lyrics == null && folder != null) "On-device AI · Original audio preserved" else ""
                        }
                    } else {
                        lyricsAdapter.update(ms, player.isPlaying)
                    }
                    delay(if (lyrics == null) 250 else 50)
                }
            }
        }
    }

    private fun bindModes(ui: FragmentKaraokeBinding, item: MediaItem, folder: File) {
        ui.prepare.isVisible = false
        val original = item.localConfiguration?.tag as File
        val backing = File(folder, "backing.mp3")
        backingItem = item.takeIf { it.localConfiguration?.uri?.path == backing.path }
        ui.micControls.isVisible = backingItem != null
        ui.liveMic.isEnabled = player.isPlaying
        for ((button, file) in listOf(ui.original to original, ui.backing to backing)) {
            button.isEnabled = file.isFile
            val selected = item.localConfiguration?.uri?.path == file.path
            button.isSelected = selected
            button.backgroundTintList = ColorStateList.valueOf(if (selected) mint else slate)
            button.imageTintList = ColorStateList.valueOf(if (selected) Color.BLACK else Color.WHITE)
            button.setOnClickListener {
                if (selected || item !== player.currentMediaItem || !file.isFile) return@setOnClickListener
                stopMic()
                val index = player.currentMediaItemIndex
                val queue = List(player.mediaItemCount) { i ->
                    if (i == index) item.buildUpon().setUri(android.net.Uri.fromFile(file)).build()
                    else player.getMediaItemAt(i)
                }
                player.setMediaItems(queue, index, player.currentPosition)
                player.prepare()
            }
        }
    }

    private fun clock(ms: Long) = "%d:%02d".format(ms / 60000, ms / 1000 % 60)
}

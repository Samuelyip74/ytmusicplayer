package com.example.ytmusicplayer.karaoke

import android.Manifest
import android.content.pm.PackageManager
import android.content.res.ColorStateList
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
import androidx.navigation.fragment.findNavController
import com.example.ytmusicplayer.PlaylistPlayerManager
import com.example.ytmusicplayer.R
import com.example.ytmusicplayer.databinding.FragmentKaraokeBinding
import com.example.ytmusicplayer.ui.*
import com.google.gson.Gson
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class KaraokeFragment : Fragment(R.layout.fragment_karaoke) {
    private var starting = false
    private var switching = false
    private var failedBacking: String? = null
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
            else if (waitingToRecord) {
                val ui = micUi
                val item = backingItem
                if (ui != null && item != null && item === player.currentMediaItem && isResumed) beginTake(ui, item)
                else stopRecording()
            }
            micUi?.liveMic?.isEnabled = isPlaying
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int
        ) {
            if (mic.take != null || starting || waitingToRecord) stopRecording()
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (!playWhenReady) stopMic()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            stopMic()
            requestedItem = null
            backingItem = null
            starting = false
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
        if (starting) return
        starting = true
        val app = requireContext().applicationContext
        viewLifecycleOwner.lifecycleScope.launch {
            val free = withContext(Dispatchers.IO) { app.noBackupFilesDir.usableSpace }
            if (item !== backingItem || item !== player.currentMediaItem || !isResumed || !starting) {
                starting = false
                return@launch
            }
            starting = false
            if (free < 8_000_000L) {
                stopRecording()
                message("Free some storage before recording.")
            } else beginTake(ui, item)
        }
    }

    private fun beginTake(ui: FragmentKaraokeBinding, item: MediaItem) {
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
        ui.record.text = "Starting…"
        if (!mic.monitoring) startInput()
    }

    private fun stopRecording() {
        starting = false
        waitingToRecord = false
        val take = mic.take
        mic.take = null
        micUi?.record?.text = "● Record"
        micUi?.stageTitle?.apply {
            text = "Karaoke"
            setTextColor(context.getColor(R.color.ink))
            setOnClickListener(null)
            isClickable = false
        }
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
        if (resources.configuration.fontScale > 1.35f) {
            for (row in listOf(ui.modes, ui.actions)) {
                row.orientation = android.widget.LinearLayout.VERTICAL
                for (index in 0 until row.childCount) {
                    row.getChildAt(index).layoutParams = android.widget.LinearLayout.LayoutParams(-1, -2)
                }
            }
            ui.artist.isVisible = false
            ui.title.maxLines = 1
        }
        PlaylistPlayerManager.addListener(playbackListener)
        ui.record.setOnClickListener {
            when {
                mic.take != null || waitingToRecord || starting -> stopRecording()
                backingItem == null -> message("Select a prepared instrumental to record.")
                else -> recordSong()
            }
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
        val app = requireContext().applicationContext
        view.keepScreenOn = app.getSharedPreferences("karaoke", 0).getBoolean("awake", false)
        val lyrics = LyricsAdapter(ui.lyrics) { if (player.isCurrentMediaItemSeekable) player.seekTo(it) }
        lyrics.onBrowse = { ui.follow.isVisible = it }
        ui.follow.setOnClickListener { lyrics.follow() }
        ui.size.setOnClickListener { chooseSize(ui.title) { lyrics.activeSize = it } }
        ui.back.setOnClickListener { findNavController().navigateUp() }
        ui.controls.prev.setOnClickListener { player.seekToPreviousMediaItem() }
        ui.controls.next.setOnClickListener { player.seekToNextMediaItem() }
        ui.controls.connect(player) { lyrics.follow() }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                var item: MediaItem? = null
                var folder: File? = null
                var revision = -1L
                var assets: Assets? = null
                var lastState: String? = null
                var lastPlaying: Boolean? = null
                while (true) {
                    ui.inputRow.isVisible = mic.monitoring || mic.take != null
                    if (ui.inputRow.isVisible) {
                        ui.inputMeter.progress = mic.inputLevel
                        val label = if (mic.quiet) "${mic.source} · Very low input" else mic.source
                        if (ui.inputLabel.text != label) ui.inputLabel.text = label
                    }
                    mic.take?.let {
                        val elapsed = if (it.durationMs == 0L) "Starting…" else "● Stop ${clock(it.durationMs)}"
                        if (ui.record.text.toString() != elapsed) {
                            ui.record.text = elapsed
                            ui.stageTitle.apply {
                                text = elapsed
                                setTextColor(context.getColor(R.color.danger))
                                setOnClickListener { stopRecording() }
                            }
                        }
                    }
                    val current = player.currentMediaItem
                    val source = current?.localConfiguration?.tag as? File
                    if (item !== current || lastPlaying == null) {
                        item = current
                        revision = -1L
                        assets = null
                        lastState = null
                        lyrics.submit(emptyList())
                        ui.title.text = current?.mediaMetadata?.title ?: current?.mediaMetadata?.displayTitle
                            ?: "Select a downloaded song"
                        ui.artist.text = current?.mediaMetadata?.artist
                        ui.artwork.cover(current?.mediaMetadata?.artworkUri, current?.mediaId.orEmpty())
                        ui.original.isEnabled = false
                        ui.backing.isEnabled = false
                        ui.prepare.isVisible = false
                        ui.retranscribe.isVisible = false
                        ui.emptyLyrics.isVisible = true
                        ui.currentLine.text = if (source == null) "Choose a local MP3 from a playlist" else ""
                        ui.controls.prev.isEnabled = player.hasPreviousMediaItem()
                        ui.controls.next.isEnabled = player.hasNextMediaItem()
                        ui.controls.play.isEnabled = current != null
                        folder = withContext(Dispatchers.IO) { source?.let { KaraokeLibrary.directory(app, it) } }
                        if (current !== player.currentMediaItem) continue
                    }
                    val playing = player.playWhenReady && player.playbackState != Player.STATE_ENDED && player.playerError == null
                    if (playing != lastPlaying) {
                        lastPlaying = playing
                        ui.controls.play.bindPlayback(player)
                    }
                    val ms = ui.controls.tick(player)
                    val dir = folder
                    if (dir != null && current != null && source != null) {
                        if (revision != KaraokeLibrary.revision(dir)) {
                            revision = KaraokeLibrary.revision(dir)
                            assets = withContext(Dispatchers.IO) { readAssets(dir) }
                            if (current !== player.currentMediaItem) continue
                            lyrics.submit(assets.lines)
                            ui.emptyLyrics.isVisible = assets.lines.isEmpty()
                            lastState = null
                        }
                        val progress = KaraokeLibrary.status(dir)
                        val error = player.playerError != null
                        val pending = player.playbackState == Player.STATE_BUFFERING
                        if (!pending) switching = false
                        val state = "$progress/$error/${player.playbackState}"
                        if (lastState != state && assets != null) {
                            lastState = state
                            render(ui, current, source, dir, assets, progress, pending, error)
                        }
                        lyrics.update(ms, player.isPlaying)
                    }
                    delay(if (player.isPlaying) 50 else 150)
                }
            }
        }
    }

    private data class Assets(
        val lines: List<List<Cue>>, val corrupt: Boolean, val backing: Boolean,
        val voice: Boolean, val exists: Boolean
    )

    private fun readAssets(folder: File): Assets {
        val file = listOf(LYRICS_FILE, "lyrics-v2.json", "lyrics.json")
            .map { File(folder, it) }.firstOrNull { it.isFile }
        val parsed = runCatching {
            if (file == null) emptyList()
            else linesFor(Gson().fromJson(file.readText(), Array<Cue>::class.java).toList())
        }
        val backing = File(folder, "backing.mp3")
        val usable = backing.length() > 0 && runCatching {
            val reader = android.media.MediaMetadataRetriever()
            try {
                reader.setDataSource(backing.path)
                (reader.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull() ?: 0) > 0
            } finally {
                reader.release()
            }
        }.getOrDefault(false)
        return Assets(parsed.getOrDefault(emptyList()), parsed.isFailure, usable,
            File(folder, "voice.mp3").length() > 0, folder.isDirectory)
    }

    private fun render(
        ui: FragmentKaraokeBinding, item: MediaItem, source: File, dir: File,
        assets: Assets, progress: String?, pending: Boolean, error: Boolean
    ) {
        val app = requireContext().applicationContext
        val instrumental = File(dir, "backing.mp3")
        val usingBacking = item.localConfiguration?.uri?.path == instrumental.path
        if (error && usingBacking) failedBacking = dir.name
        val available = assets.backing && failedBacking != dir.name
        val busy = progress != null && !progress.startsWith("Failed")
        val canPrepare = !available && !busy
        val valid = !pending && !error && player.playbackState == Player.STATE_READY
        // Buffering during a seek does not invalidate the already selected source.
        backingItem = item.takeIf { usingBacking && !error && available && (valid || backingItem === item) }
        ui.micControls.isVisible = backingItem != null
        ui.liveMic.isEnabled = player.isPlaying
        ui.record.isEnabled = waitingToRecord || (!pending && !error)
        ui.modeStatus.text = when {
            error -> "Playback failed. Try original vocals or retry playback."
            pending -> "Loading audio…"
            progress != null -> progress
            !available && assets.lines.isNotEmpty() -> "Instrumental unavailable"
            else -> ""
        }
        ui.modeStatus.isVisible = ui.modeStatus.text.isNotEmpty()
        ui.currentLine.text = when {
            assets.corrupt -> "Could not read the lyrics"
            !assets.exists -> "Prepare this song for karaoke"
            else -> "No lyrics detected"
        }
        ui.status.text = if (assets.exists && !assets.voice) "Vocal track unavailable for recognition" else ""
        ui.prepare.isVisible = canPrepare && assets.lines.isEmpty()
        ui.prepare.text = if (progress != null) "Retry" else "Prepare this song"
        fun prepare() {
            if (item !== player.currentMediaItem || !canPrepare) return
            failedBacking = null
            viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
                KaraokeLibrary.enqueue(app, source, priority = true, repair = assets.exists)
            }
        }
        ui.prepare.setOnClickListener { prepare() }
        val repair = canPrepare && assets.lines.isNotEmpty()
        ui.retranscribe.isVisible = repair || assets.voice
        ui.retranscribe.isEnabled = !busy
        ui.retranscribe.text = if (repair) "Prepare" else "Redo lyrics"
        ui.retranscribe.setOnClickListener {
            if (repair) prepare() else AlertDialog.Builder(requireContext())
                .setTitle("Recognize vocals again")
                .setItems(arrayOf("Automatic · Detect language", "Mandarin · Paraformer",
                    "Mandarin · SenseVoice", "Cantonese · 粤语", "English")) { _, index ->
                    if (item !== player.currentMediaItem) return@setItems
                    val language = listOf("auto", "zh", "sense-zh", "yue", "en")[index]
                    viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
                        KaraokeLibrary.enqueue(app, source, priority = true, language = language)
                    }
                }.setNegativeButton("Cancel", null).show()
        }
        for ((button, file) in listOf(ui.original to source, ui.backing to instrumental)) {
            val selected = valid && item.localConfiguration?.uri?.path == file.path &&
                (file == source || available)
            button.isEnabled = !pending && (file == source || available)
            button.isSelected = selected
            button.backgroundTintList = ColorStateList.valueOf(requireContext()
                .getColor(if (selected) R.color.mint else R.color.surface))
            button.setTextColor(requireContext().getColor(when {
                selected -> R.color.on_mint
                button.isEnabled -> R.color.ink
                else -> R.color.muted
            }))
            button.contentDescription = button.text.toString() + if (selected) ", selected" else ""
            button.setOnClickListener {
                if (selected || switching || item !== player.currentMediaItem) return@setOnClickListener
                switching = true
                ui.original.isEnabled = false
                ui.backing.isEnabled = false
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

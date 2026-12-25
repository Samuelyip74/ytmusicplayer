package com.example.ytmusicplayer.ui.playlist

import android.content.ClipData
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.*
import android.widget.*
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.Player
import androidx.navigation.NavOptions
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.*
import com.example.ytmusicplayer.PlaylistPlayerManager
import com.example.ytmusicplayer.R
import com.example.ytmusicplayer.SongInfo
import com.example.ytmusicplayer.correctSong
import com.example.ytmusicplayer.database.PlaylistDatabase
import com.example.ytmusicplayer.database.model.PlaylistItem
import com.example.ytmusicplayer.databinding.FragmentPlaylistDetailBinding
import com.example.ytmusicplayer.services.YouTubeDownloadService
import com.example.ytmusicplayer.songInfo
import com.example.ytmusicplayer.ui.*
import com.example.ytmusicplayer.ui.playlistdetail.PlaylistItemAdapter
import com.example.ytmusicplayer.ui.search.SearchSessionStore
import java.io.File
import kotlinx.coroutines.Job
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch

class PlaylistDetailFragment : Fragment() {

    private lateinit var playlistItemAdapter: PlaylistItemAdapter
    private lateinit var recyclerView: RecyclerView
    private lateinit var ui: FragmentPlaylistDetailBinding
    private val player get() = requireNotNull(PlaylistPlayerManager.getPlayer())
    private var selection: Job? = null
    private var playlistId: Int = -1
    private var playlistName: String = ""
    private val items = mutableListOf<PlaylistItem>()
    private val playbackListener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            updateCurrentTrackInfo()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        arguments?.let {
            playlistId = it.getInt("playlistId")
            playlistName = it.getString("playlistName").orEmpty()
        }


    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        return inflater.inflate(R.layout.fragment_playlist_detail, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        ui = FragmentPlaylistDetailBinding.bind(view)
        recyclerView = ui.playlistItemRecyclerView
        ui.back.setOnClickListener { findNavController().navigateUp() }
        ui.playlistTitle.text = playlistName
        ui.playlistTitle.maxLines = 2
        ui.playlistTitle.ellipsize = android.text.TextUtils.TruncateAt.END
        ui.playlistTitle.setOnClickListener {
            AlertDialog.Builder(requireContext()).setMessage(playlistName).setPositiveButton("Close", null).show()
        }
        if (resources.configuration.fontScale > 1.35f) {
            ui.currentTrackImage.layoutParams.height = (104 * resources.displayMetrics.density).toInt()
        }
        ui.currentTrackTitle.minimumHeight = (48 * resources.displayMetrics.density).toInt()
        ui.currentTrackTitle.gravity = Gravity.CENTER_VERTICAL
        ui.currentTrackTitle.setOnClickListener { getCurrentPlaylistItem()?.let(::editSong) }
        ui.more.setOnClickListener {
            val item = getCurrentPlaylistItem() ?: return@setOnClickListener
            AlertDialog.Builder(requireContext()).setTitle(item.songInfo(requireContext()).label)
                .setItems(arrayOf("Share MP3", "Edit song")) { _, index ->
                    if (index == 0) shareCurrentMp3() else editSong(item)
                }.show()
        }
        ui.openKaraoke.setOnClickListener { findNavController().navigate(R.id.karaokeFragment) }
        playlistItemAdapter = PlaylistItemAdapter(items, ::playFromItem) { item ->
            AlertDialog.Builder(requireContext()).setTitle(item.songInfo(requireContext()).label)
                .setItems(arrayOf("Edit song", "Move to playlist", "Remove from playlist")) { _, index ->
                    val at = items.indexOf(item)
                    if (at < 0) return@setItems
                    when (index) {
                        0 -> editSong(item)
                        1 -> showMoveToPlaylistDialog(item, at)
                        else -> handleDeleteSwipe(item, at)
                    }
                }.show()
        }
        recyclerView.adapter = playlistItemAdapter
        recyclerView.layoutManager = LinearLayoutManager(requireContext())
        ui.controls.connect(player)
        ui.controls.prev.setOnClickListener { skipToPrevious() }
        ui.controls.next.setOnClickListener { skipToNext() }
        setupItemTouchHelper()
        loadItems()
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                PlaylistPlayerManager.addListener(playbackListener)
                PlaylistPlayerManager.onPlaylistEnded = { navigateToNextPlaylist() }
                try {
                    updateCurrentTrackInfo()
                    while (true) {
                        ui.controls.tick(player)
                        delay(250)
                    }
                } finally {
                    PlaylistPlayerManager.removeListener(playbackListener)
                    PlaylistPlayerManager.onPlaylistEnded = null
                }
            }
        }
    }

    private fun navigateToNextPlaylist() {
        viewLifecycleOwner.lifecycleScope.launch {
            val dao = PlaylistDatabase.getDatabase(requireContext()).playlistDao()
            val allPlaylists = dao.getAllPlaylists().sortedBy { it.id }
            val currentIndex = allPlaylists.indexOfFirst { it.id == playlistId }
            val next = allPlaylists.getOrNull(currentIndex + 1)

            if (next != null) {
                val items = dao.getItemsForPlaylist(next.id).sortedBy { it.position }

                val files = playable(items).map { it.second }

                if (files.isNotEmpty()) {
                    PlaylistPlayerManager.playPlaylist(requireContext(), files, startIndex = 0, playlistId = next.id)

                    val bundle = Bundle().apply {
                        putInt("playlistId", next.id)
                        putString("playlistName", next.name)
                    }

                    val navOptions = NavOptions.Builder()
                        .setPopUpTo(R.id.playlistDetailFragment, true)
                        .build()

                    findNavController().navigate(R.id.playlistDetailFragment, bundle, navOptions)
                } else {
                    Toast.makeText(requireContext(), "No songs in the next playlist.", Toast.LENGTH_SHORT).show()
                }
            } else {
                Toast.makeText(requireContext(), "This is the last playlist.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private suspend fun playable(rows: List<PlaylistItem>) = withContext(Dispatchers.IO) {
        rows.mapNotNull { item ->
            item.downloadedFilePath?.let(::File)?.takeIf { it.isFile && it.length() > 0 }?.let { item to it }
        }
    }

    private fun loadItems() {
        selection = viewLifecycleOwner.lifecycleScope.launch {
            val dao = PlaylistDatabase.getDatabase(requireContext()).playlistDao()
            val rows = dao.getItemsForPlaylist(playlistId)
            items.clear()
            items.addAll(rows)
            playlistItemAdapter.notifyDataSetChanged()
            ui.queueLabel.text = if (rows.isEmpty()) "No songs in this playlist" else "Playlist  ·  ${rows.size}"
            ui.queueLabel.isVisible = playlistId >= 0
            updateCurrentTrackInfo()
            val restored = PlaylistPlayerManager.getSavedPlaybackSession(requireContext())
            if (arguments?.getBoolean("session") == true || playlistId < 0 ||
                PlaylistPlayerManager.currentPlaylistId == playlistId && player.mediaItemCount > 0 ||
                restored?.playlistId == playlistId && player.mediaItemCount == 0) return@launch
            val files = playable(rows).map { it.second }
            if (files.isNotEmpty()) PlaylistPlayerManager.playPlaylist(requireContext(), files, playlistId)
            else if (rows.isNotEmpty()) ui.queueLabel.text = "No local MP3s · Tap a song to retry"
        }
    }

    private fun playFromItem(selectedItem: PlaylistItem) {
        selection?.cancel()
        selection = viewLifecycleOwner.lifecycleScope.launch {
            val dao = PlaylistDatabase.getDatabase(requireContext()).playlistDao()
            val latest = dao.getItemsForPlaylist(playlistId)
            val selected = latest.find { it.id == selectedItem.id } ?: return@launch
            if (latest != items) {
                items.clear()
                items.addAll(latest)
                playlistItemAdapter.notifyDataSetChanged()
            }
            playDownloadedItem(selected)
        }
    }

    private suspend fun playDownloadedItem(selectedItem: PlaylistItem) {
        val playableItems = playable(items.toList())
        val files = playableItems.map { it.second }
        val startIndex = playableItems.indexOfFirst { (item, _) -> item.id == selectedItem.id }

        if (files.isNotEmpty() && startIndex >= 0) {
            PlaylistPlayerManager.playPlaylist(requireContext(), files, playlistId, startIndex)
        } else {
            if (SearchSessionStore.downloadStates.containsKey(selectedItem.videoId)) {
                Toast.makeText(requireContext(), "Download in progress", Toast.LENGTH_SHORT).show()
                return
            }
            AlertDialog.Builder(requireContext())
                .setTitle(selectedItem.songInfo(requireContext()).label)
                .setMessage("No MP3 was saved for this song. Download it again?")
                .setPositiveButton("Retry download") { _, _ ->
                    val intent = YouTubeDownloadService.createIntent(
                        requireContext(), selectedItem.id,
                        "https://www.youtube.com/watch?v=${selectedItem.videoId}",
                        selectedItem.songInfo(requireContext()).label, selectedItem.videoId
                    )
                    ContextCompat.startForegroundService(requireContext(), intent)
                }
                .setNegativeButton("Cancel", null)
                .show()
        }
    }

    private fun skipToNext() {
        val player = PlaylistPlayerManager.getPlayer()

        if (player == null || items.isEmpty()) return

        if (player.currentMediaItemIndex < player.mediaItemCount - 1) {
            player.seekToNext()
            player.play()
        } else {
            navigateToNextPlaylist()
        }
    }

    private fun skipToPrevious() {
        val player = PlaylistPlayerManager.getPlayer()

        if (player == null || items.isEmpty()) return

        if (player.hasPreviousMediaItem()) {
            player.seekToPrevious()
            player.play()
        }
        else {
            viewLifecycleOwner.lifecycleScope.launch {
                val dao = PlaylistDatabase.getDatabase(requireContext()).playlistDao()
                val allPlaylists = dao.getAllPlaylists().sortedBy { it.id }
                val currentIndex = allPlaylists.indexOfFirst { it.id == playlistId }
                val previous = allPlaylists.getOrNull(currentIndex - 1)

                if (previous != null) {
                    val items = dao.getItemsForPlaylist(previous.id).sortedBy { it.position }

                    val files = playable(items).map { it.second }

                    if (files.isNotEmpty()) {
                        PlaylistPlayerManager.playPlaylist(requireContext(), files, startIndex = 0, playlistId = previous.id)

                        val bundle = Bundle().apply {
                            putInt("playlistId", previous.id)
                            putString("playlistName", previous.name)
                        }

                        val navOptions = NavOptions.Builder()
                            .setPopUpTo(R.id.playlistDetailFragment, true)
                            .build()

                        findNavController().navigate(R.id.playlistDetailFragment, bundle, navOptions)
                    } else {
                        Toast.makeText(requireContext(), "No songs in the previous playlist.", Toast.LENGTH_SHORT).show()
                    }
                } else {
                    Toast.makeText(requireContext(), "This is the first playlist.", Toast.LENGTH_SHORT).show()
                }
            }
        }

    }

    private fun shareCurrentMp3() = viewLifecycleOwner.lifecycleScope.launch {
        val currentItem = getCurrentPlaylistItem()
        val mp3File = withContext(Dispatchers.IO) { currentItem?.downloadedFilePath?.let(::File)?.takeIf { it.isFile } }

        if (mp3File == null || currentItem == null) {
            Toast.makeText(requireContext(), "Current song is not available to share.", Toast.LENGTH_SHORT).show()
            return@launch
        }

        val uri = FileProvider.getUriForFile(
            requireContext(),
            "${requireContext().packageName}.fileprovider",
            mp3File
        )
        val title = currentItem.songInfo(requireContext()).label
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "audio/mpeg"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_TITLE, title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            clipData = ClipData.newUri(requireContext().contentResolver, title, uri)
        }

        startActivity(Intent.createChooser(shareIntent, "Share MP3"))
    }

    private fun getCurrentPlaylistItem(): PlaylistItem? {
        val currentMediaItem = PlaylistPlayerManager.getPlayer()?.currentMediaItem ?: return null
        val currentItemId = currentMediaItem.mediaId.toIntOrNull()
        if (currentItemId != null) {
            return items.find { it.id == currentItemId }
        }

        val currentPath = currentMediaItem.localConfiguration?.uri?.path ?: return null
        return items.find { item ->
            item.downloadedFilePath?.let { path ->
                currentPath.endsWith(File(path).name)
            } == true
        }
    }


    private fun editSong(item: PlaylistItem) {
        val context = requireContext()
        val info = item.songInfo(context)
        fun field(label: String, value: String) = EditText(context).apply {
            hint = label
            contentDescription = label
            setSingleLine()
            setText(value)
        }
        val artist = field("Artist", info.artist)
        val title = field("Song title", info.title)
        val fields = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            val inset = (20 * resources.displayMetrics.density).toInt()
            setPadding(inset, 0, inset, 0)
            addView(artist)
            addView(title)
        }
        fun save(value: SongInfo?) {
            item.correctSong(context, value)
            val matching = items.indices.filter { items[it].videoId == item.videoId }
            matching.forEach { playlistItemAdapter.notifyItemChanged(it) }
            PlaylistPlayerManager.updateSongInfo(matching.map { items[it].id.toString() }.toSet(), item.songInfo(context))
            updateCurrentTrackInfo()
        }
        val dialog = AlertDialog.Builder(context).setTitle("Edit song").setView(fields)
            .setNeutralButton("Reset") { _, _ -> save(null) }
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Save", null).show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            if (title.text.isBlank()) title.error = "Enter a song title"
            else {
                save(SongInfo(artist.text.toString().trim(), title.text.toString().trim()))
                dialog.dismiss()
            }
        }
    }

    private fun updateCurrentTrackInfo() {
        val item = player.currentMediaItem?.takeIf { (PlaylistPlayerManager.currentPlaylistId ?: -1) == playlistId }
        val meta = item?.mediaMetadata
        ui.nowPlaying.isVisible = item != null
        ui.currentTrackTitle.text = meta?.title ?: "Select a song"
        ui.artist.text = meta?.artist
        ui.currentTrackImage.isVisible = item != null
        if (item != null) ui.currentTrackImage.cover(meta?.artworkUri, item.mediaId)
        ui.more.isVisible = getCurrentPlaylistItem() != null
        ui.openKaraoke.isVisible = item?.localConfiguration?.tag is File
        ui.controls.root.isVisible = item != null
        ui.controls.play.bindPlayback(player)
        ui.controls.prev.isVisible = playlistId >= 0
        ui.controls.next.isVisible = playlistId >= 0
        ui.error.isVisible = item != null && player.playerError != null
        ui.error.text = "Cannot play this file. Press play to retry or select another song."
        playlistItemAdapter.current = item?.mediaId
    }

    private fun setupItemTouchHelper() {
        val itemTouchHelper = ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(
            ItemTouchHelper.UP or ItemTouchHelper.DOWN, ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT
        ) {
            private var reordered = false

            override fun clearView(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder) {
                super.clearView(recyclerView, viewHolder)
                if (reordered && view != null) persistItemOrder()
                reordered = false
            }

            override fun onMove(rv: RecyclerView, vh: RecyclerView.ViewHolder, target: RecyclerView.ViewHolder): Boolean {
                val from = vh.bindingAdapterPosition
                val to = target.bindingAdapterPosition
                if (from !in items.indices || to !in items.indices) return false
                val moved = items.removeAt(from)
                items.add(to, moved)
                playlistItemAdapter.notifyItemMoved(from, to)
                reordered = true
                return true
            }

            override fun onSwiped(vh: RecyclerView.ViewHolder, direction: Int) {
                val position = vh.bindingAdapterPosition
                if (position !in items.indices) return
                val item = items[position]
                when (direction) {
                    ItemTouchHelper.LEFT -> handleDeleteSwipe(item, position)
                    ItemTouchHelper.RIGHT -> showMoveToPlaylistDialog(item, position)
                }
            }

            override fun onChildDraw(c: Canvas, rv: RecyclerView, vh: RecyclerView.ViewHolder, dX: Float, dY: Float, state: Int, isActive: Boolean) {
                if (state == ItemTouchHelper.ACTION_STATE_SWIPE && dX < 0) {
                    val itemView = vh.itemView
                    val background = ColorDrawable(Color.parseColor("#f44336"))
                    background.setBounds(itemView.right + dX.toInt(), itemView.top, itemView.right, itemView.bottom)
                    background.draw(c)

                    ContextCompat.getDrawable(requireContext(), R.drawable.ic_delete)?.let {
                        val margin = (itemView.height - it.intrinsicHeight) / 2
                        val top = itemView.top + margin
                        val bottom = top + it.intrinsicHeight
                        val right = itemView.right - margin
                        val left = right - it.intrinsicWidth
                        it.setBounds(left, top, right, bottom)
                        it.draw(c)
                    }
                } else if (state == ItemTouchHelper.ACTION_STATE_SWIPE && dX > 0) {
                    val itemView = vh.itemView
                    val background = ColorDrawable(Color.parseColor("#2e7d32"))
                    background.setBounds(itemView.left, itemView.top, itemView.left + dX.toInt(), itemView.bottom)
                    background.draw(c)

                    val label = "Move"
                    val paint = android.graphics.Paint().apply {
                        color = Color.WHITE
                        textSize = 40f
                        isAntiAlias = true
                        textAlign = android.graphics.Paint.Align.LEFT
                    }
                    val textX = itemView.left + 48f
                    val textY = itemView.top + (itemView.height / 2f) - ((paint.descent() + paint.ascent()) / 2f)
                    c.drawText(label, textX, textY, paint)
                }
                super.onChildDraw(c, rv, vh, dX, dY, state, isActive)
            }
        })
        itemTouchHelper.attachToRecyclerView(recyclerView)
    }

    private fun handleDeleteSwipe(item: PlaylistItem, position: Int) {
        if (isCurrentlyPlayingItem(item)) {
            Toast.makeText(requireContext(), "Can't delete currently playing song", Toast.LENGTH_SHORT).show()
            playlistItemAdapter.notifyItemChanged(position)
            return
        }

        playlistItemAdapter.notifyItemChanged(position)
        AlertDialog.Builder(requireContext()).setTitle("Remove song?")
            .setMessage("Remove ${item.songInfo(requireContext()).label} from this playlist? The MP3 will be kept.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Remove") { _, _ ->
                viewLifecycleOwner.lifecycleScope.launch {
                    val dao = PlaylistDatabase.getDatabase(requireContext()).playlistDao()
                    dao.deletePlaylistItem(item)
                    items.remove(item)
                    playlistItemAdapter.notifyDataSetChanged()
                    persistVisiblePlaylistOrder(dao)
                }
            }.show()
    }

    private fun showMoveToPlaylistDialog(item: PlaylistItem, position: Int) {
        if (isCurrentlyPlayingItem(item)) {
            Toast.makeText(requireContext(), "Can't move currently playing song", Toast.LENGTH_SHORT).show()
            playlistItemAdapter.notifyItemChanged(position)
            return
        }

        viewLifecycleOwner.lifecycleScope.launch {
            val dao = PlaylistDatabase.getDatabase(requireContext()).playlistDao()
            val targetPlaylists = dao.getAllPlaylists()
                .filter { it.id != playlistId }
                .sortedBy { it.position }

            if (targetPlaylists.isEmpty()) {
                Toast.makeText(requireContext(), "No other playlists found", Toast.LENGTH_SHORT).show()
                playlistItemAdapter.notifyItemChanged(position)
                return@launch
            }

            val names = targetPlaylists.map { it.name }.toTypedArray()
            var handled = false

            AlertDialog.Builder(requireContext())
                .setTitle("Move to Playlist")
                .setItems(names) { dialog, index ->
                    handled = true
                    viewLifecycleOwner.lifecycleScope.launch {
                        moveItemToPlaylist(item, position, targetPlaylists[index].id, targetPlaylists[index].name)
                    }
                    dialog.dismiss()
                }
                .setNegativeButton("Cancel", null)
                .setOnDismissListener {
                    if (!handled && position < items.size) {
                        playlistItemAdapter.notifyItemChanged(position)
                    }
                }
                .show()
        }
    }

    private suspend fun moveItemToPlaylist(
        item: PlaylistItem,
        position: Int,
        targetPlaylistId: Int,
        targetPlaylistName: String
    ) {
        val dao = PlaylistDatabase.getDatabase(requireContext()).playlistDao()
        val existingTargetItem = dao.getPlaylistItem(targetPlaylistId, item.videoId)

        if (existingTargetItem != null) {
            playlistItemAdapter.notifyItemChanged(position)
            Toast.makeText(
                requireContext(),
                "\"${item.songInfo(requireContext()).label}\" is already in $targetPlaylistName",
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        val movedItem = item.copy(
            playlistId = targetPlaylistId,
            position = dao.getNextPlaylistItemPosition(targetPlaylistId)
        )

        dao.moveItem(movedItem.id, movedItem.playlistId, movedItem.position)

        items.removeAt(position)
        playlistItemAdapter.notifyItemRemoved(position)
        persistVisiblePlaylistOrder(dao)

        Toast.makeText(
            requireContext(),
            "Moved to $targetPlaylistName",
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun isCurrentlyPlayingItem(item: PlaylistItem): Boolean {
        val currentMediaItem = PlaylistPlayerManager.getPlayer()?.currentMediaItem ?: return false
        val currentItemId = currentMediaItem.mediaId.toIntOrNull()
        if (currentItemId != null) {
            return currentItemId == item.id
        }

        val currentPath = currentMediaItem.localConfiguration?.uri?.path ?: return false
        return item.downloadedFilePath?.let { currentPath.endsWith(File(it).name) } == true
    }

    private fun syncQueue() {
        if (PlaylistPlayerManager.currentPlaylistId != playlistId) return
        // Keep the loaded sources (including any switched backing) and move by stable Room IDs.
        val ids = items.map { it.id.toString() }
        val members = ids.toHashSet()
        for (i in player.mediaItemCount - 1 downTo 0) {
            if (player.getMediaItemAt(i).mediaId !in members) player.removeMediaItem(i)
        }
        val loaded = MutableList(player.mediaItemCount) { player.getMediaItemAt(it).mediaId }
        val playable = loaded.toHashSet()
        ids.filter { it in playable }.forEachIndexed { target, id ->
            val from = loaded.indexOf(id)
            if (from != target) {
                loaded.add(target, loaded.removeAt(from))
                player.moveMediaItem(from, target)
            }
        }
    }

    private fun persistItemOrder() {
        viewLifecycleOwner.lifecycleScope.launch {
            val dao = PlaylistDatabase.getDatabase(requireContext()).playlistDao()
            persistVisiblePlaylistOrder(dao)
        }
    }

    private suspend fun persistVisiblePlaylistOrder(dao: com.example.ytmusicplayer.database.dao.PlaylistDao) {
        syncQueue()
        ui.queueLabel.text = "Playlist  ·  ${items.size}"
        val order = items.toList()
        order.forEachIndexed { index, item -> item.position = index }
        dao.saveItemOrder(order.map { it.id })
    }

}

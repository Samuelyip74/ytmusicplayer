package com.example.ytmusicplayer.ui.playlists

import android.os.Bundle
import android.view.View
import android.widget.EditText
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.SearchView
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.*
import com.example.ytmusicplayer.R
import com.example.ytmusicplayer.database.PlaylistDatabase
import com.example.ytmusicplayer.database.model.Playlist
import com.example.ytmusicplayer.databinding.FragmentPlaylistBinding
import kotlinx.coroutines.launch

class PlaylistFragment : Fragment(R.layout.fragment_playlist) {
    private val dao by lazy { PlaylistDatabase.getDatabase(requireContext()).playlistDao() }
    private var query = ""
    private val all = mutableListOf<Playlist>()

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val ui = FragmentPlaylistBinding.bind(view)
        val prefs = requireContext().getSharedPreferences("library", 0)
        val list = ui.playlistRecyclerView
        val visible = mutableListOf<Playlist>()
        val scope = viewLifecycleOwner.lifecycleScope
        lateinit var adapter: PlaylistAdapter
        fun filter() {
            visible.clear()
            visible.addAll(all.filter { it.name.contains(query.trim(), true) })
            adapter.notifyDataSetChanged()
            ui.count.text = if (visible.size == 1) "1 playlist" else "${visible.size} playlists"
            ui.empty.isVisible = visible.isEmpty()
            ui.empty.text = if (all.isEmpty()) "Tap + New to create your first playlist." else "No matching playlists"
        }
        fun load(focus: Int? = null) = scope.launch {
            val playlists = dao.getAllPlaylists().sortedBy { it.position }
            val summaries = dao.playlistSummaries()
            adapter.counts = summaries.associate { it.playlistId to it.songs }
            adapter.covers = summaries.associate { it.playlistId to it.thumbnail.orEmpty() }
            all.clear()
            all.addAll(playlists)
            if (focus != null) ui.filter.setQuery("", false)
            filter()
            if (focus != null) list.scrollToPosition(visible.indexOfFirst { it.id == focus }.coerceAtLeast(0))
        }
        fun edit(item: Playlist?) {
            val input = EditText(requireContext()).apply {
                hint = "Playlist name"
                setSingleLine()
                setText(item?.name)
                selectAll()
            }
            val dialog = AlertDialog.Builder(requireContext()).setView(input)
                .setTitle(if (item == null) "New playlist" else "Rename playlist")
                .setNegativeButton("Cancel", null).setPositiveButton("Save", null).show()
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val name = input.text.toString().trim()
                if (name.isEmpty()) input.error = "Enter a playlist name"
                else {
                    dialog.dismiss()
                    scope.launch {
                        if (item == null) {
                            val position = (all.maxOfOrNull { it.position } ?: -1) + 1
                            load(dao.insertPlaylist(Playlist(name = name, position = position)).toInt())
                        } else {
                            dao.updatePlaylist(item.copy(name = name))
                            load(item.id)
                        }
                    }
                }
            }
        }
        fun persist() {
            val order = visible.mapIndexed { i, item -> item.copy(position = i) }
            all.clear()
            all.addAll(order)
            scope.launch { dao.saveOrder(order) }
        }
        fun options(item: Playlist) {
            val at = visible.indexOf(item)
            val labels = mutableListOf("Rename", "Delete playlist")
            if (query.isBlank() && at > 0) labels.add("Move up")
            if (query.isBlank() && at < visible.lastIndex) labels.add("Move down")
            AlertDialog.Builder(requireContext()).setTitle(item.name).setItems(labels.toTypedArray()) { _, i ->
                when (labels[i]) {
                    "Rename" -> edit(item)
                    "Delete playlist" -> AlertDialog.Builder(requireContext())
                        .setTitle("Delete ${item.name}?").setMessage("The song files and karaoke assets will be kept.")
                        .setNegativeButton("Cancel", null).setPositiveButton("Delete") { _, _ ->
                            scope.launch { dao.deletePlaylist(item); load() }
                        }.show()
                    else -> {
                        val to = at + if (labels[i] == "Move up") -1 else 1
                        visible.add(to, visible.removeAt(at))
                        adapter.notifyItemMoved(at, to)
                        persist()
                    }
                }
            }.show()
        }
        adapter = PlaylistAdapter(visible, { item ->
            findNavController().navigate(R.id.playlistDetailFragment,
                bundleOf("playlistId" to item.id, "playlistName" to item.name))
        }, ::options)
        list.adapter = adapter
        fun spanCount(rows: Boolean): Int {
            val config = resources.configuration
            return if (rows || config.fontScale > 1.35f || config.screenWidthDp < 320) 1
                else (config.screenWidthDp / 180).coerceAtLeast(2)
        }
        list.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            (list.layoutManager as? GridLayoutManager)?.spanCount = spanCount(adapter.listMode)
        }
        fun mode(rows: Boolean) {
            adapter.listMode = rows
            val columns = spanCount(rows)
            list.layoutManager = GridLayoutManager(requireContext(), columns)
            ui.toggle.text = if (rows) "Grid" else "List"
            ui.toggle.setIconResource(if (rows) R.drawable.ic_tiles else R.drawable.ic_rows)
            adapter.notifyDataSetChanged()
        }
        mode(prefs.getBoolean("list", false))
        ui.toggle.setOnClickListener {
            mode(!adapter.listMode)
            prefs.edit().putBoolean("list", adapter.listMode).apply()
        }
        ui.create.setOnClickListener { edit(null) }
        val large = resources.configuration.fontScale > 1.35f
        if (large) {
            ui.filter.queryHint = "Find playlist"
            ui.heading.textSize = 18f
            ui.create.text = "+ New"
            ui.create.textSize = 12f
        }
        ui.filter.setOnQueryTextFocusChangeListener { _, focused ->
            (ui.heading.parent as View).isVisible = !focused
            (ui.count.parent as View).isVisible = !focused || !large
        }
        ui.filter.setQuery(query, false)
        ui.filter.setOnQueryTextListener(object : SearchView.OnQueryTextListener {
            override fun onQueryTextSubmit(text: String): Boolean {
                ui.filter.clearFocus()
                return true
            }
            override fun onQueryTextChange(text: String): Boolean {
                query = text
                filter()
                return true
            }
        })
        ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(
            ItemTouchHelper.UP or ItemTouchHelper.DOWN or ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT, 0) {
            private var moved = false
            override fun clearView(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder) {
                super.clearView(recyclerView, viewHolder)
                if (moved) persist()
                moved = false
            }
            override fun isLongPressDragEnabled() = query.isBlank()
            override fun onMove(rv: RecyclerView, from: RecyclerView.ViewHolder, to: RecyclerView.ViewHolder): Boolean {
                val a = from.bindingAdapterPosition
                val b = to.bindingAdapterPosition
                if (a !in visible.indices || b !in visible.indices) return false
                visible.add(b, visible.removeAt(a))
                adapter.notifyItemMoved(a, b)
                moved = true
                return true
            }
            override fun onSwiped(holder: RecyclerView.ViewHolder, direction: Int) = Unit
        }).attachToRecyclerView(list)
        load()
    }
}

package com.example.ytmusicplayer.ui.playlists

import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.recyclerview.widget.RecyclerView
import com.example.ytmusicplayer.database.model.Playlist
import com.example.ytmusicplayer.databinding.ItemPlaylistBinding
import com.example.ytmusicplayer.ui.cover

class PlaylistAdapter(
    val visible: MutableList<Playlist>,
    private val open: (Playlist) -> Unit,
    private val options: (Playlist) -> Unit
) : RecyclerView.Adapter<PlaylistAdapter.Holder>() {
    class Holder(val ui: ItemPlaylistBinding) : RecyclerView.ViewHolder(ui.root)
    var listMode = false
    var counts = emptyMap<Int, Int>()
    var covers = emptyMap<Int, String>()

    init {
        setHasStableIds(true)
        stateRestorationPolicy = StateRestorationPolicy.PREVENT_WHEN_EMPTY
    }

    override fun getItemId(position: Int) = visible[position].id.toLong()
    override fun getItemCount() = visible.size
    override fun onCreateViewHolder(parent: ViewGroup, type: Int) =
        Holder(ItemPlaylistBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: Holder, position: Int) = with(holder.ui) {
        val item = visible[position]
        root.orientation = if (listMode) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
        val dp = root.resources.displayMetrics.density
        cover.layoutParams = LinearLayout.LayoutParams(if (listMode) (76 * dp).toInt() else -1,
            ((if (listMode) 56 else 88) * dp).toInt()).apply {
            marginEnd = if (listMode) (12 * dp).toInt() else 0
        }
        cover.cover(covers[item.id], item.id.toString(), category = true)
        playlistName.text = item.name
        val n = counts[item.id] ?: 0
        songs.text = if (n == 1) "1 song" else "$n songs"
        more.contentDescription = "Options for ${item.name}"
        more.setOnClickListener { options(item) }
        root.setOnClickListener { open(item) }
    }
}

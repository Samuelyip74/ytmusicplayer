package com.example.ytmusicplayer.ui.playlistdetail

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.example.ytmusicplayer.ui.cover
import com.example.ytmusicplayer.R
import com.example.ytmusicplayer.songInfo
import com.example.ytmusicplayer.database.model.PlaylistItem

class PlaylistItemAdapter(
    private val items: MutableList<PlaylistItem>,
    private val onPlay: (PlaylistItem) -> Unit,
    private val onOptions: (PlaylistItem) -> Unit
) : RecyclerView.Adapter<PlaylistItemAdapter.ViewHolder>() {

    inner class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val thumbnail: ImageView = view.findViewById(R.id.videoThumbnail)
        val title: TextView = view.findViewById(R.id.videoTitle)

        init {
            view.setOnClickListener { items.getOrNull(bindingAdapterPosition)?.let(onPlay) }
            view.findViewById<View>(R.id.trackOptions).setOnClickListener {
                items.getOrNull(bindingAdapterPosition)?.let(onOptions)
            }
        }
    }

    init { stateRestorationPolicy = StateRestorationPolicy.PREVENT_WHEN_EMPTY }

    var current: String? = null
        set(value) {
            if (value == field) return
            val old = field
            field = value
            items.forEachIndexed { index, item ->
                if (item.id.toString() == old || item.id.toString() == value) notifyItemChanged(index)
            }
        }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_playlist_video, parent, false)
        return ViewHolder(view)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = items[position]
        val info = item.songInfo(holder.itemView.context)
        val selected = current == item.id.toString()
        holder.title.text = info.title
        holder.itemView.isSelected = selected
        holder.itemView.findViewById<TextView>(R.id.artist).apply {
            text = if (selected) "Current · ${info.artist}" else info.artist
            setTextColor(context.getColor(if (selected) R.color.mint else R.color.secondary))
        }
        holder.thumbnail.cover(item.thumbnailUrl, item.id.toString())
    }

    fun moveItem(from: Int, to: Int) {
        val movedItem = items.removeAt(from)
        items.add(to, movedItem)
        notifyItemMoved(from, to)
    }
}

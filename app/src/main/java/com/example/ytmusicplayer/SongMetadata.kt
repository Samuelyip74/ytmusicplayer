package com.example.ytmusicplayer

import android.content.Context
import androidx.media3.common.MediaMetadata
import com.example.ytmusicplayer.database.model.PlaylistItem
import com.example.ytmusicplayer.database.model.YouTubeVideoItem

private fun Context.corrections() = getSharedPreferences("song_metadata", Context.MODE_PRIVATE)

private fun Context.songInfo(id: String, title: String, channel: String): SongInfo {
    val prefs = corrections()
    val corrected = prefs.getString("title:$id", null) ?: return SongInfo.parse(title, channel)
    return SongInfo(prefs.getString("artist:$id", null).orEmpty(), corrected)
}

fun PlaylistItem.songInfo(context: Context) = context.songInfo(videoId, title, channelName)
fun YouTubeVideoItem.songInfo(context: Context) =
    context.songInfo(id.videoId, snippet.title, snippet.channelTitle)

fun PlaylistItem.correctSong(context: Context, info: SongInfo?) {
    context.corrections().edit()
        .putString("artist:$videoId", info?.artist)
        .putString("title:$videoId", info?.title)
        .apply()
}

fun SongInfo.metadata() = MediaMetadata.Builder()
    .setArtist(artist).setTitle(title).setDisplayTitle(label)

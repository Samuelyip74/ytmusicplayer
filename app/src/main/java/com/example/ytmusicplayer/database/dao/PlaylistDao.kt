package com.example.ytmusicplayer.database.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import androidx.room.Transaction
import com.example.ytmusicplayer.database.model.Playlist
import com.example.ytmusicplayer.database.model.PlaylistItem

data class PlaylistSummary(val playlistId: Int, val songs: Int, val thumbnail: String?)

@Dao
interface PlaylistDao {
    @Query("""
        SELECT playlistId, COUNT(*) AS songs, MIN(NULLIF(thumbnailUrl, '')) AS thumbnail
        FROM playlist_items GROUP BY playlistId
    """)
    suspend fun playlistSummaries(): List<PlaylistSummary>


    @Query("SELECT * FROM playlists")
    suspend fun getAllPlaylists(): List<Playlist>

    @Query("SELECT * FROM playlists WHERE id = :playlistId LIMIT 1")
    suspend fun getPlaylistById(playlistId: Int): Playlist?

    @Query("""UPDATE playlist_items SET downloadedFilePath = :path,
        title = :sourceTitle, channelName = :sourceChannel WHERE id = :id AND videoId = :videoId""")
    suspend fun saveDownload(id: Int, videoId: String, path: String, sourceTitle: String, sourceChannel: String): Int

    @Query("UPDATE playlist_items SET playlistId = :playlistId, position = :position WHERE id = :id")
    suspend fun moveItem(id: Int, playlistId: Int, position: Int)

    @Query("UPDATE playlist_items SET position = :position WHERE id = :id")
    suspend fun updatePosition(id: Int, position: Int)

    @Transaction
    suspend fun saveItemOrder(ids: List<Int>) {
        ids.forEachIndexed { position, id -> updatePosition(id, position) }
    }

    @Query("SELECT * FROM playlist_items WHERE playlistId = :playlistId AND videoId = :videoId LIMIT 1")
    suspend fun getPlaylistItem(playlistId: Int, videoId: String): PlaylistItem?

    @Query("SELECT * FROM playlist_items WHERE id = :itemId LIMIT 1")
    suspend fun getPlaylistItemById(itemId: Int): PlaylistItem?


    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylist(playlist: Playlist): Long

    @Update
    suspend fun updatePlaylist(playlist: Playlist)

    @Update
    suspend fun saveOrder(playlists: List<Playlist>)

    @Delete
    suspend fun deletePlaylist(playlist: Playlist)

    @Query("SELECT * FROM playlist_items")
    suspend fun getAllPlaylistItems(): List<PlaylistItem>


    // Playlist Items operations
    @Query("SELECT * FROM playlist_items WHERE playlistId = :playlistId ORDER BY position ASC")
    suspend fun getItemsForPlaylist(playlistId: Int): List<PlaylistItem>

    @Query("SELECT COALESCE(MAX(position), -1) + 1 FROM playlist_items WHERE playlistId = :playlistId")
    suspend fun getNextPlaylistItemPosition(playlistId: Int): Int

    @Query("SELECT * FROM playlist_items WHERE playlistId = :playlistId")
    suspend fun getItemsForPlaylists(playlistId: Int): List<PlaylistItem>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylistItem(item: PlaylistItem): Long

    @Delete
    suspend fun deletePlaylistItem(item: PlaylistItem)
}

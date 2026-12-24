package com.example.ytmusicplayer

import android.content.Intent
import android.media.MediaPlayer
import androidx.test.platform.app.InstrumentationRegistry
import com.example.ytmusicplayer.database.PlaylistDatabase
import com.example.ytmusicplayer.database.model.Playlist
import com.example.ytmusicplayer.database.model.PlaylistItem
import com.example.ytmusicplayer.services.YouTubeDownloadService
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Test
import java.io.File

class StreamTest {
    @Test fun publicVideo() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val id = "jNQXAC9IVRw"
        val url = "https://www.youtube.com/watch?v=$id"
        val activity = instrumentation.startActivitySync(Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).setAction(Intent.ACTION_SEND)
            .setType("text/plain").putExtra(Intent.EXTRA_TEXT, url))
        val dao = PlaylistDatabase.getDatabase(context).playlistDao()
        val playlist = Playlist(name = "Temporary MP3 test")
        val pid = dao.insertPlaylist(playlist).toInt()
        try {
            val item = PlaylistItem(playlistId = pid, videoId = id, title = "Test", channelName = "", thumbnailUrl = "")
            val key = dao.insertPlaylistItem(item).toInt()
            context.startForegroundService(YouTubeDownloadService.createIntent(context, key, url, "Test", id))
            repeat(100) {
                delay(300)
                val path = dao.getPlaylistItemById(key)?.downloadedFilePath
                if (path != null) {
                    val player = MediaPlayer()
                    try {
                        player.setDataSource(path)
                        player.prepare()
                        check(player.duration > 15000)
                    } finally {
                        player.release()
                    }
                    return@runBlocking
                }
            }
            error("No MP3 saved")
        } finally {
            dao.getItemsForPlaylist(pid).forEach { row ->
                row.downloadedFilePath?.let { File(it).delete() }
            }
            dao.deletePlaylist(playlist.copy(id = pid))
            instrumentation.runOnMainSync { activity.finish() }
        }
    }
}

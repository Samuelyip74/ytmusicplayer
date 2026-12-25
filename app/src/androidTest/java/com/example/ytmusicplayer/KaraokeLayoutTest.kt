package com.example.ytmusicplayer

import android.content.Intent
import android.graphics.Rect
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.widget.TextView
import androidx.media3.common.MediaItem
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.ytmusicplayer.karaoke.Cue
import com.example.ytmusicplayer.karaoke.LyricsAdapter
import androidx.core.os.bundleOf
import androidx.navigation.findNavController
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class KaraokeLayoutTest {
    @Test fun playlistHeaderClearsToolbarAndOpensKaraoke() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val activity = instrumentation.startActivitySync(
            Intent(instrumentation.targetContext, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        try {
            instrumentation.runOnMainSync {
                val sample = java.io.File(activity.cacheDir, "layout-test.wav")
                PlaylistPlayerManager.getPlayer()!!.setMediaItem(MediaItem.Builder()
                    .setUri(android.net.Uri.fromFile(sample)).setTag(sample).build())
                activity.findNavController(R.id.nav_host_fragment_activity_main).navigate(
                    R.id.playlistDetailFragment,
                    bundleOf("playlistId" to (PlaylistPlayerManager.currentPlaylistId ?: -1), "session" to true, "playlistName" to "Test playlist")
                )
            }
            instrumentation.waitForIdleSync()
            val button = Rect()
            instrumentation.runOnMainSync {
                val toolbar = Rect()
                val view = activity.findViewById<View>(R.id.openKaraoke)
                assertTrue((view as TextView).text == "Sing")
                assertTrue(activity.findViewById<View>(R.id.toolbar).getGlobalVisibleRect(toolbar))
                assertTrue(view.getGlobalVisibleRect(button))
                assertTrue(button.height() == view.height && button.width() == view.width)
                assertTrue(button.top >= toolbar.bottom)
            }
            val down = SystemClock.uptimeMillis()
            for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action,
                    button.exactCenterX(), button.exactCenterY(), 0)
                instrumentation.sendPointerSync(event)
                event.recycle()
            }
            instrumentation.waitForIdleSync()
            val resized = CountDownLatch(1)
            instrumentation.runOnMainSync {
                assertTrue(activity.findNavController(R.id.nav_host_fragment_activity_main)
                    .currentDestination?.id == R.id.karaokeFragment)
                val controls = listOf(R.id.prev, R.id.play, R.id.next).map { activity.findViewById<View>(it) }
                assertTrue(controls.zipWithNext().all { (a, b) -> a.right <= b.left })
                val original = activity.findViewById<TextView>(R.id.original)
                val backing = activity.findViewById<TextView>(R.id.backing)
                assertTrue(original.right <= backing.left)
                assertTrue(original.text == "Original vocals" && backing.text == "Instrumental")
                assertTrue(!backing.isEnabled)
                assertTrue(!activity.findViewById<View>(R.id.nav_view).isShown)
                assertTrue(activity.findViewById<View>(R.id.micControls).visibility == View.GONE)
                activity.findViewById<View>(R.id.micControls).visibility = View.VISIBLE
                activity.findViewById<View>(R.id.emptyLyrics).visibility = View.GONE
                activity.findViewById<View>(R.id.retranscribe).visibility = View.VISIBLE
                val list = activity.findViewById<RecyclerView>(R.id.lyrics)
                val adapter = list.adapter as LyricsAdapter
                adapter.submit(List(20) { listOf(Cue(it * 1000L, "第 ${it + 1} 行")) })
                adapter.update(9000, true)
                // Showing the retry control changes the height available for lyric rows.
                list.postOnAnimation { list.postOnAnimation { list.post { resized.countDown() } } }
            }
            assertTrue(resized.await(5, TimeUnit.SECONDS))
            instrumentation.waitForIdleSync()
            instrumentation.runOnMainSync {
                val list = activity.findViewById<RecyclerView>(R.id.lyrics)
                val layout = list.layoutManager as LinearLayoutManager
                // clipToPadding=false includes the rows above and below the focus band.
                val rows = (0 until list.childCount).map { list.getChildAt(it) }
                    .filter { it.top >= 0 && it.bottom <= list.height }
                    .map { list.getChildAdapterPosition(it) }
                assertTrue("Visible lines $rows", rows.size >= 3 && 9 in rows)
                assertTrue(list.canScrollVertically(1) && list.canScrollVertically(-1))
                list.scrollBy(0, list.height)
                assertTrue(layout.findFirstVisibleItemPosition() > rows.first())
            }
        } finally {
            instrumentation.runOnMainSync { activity.finish() }
        }
    }
}

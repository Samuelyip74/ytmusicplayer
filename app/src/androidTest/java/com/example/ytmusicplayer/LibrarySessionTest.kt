package com.example.ytmusicplayer

import android.content.Intent
import android.view.View
import androidx.appcompat.widget.SearchView
import androidx.fragment.app.FragmentActivity
import androidx.media3.common.Player
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import android.widget.EditText
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.replaceText
import androidx.test.espresso.matcher.ViewMatchers.isAssignableFrom
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.platform.app.InstrumentationRegistry
import com.example.ytmusicplayer.karaoke.KaraokeLibrary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Only run with tools/upgrade_fixture.py on the disposable emulator. */
class LibrarySessionTest {
    @Test fun libraryPlayerAndKaraokeKeepOneSession() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("mintFixture") == "true")
        val test = InstrumentationRegistry.getInstrumentation()
        val app = test.targetContext
        val activity = test.startActivitySync(Intent(app, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as FragmentActivity
        fun view(id: Int) = activity.findViewById<View>(id)
        fun tap(id: Int) = test.runOnMainSync { assertTrue(view(id).performClick()) }
        fun waitFor(label: String, condition: () -> Boolean) {
            repeat(100) {
                var ok = false
                test.runOnMainSync { ok = condition() }
                if (ok) return
                Thread.sleep(100)
            }
            error(label)
        }
        fun grid() = activity.findViewById<RecyclerView>(R.id.playlistRecyclerView)
        fun filter(value: String) = test.runOnMainSync {
            activity.findViewById<SearchView>(R.id.filter).setQuery(value, false)
        }
        fun back() = test.runOnMainSync { activity.onBackPressedDispatcher.onBackPressed() }
        try {
            waitFor("fixture") { grid()?.adapter?.itemCount == 8 }
            assertTrue(!KaraokeLibrary.automatic(app))
            fun editName(value: String) {
                onView(isAssignableFrom(EditText::class.java)).perform(replaceText(value))
                onView(withText("Save")).perform(click())
            }
            fun optionsFor(name: String) {
                filter(name)
                waitFor("one matching card") { grid().adapter?.itemCount == 1 && !grid().isAnimating }
                onView(withId(R.id.more)).perform(click())
            }
            tap(R.id.create)
            editName("  Fixture collection  ")
            waitFor("created") { grid().adapter?.itemCount == 9 }
            optionsFor("Fixture collection")
            onView(withText("Rename")).perform(click())
            editName("Renamed fixture")
            waitFor("renamed") { grid().adapter?.itemCount == 9 }
            optionsFor("Renamed fixture")
            onView(withText("Delete playlist")).perform(click())
            onView(withText("Cancel")).perform(click())
            assertEquals(1, grid().adapter?.itemCount)
            onView(withId(R.id.more)).perform(click())
            onView(withText("Delete playlist")).perform(click())
            onView(withText("Delete")).perform(click())
            waitFor("removed") { grid().adapter?.itemCount == 0 }
            filter("study")
            waitFor("filter") { grid().adapter?.itemCount == 1 }
            filter("not present")
            waitFor("empty") { view(R.id.empty).isShown }
            filter("")
            waitFor("clear") { grid().adapter?.itemCount == 8 }
            tap(R.id.toggle)
            test.runOnMainSync {
                val rows = app.getSharedPreferences("library", 0).getBoolean("list", false)
                assertEquals(rows, (grid().layoutManager as GridLayoutManager).spanCount == 1)
            }
            tap(R.id.toggle)
            waitFor("first card") { grid().findViewHolderForAdapterPosition(0) != null }
            test.runOnMainSync { grid().findViewHolderForAdapterPosition(0)!!.itemView.performClick() }
            val player = requireNotNull(PlaylistPlayerManager.getPlayer())
            waitFor("local playback") { player.mediaItemCount == 4 && player.playbackState == Player.STATE_READY }
            test.runOnMainSync {
                player.pause()
                player.seekTo(0, 8500)
            }
            waitFor("seek") { player.playbackState == Player.STATE_READY && view(R.id.openKaraoke).isShown }
            tap(R.id.openKaraoke)
            waitFor("original") { view(R.id.original)?.isSelected == true }
            tap(R.id.backing)
            waitFor("instrumental") { view(R.id.backing)?.isSelected == true }
            fun verify() = test.runOnMainSync {
                assertTrue(player === PlaylistPlayerManager.getPlayer())
                assertEquals("1", player.currentMediaItem?.mediaId)
                assertEquals(4, player.mediaItemCount)
                assertTrue(!player.playWhenReady && player.currentPosition in 8400..8600)
            }
            verify()
            tap(R.id.original)
            waitFor("original again") { view(R.id.original).isSelected }
            back()
            waitFor("player") { view(R.id.openKaraoke)?.isShown == true }
            verify()
            back()
            waitFor("mini") { view(R.id.mini).isShown }
            tap(R.id.navigation_settings)
            waitFor("settings") { view(R.id.automatic)?.isShown == true }
            tap(R.id.navigation_search)
            waitFor("search") { view(R.id.search)?.isShown == true }
            tap(R.id.mini)
            waitFor("expanded") { view(R.id.openKaraoke)?.isShown == true }
            verify()
            tap(R.id.next)
            waitFor("skip") { player.currentMediaItem?.mediaId == "2" && player.isPlaying }
            tap(R.id.openKaraoke)
            waitFor("not prepared") { view(R.id.prepare)?.isShown == true && !view(R.id.backing).isEnabled }
            tap(R.id.prev)
            waitFor("lyrics restored") { view(R.id.original).isSelected && view(R.id.backing).isEnabled }
            test.runOnMainSync { player.pause() }
        } finally {
            test.runOnMainSync { activity.finish() }
        }
    }
}

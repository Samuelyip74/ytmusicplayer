package com.example.ytmusicplayer

import android.content.Intent
import android.widget.TextView
import androidx.test.platform.app.InstrumentationRegistry
import com.example.ytmusicplayer.ui.search.SearchSessionStore
import org.junit.Assert.fail
import org.junit.Test

class ShareVideoTest {
    @Test fun sharedVideoAppearsInSearch() {
        val id = "jNQXAC9IVRw"
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val intent = Intent(instrumentation.targetContext, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .setAction(Intent.ACTION_SEND)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT, "Watch this!\nhttps://youtu.be/$id?si=test")
        // MainActivity consumes the action, so ActivityScenario cannot match the intent.
        val activity = instrumentation.startActivitySync(intent)
        try {
            repeat(150) {
                var displayed = false
                instrumentation.runOnMainSync {
                    val result = SearchSessionStore.results.singleOrNull()
                    val title = activity.findViewById<TextView>(R.id.videoTitle)
                    displayed = result?.id?.videoId == id && title?.text == result.songInfo(activity).label
                }
                if (displayed) return
                Thread.sleep(100)
            }
            fail("Shared video did not appear in search")
        } finally {
            instrumentation.runOnMainSync { activity.finish() }
        }
    }
}

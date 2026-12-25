package com.example.ytmusicplayer

import android.content.Intent
import android.media.AudioManager
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.view.View
import android.widget.CompoundButton
import android.widget.SeekBar
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.FragmentActivity
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.navigation.findNavController
import androidx.test.platform.app.InstrumentationRegistry
import com.example.ytmusicplayer.karaoke.KaraokeLibrary
import com.example.ytmusicplayer.karaoke.SingingTake
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

class LiveMicTest {
    // Run only on a disposable emulator with host audio disabled and RECORD_AUDIO granted.
    @Test fun monitoringFollowsPlayback() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("isolatedMicTest") == "true")
        val test = InstrumentationRegistry.getInstrumentation()
        val app = test.targetContext
        val audio = app.getSystemService(AudioManager::class.java)
        val activity = test.startActivitySync(Intent(app, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        val initialCount = SingingTake.files(app).size
        val sample = File.createTempFile("sing-test", ".wav", app.cacheDir)
        test.context.assets.open("zh.wav").use { input -> sample.outputStream().use { input.copyTo(it) } }
        val folder = KaraokeLibrary.directory(app, sample)
        fun takes() = SingingTake.files(app).filter { it.name.contains(sample.name) }
        fun waitUntil(label: String, check: () -> Boolean) {
            repeat(80) {
                var ready = false
                test.runOnMainSync { ready = check() }
                if (ready) return
                Thread.sleep(100)
            }
            error(label)
        }
        try {
            test.waitForIdleSync()
            folder.mkdirs()
            sample.copyTo(File(folder, "backing.mp3"))
            test.runOnMainSync {
                activity.findNavController(R.id.nav_host_fragment_activity_main).navigate(R.id.karaokeFragment)
                PlaylistPlayerManager.getPlayer()!!.apply {
                    repeatMode = Player.REPEAT_MODE_ONE
                    setMediaItem(MediaItem.Builder().setUri(Uri.fromFile(sample)).setTag(sample)
                        .setMediaMetadata(MediaMetadata.Builder().setDisplayTitle(sample.name).build()).build())
                    prepare()
                    play()
                }
            }
            waitUntil("Original track unavailable") {
                activity.findViewById<View>(R.id.backing)?.isEnabled == true &&
                    PlaylistPlayerManager.getPlayer()!!.isPlaying
            }
            test.runOnMainSync { activity.findViewById<View>(R.id.backing).performClick() }
            val toggle = activity.findViewById<CompoundButton>(R.id.liveMic)
            waitUntil("Live mic not ready") { toggle.isShown && toggle.isEnabled }
            test.runOnMainSync {
                assertTrue(!toggle.isChecked && audio.activeRecordingConfigurations.isEmpty())
                toggle.performClick()
            }
            waitUntil("No microphone session or input meter") {
                toggle.isChecked && audio.activeRecordingConfigurations.isNotEmpty() &&
                    activity.findViewById<View>(R.id.inputMeter).isShown
            }
            test.runOnMainSync { activity.findViewById<SeekBar>(R.id.micLevel).progress = 35 }
            Thread.sleep(350)
            test.runOnMainSync {
                assertTrue(toggle.isChecked && PlaylistPlayerManager.getPlayer()!!.isPlaying)
                activity.findViewById<View>(R.id.play).performClick()
            }
            waitUntil("Mic did not stop on pause") { !toggle.isChecked && audio.activeRecordingConfigurations.isEmpty() }
            val record = activity.findViewById<View>(R.id.record)
            test.runOnMainSync {
                PlaylistPlayerManager.getPlayer()!!.seekTo(0)
                record.performClick()
            }
            waitUntil("Record without monitoring") {
                !toggle.isChecked && audio.activeRecordingConfigurations.isNotEmpty() &&
                    activity.findViewById<View>(R.id.inputMeter).isShown
            }
            Thread.sleep(850)
            test.runOnMainSync { record.performClick() }
            waitUntil("Voice and backing mix did not save") { takes().size == 2 }
            val saved = takes()
            assertTrue(saved.map { it.extension }.toSet() == setOf("wav", "mp3"))
            for (file in saved) {
                val metadata = MediaMetadataRetriever()
                try {
                    metadata.setDataSource(file.path)
                    val duration = metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong()
                    assertTrue("Unexpected duration $duration", duration in 600L..2500L)
                } finally {
                    metadata.release()
                }
            }
            waitUntil("Playback did not resume") { toggle.isEnabled }
            test.runOnMainSync {
                assertTrue(!toggle.isChecked)
                toggle.performClick()
            }
            waitUntil("Mic did not restart") { toggle.isChecked && audio.activeRecordingConfigurations.isNotEmpty() }
            test.runOnMainSync { record.performClick() }
            Thread.sleep(500)
            test.runOnMainSync { activity.findViewById<View>(R.id.original).performClick() }
            waitUntil("Mic still active on original") {
                !toggle.isShown && !toggle.isChecked && audio.activeRecordingConfigurations.isEmpty()
            }
            waitUntil("Switching to Original should save the take") { takes().size == 4 }
            test.runOnMainSync { activity.findViewById<View>(R.id.recordings).performClick() }
            var dialog: AlertDialog? = null
            waitUntil("Recording browser did not display the saved takes") {
                val nav = (activity as FragmentActivity).supportFragmentManager.primaryNavigationFragment
                val sing = nav?.childFragmentManager?.primaryNavigationFragment
                val browser = sing?.childFragmentManager?.findFragmentByTag("recordings") as? DialogFragment
                dialog = browser?.dialog as? AlertDialog
                dialog?.listView?.count == initialCount + 4
            }
            test.runOnMainSync {
                val list = dialog!!.listView
                val index = (0 until list.count).first { list.getItemAtPosition(it).toString().contains(sample.name) }
                list.performItemClick(list.getChildAt(index), index, index.toLong())
            }
            test.waitForIdleSync()
            fun tap(label: String) {
                val device = test.uiAutomation
                repeat(80) {
                    val node = device.rootInActiveWindow?.findAccessibilityNodeInfosByText(label)
                        ?.firstOrNull { it.text.toString().equals(label, true) }
                    if (node?.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK) == true) return
                    Thread.sleep(100)
                }
                error("Cannot tap $label in recording browser")
            }
            Thread.sleep(350)
            tap("Play")
            Thread.sleep(1100)
            tap("Delete")
            Thread.sleep(350)
            tap("Delete")
            waitUntil("Delete did not remove one file") { takes().size == 3 }
        } finally {
            test.runOnMainSync {
                PlaylistPlayerManager.getPlayer()?.clearMediaItems()
                activity.finish()
            }
            folder.deleteRecursively()
            takes().forEach { it.delete() }
            sample.delete()
        }
    }
}

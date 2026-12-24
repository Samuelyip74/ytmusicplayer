package com.example.ytmusicplayer.karaoke

import android.app.Dialog
import android.content.Intent
import android.media.MediaPlayer
import android.os.Bundle
import android.widget.ArrayAdapter
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.DialogFragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class RecordingsDialog : DialogFragment() {
    private var preview: MediaPlayer? = null
    private var exporting: String? = null
    private var actions: AlertDialog? = null
    private val export = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val uri = result.data?.data ?: return@registerForActivityResult
        val name = exporting ?: return@registerForActivityResult
        val app = requireContext().applicationContext
        lifecycleScope.launch {
            val success = withContext(Dispatchers.IO) {
                runCatching {
                    val file = File(SingingTake.directory(app), name)
                    file.inputStream().use { input ->
                        checkNotNull(app.contentResolver.openOutputStream(uri)).use { input.copyTo(it) }
                    }
                }.isSuccess
            }
            Toast.makeText(app, if (success) "Recording exported" else "Could not export recording",
                Toast.LENGTH_SHORT).show()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("export", exporting)
        super.onSaveInstanceState(outState)
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        exporting = savedInstanceState?.getString("export")
        val app = requireContext().applicationContext
        val adapter = ArrayAdapter<String>(requireContext(), android.R.layout.simple_list_item_1)
        val dialog = AlertDialog.Builder(requireContext())
            .setTitle("Recordings")
            .setAdapter(adapter, null)
            .setNegativeButton("Close", null)
            .create()
        var files = emptyList<File>()
        dialog.setOnShowListener {
            dialog.listView.setOnItemClickListener { _, _, index, _ ->
                files.getOrNull(index)?.let(::showTake)
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                var initial = true
                while (true) {
                    // A voice file can be ready before the mix finishes.
                    val latest = withContext(Dispatchers.IO) { SingingTake.files(app) }
                    if (initial || latest != files) {
                        initial = false
                        files = latest
                        adapter.clear()
                        adapter.addAll(files.map { it.nameWithoutExtension }.ifEmpty {
                            listOf("No recordings yet. Select Instrumental and tap Record.")
                        })
                    }
                    delay(1000)
                }
            }
        }
        return dialog
    }

    private fun showTake(file: File) {
        val dialog = AlertDialog.Builder(requireContext())
            .setTitle(file.nameWithoutExtension)
            .setPositiveButton("Play", null)
            .setNeutralButton("Export") { _, _ ->
                exporting = file.name
                export.launch(Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = if (file.extension == "wav") "audio/wav" else "audio/mpeg"
                    putExtra(Intent.EXTRA_TITLE, file.name)
                })
            }
            .setNegativeButton("Delete") { _, _ ->
                actions = AlertDialog.Builder(requireContext()).setTitle("Delete this recording?")
                    .setMessage(file.nameWithoutExtension)
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Delete") { _, _ ->
                        if (!file.delete()) Toast.makeText(context, "Could not delete recording", Toast.LENGTH_SHORT).show()
                    }.show()
            }.show()
        actions = dialog
        dialog.setOnDismissListener { releasePreview() }
        val button = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
        button.setOnClickListener {
            val existing = preview
            if (existing == null) {
                button.isEnabled = false
                val player = MediaPlayer()
                preview = player
                fun failed() {
                    releasePreview()
                    button.isEnabled = true
                    button.text = "Play"
                    Toast.makeText(context, "Could not play recording", Toast.LENGTH_SHORT).show()
                }
                player.setOnErrorListener { _, _, _ -> failed(); true }
                player.setOnPreparedListener {
                    if (preview === it) {
                        it.start()
                        button.text = "Pause"
                        button.isEnabled = true
                    }
                }
                player.setOnCompletionListener { releasePreview(); button.text = "Play" }
                runCatching { player.setDataSource(file.path); player.prepareAsync() }.onFailure { failed() }
            } else if (existing.isPlaying) {
                existing.pause()
                button.text = "Play"
            } else {
                existing.start()
                button.text = "Pause"
            }
        }
    }

    private fun releasePreview() {
        preview?.release()
        preview = null
    }

    override fun onStop() {
        actions?.dismiss()
        actions = null
        releasePreview()
        super.onStop()
    }
}

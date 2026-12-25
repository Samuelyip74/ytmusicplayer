package com.example.ytmusicplayer.ui

import android.os.Bundle
import android.view.View
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import androidx.lifecycle.*
import com.example.ytmusicplayer.R
import com.example.ytmusicplayer.databinding.FragmentSettingsBinding
import com.example.ytmusicplayer.karaoke.KaraokeLibrary
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal fun chooseSize(label: TextView, changed: (Int) -> Unit) {
    val prefs = label.context.getSharedPreferences("karaoke", 0)
    val sizes = listOf(24, 28, 34)
    AlertDialog.Builder(label.context).setTitle("Lyric size")
        .setSingleChoiceItems(arrayOf("Compact", "Standard", "Large"),
            sizes.indexOf(prefs.getInt("size", 28))) { dialog, index ->
            prefs.edit().putInt("size", sizes[index]).apply()
            changed(sizes[index])
            dialog.dismiss()
        }.show()
}

class SettingsFragment : Fragment(R.layout.fragment_settings) {
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val ui = FragmentSettingsBinding.bind(view)
        val app = requireContext().applicationContext
        val prefs = app.getSharedPreferences("karaoke", 0)
        ui.automatic.isChecked = KaraokeLibrary.automatic(app)
        ui.automatic.setOnCheckedChangeListener { _, on -> KaraokeLibrary.setAutomatic(app, on) }
        ui.awake.isChecked = prefs.getBoolean("awake", false)
        ui.awake.setOnCheckedChangeListener { _, on -> prefs.edit().putBoolean("awake", on).apply() }
        ui.preview.textSize = prefs.getInt("size", 28).toFloat()
        ui.preview.setOnClickListener { chooseSize(ui.preview) { ui.preview.textSize = it.toFloat() } }
        ui.version.text = "YT Music Player  ·  " + app.packageManager.getPackageInfo(app.packageName, 0).versionName
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    val status = KaraokeLibrary.summary()
                    if (ui.jobs.text != status) ui.jobs.text = status
                    delay(1000)
                }
            }
        }
    }
}

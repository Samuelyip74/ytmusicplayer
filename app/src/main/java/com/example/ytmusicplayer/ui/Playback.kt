package com.example.ytmusicplayer.ui

import android.widget.ImageButton
import android.widget.SeekBar
import com.example.ytmusicplayer.databinding.TransportBinding
import androidx.media3.common.Player
import com.example.ytmusicplayer.R

fun Player.togglePlayback() {
    if (playerError != null) {
        prepare()
        play()
    } else if (playbackState == Player.STATE_ENDED) {
        seekTo(0)
        play()
    } else if (playWhenReady) pause() else play()
}

fun ImageButton.bindPlayback(player: Player) {
    val pause = player.playWhenReady && player.playbackState != Player.STATE_ENDED && player.playerError == null
    setImageResource(if (pause) R.drawable.ic_pause else R.drawable.ic_play)
    contentDescription = when {
        player.playerError != null -> "Retry playback"
        pause -> "Pause"
        else -> "Play"
    }
}


private fun clock(ms: Long) = "%d:%02d".format(ms / 60000, ms / 1000 % 60)

fun TransportBinding.connect(player: Player, follow: () -> Unit = {}) {
    play.setOnClickListener { player.togglePlayback() }
    seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
        private var dragging = false
        override fun onStartTrackingTouch(bar: SeekBar) { dragging = true }
        override fun onStopTrackingTouch(bar: SeekBar) {
            dragging = false
            if (bar.isEnabled) player.seekTo(bar.progress.toLong())
            follow()
        }
        override fun onProgressChanged(bar: SeekBar, value: Int, user: Boolean) {
            if (!user) return
            clock.text = "${clock(value.toLong())}   /   ${clock(player.duration)}"
            if (!dragging && bar.isEnabled) {
                player.seekTo(value.toLong())
                follow()
            }
        }
    })
}

fun TransportBinding.tick(player: Player): Long {
    val duration = player.duration
    seek.isEnabled = duration in 1..Int.MAX_VALUE.toLong() && player.isCurrentMediaItemSeekable &&
        player.playbackState == Player.STATE_READY
    if (!seek.isPressed) {
        seek.max = duration.coerceIn(0, Int.MAX_VALUE.toLong()).toInt()
        seek.progress = player.currentPosition.toInt()
    }
    val position = if (seek.isPressed) seek.progress.toLong() else player.currentPosition.coerceAtLeast(0)
    val total = if (duration > 0) clock(duration) else "–:––"
    val time = "${clock(position)}   /   $total"
    if (clock.text != time) clock.text = time
    return position
}

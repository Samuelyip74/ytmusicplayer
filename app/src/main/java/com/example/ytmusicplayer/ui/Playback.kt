package com.example.ytmusicplayer.ui

import android.widget.ImageButton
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

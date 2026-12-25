package com.example.ytmusicplayer

import androidx.core.view.isVisible
import androidx.core.view.WindowCompat
import androidx.media3.common.Player
import com.example.ytmusicplayer.ui.bindPlayback
import com.example.ytmusicplayer.ui.togglePlayback
import com.example.ytmusicplayer.ui.cover
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import androidx.annotation.OptIn
import com.google.android.material.bottomnavigation.BottomNavigationView
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.os.bundleOf
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import androidx.media.session.MediaButtonReceiver
import androidx.media3.common.util.Log
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer

import androidx.navigation.findNavController
import androidx.navigation.fragment.NavHostFragment
import androidx.navigation.ui.AppBarConfiguration
import androidx.navigation.ui.setupActionBarWithNavController
import androidx.navigation.ui.setupWithNavController
import com.example.ytmusicplayer.database.PlaylistDatabase
import com.example.ytmusicplayer.databinding.ActivityMainBinding
import com.example.ytmusicplayer.services.MediaPlaybackService
import kotlinx.coroutines.launch
import org.schabi.newpipe.extractor.NewPipe

class MainActivity : AppCompatActivity() {

    companion object {
        const val SHARE_TO_SEARCH_REQUEST = "share_to_search_request"
        const val SHARE_QUERY_KEY = "share_query"
    }

    private lateinit var binding: ActivityMainBinding
    private var mediaSession: MediaSessionCompat? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES)
        super.onCreate(savedInstanceState)

        // Initialize NewPipe globally at app startup
        NewPipe.init(DownloaderImpl())

        // ✅ 1. Initialize view binding first
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        WindowCompat.setDecorFitsSystemWindows(window, false)

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { root, insets ->
            val safe = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.ime()
            )
            root.setPadding(safe.left, safe.top, safe.right, safe.bottom)
            WindowInsetsCompat.CONSUMED
        }

        // ✅ 2. Setup session and player
        createNotificationChannel()
        setupMediaSession(this)

        PlaylistPlayerManager.initialize(this)
        com.example.ytmusicplayer.karaoke.KaraokeLibrary.scan(applicationContext)

        // Start background media service
        val serviceIntent = Intent(this, MediaPlaybackService::class.java)
        ContextCompat.startForegroundService(this, serviceIntent)

        // ✅ 3. Navigation setup
        val navController = findNavController(R.id.nav_host_fragment_activity_main)
        val navView: BottomNavigationView = binding.navView

        navView.setupWithNavController(navController)
        navController.addOnDestinationChangedListener { _, destination, _ ->
            navView.isVisible = destination.id != R.id.playlistDetailFragment && destination.id != R.id.karaokeFragment
            updateMini()
        }
        binding.miniPlay.setOnClickListener { PlaylistPlayerManager.getPlayer()?.togglePlayback() }
        binding.mini.setOnClickListener {
            navController.navigate(R.id.playlistDetailFragment, bundleOf(
                "playlistId" to (PlaylistPlayerManager.currentPlaylistId ?: -1),
                "playlistName" to PlaylistPlayerManager.currentPlaylistName.orEmpty(),
                "session" to true))
        }
        if (savedInstanceState == null) handleIntent(intent)
    }

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = updateMini()
    }

    private fun updateMini() {
        val player = PlaylistPlayerManager.getPlayer()
        val item = player?.currentMediaItem
        binding.mini.isVisible = binding.navView.isVisible && item != null
        if (!binding.mini.isVisible || player == null || item == null) return
        binding.miniTitle.text = item.mediaMetadata.title
        binding.miniArtist.text = item.mediaMetadata.artist
        binding.miniArt.cover(item.mediaMetadata.artworkUri, item.mediaId)
        binding.miniPlay.bindPlayback(player)
    }

    override fun onStart() {
        super.onStart()
        PlaylistPlayerManager.addListener(listener)
        updateMini()
    }

    override fun onStop() {
        PlaylistPlayerManager.removeListener(listener)
        super.onStop()
    }

    override fun onDestroy() {
        mediaSession?.release()
        super.onDestroy()
    }

    override fun onSupportNavigateUp(): Boolean {
        val navController = findNavController(R.id.nav_host_fragment_activity_main)
        return navController.navigateUp() || super.onSupportNavigateUp()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                "yt_music_playback_channel",
                "YT Music Playback",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "YT music background playback"
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    private fun setupMediaSession(context: Context) {
        mediaSession = MediaSessionCompat(context, "YTMusicSession")
        mediaSession!!.isActive = true
        mediaSession?.setMediaButtonReceiver(null)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(sourceIntent: Intent?) {
        val playlistId = sourceIntent?.getIntExtra("playlistId", -1) ?: -1
        if (playlistId != -1) {
            lifecycleScope.launch {
                val dao = PlaylistDatabase.getDatabase(this@MainActivity).playlistDao()
                val playlist = dao.getPlaylistById(playlistId)
                playlist?.let {
                    val bundle = Bundle().apply {
                        putInt("playlistId", it.id)
                        putString("playlistName", it.name)
                    }
                    findNavController(R.id.nav_host_fragment_activity_main)
                        .navigate(R.id.playlistDetailFragment, bundle)
                }
            }
            return
        }

        extractSharedQuery(sourceIntent)?.let { sharedQuery ->
            val navController = findNavController(R.id.nav_host_fragment_activity_main)
            binding.navView.selectedItemId = R.id.navigation_search
            if (navController.currentDestination?.id != R.id.navigation_search) {
                navController.navigate(R.id.navigation_search)
            }
            val navHostFragment =
                supportFragmentManager.findFragmentById(R.id.nav_host_fragment_activity_main) as? NavHostFragment
            navHostFragment?.childFragmentManager?.setFragmentResult(
                SHARE_TO_SEARCH_REQUEST,
                bundleOf(SHARE_QUERY_KEY to sharedQuery)
            )
            sourceIntent?.removeExtra(Intent.EXTRA_TEXT)
            sourceIntent?.action = null
            return
        }

        // The restored session is available through the mini-player.
    }

    private fun extractSharedQuery(sourceIntent: Intent?): String? {
        if (sourceIntent?.action != Intent.ACTION_SEND) return null
        if (sourceIntent.type != "text/plain") return null

        return sourceIntent.getStringExtra(Intent.EXTRA_TEXT)
            ?.trim()
            ?.takeIf { it.isNotBlank() }
    }

}

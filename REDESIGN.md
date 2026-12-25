# Android UI discovery · dd3ad3f

The single app module uses Kotlin Views/XML, Navigation fragments, ViewBinding,
Room v5 (playlist_database), Glide and Media3. SDK 26–35, Java 17, debug/release.
Baseline with Android Studio JBR and gradlew.bat assembleDebug testDebugUnitTest
lintDebug --continue built debug, 20 cached passing unit cases, lint failed with
19 errors and 149 warnings including API 31 splash attributes in base themes.

* MainActivity, mobile_navigation and bottom_nav_menu will host Search (including
  shared links), Playlists and Settings, with a shared session strip.
* PlaylistFragment and PlaylistAdapter will retain Room ordering and drag,
  expose edit and confirmed collection-only deletion, and filter in memory.
* PlaylistDetailFragment currently starts playable lists on open, skips across
  playlists, shares via FileProvider, edits song_metadata and moves/reorders
  tracks. Keep these and show the current playlist below a seekable player.
* PlaylistPlayerManager owns ExoPlayer, playback_session, audio focus and
  MediaSessionCompat. MediaPlaybackService and notification actions stay.
  No existing shuffle/repeat UI. Search streams may have no playlist ID.
* KaraokeFragment and LyricsAdapter use player position and recognized Cue
  timestamps. Keep language-specific re-recognition, LiveMic monitoring,
  SingingTake, RecordingsDialog playback/export/deletion and the original
  karaoke/automatic preference via KaraokeLibrary in Settings.
* MP3s in filesDir, thumbnail references in Room, backing.mp3, voice.mp3 and
  lyrics JSON in noBackupFilesDir/karaoke-v1, WAV/mixes in sing-recordings.
  No schema or signing changes. Existing Internet, foreground service/media/data
  sync, notification, Bluetooth, mic and legacy write (through API 28) declarations
  stay. Mic permission remains contextual. No new source provider.

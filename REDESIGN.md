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


## Implementation and upgrade notes

The app still uses com.example.ytmusicplayer, version code 1, the existing
Gradle signing setup, and the original manifest permissions. No migration,
provider change or new dependency. Removed the destructive Room fallback.
A database older than v5 would need its own explicit migration. Only v5
was available here. Keep a compatible signed build of dd3ad3f for rollback.
Never uninstall to solve a signature mismatch. The old build still contains
its cleanup routine for unreferenced karaoke folders.

The library uses an aggregate Room query for counts, a recycled grid and
Glide cache lookups. Search keeps its existing remote thumbnails and acquisition
workflow. Missing artwork falls back to a locally drawn record. Session restore
now lands on the library with a mini-player. Selecting a downloaded collection
retains autoplay. Queue reordering and removal update the active ExoPlayer by
Room ID. Confirmed removal keeps the media. Unreferenced files can use space
and have no in-app recovery browser.

Karaoke reads the existing timestamped recognition output. No new lyric
timestamps or source providers. Re-recognition backs up the current v3 file.
The existing engine does not have a manual timing editor, independent aligned
playback gain for each stem or gapless swaps. No new shuffle or repeat policy
was introduced for the cross-playlist skip behavior. The Settings summary uses
the worker's in-memory status and queue count, not a persisted job history.
The original voice-only WAV and MP3 mix outputs and recording browser remain.

## Reproduce the upgrade check

Use a dedicated API 26 Google APIs x86_64 AVD named MintFixture26, started
with host audio disabled. Put platform-tools and ffmpeg on PATH. The fixture
script is restricted to this emulator. Start from an empty test library, with
a debug APK built from dd3ad3f using the same debug key. This is a fixture
test, not a procedure for a personal phone.

```powershell
$env:ANDROID_SERIAL = 'emulator-5580'
$pkg = 'com.example.ytmusicplayer'
adb install -r baseline.apk
adb shell am start -W -n "$pkg/.MainActivity"
python tools/upgrade_fixture.py seed emulator-5580 "$env:TEMP/mint-state.json"
adb shell am start -W -n "$pkg/.MainActivity"
.\gradlew.bat assembleDebug assembleDebugAndroidTest testDebugUnitTest lintDebug --continue
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -W -n "$pkg/.MainActivity"
Start-Sleep 3
python tools/upgrade_fixture.py check emulator-5580 "$env:TEMP/mint-state.json"
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell pm grant $pkg android.permission.RECORD_AUDIO
adb shell am instrument -w -e mintFixture true -e isolatedMicTest true -e class "$pkg.LibrarySessionTest,$pkg.KaraokeLayoutTest,$pkg.LiveMicTest,$pkg.SingingTakeTest,$pkg.ExampleInstrumentedTest" "$pkg.test/androidx.test.runner.AndroidJUnitRunner"
adb shell am instrument -w -e class "$pkg.KaraokeTest" "$pkg.test/androidx.test.runner.AndroidJUnitRunner"
```

The test fixtures are generated tones, original CJK test text and the
repository's existing speech sample. The upgrade comparison checks ordered
playlist and track rows, the karaoke preference and eight SHA-256 hashes.
It includes synthetic media, stems, lyrics and a recording file. The 500-row
stress playlist uses metadata rows without downloadable media.


## Verification on 25 December 2026

* The final Gradle command above passed. All 21 JVM tests passed, including
  intro, duplicate timestamp, gap and backward-seek boundaries. Lint went from
  19 errors and 149 warnings to 0 errors and 156 warnings. Dependency updates,
  unused resources, localization and other warnings remain. See
  app/build/reports/lint-results-debug.html.
* Android build-tools 35.0.0 aapt dump permissions matched the old debug APK.
  apksigner verify --verbose passed with the debug v2 signature. SHA-256 of
  app/build/outputs/apk/debug/app-debug.apk is
  28BDB261EBF451AB7427AFEF45A67D28B9F96D9D2E7104CC0FB7C731A222599A.
* The emulator used API 26 x86_64, no host audio, with the default 1080×1920
  display and additional window sizes. Local playback and timed lyrics used
  application-private files. A contextual mic denial showed an explanation
  with playback controls intact. Tested recording with the isolated emulator
  input, not a physical microphone. The existing speech-processing tests
  passed for quiet Mandarin and repeated speech, including a lyric refresh.
* Untested release checks include physical microphone and latency, recording
  export to an external provider, storage exhaustion, headset/Bluetooth,
  phone calls, interruptions and audio focus, full TalkBack traversal,
  API 35 edge-to-edge and cutouts, and prolonged memory profiling. No external
  search, streaming or download was run. No production signing or phone
  installation was attempted. These checks remain open before release.


## UI checks and captures

The final APK passed the five-test UI/recording/package run. With Wi-Fi and
cellular data off and dumpsys connectivity reporting no active default network,
LibrarySessionTest and both KaraokeTest cases passed again. Explicit play and
pause broadcasts to NotificationActionReceiver while backgrounded changed
playback_session from playing to paused with the position advancing. This
checks the receiver, not the system notification shade or headset buttons.
The fixture comparison passed again after the final tests. The fixture
navigation test covers create, rename, cancel, delete, filtering, layout
preference, selection, paused seek, both modes, Back, Settings, Search,
mini-player expansion, skip and unprepared status. The LiveMic test checks
monitoring, stopping, recording, both saved formats, playback and deletion of
a test take. Earlier failures in lyric viewport measurement and recording
during seek buffering were fixed and rerun.

Manual checks included denial of microphone permission, landscape rotation,
CJK rendering, scrolling the 500-track collection, and 320 dp with 100% and
200% text. Large text uses one library column and a scrollable control panel.
A 360 dp library was also inspected. The final captures below are from the
411 dp phone configuration. Token-level contrast checks for ink, secondary,
muted, mint and danger on the dark surfaces all exceeded 5.3 to 1. On-mint
button text measured 12.1 to 1. These checks do not certify every runtime state.

| Playlists | Music player | Karaoke |
| --- | --- | --- |
| ![Playlists](docs/redesign/Playlists.png) | ![Player](docs/redesign/Player.png) | ![Karaoke](docs/redesign/Karaoke.png) |

| Search | Settings |
| --- | --- |
| ![Search](docs/redesign/Search.png) | ![Settings](docs/redesign/Settings.png) |

![Landscape karaoke](docs/redesign/Landscape.png)

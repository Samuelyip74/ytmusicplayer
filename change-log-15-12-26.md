# 15 December 2026

- Extract video IDs from shared or pasted YouTube links, including links surrounded by text and YouTube Music, Shorts, live and embed URLs.
- Use YouTube oEmbed for the title and channel. Show the video ID if metadata is unavailable and defer stream extraction until preview or download.
- Log search and metadata failures and cancel pending searches when the search view closes.
- Show previous, play/pause and next in compact notifications. Keep all five expanded controls.
- Added link parsing tests and a device test for Android text sharing. The debug build, four unit tests and the connected phone share test passed.

## MP3 download and playback

- Reproduced a stream extraction failure on the connected phone. Updated NewPipeExtractor to v0.27.1, enabled Java 17 desugaring and preserved request headers and redirected URLs correctly.
- Save each MP3 under a unique path, clean up failed outputs and confirm the file and playlist update before reporting success. Show download errors and keep the service running until all active downloads finish.
- Refresh playlist data on tap, offer a retry for missing files and keep playlist moves and reordering from overwriting saved download paths.
- Built and installed the debug app and passed the unit tests. A connected test downloaded a public video, converted it to MP3, read the saved path from Room and prepared the file with Android MediaPlayer. Removed the temporary test playlist and MP3.

## 24 December 2026 — On-device karaoke

- Bundle checksum-verified Spleeter and SenseVoice models and the OpenCC character dictionary. Separate stereo MP3s into vocal and instrumental tracks, transcribe the voice and cache timed words and Simplified Chinese characters.
- Queue existing songs and successful downloads automatically. Allow manual preparation, prioritization and retries, and clean up obsolete cached tracks on library scans.
- Add a karaoke screen with song details, synchronized highlighting, line replay, seeking and original, instrumental and vocal playback. Retain the original MP3 for sharing. Adjust the playlist header and pause icon.
- Document model downloads, storage and processing behavior. All eight unit tests passed. An API 26 emulator test processed a 28-second Mandarin speech MP3 through multiple separation and transcription blocks. Verified automatic preparation, seeking, line replay and track switching in the emulator. Verified the debug APK signature.

## 24 December 2026 — Karaoke button visibility

- Place the toolbar below the status bar and display cutout. Constrain the navigation host between the toolbar and bottom navigation so the playlist header and Karaoke button remain accessible.
- Remove fixed screen margins that previously estimated the height of those bars. Add an Android regression test that checks the button bounds, taps Karaoke and verifies navigation. Verified the fix on Android 8 and Android 16 emulators, including a 1080 × 2340 display. The debug build and unit tests passed.

## 24 December 2026 — Missing lyrics

- Raise quiet passages on the recognition copy. Compare overlapping windows using word timestamps to recover omissions and avoid duplicate highlights at boundaries.
- Refresh older cached lyrics using saved vocals. Add Redo lyrics with automatic, Mandarin, Cantonese and English recognition. Keep prior lyrics during processing and when a retry fails or produces no text.
- Passed 11 unit tests and two Android speech tests. The quiet Mandarin sample improved from zero to ten timed cues. The longer sample preserved all five occurrences of the tested phrase, including after reprocessing the cached vocal track. Singing accuracy remains unverified.

## 24 December 2026 — Mandarin transcription model

- Bundle the checksum-verified, quantized Paraformer Large Mandarin model. Run it after SenseVoice detects Mandarin, preserving first-pass timings if the new result is incomplete or unaligned. Keep SenseVoice for other languages.
- Add both Mandarin models to Redo lyrics. Refresh older automatic transcriptions from saved vocal tracks and display prior results until the replacement is ready.
- Passed 13 unit tests and two Android transcription tests. The quiet sample produced 13 timed characters versus 10 previously, with one substitution compared to the normal-volume phrase. Both models produced the same text on the five-repeat sample. These tests use speech, not singing.

## 24 December 2026 — Song metadata

- Format existing and new song descriptions locally as Artist Name: Song Title across search, playlists, previews, karaoke, sharing and notifications. Remove common English and Chinese promotional text while retaining the original source metadata.
- Tap the current song title in Music Player to save or reset artist and title corrections across playlists. Write separate artist and title tags to new MP3s and preserve existing files.
- Built the debug app and Android test APK. All 17 unit tests passed, including Chinese and English title parsing, duet credits and promotional labels.

## 24 December 2026 — Sing screen

- Renamed the playlist button and screen to Sing. Removed the line counter, replay instruction and Vocals playback option. The local transcription engine still uses the isolated voice track.
- Placed Original and Instrumental at opposite ends of the playback controls. Added a scrollable lyric list with five full rows, synchronized highlighting and tap-to-seek. Playback follows the current line again four seconds after manual scrolling.
- All 17 unit tests passed. The Android layout test verified button order, five visible lyrics and scrolling at 1080 × 1920 and 1080 × 2340. Verified the debug APK signature.

## 24 December 2026 — Live mic

- Replaced Original and Instrumental text with accessible person and microphone buttons. Added a Live mic switch and voice volume slider for instrumental playback.
- Mix the microphone with media playback locally, without saving the live audio. Request permission on demand, limit speaker gain and release the microphone on pause, track or output changes and leaving Sing.
- Built and verified the debug APK. All 17 unit tests and both Android layout and microphone session tests passed. The emulator had host audio disabled, so physical microphone latency and feedback were not measured.

## 24 December 2026 — Live mic latency

- Request live-performance capture on Android 10 and later with a standard microphone fallback. Halve the capture block to 5 ms and request a two-block output buffer that can grow after repeated underruns.
- Show a Bluetooth-specific monitoring tip. Keep the instrumental and lyrics running when the user switches off Live mic.
- Verified the debug APK signature, unit tests and microphone session test on an isolated Android 16 emulator. The emulator selected the live-performance source and a 480-frame buffer. Physical Bluetooth delay remains unmeasured.

## 24 December 2026 — Record singing

- Added a Record button and elapsed timer in Sing's Instrumental mode. Recording and live monitoring share a microphone input and can be switched independently.
- Save a private voice WAV and a mixed MP3 from the matching section of the instrumental. Stop and save on pause, seek, track change or leaving Sing. Added playback, export and confirmed deletion in Recordings.
- Verified the debug APK signature and 17 unit tests. Two emulator tests passed, covering the layout, microphone session, recording with monitoring off and on, file durations, playback controls and deletion. Host audio was disabled. Real-world voice quality, Bluetooth alignment and the export picker remain untested.

## 24 December 2026 — Improve voice audibility

- Switched Live mic and recording to Android's standard microphone source. Show the active input, a level meter and a warning for very low input.
- Boost quiet vocals in new recordings and headphone monitoring, raise the default monitor slider to 60% and reduce the backing level in saved mixes. Keep phone speaker monitoring unboosted and limited.
- Verified APK signature, 19 unit tests and 3 emulator tests. Checked decoded WAV and mixed MP3 levels with quiet speech before the backing starts. Physical microphone and Bluetooth performance remain unverified.

## 24 December 2026 — Microphone noise reduction

- Restored the recorded backing track gain from 0.30 to its previous 0.55. Kept the vocal boost.
- Enabled Android noise suppression on supported mic sessions and added a gradual fade for faint noise between phrases in recordings and headphone monitoring.
- Verified the APK signature, 20 unit tests and 3 emulator tests including quiet voice in both saved formats. Hardware noise suppression remains untested on a physical phone.

## 24 December 2026 — Git sync

- Excluded generated release files and local signing keys from version control. Kept local copies of the APK and store file.


## 25 December 2026 — Android music and karaoke redesign

- Added a charcoal and mint Views theme, Search, Settings, persistent playback strip, filtered playlist cards/list, counts, menus and confirmed removal that retains local files.
- Updated the player, shared transport and playlist ordering with Media3 session controls, local artwork fallback, seek previews and current-track metadata. Kept the package, signing setup, Room v5 schema and media paths. Removed destructive database fallback and automatic removal of orphaned karaoke folders.
- Added immersive portrait and landscape lyrics, source validation and switching, preparation status, display preferences, recording status and storage checks. Retained recognition, Live mic, WAV/MP3 saving and recording management.
- Verified the debug APK signature, matching permissions, 21 unit tests, 7 emulator tests including offline playback and karaoke, lint with 0 errors and 156 warnings, and the isolated API 26 upgrade fixture with 512 ordered rows, 8 file hashes and the preparation preference unchanged. See REDESIGN.md for emulator tests, screenshots and remaining release checks.

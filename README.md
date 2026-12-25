# 🎵 YT Music Player

**YT Music Player** is an Android app that lets you play YouTube songs with full playlist support, background playback, and smooth media controls. It’s designed to give you a simple, focused YouTube music experience — without the distractions of video.

---

## Library and playback

Use **New** to create a playlist. Filter by name, switch between **Grid** and **List**,
and use each card’s menu to rename, move or delete the collection. Drag to reorder
when the filter is empty. Removing a playlist keeps the private media files and
karaoke assets. The app has no orphan-file browser, so export anything you need
before removing the last reference to a song.

Opening a playable playlist starts it or returns to the current session. Tap the
mini-player on Search, Playlists or Settings to expand it. On the player, drag
the position control to seek and use the top menu to share an MP3 or edit its
label. Use the song menu to move or remove a track.

## Song titles

The app formats song descriptions as **Artist Name: Song Title** on the device. It uses the YouTube title and channel, removes common promotional labels and keeps the original source metadata. If a song is mislabeled, tap its title below the artwork on the Music Player screen. Save your correction or tap **Reset** to restore automatic formatting. Corrections apply to the same video across playlists.

New MP3 downloads include separate artist and title tags. Editing a label in the app leaves downloaded audio files and karaoke caches unchanged.

## Sing

Open a playlist, choose a downloaded song and tap **Sing**. The app prepares existing MP3s and completed downloads one at a time. In **Settings**, turn off **Prepare library and new downloads** to clear the waiting list and prepare songs individually. The active job finishes. If Android ends the process, automatic preparation resumes on the next app launch and restarts any incomplete song.

Choose **Original vocals** or **Instrumental**. The audio reloads at the current position and may pause briefly. Change lyric size here or in Settings. Scroll the lyrics to browse or tap a line to jump to it. Automatic scrolling resumes after four seconds during playback.

While the instrumental is playing, turn on **Live mic** and allow microphone access to hear yourself with the backing track. Adjust your voice with the slider. Start low and use wired headphones to minimize feedback and delay. Bluetooth can introduce noticeable lag. The app limits mic volume on the phone speaker. Pausing, changing songs, returning to Original or leaving Sing turns off the mic. Monitoring alone saves no audio.

To record your singing, select Instrumental, tap **● Record** and grant microphone access. You can leave **Live mic** off. Tap **Stop** beside the elapsed time to save. Pausing, seeking, changing tracks or leaving Sing also ends and saves the take. The slider changes monitoring volume only.

Open **Recordings** for a voice-only WAV and a mixed MP3 with the corresponding section of the backing track. The mix can take a few seconds to appear. Tap either file to play, export or delete it. Recordings stay in private app storage, separate from the song library. Export copies you want to keep before clearing app data or uninstalling.

Check the input meter while you sing. If it says **Phone mic**, sing toward your phone even when listening over Bluetooth. If **Very low input** persists while singing, check Android's microphone access, close other recording apps and try again with Bluetooth disconnected. Live mic and recording use Android microphone noise suppression when available. Headphone monitoring and new recordings also fade down very faint mic noise during pauses. This leaves the instrumental level unchanged.

If your voice sounds late over Bluetooth, turn **Live mic** off and leave Instrumental selected. Recording continues with the standard Android microphone source. Live mic processes 5 ms blocks and adjusts buffering if playback stutters. Bluetooth transmission and headset buffering can still delay your voice.

The original MP3 stays intact. The app stores two 192 kbps tracks (about 2.9 MB per minute combined) and timed lyrics in private storage. The vocal track is used for transcription. Temporary PCM files need about 32 MB per minute while a song is processing. Library scans preserve previous results when a song is removed.

If words are missing, tap **Redo lyrics** and choose Mandarin, Cantonese, English or automatic language detection. The app reuses the existing vocal track and replaces the displayed lyrics when a nonempty result is ready. With automatic preparation enabled, earlier transcriptions are refreshed once after upgrading. The recognizer raises quiet vocals on its input copy and compares overlapping 16-second windows to recover missed words. This adds processing time and leaves playback volume unchanged.

Automatic mode uses SenseVoice to identify the language of each window. For Mandarin it runs a second pass with Paraformer Large and keeps the first pass if the replacement has unreliable timing or loses substantial coverage. To compare the recognizers on the same song, choose **Redo lyrics → Mandarin · Paraformer** or **Mandarin · SenseVoice**. Both options reuse the vocal track. Cantonese and English use SenseVoice.

The first build downloads and verifies the models and runtime through `app/karaoke.gradle.kts`. The APK includes about 522 MB of models. The app copies about 279 MB into private storage for initial processing and another 243 MB the first time it uses Paraformer. The recognizers run sequentially on the device without uploading audio.

- [Spleeter](https://github.com/deezer/spleeter) separates stereo audio using ONNX Runtime and overlapping FFT windows.
- [Paraformer Large](https://huggingface.co/csukuangfj/sherpa-onnx-paraformer-zh-2023-09-14) uses the quantized Mandarin model with token timestamps. The app converts its English subword markers before grouping words for highlighting.
- [SenseVoice](https://github.com/FunAudioLLM/SenseVoice) runs through [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) on 16 kHz isolated vocals. Word timing uses the first subword timestamp. Characters sharing one token divide its interval. Recognition can miss or mishear singing, particularly with backing vocals.
- [OpenCC](https://github.com/BYVoid/OpenCC/tree/ver.1.1.9) provides the Traditional-to-Simplified character dictionary. Ambiguous characters use the first mapping.

## ✨ Features

- 🔊 Background audio playback of YouTube content
- 📂 Playlist creation and management
- 🔁 Seamless track switching and playback controls
- ➕ Add songs from YouTube via search or URL
- 🧹 Swipe to remove a playlist item with confirmation
- 🎚️ Drag-and-drop to reorder tracks in playlists
- 🎧 ExoPlayer-powered smooth playback
- 📥 Download and store YouTube audio for offline listening
- 🔍 Search YouTube directly in-app
- 💡 Clean UI with fragment-based navigation

---

## 🛠️ Built With

- **Kotlin**
- **ExoPlayer** – for media playback
- **NewPipe Extractor** – to extract YouTube streams
- **Room Database** – for offline playlist storage
- **Jetpack Components** – ViewModel, LiveData, Navigation, and more

---

## 🚀 Installation

> This app is not available on the Play Store.

To install:
1. Clone this repository
2. Open in **Android Studio** (recommended: 2024.2.2 - Ladybug)
3. Build and run on an Android device (API 24+)


---
## 📦 Releases

| Version | Date       | Notes                                           |
|---------|------------|-------------------------------------------------|
| v1.0.1  | 2025-03-26 | 🎉 Initial release with full core features      |
| v1.0.2  | 2025-03-27 | 🔧 MediaSession Bluetooth controls, improved UI |
| v1.0.3  | 2025-03-27 | 🔧 Included background service                  |

Check the [Releases](#) tab for `.zip` downloads.

---

## 📄 License

```text
Copyright (c) [Samuel Yip Kah Yean] 2025

This software is licensed for personal, non-commercial use only.

You are NOT permitted to:
- Use this software for any commercial purposes.
- Modify, adapt, reverse-engineer, or create derivative works based on this software.
- Distribute, sublicense, or share this software in any form.

All rights are reserved by the author.

For commercial licensing inquiries or permissions, please contact: [kahyean.yip@gmail.com]

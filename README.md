# Gonk Music

[![Latest Release](https://img.shields.io/github/v/release/Greenmote/Gonk-Music?label=Download%20APK&style=for-the-badge)](https://github.com/Greenmote/Gonk-Music/releases/latest)

A multi-source Android music player built with **Jetpack Compose**, **Media3**, and **Material 3**, featuring four switchable classic and modern player interfaces alongside support for local files, YouTube Music, Spotify, Plex, and Subsonic/Navidrome.

---

## Download

Grab the latest Android APK directly from the **[GitHub Releases](https://github.com/Greenmote/Gonk-Music/releases/latest)** page and install it on your device (Android 7.0+ / API 24+).

---

## Switchable Interfaces

Switch between four distinct player experiences on the fly in **Settings → Interface**:

| Interface | Highlights |
|---|---|
| **Android (Material 3)** | Material You wallpaper dynamic color, light/dark themes, quick-pick pill rows, 2×4 editorial home grids with "See more" expansion, and full catalog search. |
| **Zune HD** | Pure OLED black Metro canvas, oversized lowercase typography, customizable accent color, A–Z alphabet jump grid, 2-column song tiles, and sharp 2×4 cover mosaics. |
| **Windows Media Player 12** | Hardware-blurred Windows 7 Aero Glass chrome, Explorer group headers, framed jewel-case covers, classic Explorer tile/list views, and interactive audio visualizers. |
| **Classic iPod** | Tactile Click Wheel navigation, customizable metallic chassis colors, split-screen home LCD with frozen-on-pause Ken Burns cover art, and 3D Cover Flow. |

---

## Music Sources

- **Local Audio** — Offline scanner for `MP3`, `FLAC`, `M4A`, `WAV`, `OGG`, and `OPUS` with folder picking, embedded artwork extraction, multi-disc (`discNumber`) sorting, and a custom audio header tag parser.
- **YouTube Music** — Home discovery shelves, library sync (Liked Songs, Playlists, Albums, Artists), **Followed Podcasts** (`FEmusic_library_non_music_audio_list`), full catalog search with **Podcasts** & **Episodes** filters, artist thumbnails across library artist views, and offline downloading.
- **Spotify** — Catalog search, Home discovery, saved playlists/albums/artists, and web playback integration.
- **Plex** — Server authentication, library caching, stream caching, and single/batch offline downloads with embedded container & ID3 tag writing (`AudioContainerTagWriter` / `Mp3Id3TagWriter`).
- **Subsonic / Navidrome** — Connect to self-hosted Subsonic-compatible servers for browsing and streaming.

---

## Audio & Playback Features

- **Media3 ExoPlayer & MediaSession** background playback service (`CadencePlaybackService`) with lockscreen & notification controls.
- **Google Cast** support via `androidx.media3:media3-cast`.
- **Lyrics** repository and synchronized lyrics views.
- **Real-time Audio Visualizers** (`AudioVisualizerEngine` & `SystemAudioVisualizerCapture`).
- **Performance-tuned scrolling** — row-level `LazyColumn` virtualization with `contentType` recycling, hoisted contexts, right-sized `RGB_565` Coil bitmap decoding, and cached GPU draw brushes.

---

## Project Structure

```text
app/src/main/java/com/example/
├── data/
│   ├── local/        # Room database (CadenceDao, Entities), DataStore preferences, LocalMusicScanner, AudioHeaderTagParser
│   └── repository/   # CadenceRepository, LibraryModels, NetworkConnectivityMonitor
├── playback/         # CadencePlaybackService, PlaybackController, AudioVisualizerEngine
├── lyrics/           # LyricsRepository, LyricsModels
├── ytmusic/          # InnerTubeClient, InnerTubeParser, YtMusicController, downloads & web player host
├── spotify/          # SpotifyApiClient, SpotifyAuthManager, SpotifyController, web playback host
├── plex/             # PlexApiClient, PlexAuthManager, PlexController, PlexDownloadManager, tag writers
├── subsonic/         # SubsonicApiClient, SubsonicAuthManager, SubsonicController
└── ui/
    ├── components/   # CadenceArtwork, Cast button, LyricsViews, download banners
    └── screens/
        ├── zune/     # Zune HD Metro screens
        ├── wmp/      # Windows Media Player 12 Aero screens & visualizers
        ├── ytmusic/  # Android Material 3 YouTube Music views
        ├── spotify/  # Android Material 3 Spotify views
        ├── plex/     # Plex login & download dialogs
        └── ...       # IpodModeScreen, IpodClickWheel, IpodCoverFlow, MusicLibraryScreen, NowPlayingScreen
```

---

## Tech Stack

- **Language:** Kotlin (Java 11 target)
- **UI:** Jetpack Compose, Material 3, Compose Navigation, Coil
- **Media:** AndroidX Media3 (`exoplayer`, `session`, `cast`)
- **Persistence:** Room (KSP), DataStore Preferences
- **Networking:** OkHttp, Ktor, Kotlinx Serialization, Coroutines & Flow
- **SDK:** `minSdk = 24`, `targetSdk = 36`, `compileSdk = 37`

---

## Getting Started

### Prerequisites
- Android Studio (with JDK 11+ / Gradle daemon JVM configured)
- Android SDK 37

### Build & Run
```bash
# Clone the repository
git clone https://github.com/Greenmote/Gonk-Music.git
cd Gonk-Music

# Build a debug APK
./gradlew :app:assembleDebug

# Install directly onto a connected device or emulator
./gradlew :app:installDebug
```

### Run Unit Tests
```bash
./gradlew :app:testDebugUnitTest
```

Tests cover audio header tag parsing, ID3/container tag writing, audio visualizer engine, Plex integration & stream caching, Spotify auth/API, and YouTube Music InnerTube auth/parsing.

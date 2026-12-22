# Gonk Music

A multi-source Android music player built with **Jetpack Compose**, **Media3**, and **Material 3**, featuring four switchable classic and modern player interfaces alongside support for local files, YouTube Music, Spotify, Plex, and Subsonic/Navidrome.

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

## Screenshots
<img width="1000" height="2225" alt="ea04da21-1594-437c-9add-7182246bdfb5" src="https://github.com/user-attachments/assets/1ae59a27-4fa4-4eb7-b4ff-912e8d464f3d" />
<img width="1000" height="2225" alt="da0717cd-b605-4189-b8f3-c336b1c687a7" src="https://github.com/user-attachments/assets/3e38e3ef-b151-4d75-9e2d-e7435e7b4421" />
<img width="1000" height="2225" alt="af54d3db-f66f-4e3b-8568-b2699d391c9d" src="https://github.com/user-attachments/assets/b184f2dc-a3af-43b4-83b0-0d3b39fb610f" />
<img width="1000" height="2225" alt="aae55590-90dc-4e86-9302-9be01844a710" src="https://github.com/user-attachments/assets/544eaff0-d936-40e2-b437-70117f023cb0" />
<img width="1000" height="2225" alt="a6302b6a-689c-4fc1-a73b-c24792b5242c" src="https://github.com/user-attachments/assets/30dcf6ea-320f-4860-98ed-d82cb313ad42" />
<img width="1000" height="2225" alt="a81d8f1b-e6cd-4b3e-8cda-6e48a49bb8b7" src="https://github.com/user-attachments/assets/d48dabcf-d6eb-4257-9efe-ae31a8805149" />
<img width="1000" height="2225" alt="a32d22f6-acf8-470c-87a1-2e845d734d23" src="https://github.com/user-attachments/assets/8a9a2d9e-31a6-4f93-ba03-20be7e5e2290" />
<img width="1000" height="2225" alt="40267812-2dbd-4718-a49e-fd4c5a976a9f" src="https://github.com/user-attachments/assets/15fdea70-3663-4d6b-a092-6803f43a86d1" />
<img width="1000" height="2225" alt="86160c31-03bb-4ea7-bcb7-75ccc8feefd6" src="https://github.com/user-attachments/assets/e5e70af2-f6b7-48b9-ac58-34351c3c61c6" />
<img width="1000" height="2225" alt="942ba206-79d9-4c05-8874-7a3f4bb23cc4" src="https://github.com/user-attachments/assets/ee2c8ea9-0d63-442f-97bf-7f69511619b1" />
<img width="1000" height="2225" alt="90fe0108-0270-4615-8467-503dedba98de" src="https://github.com/user-attachments/assets/4211bc46-ec2f-4eef-95bf-defbec62f2de" />
<img width="1000" height="2225" alt="46b875d0-64a6-422a-8748-ab72d214704b" src="https://github.com/user-attachments/assets/caf92c4b-a540-49be-a0fd-4613ad378a68" />
<img width="1000" height="2225" alt="6e4cacf4-6177-4028-bdd4-a654f87c4b3e" src="https://github.com/user-attachments/assets/8774db06-34c3-41bc-a8ed-022f488dc4eb" />
<img width="1000" height="2225" alt="5a8f3b32-fffe-4313-a88c-a7f0606cac60" src="https://github.com/user-attachments/assets/4e43618f-493b-4123-811b-56f30901136c" />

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

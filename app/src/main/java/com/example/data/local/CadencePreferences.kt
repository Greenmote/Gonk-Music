package com.example.data.local

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.repository.RepeatMode
import com.example.data.repository.ScanMode
import com.example.subsonic.SubsonicAudioQuality
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.cadenceDataStore by preferencesDataStore(name = "cadence_prefs")

enum class IpodChassisColor(val displayName: String) {
    SILVER("Silver"),
    GRAPHITE("Graphite"),
    BLUE("Blue"),
    GREEN("Green"),
    PINK("Pink"),
    PURPLE("Purple"),
    ORANGE("Orange"),
    YELLOW("Yellow"),
    PRODUCT_RED("Product Red");

    companion object {
        fun fromName(name: String?): IpodChassisColor =
            entries.firstOrNull { it.name == name } ?: SILVER
    }
}

enum class AppInterfaceMode(val displayName: String, val subtitle: String) {
    MODERN("Android", "Material 3 adaptive library and player"),
    IPOD("iPod", "Classic Click Wheel with split-screen LCD and Cover Flow"),
    ZUNE("Zune", "Zune HD typography-first touch hub on pure OLED black"),
    WINDOWS_MEDIA_PLAYER("Windows Media Player", "Windows 7 Frutiger Aero glass library and player");

    companion object {
        fun fromName(name: String?): AppInterfaceMode? =
            entries.firstOrNull { it.name == name }
    }
}

enum class SettingsCategory(val title: String, val subtitle: String) {
    APPEARANCE("Appearance", "Interface style, themes, accent colors, and album sorting"),
    PLAYBACK("Playback", "Gapless playback, queue preloading, and streaming cache"),
    LOCAL_MUSIC("Local Music", "Audio permissions, music folders, and library scans"),
    PLEX("Plex", "Server login, stream quality, caching, and offline media"),
    SUBSONIC("Subsonic / Navidrome", "Self-hosted server login, sync, and streaming quality"),
    SPOTIFY("Spotify", "Account login, setup guide, and audio quality"),
    YTMUSIC("YouTube Music", "InnerTube login, cookies, and endpoint settings")
}

enum class PlexStreamCacheLimit(val displayName: String, val maxBytes: Long) {
    OFF("Off", 0L),
    MB_100("100 MB", 100L * 1024L * 1024L),
    MB_250("250 MB", 250L * 1024L * 1024L),
    MB_500("500 MB", 500L * 1024L * 1024L),
    GB_1("1 GB", 1024L * 1024L * 1024L),
    GB_2("2 GB", 2L * 1024L * 1024L * 1024L);

    fun next(): PlexStreamCacheLimit = entries[(ordinal + 1) % entries.size]

    companion object {
        fun fromName(name: String?): PlexStreamCacheLimit =
            entries.firstOrNull { it.name == name } ?: MB_250
    }
}

enum class ZuneAccentColor(val displayName: String, val hex: Long) {
    ZUNE_PINK("Zune Pink", 0xFFEC008C),
    ZUNE_ORANGE("Zune Orange", 0xFFF15A22),
    MAGENTA("Magenta", 0xFFD80073),
    CYAN("Cyan", 0xFF00ABA9),
    LIME("Lime", 0xFF8CBF26);

    companion object {
        fun fromName(name: String?): ZuneAccentColor =
            entries.firstOrNull { it.name == name } ?: ZUNE_PINK
    }
}

/**
 * Official Windows 7 Personalization -> Window Color & Appearance Aero Glass presets.
 */
enum class WmpAeroColor(
    val displayName: String,
    val glassHex: Long,
    val deepHex: Long,
    val glowHex: Long
) {
    SKY("Sky", 0xFF74B8FC, 0xFF1D4E89, 0xFFAEE0FF),
    TWILIGHT("Twilight", 0xFF4B79C2, 0xFF162C59, 0xFF89B4FA),
    SEA("Sea", 0xFF2EA9BA, 0xFF0E4957, 0xFF7CE8F5),
    LEAF("Leaf", 0xFF62AD45, 0xFF1F4E18, 0xFFA7E88B),
    LIME("Lime", 0xFF9AC93C, 0xFF3F5E10, 0xFFD2F57A),
    SUN("Sun", 0xFFE8BC38, 0xFF6E500B, 0xFFFFE484),
    PUMPKIN("Pumpkin", 0xFFE67822, 0xFF6B2D08, 0xFFFFB273),
    RUBY("Ruby", 0xFFC9343C, 0xFF5C1017, 0xFFFF7A82),
    FUCHSIA("Fuchsia", 0xFFD64B9E, 0xFF5E1644, 0xFFFF9BD7),
    BLUSH("Blush", 0xFFE38BB3, 0xFF692B4A, 0xFFFFC4DF),
    VIOLET("Violet", 0xFF7E54B8, 0xFF2E1A59, 0xFFBA99F5),
    SLATE("Slate", 0xFF5D6C7D, 0xFF1F2730, 0xFF9FB1C4),
    FROST("Frost", 0xFFB8CCE0, 0xFF425466, 0xFFE8F4FF),
    GRAPHITE("Graphite", 0xFF3E454E, 0xFF14181C, 0xFF7F8A96);

    companion object {
        fun fromName(name: String?): WmpAeroColor =
            entries.firstOrNull { it.name == name } ?: SKY
    }
}

/**
 * Authentic Windows Media Player 7–12 audio-reactive visualizers.
 */
enum class WmpVisualizerPreset(
    val displayName: String,
    val collectionLabel: String
) {
    ALCHEMY("Alchemy", "Alchemy: Random"),
    BARS("Bars", "Bars and Waves: Bars"),
    SCOPE("Scope", "Bars and Waves: Scope"),
    FIRE_STORM("Fire Storm", "Bars and Waves: Fire Storm"),
    BATTERY("Battery", "Battery: Random"),
    AMBIENCE("Ambience", "Ambience: Aurora");

    fun next(): WmpVisualizerPreset = entries[(ordinal + 1) % entries.size]
    fun previous(): WmpVisualizerPreset = entries[(ordinal - 1 + entries.size) % entries.size]

    companion object {
        fun fromName(name: String?): WmpVisualizerPreset =
            entries.firstOrNull { it.name == name } ?: ALCHEMY
    }
}

/**
 * Spotify streaming audio quality preference.
 * Note: Spotify's Web Playback SDK streams AAC up to 256 kbps for Premium accounts (128 kbps Free).
 */
enum class SpotifyAudioQuality(
    val displayName: String,
    val bitrateLabel: String,
    val description: String
) {
    AUTOMATIC("Automatic", "Auto", "Adapts to your connection (up to 256 kbps AAC)"),
    LOW("Low", "24 kbps", "Uses the least data"),
    NORMAL("Normal", "96 kbps", "Balanced streaming quality"),
    HIGH("High", "160 kbps", "High audio detail"),
    VERY_HIGH("Very High", "320 kbps", "Maximum quality (256 kbps AAC via Web SDK)");

    fun next(): SpotifyAudioQuality = entries[(ordinal + 1) % entries.size]

    companion object {
        fun fromName(name: String?): SpotifyAudioQuality =
            entries.firstOrNull { it.name == name } ?: AUTOMATIC
    }
}

/**
 * Plex Media Server streaming & download audio quality preference.
 * ORIGINAL uses Direct Play (lossless FLAC/ALAC/WAV or original file).
 * Bitrate presets use Plex Universal Audio Transcoder (MP3, AAC, Opus, or OGG Vorbis).
 */
enum class PlexAudioQuality(
    val displayName: String,
    val bitrateKbps: Int?,
    val bitrateLabel: String,
    val description: String
) {
    ORIGINAL("Original", null, "Direct Play", "Untouched original file from your Plex server"),
    HIGH_320("320 kbps", 320, "320 kbps", "Maximum transcoded bitrate"),
    MEDIUM_256("256 kbps", 256, "256 kbps", "High quality for mobile listening"),
    STANDARD_192("192 kbps", 192, "192 kbps", "Balanced quality with moderate file size"),
    BALANCED_160("160 kbps", 160, "160 kbps", "Sweet spot for AAC and Opus audio"),
    DATA_SAVER_128("128 kbps", 128, "128 kbps", "Compact size for everyday listening"),
    LOW_96("96 kbps", 96, "96 kbps", "Small files — great with Opus or AAC"),
    ULTRA_SAVER_64("64 kbps", 64, "64 kbps", "Ultra-compact files — best with Opus");

    fun next(): PlexAudioQuality = entries[(ordinal + 1) % entries.size]

    companion object {
        fun fromName(name: String?): PlexAudioQuality =
            entries.firstOrNull { it.name == name } ?: ORIGINAL
    }
}

/**
 * Target transcoded audio format when downloading Plex tracks at a lower bitrate than Original.
 */
enum class PlexDownloadFormat(
    val displayName: String,
    val shortLabel: String,
    val fileExtension: String,
    val plexStartPath: String,
    val plexContainer: String,
    val plexAudioCodec: String,
    val mimeType: String,
    val description: String
) {
    MP3(
        displayName = "MP3",
        shortLabel = "MP3",
        fileExtension = "mp3",
        plexStartPath = "/music/:/transcode/universal/start.mp3",
        plexContainer = "mp3",
        plexAudioCodec = "mp3",
        mimeType = "audio/mpeg",
        description = "Universal compatibility with ID3v2.3 tags & cover art"
    ),
    AAC(
        displayName = "AAC (M4A)",
        shortLabel = "AAC",
        fileExtension = "m4a",
        plexStartPath = "/music/:/transcode/universal/start.aac",
        plexContainer = "aac",
        plexAudioCodec = "aac",
        mimeType = "audio/mp4",
        description = "High quality per bitrate in standard M4A container"
    ),
    OPUS(
        displayName = "Opus (OGG)",
        shortLabel = "OPUS",
        fileExtension = "opus",
        plexStartPath = "/music/:/transcode/universal/start.ogg",
        plexContainer = "ogg",
        plexAudioCodec = "opus",
        mimeType = "audio/opus",
        description = "Best efficiency & clarity at any bitrate (Ogg Opus)"
    ),
    OGG_VORBIS(
        displayName = "OGG Vorbis",
        shortLabel = "OGG",
        fileExtension = "ogg",
        plexStartPath = "/music/:/transcode/universal/start.ogg",
        plexContainer = "ogg",
        plexAudioCodec = "vorbis",
        mimeType = "audio/ogg",
        description = "Open Ogg Vorbis format with tags & cover art"
    );

    fun plexProfileExtra(): String =
        "add-transcode-target(type=musicProfile&context=streaming&protocol=http&container=$plexContainer&audioCodec=$plexAudioCodec)"

    companion object {
        fun fromName(name: String?): PlexDownloadFormat =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: MP3
    }
}

/**
 * Library album sorting preference.
 * - BY_NAME: alphabetical by album title.
 * - BY_ARTIST: alphabetical by artist name, then chronological by release year.
 */
enum class AlbumSortOrder(
    val displayName: String,
    val shortLabel: String,
    val description: String
) {
    BY_NAME("Album Name", "Name", "Sort A–Z by album title"),
    BY_ARTIST("Artist & Release Date", "Artist", "Sort by artist name, then release date");

    fun toggle(): AlbumSortOrder = when (this) {
        BY_NAME -> BY_ARTIST
        BY_ARTIST -> BY_NAME
    }

    companion object {
        fun fromName(name: String?): AlbumSortOrder =
            entries.firstOrNull { it.name == name } ?: BY_NAME
    }
}

/**
 * Default landing tab for Android, Windows Media Player, and Zune interfaces.
 */
enum class DefaultLibraryTab(val displayName: String) {
    HOME("Home"),
    ARTISTS("Artists"),
    ALBUMS("Albums"),
    SONGS("Songs"),
    GENRES("Genres"),
    FAVORITES("Favourites"),
    PLAYLISTS("Playlists");

    companion object {
        fun fromName(name: String?): DefaultLibraryTab =
            entries.firstOrNull { it.name == name } ?: HOME
    }
}

@Immutable
data class CadenceSettings(
    val darkThemeOverride: Boolean? = null,
    val dynamicColorEnabled: Boolean = false,
    val interfaceMode: AppInterfaceMode = AppInterfaceMode.MODERN,
    val ipodUiEnabled: Boolean = false,
    val ipodChassisColor: IpodChassisColor = IpodChassisColor.SILVER,
    val zuneAccentColor: ZuneAccentColor = ZuneAccentColor.ZUNE_PINK,
    val wmpAeroColor: WmpAeroColor = WmpAeroColor.SKY,
    val wmpVisualizer: WmpVisualizerPreset = WmpVisualizerPreset.ALCHEMY,
    val scanMode: ScanMode = ScanMode.FULL_SCAN,
    val albumSortOrder: AlbumSortOrder = AlbumSortOrder.BY_NAME,
    val defaultLibraryTab: DefaultLibraryTab = DefaultLibraryTab.HOME,
    val localMusicEnabled: Boolean = true,
    val spotifyEnabled: Boolean = false,
    val ytMusicEnabled: Boolean = false,
    val plexEnabled: Boolean = false,
    val subsonicEnabled: Boolean = false,
    val gaplessPlaybackEnabled: Boolean = true,
    val spotifyAudioQuality: SpotifyAudioQuality = SpotifyAudioQuality.AUTOMATIC,
    val plexAudioQuality: PlexAudioQuality = PlexAudioQuality.ORIGINAL,
    val plexDownloadFormat: PlexDownloadFormat = PlexDownloadFormat.MP3,
    val subsonicAudioQuality: SubsonicAudioQuality = SubsonicAudioQuality.ORIGINAL,
    val plexStreamCacheLimit: PlexStreamCacheLimit = PlexStreamCacheLimit.MB_250,
    val plexPreloadNextCount: Int = 1,
    val plexSaveOfflineLocally: Boolean = false,
    val plexOfflineFolderUri: String? = null,
    val localTreeUris: Set<String> = emptySet(),
    val hasCompletedOnboarding: Boolean = false,
    val lastSyncTimestampMs: Long = 0L
)

const val HOME_AUTO_REFRESH_INTERVAL_MS: Long = 2L * 60L * 60L * 1000L

@Immutable
data class PersistedHomePicks(
    val randomAlbumKeys: List<String> = emptyList(),
    val randomArtistNames: List<String> = emptyList(),
    val rediscoverTrackIds: List<String> = emptyList(),
    val lastRefreshedAtMs: Long = 0L,
    val shuffleSeed: Int = 1
) {
    val isEmpty: Boolean
        get() = randomAlbumKeys.isEmpty() && randomArtistNames.isEmpty() && rediscoverTrackIds.isEmpty()

    fun isStale(
        nowMs: Long = System.currentTimeMillis(),
        maxAgeMs: Long = HOME_AUTO_REFRESH_INTERVAL_MS
    ): Boolean = lastRefreshedAtMs <= 0L || (nowMs - lastRefreshedAtMs) >= maxAgeMs
}

data class LastPlaybackSnapshot(
    val trackFileId: String? = null,
    val queueFileIds: List<String> = emptyList(),
    val positionMs: Long = 0L,
    val shuffleEnabled: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF
)

class CadencePreferences(private val context: Context) {

    private object Keys {
        val DARK_THEME_MODE = stringPreferencesKey("dark_theme_mode") // "light", "dark", "system"
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val INTERFACE_MODE = stringPreferencesKey("interface_mode")
        val IPOD_UI_ENABLED = booleanPreferencesKey("ipod_ui_enabled")
        val IPOD_CHASSIS_COLOR = stringPreferencesKey("ipod_chassis_color")
        val ZUNE_ACCENT_COLOR = stringPreferencesKey("zune_accent_color")
        val WMP_AERO_COLOR = stringPreferencesKey("wmp_aero_color")
        val WMP_VISUALIZER = stringPreferencesKey("wmp_visualizer")
        val LOCAL_SCAN_MODE = stringPreferencesKey("local_scan_mode")
        val ALBUM_SORT_ORDER = stringPreferencesKey("album_sort_order")
        val DEFAULT_LIBRARY_TAB = stringPreferencesKey("default_library_tab")
        val RECENTLY_PLAYED_IDS = stringPreferencesKey("recently_played_ids")
        val LOCAL_MUSIC_ENABLED = booleanPreferencesKey("local_music_enabled")
        val SPOTIFY_ENABLED = booleanPreferencesKey("spotify_enabled")
        val YTMUSIC_ENABLED = booleanPreferencesKey("ytmusic_enabled")
        val PLEX_ENABLED = booleanPreferencesKey("plex_enabled")
        val SUBSONIC_ENABLED = booleanPreferencesKey("subsonic_enabled")
        val GAPLESS_PLAYBACK_ENABLED = booleanPreferencesKey("gapless_playback_enabled")
        val SPOTIFY_AUDIO_QUALITY = stringPreferencesKey("spotify_audio_quality")
        val PLEX_AUDIO_QUALITY = stringPreferencesKey("plex_audio_quality")
        val PLEX_DOWNLOAD_FORMAT = stringPreferencesKey("plex_download_format")
        val SUBSONIC_AUDIO_QUALITY = stringPreferencesKey("subsonic_audio_quality")
        val PLEX_STREAM_CACHE_LIMIT = stringPreferencesKey("plex_stream_cache_limit")
        val PLEX_PRELOAD_NEXT_COUNT = longPreferencesKey("plex_preload_next_count")
        val PLEX_SAVE_OFFLINE_LOCALLY = booleanPreferencesKey("plex_save_offline_locally")
        val PLEX_OFFLINE_FOLDER_URI = stringPreferencesKey("plex_offline_folder_uri")
        val LOCAL_TREE_URIS = stringSetPreferencesKey("local_tree_uris")
        val ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")
        val LAST_SYNC_MS = longPreferencesKey("last_sync_ms")
        val LAST_TRACK_ID = stringPreferencesKey("last_track_id")
        val LAST_QUEUE_IDS = stringPreferencesKey("last_queue_ids")
        val LAST_POSITION_MS = longPreferencesKey("last_position_ms")
        val LAST_SHUFFLE = booleanPreferencesKey("last_shuffle")
        val LAST_REPEAT_MODE = stringPreferencesKey("last_repeat_mode")
        val HOME_PICK_ALBUM_KEYS = stringPreferencesKey("home_pick_album_keys")
        val HOME_PICK_ARTIST_NAMES = stringPreferencesKey("home_pick_artist_names")
        val HOME_PICK_TRACK_IDS = stringPreferencesKey("home_pick_track_ids")
        val HOME_LAST_REFRESH_MS = longPreferencesKey("home_last_refresh_ms")
        val HOME_SHUFFLE_SEED = longPreferencesKey("home_shuffle_seed")
    }

    val settingsFlow: Flow<CadenceSettings> = context.cadenceDataStore.data.map { prefs ->
        val darkOverride = when (prefs[Keys.DARK_THEME_MODE]) {
            "dark" -> true
            "light" -> false
            else -> null
        }
        val scanMode = when (prefs[Keys.LOCAL_SCAN_MODE]) {
            ScanMode.SELECTED_FOLDERS.name -> ScanMode.SELECTED_FOLDERS
            else -> ScanMode.FULL_SCAN
        }
        val defaultChassis = if (darkOverride == true) IpodChassisColor.GRAPHITE else IpodChassisColor.SILVER
        val chassisColor = prefs[Keys.IPOD_CHASSIS_COLOR]?.let { IpodChassisColor.fromName(it) } ?: defaultChassis
        val legacyIpod = prefs[Keys.IPOD_UI_ENABLED] ?: false
        val interfaceMode = AppInterfaceMode.fromName(prefs[Keys.INTERFACE_MODE])
            ?: if (legacyIpod) AppInterfaceMode.IPOD else AppInterfaceMode.MODERN
        val zuneAccent = ZuneAccentColor.fromName(prefs[Keys.ZUNE_ACCENT_COLOR])
        val wmpAeroColor = WmpAeroColor.fromName(prefs[Keys.WMP_AERO_COLOR])
        val wmpVisualizer = WmpVisualizerPreset.fromName(prefs[Keys.WMP_VISUALIZER])
        val spotifyQuality = SpotifyAudioQuality.fromName(prefs[Keys.SPOTIFY_AUDIO_QUALITY])
        val plexQuality = PlexAudioQuality.fromName(prefs[Keys.PLEX_AUDIO_QUALITY])
        val plexDownloadFormat = PlexDownloadFormat.fromName(prefs[Keys.PLEX_DOWNLOAD_FORMAT])
        val subsonicQuality = SubsonicAudioQuality.fromName(prefs[Keys.SUBSONIC_AUDIO_QUALITY])
        val plexCacheLimit = PlexStreamCacheLimit.fromName(prefs[Keys.PLEX_STREAM_CACHE_LIMIT])
        val plexPreloadCount = (prefs[Keys.PLEX_PRELOAD_NEXT_COUNT]?.toInt() ?: 1).coerceIn(0, 3)
        val albumSortOrder = AlbumSortOrder.fromName(prefs[Keys.ALBUM_SORT_ORDER])
        val defaultLibraryTab = DefaultLibraryTab.fromName(prefs[Keys.DEFAULT_LIBRARY_TAB])
        CadenceSettings(
            darkThemeOverride = darkOverride,
            dynamicColorEnabled = prefs[Keys.DYNAMIC_COLOR] ?: false,
            interfaceMode = interfaceMode,
            ipodUiEnabled = interfaceMode == AppInterfaceMode.IPOD,
            ipodChassisColor = chassisColor,
            zuneAccentColor = zuneAccent,
            wmpAeroColor = wmpAeroColor,
            wmpVisualizer = wmpVisualizer,
            scanMode = scanMode,
            albumSortOrder = albumSortOrder,
            defaultLibraryTab = defaultLibraryTab,
            localMusicEnabled = prefs[Keys.LOCAL_MUSIC_ENABLED] ?: true,
            spotifyEnabled = (prefs[Keys.SPOTIFY_ENABLED] ?: false),
            ytMusicEnabled = (prefs[Keys.YTMUSIC_ENABLED] ?: false) && !(prefs[Keys.SPOTIFY_ENABLED] ?: false),
            plexEnabled = prefs[Keys.PLEX_ENABLED] ?: false,
            subsonicEnabled = prefs[Keys.SUBSONIC_ENABLED] ?: false,
            gaplessPlaybackEnabled = prefs[Keys.GAPLESS_PLAYBACK_ENABLED] ?: true,
            spotifyAudioQuality = spotifyQuality,
            plexAudioQuality = plexQuality,
            plexDownloadFormat = plexDownloadFormat,
            subsonicAudioQuality = subsonicQuality,
            plexStreamCacheLimit = plexCacheLimit,
            plexPreloadNextCount = plexPreloadCount,
            plexSaveOfflineLocally = prefs[Keys.PLEX_SAVE_OFFLINE_LOCALLY] ?: false,
            plexOfflineFolderUri = prefs[Keys.PLEX_OFFLINE_FOLDER_URI]?.takeIf { it.isNotBlank() },
            localTreeUris = prefs[Keys.LOCAL_TREE_URIS] ?: emptySet(),
            hasCompletedOnboarding = prefs[Keys.ONBOARDING_DONE] ?: false,
            lastSyncTimestampMs = prefs[Keys.LAST_SYNC_MS] ?: 0L
        )
    }.distinctUntilChanged()

    val recentlyPlayedIdsFlow: Flow<List<String>> = context.cadenceDataStore.data.map { prefs ->
        prefs[Keys.RECENTLY_PLAYED_IDS]
            ?.split('\n')
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            .orEmpty()
    }.distinctUntilChanged()

    val homePicksFlow: Flow<PersistedHomePicks> = context.cadenceDataStore.data.map { prefs ->
        PersistedHomePicks(
            randomAlbumKeys = prefs[Keys.HOME_PICK_ALBUM_KEYS]
                ?.split('\n')
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                .orEmpty(),
            randomArtistNames = prefs[Keys.HOME_PICK_ARTIST_NAMES]
                ?.split('\n')
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                .orEmpty(),
            rediscoverTrackIds = prefs[Keys.HOME_PICK_TRACK_IDS]
                ?.split('\n')
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                .orEmpty(),
            lastRefreshedAtMs = prefs[Keys.HOME_LAST_REFRESH_MS] ?: 0L,
            shuffleSeed = (prefs[Keys.HOME_SHUFFLE_SEED]?.toInt() ?: 1).coerceAtLeast(1)
        )
    }.distinctUntilChanged()

    suspend fun readHomePicks(): PersistedHomePicks = homePicksFlow.first()

    suspend fun saveHomePicks(picks: PersistedHomePicks) {
        context.cadenceDataStore.edit { prefs ->
            prefs[Keys.HOME_PICK_ALBUM_KEYS] = picks.randomAlbumKeys.joinToString("\n")
            prefs[Keys.HOME_PICK_ARTIST_NAMES] = picks.randomArtistNames.joinToString("\n")
            prefs[Keys.HOME_PICK_TRACK_IDS] = picks.rediscoverTrackIds.joinToString("\n")
            prefs[Keys.HOME_LAST_REFRESH_MS] = picks.lastRefreshedAtMs.coerceAtLeast(0L)
            prefs[Keys.HOME_SHUFFLE_SEED] = picks.shuffleSeed.coerceAtLeast(1).toLong()
        }
    }

    suspend fun setDarkThemeOverride(isDark: Boolean) {
        setDarkThemeMode(isDark)
    }

    suspend fun setDarkThemeMode(isDarkOverride: Boolean?) {
        context.cadenceDataStore.edit { prefs ->
            prefs[Keys.DARK_THEME_MODE] = when (isDarkOverride) {
                true -> "dark"
                false -> "light"
                null -> "system"
            }
        }
    }

    suspend fun setDynamicColorEnabled(enabled: Boolean) {
        context.cadenceDataStore.edit { prefs ->
            prefs[Keys.DYNAMIC_COLOR] = enabled
        }
    }

    suspend fun setInterfaceMode(mode: AppInterfaceMode) {
        context.cadenceDataStore.edit { prefs ->
            prefs[Keys.INTERFACE_MODE] = mode.name
            prefs[Keys.IPOD_UI_ENABLED] = (mode == AppInterfaceMode.IPOD)
        }
    }

    suspend fun setIpodUiEnabled(enabled: Boolean) {
        setInterfaceMode(if (enabled) AppInterfaceMode.IPOD else AppInterfaceMode.MODERN)
    }

    suspend fun setIpodChassisColor(color: IpodChassisColor) {
        context.cadenceDataStore.edit { prefs ->
            prefs[Keys.IPOD_CHASSIS_COLOR] = color.name
        }
    }

    suspend fun setZuneAccentColor(color: ZuneAccentColor) {
        context.cadenceDataStore.edit { prefs ->
            prefs[Keys.ZUNE_ACCENT_COLOR] = color.name
        }
    }

    suspend fun setWmpAeroColor(color: WmpAeroColor) {
        context.cadenceDataStore.edit { prefs ->
            prefs[Keys.WMP_AERO_COLOR] = color.name
        }
    }

    suspend fun setWmpVisualizer(preset: WmpVisualizerPreset) {
        context.cadenceDataStore.edit { prefs ->
            prefs[Keys.WMP_VISUALIZER] = preset.name
        }
    }

    suspend fun setScanMode(mode: ScanMode) {
        context.cadenceDataStore.edit { prefs ->
            prefs[Keys.LOCAL_SCAN_MODE] = mode.name
        }
    }

    suspend fun setAlbumSortOrder(order: AlbumSortOrder) {
        context.cadenceDataStore.edit { prefs ->
            prefs[Keys.ALBUM_SORT_ORDER] = order.name
        }
    }

    suspend fun setDefaultLibraryTab(tab: DefaultLibraryTab) {
        context.cadenceDataStore.edit { prefs ->
            prefs[Keys.DEFAULT_LIBRARY_TAB] = tab.name
        }
    }

    suspend fun recordRecentlyPlayed(trackFileId: String) {
        val cleaned = trackFileId.trim()
        if (cleaned.isEmpty()) return
        context.cadenceDataStore.edit { prefs ->
            val current = prefs[Keys.RECENTLY_PLAYED_IDS]
                ?.split('\n')
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() && it != cleaned }
                .orEmpty()
            val updated = (listOf(cleaned) + current).take(MAX_RECENTLY_PLAYED)
            prefs[Keys.RECENTLY_PLAYED_IDS] = updated.joinToString("\n")
        }
    }

    suspend fun setLocalMusicEnabled(enabled: Boolean) {
        context.cadenceDataStore.edit { prefs ->
            prefs[Keys.LOCAL_MUSIC_ENABLED] = enabled
        }
    }

    suspend fun setSpotifyEnabled(enabled: Boolean) {
        context.cadenceDataStore.edit { prefs ->
            prefs[Keys.SPOTIFY_ENABLED] = enabled
            if (enabled) {
                prefs[Keys.YTMUSIC_ENABLED] = false
            }
        }
    }

    suspend fun setYtMusicEnabled(enabled: Boolean) {
        context.cadenceDataStore.edit { prefs ->
            prefs[Keys.YTMUSIC_ENABLED] = enabled
            if (enabled) {
                prefs[Keys.SPOTIFY_ENABLED] = false
            }
        }
    }

    suspend fun setSubsonicEnabled(enabled: Boolean) {
        context.cadenceDataStore.edit { prefs ->
            prefs[Keys.SUBSONIC_ENABLED] = enabled
        }
    }

    suspend fun setSubsonicAudioQuality(quality: SubsonicAudioQuality) {
        context.cadenceDataStore.edit { prefs ->
            prefs[Keys.SUBSONIC_AUDIO_QUALITY] = quality.name
        }
    }

    suspend fun setGaplessPlaybackEnabled(enabled: Boolean) {
        context.cadenceDataStore.edit { prefs ->
            prefs[Keys.GAPLESS_PLAYBACK_ENABLED] = enabled
        }
    }

    suspend fun setSpotifyAudioQuality(quality: SpotifyAudioQuality) {
        context.cadenceDataStore.edit { prefs ->
            prefs[Keys.SPOTIFY_AUDIO_QUALITY] = quality.name
        }
    }

    suspend fun setPlexEnabled(enabled: Boolean) {
        context.cadenceDataStore.edit { prefs ->
            prefs[Keys.PLEX_ENABLED] = enabled
        }
    }

    suspend fun setPlexAudioQuality(quality: PlexAudioQuality) {
        context.cadenceDataStore.edit { prefs ->
            prefs[Keys.PLEX_AUDIO_QUALITY] = quality.name
        }
    }

    suspend fun setPlexDownloadFormat(format: PlexDownloadFormat) {
        context.cadenceDataStore.edit { prefs ->
            prefs[Keys.PLEX_DOWNLOAD_FORMAT] = format.name
        }
    }

    suspend fun setPlexStreamCacheLimit(limit: PlexStreamCacheLimit) {
        context.cadenceDataStore.edit { prefs ->
            prefs[Keys.PLEX_STREAM_CACHE_LIMIT] = limit.name
        }
    }

    suspend fun setPlexPreloadNextCount(count: Int) {
        context.cadenceDataStore.edit { prefs ->
            prefs[Keys.PLEX_PRELOAD_NEXT_COUNT] = count.coerceIn(0, 3).toLong()
        }
    }

    suspend fun setPlexSaveOfflineLocally(enabled: Boolean) {
        context.cadenceDataStore.edit { prefs ->
            prefs[Keys.PLEX_SAVE_OFFLINE_LOCALLY] = enabled
        }
    }

    suspend fun setPlexOfflineFolderUri(uri: String?) {
        context.cadenceDataStore.edit { prefs ->
            if (uri.isNullOrBlank()) {
                prefs.remove(Keys.PLEX_OFFLINE_FOLDER_URI)
            } else {
                prefs[Keys.PLEX_OFFLINE_FOLDER_URI] = uri
            }
        }
    }

    suspend fun addLocalTreeUri(treeUri: String) {
        context.cadenceDataStore.edit { prefs ->
            val current = prefs[Keys.LOCAL_TREE_URIS] ?: emptySet()
            prefs[Keys.LOCAL_TREE_URIS] = current + treeUri
        }
    }

    suspend fun removeLocalTreeUri(treeUri: String) {
        context.cadenceDataStore.edit { prefs ->
            val current = prefs[Keys.LOCAL_TREE_URIS] ?: emptySet()
            prefs[Keys.LOCAL_TREE_URIS] = current - treeUri
        }
    }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        context.cadenceDataStore.edit { prefs ->
            prefs[Keys.ONBOARDING_DONE] = completed
        }
    }

    suspend fun setLastSyncTimestamp(timestampMs: Long) {
        context.cadenceDataStore.edit { prefs ->
            prefs[Keys.LAST_SYNC_MS] = timestampMs
        }
    }

    suspend fun readLastPlayback(): LastPlaybackSnapshot {
        val prefs = context.cadenceDataStore.data.first()
        val trackId = prefs[Keys.LAST_TRACK_ID]?.takeIf { it.isNotBlank() }
        val queueIds = prefs[Keys.LAST_QUEUE_IDS]
            ?.split('\n')
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            .orEmpty()
        val positionMs = (prefs[Keys.LAST_POSITION_MS] ?: 0L).coerceAtLeast(0L)
        val shuffle = prefs[Keys.LAST_SHUFFLE] ?: false
        val repeat = when (prefs[Keys.LAST_REPEAT_MODE]) {
            RepeatMode.ALL.name -> RepeatMode.ALL
            RepeatMode.ONE.name -> RepeatMode.ONE
            else -> RepeatMode.OFF
        }
        return LastPlaybackSnapshot(
            trackFileId = trackId,
            queueFileIds = queueIds,
            positionMs = positionMs,
            shuffleEnabled = shuffle,
            repeatMode = repeat
        )
    }

    suspend fun saveLastPlayback(
        trackFileId: String,
        queueFileIds: List<String>,
        positionMs: Long,
        shuffleEnabled: Boolean,
        repeatMode: RepeatMode
    ) {
        if (trackFileId.isBlank()) return
        // Keep queue snapshot bounded around the active track so DataStore stays compact and fast
        val boundedQueue = if (queueFileIds.size <= MAX_SAVED_QUEUE_SIZE) {
            queueFileIds
        } else {
            val activeIdx = queueFileIds.indexOf(trackFileId).coerceAtLeast(0)
            val half = MAX_SAVED_QUEUE_SIZE / 2
            val start = (activeIdx - half).coerceAtLeast(0)
            val end = (start + MAX_SAVED_QUEUE_SIZE).coerceAtMost(queueFileIds.size)
            queueFileIds.subList(start, end)
        }
        context.cadenceDataStore.edit { prefs ->
            prefs[Keys.LAST_TRACK_ID] = trackFileId
            prefs[Keys.LAST_QUEUE_IDS] = boundedQueue.joinToString("\n")
            prefs[Keys.LAST_POSITION_MS] = positionMs.coerceAtLeast(0L)
            prefs[Keys.LAST_SHUFFLE] = shuffleEnabled
            prefs[Keys.LAST_REPEAT_MODE] = repeatMode.name
        }
    }

    suspend fun saveLastPlaybackPosition(trackFileId: String, positionMs: Long) {
        if (trackFileId.isBlank()) return
        context.cadenceDataStore.edit { prefs ->
            prefs[Keys.LAST_TRACK_ID] = trackFileId
            prefs[Keys.LAST_POSITION_MS] = positionMs.coerceAtLeast(0L)
        }
    }

    companion object {
        private const val MAX_SAVED_QUEUE_SIZE = 250
        private const val MAX_RECENTLY_PLAYED = 40
    }
}

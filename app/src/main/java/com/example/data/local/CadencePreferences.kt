package com.example.data.local

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.repository.RepeatMode
import com.example.data.repository.ScanMode
import kotlinx.coroutines.flow.Flow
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
    MODERN("Modern App", "Material 3 adaptive library and player"),
    IPOD("iPod", "Classic Click Wheel with split-screen LCD and Cover Flow"),
    ZUNE("Zune", "Zune HD typography-first touch hub on pure OLED black"),
    WINDOWS_MEDIA_PLAYER("Windows Media Player", "Windows 7 Frutiger Aero glass library and player");

    companion object {
        fun fromName(name: String?): AppInterfaceMode? =
            entries.firstOrNull { it.name == name }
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
    val localMusicEnabled: Boolean = true,
    val spotifyEnabled: Boolean = false,
    val gaplessPlaybackEnabled: Boolean = true,
    val spotifyAudioQuality: SpotifyAudioQuality = SpotifyAudioQuality.AUTOMATIC,
    val localTreeUris: Set<String> = emptySet(),
    val hasCompletedOnboarding: Boolean = false,
    val lastSyncTimestampMs: Long = 0L
)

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
        val LOCAL_MUSIC_ENABLED = booleanPreferencesKey("local_music_enabled")
        val SPOTIFY_ENABLED = booleanPreferencesKey("spotify_enabled")
        val GAPLESS_PLAYBACK_ENABLED = booleanPreferencesKey("gapless_playback_enabled")
        val SPOTIFY_AUDIO_QUALITY = stringPreferencesKey("spotify_audio_quality")
        val LOCAL_TREE_URIS = stringSetPreferencesKey("local_tree_uris")
        val ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")
        val LAST_SYNC_MS = longPreferencesKey("last_sync_ms")
        val LAST_TRACK_ID = stringPreferencesKey("last_track_id")
        val LAST_QUEUE_IDS = stringPreferencesKey("last_queue_ids")
        val LAST_POSITION_MS = longPreferencesKey("last_position_ms")
        val LAST_SHUFFLE = booleanPreferencesKey("last_shuffle")
        val LAST_REPEAT_MODE = stringPreferencesKey("last_repeat_mode")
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
            localMusicEnabled = prefs[Keys.LOCAL_MUSIC_ENABLED] ?: true,
            spotifyEnabled = prefs[Keys.SPOTIFY_ENABLED] ?: false,
            gaplessPlaybackEnabled = prefs[Keys.GAPLESS_PLAYBACK_ENABLED] ?: true,
            spotifyAudioQuality = spotifyQuality,
            localTreeUris = prefs[Keys.LOCAL_TREE_URIS] ?: emptySet(),
            hasCompletedOnboarding = prefs[Keys.ONBOARDING_DONE] ?: false,
            lastSyncTimestampMs = prefs[Keys.LAST_SYNC_MS] ?: 0L
        )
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

    suspend fun setLocalMusicEnabled(enabled: Boolean) {
        context.cadenceDataStore.edit { prefs ->
            prefs[Keys.LOCAL_MUSIC_ENABLED] = enabled
        }
    }

    suspend fun setSpotifyEnabled(enabled: Boolean) {
        context.cadenceDataStore.edit { prefs ->
            prefs[Keys.SPOTIFY_ENABLED] = enabled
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
    }
}

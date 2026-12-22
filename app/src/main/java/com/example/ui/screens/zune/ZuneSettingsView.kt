package com.example.ui.screens.zune

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.local.AlbumSortOrder
import com.example.data.local.AppInterfaceMode
import com.example.data.local.DefaultLibraryTab
import com.example.data.local.PlexAudioQuality
import com.example.data.local.PlexStreamCacheLimit
import com.example.data.local.SettingsCategory
import com.example.data.local.SpotifyAudioQuality
import com.example.data.local.ZuneAccentColor
import com.example.data.repository.RepeatMode
import com.example.data.repository.ScanMode
import com.example.data.repository.SyncStatus
import com.example.playback.PlaybackUiState
import com.example.plex.PlexUiState
import com.example.subsonic.SubsonicAudioQuality
import com.example.subsonic.SubsonicUiState
import com.example.ui.CadenceLibraryState
import com.example.ytmusic.YtMusicUiState
import com.example.ui.components.ZunePlexDownloadProgressStrip
import com.example.ui.components.formatByteSize
import com.example.ui.components.formatDuration
import com.example.ui.theme.OpenSansFamily
import com.example.ui.theme.SplineSansMonoFamily

/**
 * Categorized Zune HD Settings view with dedicated pages for Appearance, Playback,
 * Local Music, Plex (including Streaming Cache, Queue Preload, and Offline Media Manager),
 * Subsonic, Spotify, and YouTube Music.
 */
@Composable
internal fun ZuneSettingsView(
    libraryState: CadenceLibraryState,
    playbackState: PlaybackUiState,
    plexState: PlexUiState = PlexUiState(),
    subsonicState: SubsonicUiState = SubsonicUiState(),
    ytMusicState: YtMusicUiState = YtMusicUiState(),
    accentColor: Color,
    selectedAccent: ZuneAccentColor,
    onBack: () -> Unit,
    onSelectInterfaceMode: (AppInterfaceMode) -> Unit,
    onSelectAccentColor: (ZuneAccentColor) -> Unit,
    spotifyConnected: Boolean = false,
    onToggleLocalMusic: (Boolean) -> Unit = {},
    onToggleSpotify: (Boolean) -> Unit = {},
    onToggleYtMusic: (Boolean) -> Unit = {},
    onOpenYtMusicSetup: () -> Unit = {},
    onDisconnectYtMusic: () -> Unit = {},
    onTogglePlex: (Boolean) -> Unit = {},
    onToggleSubsonic: (Boolean) -> Unit = {},
    onToggleGaplessPlayback: (Boolean) -> Unit = {},
    onSelectSpotifyAudioQuality: (SpotifyAudioQuality) -> Unit = {},
    onSelectPlexAudioQuality: (PlexAudioQuality) -> Unit = {},
    onSelectSubsonicAudioQuality: (SubsonicAudioQuality) -> Unit = {},
    onSelectPlexStreamCacheLimit: (PlexStreamCacheLimit) -> Unit = {},
    onSelectPlexPreloadCount: (Int) -> Unit = {},
    onClearPlexStreamCache: () -> Unit = {},
    onTogglePlexSaveOfflineLocally: (Boolean) -> Unit = {},
    onPickPlexOfflineFolder: () -> Unit = {},
    onResetPlexOfflineFolder: () -> Unit = {},
    onRemoveOfflinePlexTrack: (String) -> Unit = {},
    onRemoveOfflinePlexAlbum: (String, List<String>) -> Unit = { _, _ -> },
    onClearAllPlexOfflineDownloads: () -> Unit = {},
    onOpenBatchDownloadAlbums: () -> Unit = {},
    onOpenSpotifySetupGuide: () -> Unit = {},
    onOpenPlexLogin: () -> Unit = {},
    onRescanPlexLibrary: () -> Unit = {},
    onOpenSubsonicLogin: () -> Unit = {},
    onRescanSubsonicLibrary: () -> Unit = {},
    onDisconnectSubsonic: () -> Unit = {},
    onSelectAlbumSortOrder: (AlbumSortOrder) -> Unit = {},
    onSelectDefaultLibraryTab: (DefaultLibraryTab) -> Unit = {},
    onSelectScanMode: (ScanMode) -> Unit,
    onRescanLocalLibrary: () -> Unit,
    onPickLocalFolder: () -> Unit,
    onRequestLocalAudioPermission: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    modifier: Modifier = Modifier
) {
    val indexScrollState = rememberScrollState()
    val settings = libraryState.settings
    var selectedCategoryName by rememberSaveable { mutableStateOf<String?>(null) }
    val selectedCategory = selectedCategoryName?.let { name ->
        SettingsCategory.entries.firstOrNull { it.name == name }
    }

    BackHandler(enabled = selectedCategory != null) {
        selectedCategoryName = null
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ZuneColors.Background),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 620.dp)
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            // Minimal Zune Back Bar (no brand text beside Back)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 6.dp, end = 16.dp, top = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = {
                        if (selectedCategory != null) {
                            selectedCategoryName = null
                        } else {
                            onBack()
                        }
                    },
                    modifier = Modifier.testTag("zune_settings_back")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.cd_back),
                        tint = ZuneColors.TextPrimary,
                        modifier = Modifier.size(22.dp)
                    )
                }
                if (selectedCategory != null) {
                    ZuneSectionEyebrow(text = "SETTINGS")
                }
            }

            if (selectedCategory == null) {
                // Category Index
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(indexScrollState)
                        .padding(horizontal = 20.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "settings",
                        fontFamily = OpenSansFamily,
                        fontSize = 48.sp,
                        fontWeight = FontWeight.Light,
                        letterSpacing = (-1.2).sp,
                        color = ZuneColors.TextPrimary,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )

                    ZuneCategoryRow(
                        title = "appearance",
                        subtitle = "${settings.interfaceMode.displayName.lowercase()} • ${selectedAccent.displayName.lowercase()} • ${settings.albumSortOrder.displayName.lowercase()}",
                        accentColor = accentColor,
                        onClick = { selectedCategoryName = SettingsCategory.APPEARANCE.name },
                        testTag = "zune_settings_cat_appearance"
                    )

                    ZuneCategoryRow(
                        title = "playback",
                        subtitle = "${if (settings.gaplessPlaybackEnabled) "gapless on" else "gapless off"} • cache ${settings.plexStreamCacheLimit.displayName.lowercase()} • preload ${if (settings.plexPreloadNextCount == 0) "off" else settings.plexPreloadNextCount}",
                        accentColor = accentColor,
                        onClick = { selectedCategoryName = SettingsCategory.PLAYBACK.name },
                        testTag = "zune_settings_cat_playback"
                    )

                    ZuneCategoryRow(
                        title = "local music",
                        subtitle = if (settings.localMusicEnabled) {
                            "${libraryState.tracks.count { !it.isSpotifyTrack && !it.isPlexTrack && !it.isSubsonicTrack }} local songs • ${if (settings.scanMode == ScanMode.FULL_SCAN) "all audio" else "selected folders"}"
                        } else {
                            "disabled"
                        },
                        accentColor = accentColor,
                        onClick = { selectedCategoryName = SettingsCategory.LOCAL_MUSIC.name },
                        testTag = "zune_settings_cat_local"
                    )

                    ZuneCategoryRow(
                        title = "plex",
                        subtitle = if (plexState.session.isConnected) {
                            buildString {
                                append(plexState.session.serverName.lowercase().ifBlank { "connected" })
                                append(" • ${settings.plexAudioQuality.displayName.lowercase()}")
                                if (plexState.offlineItems.isNotEmpty()) {
                                    append(" • ${plexState.offlineItems.size} offline")
                                }
                            }
                        } else {
                            "server login, cache, preload & offline manager"
                        },
                        accentColor = accentColor,
                        onClick = { selectedCategoryName = SettingsCategory.PLEX.name },
                        testTag = "zune_settings_cat_plex"
                    )

                    ZuneCategoryRow(
                        title = "subsonic",
                        subtitle = if (subsonicState.session.isConnected) {
                            "${subsonicState.session.displayServerName.lowercase()} • ${subsonicState.trackCount} songs • ${settings.subsonicAudioQuality.displayName.lowercase()}"
                        } else {
                            "navidrome, subsonic, airsonic & gonic servers"
                        },
                        accentColor = accentColor,
                        onClick = { selectedCategoryName = SettingsCategory.SUBSONIC.name },
                        testTag = "zune_settings_cat_subsonic"
                    )

                    ZuneCategoryRow(
                        title = "spotify",
                        subtitle = if (spotifyConnected) {
                            "connected • ${settings.spotifyAudioQuality.displayName.lowercase()}"
                        } else {
                            "account setup & streaming quality"
                        },
                        accentColor = accentColor,
                        onClick = { selectedCategoryName = SettingsCategory.SPOTIFY.name },
                        testTag = "zune_settings_cat_spotify"
                    )

                    ZuneCategoryRow(
                        title = "youtube music",
                        subtitle = when {
                            settings.ytMusicEnabled && ytMusicState.session.isAuthenticated -> "enabled • signed in"
                            settings.ytMusicEnabled -> "enabled • browse mode"
                            else -> "innertube setup & cookies"
                        },
                        accentColor = accentColor,
                        onClick = { selectedCategoryName = SettingsCategory.YTMUSIC.name },
                        testTag = "zune_settings_cat_ytmusic"
                    )

                    Spacer(Modifier.height(32.dp))
                }
            } else {
                val pageScrollState = rememberScrollState()
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(pageScrollState)
                        .padding(horizontal = 20.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    Text(
                        text = selectedCategory.title.lowercase(),
                        fontFamily = OpenSansFamily,
                        fontSize = 44.sp,
                        fontWeight = FontWeight.Light,
                        letterSpacing = (-1.2).sp,
                        color = ZuneColors.TextPrimary
                    )

                    when (selectedCategory) {
                        SettingsCategory.APPEARANCE -> {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                ZuneSectionEyebrow(text = "INTERFACE", color = accentColor)
                                AppInterfaceMode.entries.forEach { mode ->
                                    val isSelected = settings.interfaceMode == mode
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 56.dp)
                                            .background(if (isSelected) ZuneColors.SurfaceElevated else ZuneColors.Surface)
                                            .clickable { onSelectInterfaceMode(mode) }
                                            .testTag("zune_interface_option_${mode.name.lowercase()}"),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .width(4.dp)
                                                .height(56.dp)
                                                .background(if (isSelected) accentColor else Color.Transparent)
                                        )
                                        Column(
                                            modifier = Modifier
                                                .weight(1f)
                                                .padding(horizontal = 14.dp, vertical = 10.dp)
                                        ) {
                                            Text(
                                                text = mode.displayName.lowercase(),
                                                fontFamily = OpenSansFamily,
                                                fontSize = 21.sp,
                                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Light,
                                                color = if (isSelected) ZuneColors.TextPrimary else ZuneColors.TextSecondary
                                            )
                                            Text(
                                                text = mode.subtitle,
                                                fontFamily = OpenSansFamily,
                                                fontSize = 12.sp,
                                                color = ZuneColors.TextMuted
                                            )
                                        }
                                        if (isSelected) {
                                            Icon(
                                                imageVector = Icons.Filled.Check,
                                                contentDescription = null,
                                                tint = accentColor,
                                                modifier = Modifier
                                                    .padding(end = 14.dp)
                                                    .size(20.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                ZuneSectionEyebrow(text = "ACCENT COLOR", color = accentColor)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    ZuneAccentColor.entries.forEach { option ->
                                        val swatch = Color(option.hex)
                                        val isSelected = option == selectedAccent
                                        Box(
                                            modifier = Modifier
                                                .size(48.dp)
                                                .background(swatch)
                                                .then(
                                                    if (isSelected) Modifier.border(2.5.dp, Color.White) else Modifier
                                                )
                                                .clickable { onSelectAccentColor(option) }
                                                .testTag("zune_accent_${option.name.lowercase()}"),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            if (isSelected) {
                                                Icon(
                                                    imageVector = Icons.Filled.Check,
                                                    contentDescription = option.displayName,
                                                    tint = Color.White,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                ZuneSectionEyebrow(text = "LIBRARY ORDER", color = accentColor)
                                ZuneSettingRow(
                                    title = "sort albums",
                                    value = settings.albumSortOrder.displayName.lowercase(),
                                    accentColor = accentColor,
                                    onClick = { onSelectAlbumSortOrder(settings.albumSortOrder.toggle()) },
                                    testTag = "zune_settings_album_sort"
                                )
                            }

                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                ZuneSectionEyebrow(text = "DEFAULT TAB", color = accentColor)
                                DefaultLibraryTab.entries.forEach { tab ->
                                    val isSelected = settings.defaultLibraryTab == tab
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 50.dp)
                                            .background(if (isSelected) ZuneColors.SurfaceElevated else ZuneColors.Surface)
                                            .clickable { onSelectDefaultLibraryTab(tab) }
                                            .testTag("zune_default_tab_${tab.name.lowercase()}"),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .width(4.dp)
                                                .height(50.dp)
                                                .background(if (isSelected) accentColor else Color.Transparent)
                                        )
                                        Text(
                                            text = tab.displayName.lowercase(),
                                            fontFamily = OpenSansFamily,
                                            fontSize = 19.sp,
                                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Light,
                                            color = if (isSelected) ZuneColors.TextPrimary else ZuneColors.TextSecondary,
                                            modifier = Modifier
                                                .weight(1f)
                                                .padding(horizontal = 14.dp, vertical = 10.dp)
                                        )
                                        if (isSelected) {
                                            Icon(
                                                imageVector = Icons.Filled.Check,
                                                contentDescription = null,
                                                tint = accentColor,
                                                modifier = Modifier
                                                    .padding(end = 14.dp)
                                                    .size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        SettingsCategory.PLAYBACK -> {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                ZuneSettingRow(
                                    title = "gapless playback",
                                    value = if (settings.gaplessPlaybackEnabled) "on" else "off",
                                    accentColor = accentColor,
                                    onClick = { onToggleGaplessPlayback(!settings.gaplessPlaybackEnabled) },
                                    testTag = "zune_settings_gapless"
                                )
                                ZuneSettingRow(
                                    title = "shuffle",
                                    value = if (playbackState.shuffleEnabled) "on" else "off",
                                    accentColor = accentColor,
                                    onClick = onToggleShuffle,
                                    testTag = "zune_settings_shuffle"
                                )
                                ZuneSettingRow(
                                    title = "repeat",
                                    value = when (playbackState.repeatMode) {
                                        RepeatMode.OFF -> "off"
                                        RepeatMode.ALL -> "all"
                                        RepeatMode.ONE -> "one"
                                    },
                                    accentColor = accentColor,
                                    onClick = onCycleRepeat,
                                    testTag = "zune_settings_repeat"
                                )
                                ZuneSettingRow(
                                    title = "preload next songs",
                                    value = if (settings.plexPreloadNextCount == 0) "off" else "${settings.plexPreloadNextCount} song${if (settings.plexPreloadNextCount == 1) "" else "s"}",
                                    accentColor = accentColor,
                                    onClick = { onSelectPlexPreloadCount((settings.plexPreloadNextCount + 1) % 4) },
                                    testTag = "zune_settings_preload"
                                )
                                ZuneSettingRow(
                                    title = "plex stream cache",
                                    value = settings.plexStreamCacheLimit.displayName.lowercase(),
                                    accentColor = accentColor,
                                    onClick = { onSelectPlexStreamCacheLimit(settings.plexStreamCacheLimit.next()) },
                                    testTag = "zune_settings_cache_limit"
                                )
                                if (plexState.streamCacheBytes > 0L || plexState.streamCacheFileCount > 0) {
                                    ZuneSettingRow(
                                        title = "clear stream cache",
                                        value = formatByteSize(plexState.streamCacheBytes).lowercase(),
                                        accentColor = accentColor,
                                        onClick = onClearPlexStreamCache,
                                        testTag = "zune_settings_clear_cache"
                                    )
                                }
                            }
                        }

                        SettingsCategory.LOCAL_MUSIC -> {
                            val syncStatus = libraryState.syncStatus
                            val statusSummary = when (syncStatus) {
                                is SyncStatus.Syncing -> syncStatus.label
                                is SyncStatus.Error -> syncStatus.message
                                SyncStatus.Idle -> "${libraryState.tracks.size} songs • ${libraryState.albums.size} albums • ${libraryState.artists.size} artists"
                            }
                            Text(
                                text = statusSummary,
                                fontFamily = OpenSansFamily,
                                fontSize = 13.sp,
                                color = ZuneColors.TextSecondary
                            )

                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                ZuneSettingRow(
                                    title = "local music",
                                    value = if (settings.localMusicEnabled) "on" else "off",
                                    accentColor = accentColor,
                                    onClick = { onToggleLocalMusic(!settings.localMusicEnabled) },
                                    testTag = "zune_settings_local_music"
                                )
                                ZuneSettingRow(
                                    title = "rescan local music",
                                    value = if (syncStatus is SyncStatus.Syncing) "scanning…" else "now",
                                    accentColor = accentColor,
                                    onClick = onRescanLocalLibrary,
                                    testTag = "zune_settings_rescan"
                                )
                                ZuneSettingRow(
                                    title = "add local folder",
                                    value = "${settings.localTreeUris.size} added",
                                    accentColor = accentColor,
                                    onClick = onPickLocalFolder,
                                    testTag = "zune_settings_add_folder"
                                )
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !libraryState.hasLocalAudioPermission) {
                                    ZuneSettingRow(
                                        title = "allow audio access",
                                        value = "grant",
                                        accentColor = accentColor,
                                        onClick = onRequestLocalAudioPermission,
                                        testTag = "zune_settings_allow_audio"
                                    )
                                }
                                ZuneSettingRow(
                                    title = "scan scope",
                                    value = if (settings.scanMode == ScanMode.FULL_SCAN) "all audio" else "selected folders",
                                    accentColor = accentColor,
                                    onClick = {
                                        val next = if (settings.scanMode == ScanMode.FULL_SCAN) {
                                            ScanMode.SELECTED_FOLDERS
                                        } else {
                                            ScanMode.FULL_SCAN
                                        }
                                        onSelectScanMode(next)
                                    },
                                    testTag = "zune_settings_scan_mode"
                                )
                            }
                        }

                        SettingsCategory.PLEX -> {
                            ZunePlexDownloadProgressStrip(
                                plexState = plexState,
                                accentColor = accentColor
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                ZuneSectionEyebrow(text = "SERVER & STREAMING", color = accentColor)
                                ZuneSettingRow(
                                    title = "plex server",
                                    value = if (settings.plexEnabled) "on" else "off",
                                    accentColor = accentColor,
                                    onClick = { onTogglePlex(!settings.plexEnabled) },
                                    testTag = "zune_settings_plex"
                                )
                                ZuneSettingRow(
                                    title = "plex server login",
                                    value = if (plexState.session.isConnected) {
                                        val srv = plexState.session.serverName.lowercase().ifBlank { "connected" }
                                        if (plexState.isServerReachable && !libraryState.isOffline) srv else "$srv (unreachable)"
                                    } else {
                                        "sign in"
                                    },
                                    accentColor = accentColor,
                                    onClick = onOpenPlexLogin,
                                    testTag = "zune_settings_plex_login"
                                )
                                if (plexState.session.isConnected) {
                                    ZuneSettingRow(
                                        title = "rescan plex library",
                                        value = if (plexState.isSyncingLibrary) "scanning…" else "now",
                                        accentColor = accentColor,
                                        onClick = { if (!plexState.isSyncingLibrary) onRescanPlexLibrary() },
                                        testTag = "zune_settings_plex_rescan"
                                    )
                                }
                                ZuneSettingRow(
                                    title = "stream quality",
                                    value = settings.plexAudioQuality.displayName.lowercase(),
                                    accentColor = accentColor,
                                    onClick = { onSelectPlexAudioQuality(settings.plexAudioQuality.next()) },
                                    testTag = "zune_settings_plex_quality"
                                )
                                ZuneSettingRow(
                                    title = "stream cache limit",
                                    value = settings.plexStreamCacheLimit.displayName.lowercase(),
                                    accentColor = accentColor,
                                    onClick = { onSelectPlexStreamCacheLimit(settings.plexStreamCacheLimit.next()) },
                                    testTag = "zune_settings_plex_cache_limit"
                                )
                                ZuneSettingRow(
                                    title = "preload next songs",
                                    value = if (settings.plexPreloadNextCount == 0) "off" else "${settings.plexPreloadNextCount} song${if (settings.plexPreloadNextCount == 1) "" else "s"}",
                                    accentColor = accentColor,
                                    onClick = { onSelectPlexPreloadCount((settings.plexPreloadNextCount + 1) % 4) },
                                    testTag = "zune_settings_plex_preload"
                                )
                                if (plexState.streamCacheBytes > 0L || plexState.streamCacheFileCount > 0) {
                                    ZuneSettingRow(
                                        title = "clear stream cache",
                                        value = "${formatByteSize(plexState.streamCacheBytes).lowercase()} (${plexState.streamCacheFileCount})",
                                        accentColor = accentColor,
                                        onClick = onClearPlexStreamCache,
                                        testTag = "zune_settings_plex_clear_cache"
                                    )
                                }
                            }

                            // Offline Media Manager
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    ZuneSectionEyebrow(
                                        text = "OFFLINE MEDIA (${plexState.offlineAlbums.size} ALBUMS • ${plexState.offlineItems.size} SONGS • ${formatByteSize(plexState.downloadedBytes)})",
                                        color = accentColor
                                    )
                                    if (plexState.offlineItems.isNotEmpty()) {
                                        Text(
                                            text = "delete all",
                                            fontFamily = OpenSansFamily,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = accentColor,
                                            modifier = Modifier
                                                .clickable(onClick = onClearAllPlexOfflineDownloads)
                                                .padding(vertical = 8.dp, horizontal = 4.dp)
                                                .testTag("zune_plex_delete_all_offline")
                                        )
                                    }
                                }

                                if (plexState.session.isConnected) {
                                    val plexAlbumCount = libraryState.albums.count { album ->
                                        album.tracks.any { it.isPlexTrack }
                                    }
                                    ZuneSettingRow(
                                        title = "batch download albums",
                                        value = if (plexAlbumCount > 0) "$plexAlbumCount albums" else "select…",
                                        accentColor = accentColor,
                                        onClick = onOpenBatchDownloadAlbums,
                                        testTag = "zune_settings_plex_batch_download_albums"
                                    )
                                }

                                val activeFolderLabel = com.example.plex.PlexDownloadManager.describeFolderUri(settings.plexOfflineFolderUri)
                                ZuneSettingRow(
                                    title = "save offline files locally",
                                    value = if (settings.plexSaveOfflineLocally) "files on phone" else "saved in app",
                                    accentColor = accentColor,
                                    onClick = { onTogglePlexSaveOfflineLocally(!settings.plexSaveOfflineLocally) },
                                    testTag = "zune_settings_plex_save_offline_locally"
                                )
                                ZuneSettingRow(
                                    title = "download folder",
                                    value = if (settings.plexOfflineFolderUri.isNullOrBlank()) "choose…" else activeFolderLabel,
                                    accentColor = accentColor,
                                    onClick = onPickPlexOfflineFolder,
                                    testTag = "zune_settings_plex_pick_download_folder"
                                )
                                if (!settings.plexOfflineFolderUri.isNullOrBlank()) {
                                    ZuneSettingRow(
                                        title = "reset download folder",
                                        value = "default",
                                        accentColor = accentColor,
                                        onClick = onResetPlexOfflineFolder,
                                        testTag = "zune_settings_plex_reset_download_folder"
                                    )
                                }
                                Text(
                                    text = if (settings.plexSaveOfflineLocally) {
                                        "saving to $activeFolderLabel so other apps can access them."
                                    } else {
                                        "saved in app only. turn on or choose a folder to save files on your phone."
                                    },
                                    fontFamily = OpenSansFamily,
                                    fontSize = 12.sp,
                                    color = ZuneColors.TextMuted
                                )

                                if (plexState.offlineItems.isEmpty()) {
                                    Text(
                                        text = "no offline plex songs yet. long-press any plex song or album to download.",
                                        fontFamily = OpenSansFamily,
                                        fontSize = 13.sp,
                                        color = ZuneColors.TextMuted
                                    )
                                } else {
                                    if (plexState.offlineAlbums.isNotEmpty()) {
                                        ZuneSectionEyebrow(
                                            text = "DOWNLOADED ALBUMS (${plexState.offlineAlbums.size})",
                                            color = accentColor
                                        )
                                        plexState.offlineAlbums.forEach { album ->
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .background(ZuneColors.Surface)
                                                    .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp)
                                                    .testTag("zune_offline_album_${album.albumKey}"),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = album.albumName,
                                                        fontFamily = OpenSansFamily,
                                                        fontSize = 16.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = ZuneColors.TextPrimary,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        text = "${album.artistName.lowercase()} • ${album.trackCount} song${if (album.trackCount == 1) "" else "s"}",
                                                        fontFamily = OpenSansFamily,
                                                        fontSize = 12.sp,
                                                        color = ZuneColors.TextSecondary,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        text = "${album.storageBadge.lowercase()} • ${formatByteSize(album.totalBytes)} • ${album.formatSummary}",
                                                        fontFamily = SplineSansMonoFamily,
                                                        fontSize = 10.sp,
                                                        color = accentColor,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                                IconButton(
                                                    onClick = {
                                                        onRemoveOfflinePlexAlbum(
                                                            album.albumName,
                                                            album.tracks.map { it.fileId }
                                                        )
                                                    },
                                                    modifier = Modifier.testTag("zune_delete_offline_album_${album.albumKey}")
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Outlined.DeleteOutline,
                                                        contentDescription = "Delete downloaded album ${album.albumName}",
                                                        tint = ZuneColors.TextSecondary,
                                                        modifier = Modifier.size(20.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    ZuneSectionEyebrow(
                                        text = "DOWNLOADED SONGS (${plexState.offlineItems.size})",
                                        color = accentColor
                                    )
                                    plexState.offlineItems.forEach { item ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .background(ZuneColors.Surface)
                                                .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp)
                                                .testTag("zune_offline_item_${item.fileId}"),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = item.title,
                                                    fontFamily = OpenSansFamily,
                                                    fontSize = 16.sp,
                                                    fontWeight = FontWeight.Normal,
                                                    color = ZuneColors.TextPrimary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = "${item.artist.lowercase()} • ${item.album.lowercase()}",
                                                    fontFamily = OpenSansFamily,
                                                    fontSize = 12.sp,
                                                    color = ZuneColors.TextSecondary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                val meta = buildString {
                                                    append(item.storageBadge.lowercase())
                                                    append(" • ")
                                                    append(formatByteSize(item.fileSizeBytes))
                                                    append(" • ")
                                                    append(item.formatLabel)
                                                    if (item.durationMs > 0L) append(" • ${formatDuration(item.durationMs)}")
                                                }
                                                Text(
                                                    text = meta,
                                                    fontFamily = SplineSansMonoFamily,
                                                    fontSize = 10.sp,
                                                    color = accentColor,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            IconButton(
                                                onClick = { onRemoveOfflinePlexTrack(item.fileId) },
                                                modifier = Modifier.testTag("zune_delete_offline_${item.fileId}")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Outlined.DeleteOutline,
                                                    contentDescription = "Delete offline song",
                                                    tint = ZuneColors.TextSecondary,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        SettingsCategory.SUBSONIC -> {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                ZuneSectionEyebrow(text = "SUBSONIC / NAVIDROME", color = accentColor)
                                ZuneSettingRow(
                                    title = "subsonic server",
                                    value = if (settings.subsonicEnabled) "on" else "off",
                                    accentColor = accentColor,
                                    onClick = { onToggleSubsonic(!settings.subsonicEnabled) },
                                    testTag = "zune_settings_subsonic"
                                )
                                ZuneSettingRow(
                                    title = "server login",
                                    value = if (subsonicState.session.isConnected) {
                                        subsonicState.session.displayServerName.lowercase()
                                    } else {
                                        "connect"
                                    },
                                    accentColor = accentColor,
                                    onClick = onOpenSubsonicLogin,
                                    testTag = "zune_settings_subsonic_login"
                                )
                                ZuneSettingRow(
                                    title = "stream quality",
                                    value = settings.subsonicAudioQuality.displayName.lowercase(),
                                    accentColor = accentColor,
                                    onClick = { onSelectSubsonicAudioQuality(settings.subsonicAudioQuality.next()) },
                                    testTag = "zune_settings_subsonic_quality"
                                )
                                if (subsonicState.session.isConnected) {
                                    ZuneSettingRow(
                                        title = "rescan library",
                                        value = if (subsonicState.isSyncingLibrary) "scanning…" else "${subsonicState.trackCount} songs",
                                        accentColor = accentColor,
                                        onClick = { if (!subsonicState.isSyncingLibrary) onRescanSubsonicLibrary() },
                                        testTag = "zune_settings_subsonic_rescan"
                                    )
                                    ZuneSettingRow(
                                        title = "disconnect server",
                                        value = "sign out",
                                        accentColor = accentColor,
                                        onClick = onDisconnectSubsonic,
                                        testTag = "zune_settings_subsonic_disconnect"
                                    )
                                }
                            }
                        }

                        SettingsCategory.SPOTIFY -> {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                ZuneSettingRow(
                                    title = "spotify",
                                    value = if (settings.spotifyEnabled) "on" else "off",
                                    accentColor = accentColor,
                                    onClick = { onToggleSpotify(!settings.spotifyEnabled) },
                                    testTag = "zune_settings_spotify"
                                )
                                ZuneSettingRow(
                                    title = "spotify quality",
                                    value = "${settings.spotifyAudioQuality.displayName.lowercase()} (${settings.spotifyAudioQuality.bitrateLabel.lowercase()})",
                                    accentColor = accentColor,
                                    onClick = { onSelectSpotifyAudioQuality(settings.spotifyAudioQuality.next()) },
                                    testTag = "zune_settings_spotify_quality"
                                )
                                Text(
                                    text = "in-app spotify uses web playback sdk (up to 256 kbps aac on premium)",
                                    fontFamily = OpenSansFamily,
                                    fontSize = 11.sp,
                                    color = ZuneColors.TextMuted
                                )
                                ZuneSettingRow(
                                    title = "spotify setup",
                                    value = if (spotifyConnected) "connected" else "connect",
                                    accentColor = accentColor,
                                    onClick = onOpenSpotifySetupGuide,
                                    testTag = "zune_settings_spotify_setup"
                                )
                                Text(
                                    text = "spotify and youtube music cannot be on at the same time",
                                    fontFamily = OpenSansFamily,
                                    fontSize = 11.sp,
                                    color = ZuneColors.TextMuted
                                )
                            }
                        }

                        SettingsCategory.YTMUSIC -> {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                ZuneSettingRow(
                                    title = "youtube music",
                                    value = if (settings.ytMusicEnabled) "on" else "off",
                                    accentColor = accentColor,
                                    onClick = { onToggleYtMusic(!settings.ytMusicEnabled) },
                                    testTag = "zune_settings_ytmusic"
                                )
                                Text(
                                    text = "innertube browse & streaming — cannot be on at the same time as spotify",
                                    fontFamily = OpenSansFamily,
                                    fontSize = 11.sp,
                                    color = ZuneColors.TextMuted
                                )
                                ZuneSettingRow(
                                    title = "setup & sign in",
                                    value = if (ytMusicState.session.isAuthenticated) "signed in" else "configure",
                                    accentColor = accentColor,
                                    onClick = onOpenYtMusicSetup,
                                    testTag = "zune_settings_ytmusic_setup"
                                )
                                if (ytMusicState.session.isAuthenticated) {
                                    ZuneSettingRow(
                                        title = "sign out",
                                        value = "clear cookies",
                                        accentColor = accentColor,
                                        onClick = onDisconnectYtMusic,
                                        testTag = "zune_settings_ytmusic_signout"
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(32.dp))
                }
            }
        }
    }
}

@Composable
private fun ZuneCategoryRow(
    title: String,
    subtitle: String,
    accentColor: Color,
    onClick: () -> Unit,
    testTag: String
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp)
            .testTag(testTag),
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = title,
            fontFamily = OpenSansFamily,
            fontSize = 30.sp,
            fontWeight = FontWeight.Light,
            letterSpacing = (-0.8).sp,
            color = ZuneColors.TextPrimary
        )
        Text(
            text = subtitle,
            fontFamily = OpenSansFamily,
            fontSize = 12.sp,
            color = accentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ZuneSettingRow(
    title: String,
    value: String,
    accentColor: Color,
    onClick: () -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp)
            .testTag(testTag),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            fontFamily = OpenSansFamily,
            fontSize = 21.sp,
            fontWeight = FontWeight.Light,
            color = ZuneColors.TextPrimary
        )
        Text(
            text = value,
            fontFamily = OpenSansFamily,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = accentColor
        )
    }
}

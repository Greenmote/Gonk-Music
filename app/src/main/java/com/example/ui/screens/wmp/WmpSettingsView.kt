package com.example.ui.screens.wmp

import android.os.Build
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.AlbumSortOrder
import com.example.data.local.AppInterfaceMode
import com.example.data.local.DefaultLibraryTab
import com.example.data.local.PlexAudioQuality
import com.example.data.local.PlexStreamCacheLimit
import com.example.data.local.SettingsCategory
import com.example.data.local.SpotifyAudioQuality
import com.example.data.local.WmpAeroColor
import com.example.data.repository.RepeatMode
import com.example.data.repository.ScanMode
import com.example.data.repository.SyncStatus
import com.example.playback.PlaybackUiState
import com.example.plex.PlexUiState
import com.example.subsonic.SubsonicAudioQuality
import com.example.subsonic.SubsonicUiState
import com.example.ui.CadenceLibraryState
import com.example.ytmusic.YtMusicUiState
import com.example.ui.components.WmpPlexDownloadProgressStrip
import com.example.ui.theme.OpenSansFamily

/**
 * Categorized Windows 7 Control Panel Settings screen:
 * Top-level Control Panel categories (Appearance, Playback, Local Music, Plex, Subsonic, Spotify, YouTube Music)
 * opening dedicated category pages with full Plex stream cache, queue preloading,
 * and Offline Media Manager controls.
 */
@Composable
internal fun WmpSettingsView(
    libraryState: CadenceLibraryState,
    playbackState: PlaybackUiState,
    selectedAeroColor: WmpAeroColor,
    palette: WmpAeroPalette,
    topChromePadding: Dp,
    bottomChromePadding: Dp,
    onSelectInterfaceMode: (AppInterfaceMode) -> Unit,
    onSelectAeroColor: (WmpAeroColor) -> Unit,
    spotifyConnected: Boolean = false,
    ytMusicState: YtMusicUiState = YtMusicUiState(),
    plexState: PlexUiState = PlexUiState(),
    plexConnected: Boolean = false,
    plexServerName: String = "",
    plexSyncing: Boolean = false,
    subsonicState: SubsonicUiState = SubsonicUiState(),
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
    val context = LocalContext.current
    var selectedCategoryName by rememberSaveable { mutableStateOf<String?>(null) }
    val selectedCategory = selectedCategoryName?.let { name ->
        SettingsCategory.entries.firstOrNull { it.name == name }
    }
    val settings = libraryState.settings

    BackHandler(enabled = selectedCategory != null) {
        selectedCategoryName = null
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    0f to Color(0xFFF3F8FE),
                    0.18f to Color.White,
                    0.90f to Color.White,
                    1f to Color(0xFFF3F8FE)
                )
            )
            .testTag("wmp_settings_root"),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 620.dp)
                .verticalScroll(rememberScrollState())
                .padding(
                    start = 18.dp,
                    end = 18.dp,
                    top = topChromePadding + 14.dp,
                    bottom = bottomChromePadding + 18.dp
                ),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (selectedCategory == null) {
                WmpControlPanelSection(
                    title = "Control Panel",
                    subtitle = "Choose a category to customize Gonk Music"
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SettingsCategory.entries.forEach { category ->
                            val statusText = when (category) {
                                SettingsCategory.APPEARANCE -> "${settings.interfaceMode.displayName} • ${selectedAeroColor.displayName}"
                                SettingsCategory.PLAYBACK -> "Gapless ${if (settings.gaplessPlaybackEnabled) "On" else "Off"} • Preload ${settings.plexPreloadNextCount}"
                                SettingsCategory.LOCAL_MUSIC -> "${if (settings.localMusicEnabled) "On" else "Off"} • ${libraryState.tracks.size} songs"
                                SettingsCategory.PLEX -> if (plexConnected) {
                                    "${plexServerName.ifBlank { "Connected" }} • ${plexState.offlineItems.size} offline"
                                } else {
                                    if (settings.plexEnabled) "Not signed in" else "Off"
                                }
                                SettingsCategory.SUBSONIC -> if (subsonicState.session.isConnected) {
                                    "${subsonicState.session.displayServerName} • ${subsonicState.trackCount} songs"
                                } else {
                                    if (settings.subsonicEnabled) "Not connected" else "Off"
                                }
                                SettingsCategory.SPOTIFY -> if (spotifyConnected) "Connected" else if (settings.spotifyEnabled) "Not connected" else "Off"
                                SettingsCategory.YTMUSIC -> when {
                                    settings.ytMusicEnabled && ytMusicState.session.isAuthenticated -> "Enabled • Signed in"
                                    settings.ytMusicEnabled -> "Enabled • Browse mode"
                                    else -> "Off"
                                }
                            }

                            WmpWin7ExplorerItemSurface(
                                selected = false,
                                onClick = { selectedCategoryName = category.name },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("wmp_settings_cat_${category.name.lowercase()}")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 58.dp)
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Text(
                                            text = category.title,
                                            fontFamily = OpenSansFamily,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = Win7Tokens.ControlPanelHeading
                                        )
                                        Text(
                                            text = category.subtitle,
                                            fontFamily = OpenSansFamily,
                                            fontSize = 12.sp,
                                            color = Win7Tokens.TextSecondary
                                        )
                                        Text(
                                            text = statusText,
                                            fontFamily = OpenSansFamily,
                                            fontSize = 11.sp,
                                            color = Color(0xFF0066CC)
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                        contentDescription = null,
                                        tint = Win7Tokens.TextSecondary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            HorizontalDivider(thickness = 1.dp, color = Win7Tokens.DividerLight)
                        }
                    }
                }
            } else {
                // In-page Control Panel back button to categories
                WmpAeroGlossyButton(
                    label = "All Settings Categories",
                    leadingIcon = Icons.AutoMirrored.Filled.ArrowBack,
                    selected = false,
                    palette = palette,
                    onClick = { selectedCategoryName = null },
                    modifier = Modifier.testTag("wmp_settings_back_to_categories")
                )

                when (selectedCategory) {
                    SettingsCategory.APPEARANCE -> {
                        WmpControlPanelSection(
                            title = "Window Color and Appearance",
                            subtitle = "Current color: ${selectedAeroColor.displayName}"
                        ) {
                            val rows = WmpAeroColor.entries.chunked(4)
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                rows.forEach { rowColors ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        rowColors.forEach { colorOption ->
                                            WmpWin7GlassSwatch(
                                                colorOption = colorOption,
                                                isSelected = colorOption == selectedAeroColor,
                                                onClick = { onSelectAeroColor(colorOption) },
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                        repeat(4 - rowColors.size) {
                                            Spacer(modifier = Modifier.weight(1f))
                                        }
                                    }
                                }
                            }
                        }

                        HorizontalDivider(thickness = 1.dp, color = Win7Tokens.DividerLight)

                        WmpControlPanelSection(
                            title = "Interface",
                            subtitle = "Switch between Android, iPod, Zune, or Windows Media Player"
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                AppInterfaceMode.entries.forEach { mode ->
                                    val isSelected = settings.interfaceMode == mode
                                    WmpWin7ExplorerItemSurface(
                                        selected = isSelected,
                                        onClick = { onSelectInterfaceMode(mode) },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("wmp_interface_option_${mode.name.lowercase()}")
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 52.dp)
                                                .padding(horizontal = 10.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                                        ) {
                                            WmpWin7RadioButton(selected = isSelected)
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = mode.displayName,
                                                    fontFamily = OpenSansFamily,
                                                    fontSize = 14.sp,
                                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                                    color = Win7Tokens.TextBody
                                                )
                                                Text(
                                                    text = mode.subtitle,
                                                    fontFamily = OpenSansFamily,
                                                    fontSize = 12.sp,
                                                    color = Win7Tokens.TextSecondary
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        HorizontalDivider(thickness = 1.dp, color = Win7Tokens.DividerLight)

                        WmpControlPanelSection(
                            title = "Album Sorting",
                            subtitle = "Order albums alphabetically or by artist & release date"
                        ) {
                            WmpAeroGlossyButton(
                                label = "Sort albums: ${settings.albumSortOrder.displayName}",
                                selected = false,
                                palette = palette,
                                onClick = { onSelectAlbumSortOrder(settings.albumSortOrder.toggle()) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("wmp_settings_album_sort")
                            )
                        }

                        HorizontalDivider(thickness = 1.dp, color = Win7Tokens.DividerLight)

                        WmpControlPanelSection(
                            title = "Default Tab",
                            subtitle = "Choose which library tab opens first"
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                DefaultLibraryTab.entries.forEach { tab ->
                                    val isSelected = settings.defaultLibraryTab == tab
                                    WmpWin7ExplorerItemSurface(
                                        selected = isSelected,
                                        onClick = { onSelectDefaultLibraryTab(tab) },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("wmp_default_tab_${tab.name.lowercase()}")
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 48.dp)
                                                .padding(horizontal = 10.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                                        ) {
                                            WmpWin7RadioButton(selected = isSelected)
                                            Text(
                                                text = tab.displayName,
                                                fontFamily = OpenSansFamily,
                                                fontSize = 14.sp,
                                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                                color = Win7Tokens.TextBody
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    SettingsCategory.PLAYBACK -> {
                        WmpControlPanelSection(
                            title = "Playback Options",
                            subtitle = "Gapless playback, shuffle, repeat, and queue preloading"
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                WmpAeroGlossyButton(
                                    label = "Gapless playback: ${if (settings.gaplessPlaybackEnabled) "On" else "Off"}",
                                    selected = settings.gaplessPlaybackEnabled,
                                    palette = palette,
                                    onClick = { onToggleGaplessPlayback(!settings.gaplessPlaybackEnabled) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("wmp_settings_gapless")
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    WmpAeroGlossyButton(
                                        label = "Shuffle: ${if (playbackState.shuffleEnabled) "On" else "Off"}",
                                        selected = playbackState.shuffleEnabled,
                                        palette = palette,
                                        onClick = onToggleShuffle,
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("wmp_settings_shuffle")
                                    )
                                    WmpAeroGlossyButton(
                                        label = "Repeat: ${when (playbackState.repeatMode) {
                                            RepeatMode.OFF -> "Off"
                                            RepeatMode.ALL -> "All"
                                            RepeatMode.ONE -> "One"
                                        }}",
                                        selected = playbackState.repeatMode != RepeatMode.OFF,
                                        palette = palette,
                                        onClick = onCycleRepeat,
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("wmp_settings_repeat")
                                    )
                                }
                            }
                        }

                        HorizontalDivider(thickness = 1.dp, color = Win7Tokens.DividerLight)

                        WmpControlPanelSection(
                            title = "Queue Preloading",
                            subtitle = "Preload upcoming Plex tracks in the queue into cache"
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                (0..3).forEach { count ->
                                    WmpAeroGlossyButton(
                                        label = if (count == 0) "Off" else "$count",
                                        selected = settings.plexPreloadNextCount == count,
                                        palette = palette,
                                        onClick = { onSelectPlexPreloadCount(count) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("wmp_settings_preload_$count")
                                    )
                                }
                            }
                        }
                    }

                    SettingsCategory.LOCAL_MUSIC -> {
                        WmpControlPanelSection(
                            title = "Local Music Library",
                            subtitle = when (val status = libraryState.syncStatus) {
                                is SyncStatus.Syncing -> status.label
                                is SyncStatus.Error -> status.message
                                SyncStatus.Idle -> "${libraryState.tracks.size} songs • ${libraryState.albums.size} albums • ${libraryState.artists.size} artists"
                            }
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                WmpAeroGlossyButton(
                                    label = "Local Music: ${if (settings.localMusicEnabled) "On" else "Off"}",
                                    selected = settings.localMusicEnabled,
                                    palette = palette,
                                    onClick = { onToggleLocalMusic(!settings.localMusicEnabled) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("wmp_settings_local_music")
                                )

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    WmpAeroGlossyButton(
                                        label = "Rescan library",
                                        selected = true,
                                        palette = palette,
                                        onClick = onRescanLocalLibrary,
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("wmp_settings_rescan")
                                    )
                                    WmpAeroGlossyButton(
                                        label = "Add folder",
                                        selected = false,
                                        palette = palette,
                                        onClick = onPickLocalFolder,
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("wmp_settings_add_folder")
                                    )
                                }

                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !libraryState.hasLocalAudioPermission) {
                                    WmpAeroGlossyButton(
                                        label = "Allow device audio access",
                                        selected = true,
                                        palette = palette,
                                        onClick = onRequestLocalAudioPermission,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("wmp_settings_allow_audio")
                                    )
                                }

                                WmpAeroGlossyButton(
                                    label = "Scan scope: ${if (settings.scanMode == ScanMode.FULL_SCAN) "All local audio" else "Selected folders"}",
                                    selected = false,
                                    palette = palette,
                                    onClick = {
                                        val next = if (settings.scanMode == ScanMode.FULL_SCAN) {
                                            ScanMode.SELECTED_FOLDERS
                                        } else {
                                            ScanMode.FULL_SCAN
                                        }
                                        onSelectScanMode(next)
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("wmp_settings_scan_mode")
                                )
                            }
                        }
                    }

                    SettingsCategory.PLEX -> {
                        WmpPlexDownloadProgressStrip(
                            plexState = plexState,
                            modifier = Modifier.clip(RoundedCornerShape(4.dp))
                        )
                        WmpControlPanelSection(
                            title = "Plex Server & Streaming",
                            subtitle = if (plexConnected) {
                                val srvName = plexServerName.ifBlank { "Plex Server" }
                                if (plexState.isServerReachable && !libraryState.isOffline) {
                                    "Connected to $srvName"
                                } else {
                                    "$srvName unreachable • Showing offline downloads only"
                                }
                            } else {
                                "Sign in to stream and download music from your Plex server"
                            }
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    WmpAeroGlossyButton(
                                        label = "Plex: ${if (settings.plexEnabled) "On" else "Off"}",
                                        selected = settings.plexEnabled,
                                        palette = palette,
                                        onClick = { onTogglePlex(!settings.plexEnabled) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("wmp_settings_plex")
                                    )
                                    WmpAeroGlossyButton(
                                        label = "Quality: ${settings.plexAudioQuality.displayName}",
                                        selected = false,
                                        palette = palette,
                                        onClick = { onSelectPlexAudioQuality(settings.plexAudioQuality.next()) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("wmp_settings_plex_quality")
                                    )
                                }

                                WmpAeroGlossyButton(
                                    label = if (plexConnected) {
                                        "Plex Server Login (${plexServerName.ifBlank { "Connected" }})"
                                    } else {
                                        "Plex Server Login"
                                    },
                                    selected = false,
                                    palette = palette,
                                    onClick = onOpenPlexLogin,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("wmp_settings_plex_login")
                                )

                                if (plexConnected) {
                                    WmpAeroGlossyButton(
                                        label = if (plexSyncing) "Rescanning Plex library…" else "Rescan Plex library",
                                        selected = plexSyncing,
                                        palette = palette,
                                        onClick = { if (!plexSyncing) onRescanPlexLibrary() },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("wmp_settings_plex_rescan")
                                    )
                                }
                            }
                        }

                        HorizontalDivider(thickness = 1.dp, color = Win7Tokens.DividerLight)

                        val cacheUsedLabel = Formatter.formatShortFileSize(context, plexState.streamCacheBytes)
                        WmpControlPanelSection(
                            title = "Streaming Cache & Queue Preload",
                            subtitle = "Using $cacheUsedLabel (${plexState.streamCacheFileCount} cached tracks) • Limit: ${settings.plexStreamCacheLimit.displayName}"
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                WmpAeroGlossyButton(
                                    label = "Cache size limit: ${settings.plexStreamCacheLimit.displayName}",
                                    selected = settings.plexStreamCacheLimit != PlexStreamCacheLimit.OFF,
                                    palette = palette,
                                    onClick = { onSelectPlexStreamCacheLimit(settings.plexStreamCacheLimit.next()) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("wmp_settings_plex_cache_limit")
                                )

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    (0..3).forEach { count ->
                                        WmpAeroGlossyButton(
                                            label = if (count == 0) "Preload Off" else "Preload $count",
                                            selected = settings.plexPreloadNextCount == count,
                                            palette = palette,
                                            onClick = { onSelectPlexPreloadCount(count) },
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("wmp_settings_plex_preload_$count")
                                        )
                                    }
                                }

                                WmpAeroGlossyButton(
                                    label = "Clear streaming cache ($cacheUsedLabel)",
                                    selected = false,
                                    palette = palette,
                                    onClick = onClearPlexStreamCache,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("wmp_settings_plex_clear_cache")
                                )
                            }
                        }

                        HorizontalDivider(thickness = 1.dp, color = Win7Tokens.DividerLight)

                        val totalOfflineBytes = plexState.offlineItems.sumOf { it.fileSizeBytes }
                        val totalOfflineLabel = Formatter.formatShortFileSize(context, totalOfflineBytes)
                        WmpControlPanelSection(
                            title = "Offline Media Manager",
                            subtitle = if (plexState.offlineItems.isEmpty()) {
                                "No offline Plex downloads yet. Long-press any Plex song or album in your library to download."
                            } else {
                                "${plexState.offlineAlbums.size} albums • ${plexState.offlineItems.size} songs • $totalOfflineLabel total"
                            }
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                val activeFolderLabel = com.example.plex.PlexDownloadManager.describeFolderUri(settings.plexOfflineFolderUri)
                                WmpAeroGlossyButton(
                                    label = "Save offline files locally: ${if (settings.plexSaveOfflineLocally) "Files on phone ($activeFolderLabel)" else "Saved in app only"}",
                                    selected = settings.plexSaveOfflineLocally,
                                    palette = palette,
                                    onClick = { onTogglePlexSaveOfflineLocally(!settings.plexSaveOfflineLocally) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("wmp_settings_plex_save_offline_locally")
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    WmpAeroGlossyButton(
                                        label = if (settings.plexOfflineFolderUri.isNullOrBlank()) {
                                            "Choose Download Folder…"
                                        } else {
                                            "Change Folder ($activeFolderLabel)"
                                        },
                                        selected = !settings.plexOfflineFolderUri.isNullOrBlank(),
                                        palette = palette,
                                        onClick = onPickPlexOfflineFolder,
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("wmp_settings_plex_pick_download_folder")
                                    )
                                    if (!settings.plexOfflineFolderUri.isNullOrBlank()) {
                                        WmpAeroGlossyButton(
                                            label = "Default",
                                            selected = false,
                                            palette = palette,
                                            onClick = onResetPlexOfflineFolder,
                                            modifier = Modifier.testTag("wmp_settings_plex_reset_download_folder")
                                        )
                                    }
                                }
                                Text(
                                    text = if (settings.plexSaveOfflineLocally) {
                                        "Offline Plex files are saved to $activeFolderLabel on your phone so other apps can access them."
                                    } else {
                                        "Turn on or pick a folder to save offline Plex files on your phone for other apps."
                                    },
                                    fontFamily = OpenSansFamily,
                                    fontSize = 11.sp,
                                    color = Win7Tokens.TextSecondary
                                )

                                if (plexConnected) {
                                    val plexAlbumCount = libraryState.albums.count { album ->
                                        album.tracks.any { it.isPlexTrack }
                                    }
                                    WmpAeroGlossyButton(
                                        label = if (plexAlbumCount > 0) {
                                            "Batch Download Albums ($plexAlbumCount)…"
                                        } else {
                                            "Batch Download Albums…"
                                        },
                                        selected = true,
                                        palette = palette,
                                        onClick = onOpenBatchDownloadAlbums,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("wmp_settings_plex_batch_download_albums")
                                    )
                                }

                                if (plexState.offlineItems.isNotEmpty()) {
                                    WmpAeroGlossyButton(
                                        label = "Delete all offline downloads ($totalOfflineLabel)",
                                        selected = false,
                                        palette = palette,
                                        onClick = onClearAllPlexOfflineDownloads,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("wmp_settings_plex_delete_all_offline")
                                    )

                                    // Downloaded Albums
                                    if (plexState.offlineAlbums.isNotEmpty()) {
                                        Text(
                                            text = "Downloaded Albums (${plexState.offlineAlbums.size})",
                                            fontFamily = OpenSansFamily,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Win7Tokens.TextBody
                                        )
                                        plexState.offlineAlbums.forEach { album ->
                                            val albumSizeStr = Formatter.formatShortFileSize(context, album.totalBytes)
                                            WmpWin7ExplorerItemSurface(
                                                selected = false,
                                                onClick = {},
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .testTag("wmp_offline_album_${album.albumKey}")
                                            ) {
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .heightIn(min = 56.dp)
                                                        .padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(
                                                            text = album.albumName,
                                                            fontFamily = OpenSansFamily,
                                                            fontSize = 13.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            color = Win7Tokens.TextBody,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                        Text(
                                                            text = "${album.artistName} • ${album.trackCount} song${if (album.trackCount == 1) "" else "s"}",
                                                            fontFamily = OpenSansFamily,
                                                            fontSize = 11.sp,
                                                            color = Win7Tokens.TextSecondary,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                        Text(
                                                            text = "${album.storageBadge} • $albumSizeStr • ${album.formatSummary}",
                                                            fontFamily = OpenSansFamily,
                                                            fontSize = 11.sp,
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = if (album.allSharedStorage) Color(0xFF0A6E31) else Color(0xFF0066CC),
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
                                                        modifier = Modifier.testTag("wmp_offline_album_delete_${album.albumKey}")
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Outlined.DeleteOutline,
                                                            contentDescription = "Delete album ${album.albumName}",
                                                            tint = Color(0xFFC02A3A),
                                                            modifier = Modifier.size(20.dp)
                                                        )
                                                    }
                                                }
                                            }
                                            HorizontalDivider(thickness = 1.dp, color = Win7Tokens.DividerLight)
                                        }
                                    }

                                    // Downloaded Songs
                                    Text(
                                        text = "Downloaded Songs (${plexState.offlineItems.size})",
                                        fontFamily = OpenSansFamily,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Win7Tokens.TextBody
                                    )
                                    plexState.offlineItems.forEach { item ->
                                        val sizeStr = Formatter.formatShortFileSize(context, item.fileSizeBytes)
                                        WmpWin7ExplorerItemSurface(
                                            selected = false,
                                            onClick = {},
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("wmp_offline_item_${item.fileId}")
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .heightIn(min = 54.dp)
                                                    .padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = item.title,
                                                        fontFamily = OpenSansFamily,
                                                        fontSize = 13.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = Win7Tokens.TextBody,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        text = "${item.artist} • ${item.album}",
                                                        fontFamily = OpenSansFamily,
                                                        fontSize = 11.sp,
                                                        color = Win7Tokens.TextSecondary,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        text = "${item.storageBadge} • $sizeStr • ${item.formatLabel}",
                                                        fontFamily = OpenSansFamily,
                                                        fontSize = 11.sp,
                                                        color = if (item.isSharedStorage) Color(0xFF0A6E31) else Color(0xFF0066CC),
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                                IconButton(
                                                    onClick = { onRemoveOfflinePlexTrack(item.fileId) },
                                                    modifier = Modifier.testTag("wmp_offline_delete_${item.fileId}")
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Outlined.DeleteOutline,
                                                        contentDescription = "Delete ${item.title}",
                                                        tint = Color(0xFFC02A3A),
                                                        modifier = Modifier.size(20.dp)
                                                    )
                                                }
                                            }
                                        }
                                        HorizontalDivider(thickness = 1.dp, color = Win7Tokens.DividerLight)
                                    }
                                }
                            }
                        }
                    }

                    SettingsCategory.SUBSONIC -> {
                        WmpControlPanelSection(
                            title = "Subsonic / Navidrome Server",
                            subtitle = if (subsonicState.session.isConnected) {
                                "Connected to ${subsonicState.session.displayServerName} • ${subsonicState.trackCount} songs"
                            } else {
                                "Connect Navidrome, Subsonic, Airsonic, or Gonic servers"
                            }
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    WmpAeroGlossyButton(
                                        label = "Subsonic: ${if (settings.subsonicEnabled) "On" else "Off"}",
                                        selected = settings.subsonicEnabled,
                                        palette = palette,
                                        onClick = { onToggleSubsonic(!settings.subsonicEnabled) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("wmp_settings_subsonic")
                                    )
                                    WmpAeroGlossyButton(
                                        label = "Quality: ${settings.subsonicAudioQuality.displayName}",
                                        selected = false,
                                        palette = palette,
                                        onClick = { onSelectSubsonicAudioQuality(settings.subsonicAudioQuality.next()) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("wmp_settings_subsonic_quality")
                                    )
                                }

                                WmpAeroGlossyButton(
                                    label = if (subsonicState.session.isConnected) {
                                        "Manage Subsonic Server (${subsonicState.session.displayServerName})"
                                    } else {
                                        "Connect Subsonic / Navidrome Server"
                                    },
                                    selected = false,
                                    palette = palette,
                                    onClick = onOpenSubsonicLogin,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("wmp_settings_subsonic_login")
                                )

                                if (subsonicState.session.isConnected) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        WmpAeroGlossyButton(
                                            label = if (subsonicState.isSyncingLibrary) "Syncing…" else "Rescan library",
                                            selected = subsonicState.isSyncingLibrary,
                                            palette = palette,
                                            onClick = { if (!subsonicState.isSyncingLibrary) onRescanSubsonicLibrary() },
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("wmp_settings_subsonic_rescan")
                                        )
                                        WmpAeroGlossyButton(
                                            label = "Disconnect",
                                            selected = false,
                                            palette = palette,
                                            onClick = onDisconnectSubsonic,
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("wmp_settings_subsonic_disconnect")
                                        )
                                    }
                                }
                            }
                        }
                    }

                    SettingsCategory.SPOTIFY -> {
                        WmpControlPanelSection(
                            title = "Spotify",
                            subtitle = if (spotifyConnected) "Connected to Spotify" else "Connect your Spotify Premium account"
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                WmpAeroGlossyButton(
                                    label = "Spotify: ${if (settings.spotifyEnabled) "On" else "Off"}",
                                    selected = settings.spotifyEnabled,
                                    palette = palette,
                                    onClick = { onToggleSpotify(!settings.spotifyEnabled) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("wmp_settings_spotify")
                                )

                                WmpAeroGlossyButton(
                                    label = "Spotify quality: ${settings.spotifyAudioQuality.displayName} (${settings.spotifyAudioQuality.bitrateLabel})",
                                    selected = false,
                                    palette = palette,
                                    onClick = { onSelectSpotifyAudioQuality(settings.spotifyAudioQuality.next()) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("wmp_settings_spotify_quality")
                                )

                                Text(
                                    text = "In-app Spotify playback uses the Web Playback SDK (up to 256 kbps AAC on Premium).",
                                    fontFamily = OpenSansFamily,
                                    fontSize = 11.sp,
                                    color = Win7Tokens.TextSecondary
                                )

                                WmpAeroGlossyButton(
                                    label = if (spotifyConnected) "Spotify Setup Guide (Connected)" else "Connect Spotify / Setup Guide",
                                    selected = false,
                                    palette = palette,
                                    onClick = onOpenSpotifySetupGuide,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("wmp_settings_spotify_setup")
                                )

                                Text(
                                    text = "Spotify and YouTube Music cannot be enabled at the same time.",
                                    fontFamily = OpenSansFamily,
                                    fontSize = 11.sp,
                                    color = Win7Tokens.TextSecondary
                                )
                            }
                        }
                    }

                    SettingsCategory.YTMUSIC -> {
                        WmpControlPanelSection(
                            title = "YouTube Music",
                            subtitle = if (ytMusicState.session.isAuthenticated) "Signed in via InnerTube cookies" else "Browse & stream via InnerTube"
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                WmpAeroGlossyButton(
                                    label = "YouTube Music: ${if (settings.ytMusicEnabled) "On" else "Off"}",
                                    selected = settings.ytMusicEnabled,
                                    palette = palette,
                                    onClick = { onToggleYtMusic(!settings.ytMusicEnabled) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("wmp_settings_ytmusic")
                                )

                                Text(
                                    text = "YouTube Music and Spotify cannot be enabled at the same time.",
                                    fontFamily = OpenSansFamily,
                                    fontSize = 11.sp,
                                    color = Win7Tokens.TextSecondary
                                )

                                WmpAeroGlossyButton(
                                    label = if (ytMusicState.session.isAuthenticated) "Setup & Sign In (Signed In)" else "Setup & Sign In",
                                    selected = false,
                                    palette = palette,
                                    onClick = onOpenYtMusicSetup,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("wmp_settings_ytmusic_setup")
                                )

                                if (ytMusicState.session.isAuthenticated) {
                                    WmpAeroGlossyButton(
                                        label = "Sign Out (Clear Cookies)",
                                        selected = false,
                                        palette = palette,
                                        onClick = onDisconnectYtMusic,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("wmp_settings_ytmusic_signout")
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
        }
    }
}

@Composable
private fun WmpControlPanelSection(
    title: String,
    subtitle: String,
    content: @Composable () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = title,
                fontFamily = OpenSansFamily,
                fontSize = 16.sp,
                fontWeight = FontWeight.Normal,
                color = Win7Tokens.ControlPanelHeading
            )
            Text(
                text = subtitle,
                fontFamily = OpenSansFamily,
                fontSize = 12.sp,
                color = Win7Tokens.TextSecondary
            )
        }
        content()
    }
}

@Composable
private fun WmpWin7RadioButton(
    selected: Boolean,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(16.dp)) {
        val radius = size.minDimension / 2f
        val strokePx = 1.dp.toPx()

        drawCircle(
            brush = Brush.radialGradient(
                colors = if (selected) {
                    listOf(Color.White, Color(0xFFE5F4FD), Color(0xFFCDE9FB))
                } else {
                    listOf(Color.White, Color(0xFFF3F3F3), Color(0xFFE2E2E2))
                },
                center = Offset(size.width * 0.42f, size.height * 0.38f),
                radius = radius * 1.15f
            ),
            radius = radius - strokePx * 0.5f
        )

        drawCircle(
            color = if (selected) Win7Tokens.BtnHoverBorder else Color(0xFF8E8F8F),
            radius = radius - strokePx * 0.5f,
            style = Stroke(width = strokePx)
        )

        if (selected) {
            val dotRadius = radius * 0.44f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF9BE8FF),
                        Color(0xFF1F7ED6),
                        Color(0xFF0A3970)
                    ),
                    center = Offset(size.width * 0.42f, size.height * 0.36f),
                    radius = dotRadius * 1.3f
                ),
                radius = dotRadius
            )
        }
    }
}

@Composable
private fun WmpWin7GlassSwatch(
    colorOption: WmpAeroColor,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val isHovered by interactionSource.collectIsHoveredAsState()
    val activeGlow by animateFloatAsState(
        targetValue = when {
            isSelected || isPressed -> 1f
            isHovered -> 0.72f
            else -> 0f
        },
        animationSpec = tween(durationMillis = if (isPressed) 70 else 200),
        label = "swatch_glow"
    )

    val glass = Color(colorOption.glassHex)
    val deep = Color(colorOption.deepHex)
    val glow = Color(colorOption.glowHex)
    val outerShape = RoundedCornerShape(4.dp)
    val tileShape = RoundedCornerShape(3.dp)

    Column(
        modifier = modifier
            .heightIn(min = 68.dp)
            .clip(outerShape)
            .drawBehind {
                if (activeGlow > 0.01f) {
                    val cornerPx = 4.dp.toPx()
                    val strokePx = 1.dp.toPx()
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            0f to Win7Tokens.SelectTop.copy(alpha = activeGlow),
                            1f to Win7Tokens.SelectMidBottom.copy(alpha = activeGlow)
                        ),
                        cornerRadius = CornerRadius(cornerPx)
                    )
                    drawWin7BevelBorder(
                        outerColor = Win7Tokens.SelectBorderFocused.copy(alpha = activeGlow),
                        innerHighlightColor = Color.White.copy(alpha = 0.85f * activeGlow),
                        cornerRadiusPx = cornerPx,
                        strokePx = strokePx
                    )
                }
            }
            .hoverable(interactionSource)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(5.dp)
            .testTag("wmp_aero_color_${colorOption.name.lowercase()}"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1.24f)
                .clip(tileShape)
                .drawBehind {
                    val cornerPx = 3.dp.toPx()
                    val strokePx = 1.dp.toPx()

                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            0f to glow,
                            0.42f to glass,
                            0.85f to deep,
                            1f to deep.copy(alpha = 0.96f)
                        ),
                        cornerRadius = CornerRadius(cornerPx)
                    )

                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            0f to Color.White.copy(alpha = 0.44f),
                            0.46f to Color.White.copy(alpha = 0.14f),
                            0.52f to Color.Transparent,
                            1f to Color.Black.copy(alpha = 0.12f)
                        ),
                        cornerRadius = CornerRadius(cornerPx)
                    )

                    drawWin7BevelBorder(
                        outerColor = Color.Black.copy(alpha = if (isSelected) 0.56f else 0.38f),
                        innerHighlightColor = Color.White.copy(alpha = 0.72f),
                        cornerRadiusPx = cornerPx,
                        strokePx = strokePx
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            if (isSelected) {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = "${colorOption.displayName} selected",
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        Text(
            text = colorOption.displayName,
            fontFamily = OpenSansFamily,
            fontSize = 11.sp,
            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
            color = Win7Tokens.TextBody,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}

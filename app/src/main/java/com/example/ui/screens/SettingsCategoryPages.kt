package com.example.ui.screens

import android.net.Uri
import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.outlined.Album
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.DownloadDone
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.ImageLoader
import com.example.R
import com.example.data.local.AlbumSortOrder
import com.example.data.local.AppInterfaceMode
import com.example.data.local.DefaultLibraryTab
import com.example.data.local.LocalFolderEntity
import com.example.data.local.PlexAudioQuality
import com.example.data.local.PlexStreamCacheLimit
import com.example.data.local.SpotifyAudioQuality
import com.example.data.repository.ScanMode
import com.example.data.repository.SyncStatus
import com.example.plex.PlexOfflineAlbumGroup
import com.example.plex.PlexOfflineTrackItem
import com.example.plex.PlexUiState
import com.example.spotify.SpotifyUiState
import com.example.subsonic.SubsonicAudioQuality
import com.example.subsonic.SubsonicUiState
import com.example.ui.CadenceLibraryState
import com.example.ui.components.CadenceArtwork
import com.example.ui.components.PlexDownloadProgressBanner
import com.example.ui.components.SyncProgressBanner
import com.example.ui.components.formatByteSize
import com.example.ui.components.formatDuration
import com.example.ui.screens.spotify.SpotifyGreen
import com.example.ui.screens.ytmusic.YtMusicRed
import com.example.ui.theme.CadenceMonoStyle
import com.example.ytmusic.YtMusicUiState

@Composable
internal fun AppearanceSettingsPage(
    state: CadenceLibraryState,
    isDarkTheme: Boolean,
    onSelectInterfaceMode: (AppInterfaceMode) -> Unit,
    onSelectAlbumSortOrder: (AlbumSortOrder) -> Unit,
    onSelectDefaultLibraryTab: (DefaultLibraryTab) -> Unit,
    onToggleTheme: () -> Unit,
    onToggleDynamicColor: (Boolean) -> Unit
) {
    val settings = state.settings
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        InterfaceSelectorCard(
            selectedMode = settings.interfaceMode,
            onSelectInterfaceMode = onSelectInterfaceMode
        )

        // Default Startup Tab
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Default Tab",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Choose which tab opens first in Android, Windows, and Zune modes",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                DefaultLibraryTab.entries.forEach { tab ->
                    SettingsRadioOptionRow(
                        title = tab.displayName,
                        subtitle = when (tab) {
                            DefaultLibraryTab.HOME -> "Recently played, random albums, random artists & discovery"
                            DefaultLibraryTab.PLAYLISTS -> "Opens Home if Spotify is off"
                            else -> "Open directly to ${tab.displayName}"
                        },
                        selected = settings.defaultLibraryTab == tab,
                        onClick = { onSelectDefaultLibraryTab(tab) },
                        testTag = "settings_default_tab_${tab.name.lowercase()}"
                    )
                }
            }
        }

        // Album Sorting
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Album Sorting",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Choose how albums are ordered in your library",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                AlbumSortOrder.entries.forEach { order ->
                    SettingsRadioOptionRow(
                        title = order.displayName,
                        subtitle = order.description,
                        selected = settings.albumSortOrder == order,
                        onClick = { onSelectAlbumSortOrder(order) },
                        testTag = "settings_album_sort_${order.name.lowercase()}"
                    )
                }
            }
        }

        // Dark Theme Toggle
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleTheme)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.settings_dark_theme),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(R.string.settings_dark_theme_desc),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = isDarkTheme,
                    onCheckedChange = { onToggleTheme() },
                    modifier = Modifier.testTag("dark_theme_switch")
                )
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onToggleDynamicColor(!settings.dynamicColorEnabled) }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.settings_dynamic_color),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = stringResource(R.string.settings_dynamic_color_desc),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = settings.dynamicColorEnabled,
                        onCheckedChange = onToggleDynamicColor,
                        modifier = Modifier.testTag("dynamic_color_switch")
                    )
                }
            }
        }
    }
}

@Composable
internal fun PlaybackSettingsPage(
    state: CadenceLibraryState,
    plexState: PlexUiState,
    onToggleGaplessPlayback: (Boolean) -> Unit,
    onSelectPlexPreloadCount: (Int) -> Unit,
    onSelectPlexStreamCacheLimit: (PlexStreamCacheLimit) -> Unit,
    onClearPlexStreamCache: () -> Unit
) {
    val settings = state.settings
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        // Gapless Playback
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.settings_gapless_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(R.string.settings_gapless_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = settings.gaplessPlaybackEnabled,
                    onCheckedChange = onToggleGaplessPlayback,
                    modifier = Modifier.testTag("settings_gapless_playback_switch")
                )
            }
        }

        PlexPreloadCard(
            preloadCount = settings.plexPreloadNextCount,
            onSelectPreloadCount = onSelectPlexPreloadCount
        )

        PlexStreamCacheCard(
            selectedLimit = settings.plexStreamCacheLimit,
            usedBytes = plexState.streamCacheBytes,
            cachedFileCount = plexState.streamCacheFileCount,
            onSelectLimit = onSelectPlexStreamCacheLimit,
            onClearCache = onClearPlexStreamCache
        )
    }
}

@Composable
internal fun LocalMusicSettingsPage(
    state: CadenceLibraryState,
    canReadLocal: Boolean,
    onToggleLocalMusic: (Boolean) -> Unit,
    onRequestLocalAudioPermission: () -> Unit,
    onPickLocalFolder: () -> Unit,
    onRemoveLocalTreeUri: (String) -> Unit,
    onSelectScanMode: (ScanMode) -> Unit,
    onToggleFolderSelection: (String, Boolean) -> Unit,
    onRefreshFolders: () -> Unit,
    onStartScan: () -> Unit,
    onDeepHeaderScan: () -> Unit
) {
    val settings = state.settings
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        SyncProgressBanner(syncStatus = state.syncStatus)

        LocalStorageCard(
            state = state,
            canReadLocal = canReadLocal,
            onToggleLocalMusic = onToggleLocalMusic,
            onRequestLocalAudioPermission = onRequestLocalAudioPermission,
            onPickLocalFolder = onPickLocalFolder,
            onRemoveLocalTreeUri = onRemoveLocalTreeUri
        )

        ScanModeSection(
            state = state,
            canReadLocal = canReadLocal,
            onSelectScanMode = onSelectScanMode,
            onToggleFolderSelection = onToggleFolderSelection,
            onRefreshFolders = onRefreshFolders
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                onClick = {
                    if (canReadLocal) {
                        onStartScan()
                    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        onRequestLocalAudioPermission()
                    } else {
                        onPickLocalFolder()
                    }
                },
                enabled = state.syncStatus !is SyncStatus.Syncing,
                shape = CircleShape,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("local_sync_now_button")
            ) {
                Icon(Icons.Outlined.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.local_rescan_now),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            FilledTonalButton(
                onClick = onDeepHeaderScan,
                enabled = state.syncStatus !is SyncStatus.Syncing && state.tracks.isNotEmpty(),
                shape = CircleShape,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("local_deep_tag_scan_button")
            ) {
                Text(
                    text = stringResource(R.string.local_enrich_tags),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
internal fun PlexSettingsPage(
    state: CadenceLibraryState,
    plexState: PlexUiState,
    imageLoader: ImageLoader?,
    onTogglePlex: (Boolean) -> Unit,
    onSelectPlexAudioQuality: (PlexAudioQuality) -> Unit,
    onSelectPlexStreamCacheLimit: (PlexStreamCacheLimit) -> Unit,
    onSelectPlexPreloadCount: (Int) -> Unit,
    onClearPlexStreamCache: () -> Unit,
    onTogglePlexSaveOfflineLocally: (Boolean) -> Unit,
    onPickPlexOfflineFolder: () -> Unit,
    onResetPlexOfflineFolder: () -> Unit,
    onOpenPlexLogin: () -> Unit,
    onRescanPlexLibrary: () -> Unit,
    onDisconnectPlex: () -> Unit,
    onRemoveOfflinePlexTrack: (String) -> Unit,
    onRemoveOfflinePlexAlbum: (String, List<String>) -> Unit,
    onClearAllPlexOfflineDownloads: () -> Unit,
    onOpenBatchDownloadAlbums: () -> Unit = {}
) {
    val settings = state.settings
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        PlexDownloadProgressBanner(plexState = plexState)
        // Connection & Stream Quality Card
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.tertiaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Dns,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.plex_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (plexState.session.isConnected) {
                                buildString {
                                    val srvName = plexState.session.serverName.ifBlank { "Plex Server" }
                                    if (plexState.isServerReachable && !state.isOffline) {
                                        append("Connected to $srvName")
                                    } else {
                                        append("$srvName unreachable • Showing offline downloads only")
                                    }
                                    if (plexState.downloadedTrackIds.isNotEmpty()) {
                                        append(" • ${plexState.downloadedTrackIds.size} offline (${formatByteSize(plexState.downloadedBytes)})")
                                    }
                                }
                            } else {
                                "Stream music from your Plex server & download offline"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (plexState.session.isConnected && (!plexState.isServerReachable || state.isOffline)) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                    Switch(
                        checked = settings.plexEnabled,
                        onCheckedChange = onTogglePlex,
                        modifier = Modifier.testTag("settings_plex_enabled_switch")
                    )
                }

                if (plexState.session.isConnected) {
                    FilledTonalButton(
                        onClick = onRescanPlexLibrary,
                        enabled = !plexState.isSyncingLibrary,
                        shape = CircleShape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("settings_plex_rescan_button")
                    ) {
                        if (plexState.isSyncingLibrary) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = plexState.syncProgressLabel
                                    ?: stringResource(R.string.plex_rescanning_library),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Outlined.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.plex_rescan_library),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FilledTonalButton(
                        onClick = onOpenPlexLogin,
                        shape = CircleShape,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("settings_plex_login_button")
                    ) {
                        Text(
                            text = if (plexState.session.isConnected) {
                                "Manage Plex Server"
                            } else {
                                stringResource(R.string.plex_login_title)
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (plexState.session.isConnected) {
                        TextButton(
                            onClick = onDisconnectPlex,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("settings_plex_disconnect_button")
                        ) {
                            Text(
                                text = stringResource(R.string.spotify_disconnect),
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.plex_quality_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    PlexAudioQuality.entries.forEach { quality ->
                        SettingsRadioOptionRow(
                            title = if (quality == PlexAudioQuality.ORIGINAL) {
                                "${quality.displayName} (${quality.bitrateLabel})"
                            } else {
                                quality.displayName
                            },
                            subtitle = quality.description,
                            selected = settings.plexAudioQuality == quality,
                            onClick = { onSelectPlexAudioQuality(quality) },
                            testTag = "settings_plex_quality_${quality.name.lowercase()}"
                        )
                    }
                    Text(
                        text = stringResource(R.string.plex_quality_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        PlexStreamCacheCard(
            selectedLimit = settings.plexStreamCacheLimit,
            usedBytes = plexState.streamCacheBytes,
            cachedFileCount = plexState.streamCacheFileCount,
            onSelectLimit = onSelectPlexStreamCacheLimit,
            onClearCache = onClearPlexStreamCache
        )

        PlexPreloadCard(
            preloadCount = settings.plexPreloadNextCount,
            onSelectPreloadCount = onSelectPlexPreloadCount
        )

        val availablePlexAlbumCount = remember(state.albums) {
            state.albums.count { album -> album.tracks.any { it.isPlexTrack } }
        }
        PlexOfflineMediaManagerCard(
            offlineAlbums = plexState.offlineAlbums,
            offlineItems = plexState.offlineItems,
            totalBytes = plexState.downloadedBytes,
            saveOfflineLocally = settings.plexSaveOfflineLocally,
            offlineFolderUri = settings.plexOfflineFolderUri,
            onToggleSaveOfflineLocally = onTogglePlexSaveOfflineLocally,
            onPickOfflineFolder = onPickPlexOfflineFolder,
            onResetOfflineFolder = onResetPlexOfflineFolder,
            imageLoader = imageLoader,
            onDeleteAlbum = onRemoveOfflinePlexAlbum,
            onDeleteTrack = onRemoveOfflinePlexTrack,
            onClearAll = onClearAllPlexOfflineDownloads,
            plexConnected = plexState.session.isConnected,
            availablePlexAlbumCount = availablePlexAlbumCount,
            onOpenBatchDownloadAlbums = onOpenBatchDownloadAlbums
        )
    }
}

@Composable
internal fun SpotifySettingsPage(
    state: CadenceLibraryState,
    spotifyState: SpotifyUiState,
    onToggleSpotify: (Boolean) -> Unit,
    onSelectSpotifyAudioQuality: (SpotifyAudioQuality) -> Unit,
    onOpenSpotifySetupGuide: () -> Unit,
    onDisconnectSpotify: () -> Unit
) {
    val settings = state.settings
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(SpotifyGreen.copy(alpha = 0.2f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.GraphicEq,
                        contentDescription = null,
                        tint = SpotifyGreen,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.spotify_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (spotifyState.session.isAuthenticated) {
                            "Connected as ${spotifyState.session.userDisplayName.ifBlank { "Spotify User" }}"
                        } else {
                            "Connect your Spotify library & in-app player"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (settings.ytMusicEnabled) {
                        Text(
                            text = "Turning Spotify on will disable YouTube Music.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Switch(
                    checked = settings.spotifyEnabled,
                    onCheckedChange = onToggleSpotify,
                    modifier = Modifier.testTag("settings_spotify_enabled_switch")
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.settings_spotify_quality_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                SpotifyAudioQuality.entries.forEach { quality ->
                    SettingsRadioOptionRow(
                        title = "${quality.displayName} (${quality.bitrateLabel})",
                        subtitle = quality.description,
                        selected = settings.spotifyAudioQuality == quality,
                        onClick = { onSelectSpotifyAudioQuality(quality) },
                        testTag = "settings_spotify_quality_${quality.name.lowercase()}"
                    )
                }
                Text(
                    text = stringResource(R.string.settings_spotify_quality_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FilledTonalButton(
                    onClick = onOpenSpotifySetupGuide,
                    shape = CircleShape,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("settings_spotify_setup_guide_button")
                ) {
                    Text(
                        text = stringResource(R.string.spotify_setup_guide),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (spotifyState.session.isAuthenticated) {
                    TextButton(
                        onClick = onDisconnectSpotify,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("settings_spotify_disconnect_button")
                    ) {
                        Text(
                            text = stringResource(R.string.spotify_disconnect),
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun YtMusicSettingsPage(
    state: CadenceLibraryState,
    ytMusicState: YtMusicUiState,
    onToggleYtMusic: (Boolean) -> Unit,
    onOpenYtMusicSetup: () -> Unit,
    onDisconnectYtMusic: () -> Unit
) {
    val settings = state.settings
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(YtMusicRed.copy(alpha = 0.2f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.LibraryMusic,
                            contentDescription = null,
                            tint = YtMusicRed,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "YouTube Music",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (ytMusicState.session.isAuthenticated) {
                                "Signed in via InnerTube cookies"
                            } else {
                                "Browse & stream via InnerTube (optional login)"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (settings.spotifyEnabled) {
                            Text(
                                text = "Turning YouTube Music on will disable Spotify.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Switch(
                        checked = settings.ytMusicEnabled,
                        onCheckedChange = onToggleYtMusic,
                        modifier = Modifier.testTag("settings_ytmusic_enabled_switch")
                    )
                }

                Text(
                    text = "YouTube Music and Spotify cannot be enabled at the same time.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FilledTonalButton(
                        onClick = onOpenYtMusicSetup,
                        shape = CircleShape,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("settings_ytmusic_setup_button")
                    ) {
                        Text(
                            text = "Setup & Sign In",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (ytMusicState.session.isAuthenticated) {
                        TextButton(
                            onClick = onDisconnectYtMusic,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("settings_ytmusic_disconnect_button")
                        ) {
                            Text(
                                text = "Sign Out",
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun SubsonicSettingsPage(
    state: CadenceLibraryState,
    subsonicState: SubsonicUiState,
    onToggleSubsonic: (Boolean) -> Unit,
    onSelectSubsonicAudioQuality: (SubsonicAudioQuality) -> Unit,
    onOpenSubsonicLogin: () -> Unit,
    onRescanSubsonicLibrary: () -> Unit,
    onDisconnectSubsonic: () -> Unit
) {
    val settings = state.settings
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.tertiaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Dns,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Subsonic / Navidrome",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (subsonicState.session.isConnected) {
                                buildString {
                                    append(subsonicState.session.displayServerName)
                                    append(" • ${subsonicState.trackCount} songs")
                                    if (subsonicState.session.serverVersion.isNotBlank()) {
                                        append(" • ${subsonicState.session.serverVersion}")
                                    }
                                }
                            } else {
                                "Connect Navidrome, Subsonic, Airsonic, or Gonic"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = settings.subsonicEnabled,
                        onCheckedChange = onToggleSubsonic,
                        modifier = Modifier.testTag("settings_subsonic_enabled_switch")
                    )
                }

                if (subsonicState.isSyncingLibrary && subsonicState.syncProgressLabel.isNotBlank()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = subsonicState.syncProgressLabel,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                if (!subsonicState.statusMessage.isNullOrBlank()) {
                    Text(
                        text = subsonicState.statusMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FilledTonalButton(
                        onClick = onOpenSubsonicLogin,
                        shape = CircleShape,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("settings_subsonic_login_button")
                    ) {
                        Text(
                            text = if (subsonicState.session.isConnected) "Manage Server" else "Connect Server",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (subsonicState.session.isConnected) {
                        TextButton(
                            onClick = onRescanSubsonicLibrary,
                            enabled = !subsonicState.isSyncingLibrary,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("settings_subsonic_rescan_button")
                        ) {
                            Text(if (subsonicState.isSyncingLibrary) "Syncing…" else "Rescan")
                        }
                        TextButton(
                            onClick = onDisconnectSubsonic,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("settings_subsonic_disconnect_button")
                        ) {
                            Text(
                                text = "Disconnect",
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }
        }

        // Streaming Quality Selector
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Streaming Audio Quality",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Choose direct lossless streaming or MP3 transcoding from your server",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                SubsonicAudioQuality.entries.forEach { quality ->
                    SettingsRadioOptionRow(
                        title = quality.displayName,
                        subtitle = quality.description,
                        selected = settings.subsonicAudioQuality == quality,
                        onClick = { onSelectSubsonicAudioQuality(quality) },
                        testTag = "settings_subsonic_quality_${quality.name.lowercase()}"
                    )
                }
            }
        }
    }
}

@Composable
internal fun PlexStreamCacheCard(
    selectedLimit: PlexStreamCacheLimit,
    usedBytes: Long,
    cachedFileCount: Int,
    onSelectLimit: (PlexStreamCacheLimit) -> Unit,
    onClearCache: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Plex Streaming Cache",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (cachedFileCount > 0) {
                            "${formatByteSize(usedBytes)} used across $cachedFileCount cached song${if (cachedFileCount == 1) "" else "s"}"
                        } else {
                            "Cache streamed Plex tracks on device for instant replays"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (usedBytes > 0L || cachedFileCount > 0) {
                    TextButton(
                        onClick = onClearCache,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("settings_plex_clear_cache_button")
                    ) {
                        Text(
                            text = "Clear",
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }

            PlexStreamCacheLimit.entries.forEach { limit ->
                SettingsRadioOptionRow(
                    title = limit.displayName,
                    subtitle = if (limit == PlexStreamCacheLimit.OFF) {
                        "Stream directly without caching audio files"
                    } else {
                        "Keep up to ${limit.displayName} of recent Plex streams"
                    },
                    selected = selectedLimit == limit,
                    onClick = { onSelectLimit(limit) },
                    testTag = "settings_plex_cache_${limit.name.lowercase()}"
                )
            }
        }
    }
}

@Composable
internal fun PlexPreloadCard(
    preloadCount: Int,
    onSelectPreloadCount: (Int) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Preload Upcoming Queue",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Buffer upcoming Plex songs into the stream cache for smooth transitions",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            listOf(
                0 to ("Off" to "Only cache the currently playing song"),
                1 to ("Next 1 song" to "Preload the next track in your queue"),
                2 to ("Next 2 songs" to "Preload the next 2 tracks in your queue"),
                3 to ("Next 3 songs" to "Preload the next 3 tracks in your queue")
            ).forEach { (count, copy) ->
                SettingsRadioOptionRow(
                    title = copy.first,
                    subtitle = copy.second,
                    selected = preloadCount == count,
                    onClick = { onSelectPreloadCount(count) },
                    testTag = "settings_plex_preload_$count"
                )
            }
        }
    }
}

@Composable
internal fun PlexOfflineMediaManagerCard(
    offlineAlbums: List<PlexOfflineAlbumGroup>,
    offlineItems: List<PlexOfflineTrackItem>,
    totalBytes: Long,
    saveOfflineLocally: Boolean,
    offlineFolderUri: String?,
    onToggleSaveOfflineLocally: (Boolean) -> Unit,
    onPickOfflineFolder: () -> Unit,
    onResetOfflineFolder: () -> Unit,
    imageLoader: ImageLoader?,
    onDeleteAlbum: (String, List<String>) -> Unit,
    onDeleteTrack: (String) -> Unit,
    onClearAll: () -> Unit,
    plexConnected: Boolean = false,
    availablePlexAlbumCount: Int = 0,
    onOpenBatchDownloadAlbums: () -> Unit = {}
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.DownloadDone,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                    Column {
                        Text(
                            text = "Offline Media Manager",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (offlineItems.isEmpty()) {
                                "No offline Plex songs downloaded yet"
                            } else {
                                "${offlineAlbums.size} album${if (offlineAlbums.size == 1) "" else "s"} • ${offlineItems.size} song${if (offlineItems.size == 1) "" else "s"} • ${formatByteSize(totalBytes)}"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (offlineItems.isNotEmpty()) {
                    TextButton(
                        onClick = onClearAll,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("settings_plex_clear_all_offline_button")
                    ) {
                        Text(
                            text = "Delete All",
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }

            // Save offline files locally so other apps can access them + custom folder picker
            val activeFolderLabel = remember(offlineFolderUri) {
                com.example.plex.PlexDownloadManager.describeFolderUri(offlineFolderUri)
            }
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onToggleSaveOfflineLocally(!saveOfflineLocally) }
                            .testTag("settings_plex_save_offline_locally_row"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Save offline files locally",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (saveOfflineLocally) {
                                    "Saving to $activeFolderLabel so other apps can access them"
                                } else {
                                    "Saved in app storage only. Turn on or pick a folder to save files on your phone."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = saveOfflineLocally,
                            onCheckedChange = onToggleSaveOfflineLocally,
                            modifier = Modifier.testTag("settings_plex_save_offline_locally_switch")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilledTonalButton(
                            onClick = onPickOfflineFolder,
                            shape = CircleShape,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("settings_plex_pick_download_folder_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.FolderOpen,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (offlineFolderUri.isNullOrBlank()) {
                                    "Choose Download Folder"
                                } else {
                                    "Change Folder"
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (!offlineFolderUri.isNullOrBlank()) {
                            TextButton(
                                onClick = onResetOfflineFolder,
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("settings_plex_reset_download_folder_button")
                            ) {
                                Text("Default")
                            }
                        }
                    }
                }
            }

            if (plexConnected) {
                Button(
                    onClick = onOpenBatchDownloadAlbums,
                    shape = CircleShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("settings_plex_batch_download_albums_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Download,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (availablePlexAlbumCount > 0) {
                            "Batch Download Albums ($availablePlexAlbumCount)"
                        } else {
                            stringResource(R.string.plex_batch_download_title)
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (offlineItems.isEmpty()) {
                Text(
                    text = "Use Batch Download Albums above or long-press any Plex song or album in your library to save it for offline playback.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                // Downloaded Albums Section (delete an entire album at once)
                if (offlineAlbums.isNotEmpty()) {
                    Text(
                        text = "Downloaded Albums (${offlineAlbums.size})",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        offlineAlbums.forEach { album ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("offline_album_row_${album.albumKey}")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    if (imageLoader != null) {
                                        CadenceArtwork(
                                            artworkUrl = album.artworkUrl,
                                            contentDescription = album.albumName,
                                            imageLoader = imageLoader,
                                            modifier = Modifier.size(48.dp),
                                            shape = RoundedCornerShape(10.dp),
                                            fallbackLabel = album.albumName
                                        )
                                    }
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Text(
                                            text = album.albumName,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${album.artistName} • ${album.trackCount} song${if (album.trackCount == 1) "" else "s"}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            StorageLocationPill(
                                                label = album.storageBadge,
                                                isSharedPhoneFiles = album.allSharedStorage
                                            )
                                            Text(
                                                text = "${formatByteSize(album.totalBytes)} • ${album.formatSummary}",
                                                style = CadenceMonoStyle,
                                                color = MaterialTheme.colorScheme.primary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = {
                                            onDeleteAlbum(
                                                album.albumName,
                                                album.tracks.map { it.fileId }
                                            )
                                        },
                                        modifier = Modifier.testTag("delete_offline_album_${album.albumKey}")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.DeleteOutline,
                                            contentDescription = "Delete downloaded album ${album.albumName}",
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                // Downloaded Songs Section
                Text(
                    text = "Downloaded Songs (${offlineItems.size})",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    offlineItems.forEach { item ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("offline_media_row_${item.fileId}")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                if (imageLoader != null) {
                                    CadenceArtwork(
                                        artworkUrl = item.artworkUrl,
                                        contentDescription = item.title,
                                        imageLoader = imageLoader,
                                        modifier = Modifier.size(44.dp),
                                        shape = RoundedCornerShape(8.dp),
                                        fallbackLabel = item.title
                                    )
                                }
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = item.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${item.artist} • ${item.album}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        StorageLocationPill(
                                            label = item.storageBadge,
                                            isSharedPhoneFiles = item.isSharedStorage
                                        )
                                        val detailMeta = buildString {
                                            append(formatByteSize(item.fileSizeBytes))
                                            append(" • ")
                                            append(item.formatLabel)
                                            if (item.durationMs > 0L) {
                                                append(" • ")
                                                append(formatDuration(item.durationMs))
                                            }
                                        }
                                        Text(
                                            text = detailMeta,
                                            style = CadenceMonoStyle,
                                            color = MaterialTheme.colorScheme.primary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = { onDeleteTrack(item.fileId) },
                                    modifier = Modifier.testTag("delete_offline_track_${item.fileId}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.DeleteOutline,
                                        contentDescription = "Delete offline song",
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StorageLocationPill(
    label: String,
    isSharedPhoneFiles: Boolean
) {
    val bg = if (isSharedPhoneFiles) {
        MaterialTheme.colorScheme.tertiaryContainer
    } else {
        MaterialTheme.colorScheme.secondaryContainer
    }
    val fg = if (isSharedPhoneFiles) {
        MaterialTheme.colorScheme.onTertiaryContainer
    } else {
        MaterialTheme.colorScheme.onSecondaryContainer
    }
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = bg
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = fg,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

@Composable
internal fun InterfaceSelectorCard(
    selectedMode: AppInterfaceMode,
    onSelectInterfaceMode: (AppInterfaceMode) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Album,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.settings_interface_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(R.string.settings_interface_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            AppInterfaceMode.entries.forEach { mode ->
                SettingsRadioOptionRow(
                    title = mode.displayName,
                    subtitle = mode.subtitle,
                    selected = selectedMode == mode,
                    onClick = { onSelectInterfaceMode(mode) },
                    testTag = "interface_option_${mode.name.lowercase()}"
                )
            }
        }
    }
}

@Composable
internal fun LocalStorageCard(
    state: CadenceLibraryState,
    canReadLocal: Boolean,
    onToggleLocalMusic: (Boolean) -> Unit,
    onRequestLocalAudioPermission: () -> Unit,
    onPickLocalFolder: () -> Unit,
    onRemoveLocalTreeUri: (String) -> Unit
) {
    val settings = state.settings
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = if (canReadLocal) Icons.Outlined.CheckCircle else Icons.Outlined.FolderOpen,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.local_storage_card_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    val statusText = when {
                        state.hasLocalAudioPermission && settings.localTreeUris.isNotEmpty() ->
                            "Audio access granted • ${settings.localTreeUris.size} custom folder${if (settings.localTreeUris.size == 1) "" else "s"}"
                        state.hasLocalAudioPermission ->
                            stringResource(R.string.local_storage_granted)
                        settings.localTreeUris.isNotEmpty() ->
                            "${settings.localTreeUris.size} local folder${if (settings.localTreeUris.size == 1) "" else "s"} added"
                        else ->
                            stringResource(R.string.local_storage_prompt)
                    }
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = settings.localMusicEnabled,
                    onCheckedChange = onToggleLocalMusic,
                    modifier = Modifier.testTag("settings_local_music_enabled_switch")
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !state.hasLocalAudioPermission) {
                    Button(
                        onClick = onRequestLocalAudioPermission,
                        shape = CircleShape,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("local_allow_audio_button")
                    ) {
                        Text(
                            text = stringResource(R.string.local_action_allow_audio),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                FilledTonalButton(
                    onClick = onPickLocalFolder,
                    shape = CircleShape,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("local_add_folder_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CreateNewFolder,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.local_action_add_folder),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (settings.localTreeUris.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    settings.localTreeUris.sorted().forEach { treeUri ->
                        val label = formatLocalTreeLabel(treeUri)
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Folder,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(
                                    onClick = { onRemoveLocalTreeUri(treeUri) },
                                    modifier = Modifier.testTag("remove_local_folder_$label")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Close,
                                        contentDescription = "Remove folder",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ScanModeSection(
    state: CadenceLibraryState,
    canReadLocal: Boolean,
    onSelectScanMode: (ScanMode) -> Unit,
    onToggleFolderSelection: (String, Boolean) -> Unit,
    onRefreshFolders: () -> Unit
) {
    val settings = state.settings
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = stringResource(R.string.local_scan_mode_heading),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
        )

        SettingsRadioOptionRow(
            title = stringResource(R.string.local_mode_full_title),
            subtitle = stringResource(R.string.local_mode_full_subtitle),
            selected = settings.scanMode == ScanMode.FULL_SCAN,
            onClick = { onSelectScanMode(ScanMode.FULL_SCAN) },
            testTag = "mode_full_scan_card"
        )

        SettingsRadioOptionRow(
            title = stringResource(R.string.local_mode_folder_title),
            subtitle = stringResource(R.string.local_mode_folder_subtitle),
            selected = settings.scanMode == ScanMode.SELECTED_FOLDERS,
            onClick = { onSelectScanMode(ScanMode.SELECTED_FOLDERS) },
            testTag = "mode_folder_picker_card"
        )

        AnimatedVisibility(visible = settings.scanMode == ScanMode.SELECTED_FOLDERS) {
            FolderPickerPanel(
                isReady = canReadLocal,
                folders = state.folders,
                onToggleFolder = onToggleFolderSelection,
                onRefreshFolders = onRefreshFolders
            )
        }
    }
}

@Composable
internal fun SettingsRadioOptionRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.78f)
        } else {
            MaterialTheme.colorScheme.surfaceContainer
        },
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = if (selected) Icons.Filled.RadioButtonChecked else Icons.Outlined.RadioButtonUnchecked,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun FolderPickerPanel(
    isReady: Boolean,
    folders: List<LocalFolderEntity>,
    onToggleFolder: (String, Boolean) -> Unit,
    onRefreshFolders: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Local folders (${folders.size})",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                IconButton(
                    onClick = onRefreshFolders,
                    modifier = Modifier.testTag("settings_refresh_folders_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Refresh,
                        contentDescription = stringResource(R.string.folders_action_refresh),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            if (!isReady) {
                Text(
                    text = stringResource(R.string.local_folders_placeholder),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 8.dp)
                )
            } else if (folders.isEmpty()) {
                Text(
                    text = stringResource(R.string.local_folders_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 8.dp)
                )
            } else {
                folders.forEach { folder ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onToggleFolder(folder.folderId, !folder.isSelected) }
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Folder,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = folder.displayPath,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (folder.trackCount > 0) {
                                    Text(
                                        text = "${folder.trackCount} tracks • ${formatByteSize(folder.totalSizeBytes)}",
                                        style = CadenceMonoStyle,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                        Checkbox(
                            checked = folder.isSelected,
                            onCheckedChange = { onToggleFolder(folder.folderId, it) }
                        )
                    }
                }
            }
        }
    }
}

private fun formatLocalTreeLabel(rawUri: String): String {
    return runCatching {
        val decoded = Uri.decode(rawUri)
        val afterTree = decoded.substringAfter("/tree/", decoded)
        afterTree.substringAfter(':', afterTree).trim('/').ifBlank { "Internal Storage" }
    }.getOrDefault("Local Folder")
}

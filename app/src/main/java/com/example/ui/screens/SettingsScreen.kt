package com.example.ui.screens

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PlayCircleOutline
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.ImageLoader
import com.example.R
import com.example.data.local.AlbumSortOrder
import com.example.data.local.AppInterfaceMode
import com.example.data.local.DefaultLibraryTab
import com.example.data.local.PlexAudioQuality
import com.example.data.local.PlexStreamCacheLimit
import com.example.data.local.SettingsCategory
import com.example.data.local.SpotifyAudioQuality
import com.example.data.repository.ScanMode
import com.example.data.repository.SyncStatus
import com.example.plex.PlexUiState
import com.example.spotify.SpotifyUiState
import com.example.subsonic.SubsonicAudioQuality
import com.example.subsonic.SubsonicUiState
import com.example.ui.CadenceLibraryState
import com.example.ui.components.SyncProgressBanner
import com.example.ui.components.formatByteSize
import com.example.ui.screens.spotify.SpotifyGreen
import com.example.ui.screens.ytmusic.YtMusicRed
import com.example.ytmusic.YtMusicUiState

@Composable
fun SettingsScreen(
    state: CadenceLibraryState,
    spotifyState: SpotifyUiState = SpotifyUiState(),
    ytMusicState: YtMusicUiState = YtMusicUiState(),
    plexState: PlexUiState = PlexUiState(),
    subsonicState: SubsonicUiState = SubsonicUiState(),
    imageLoader: ImageLoader? = null,
    isDarkTheme: Boolean,
    isStandaloneOnboarding: Boolean,
    onBack: () -> Unit = {},
    onToggleTheme: () -> Unit,
    onToggleDynamicColor: (Boolean) -> Unit,
    onSelectInterfaceMode: (AppInterfaceMode) -> Unit,
    onToggleLocalMusic: (Boolean) -> Unit = {},
    onToggleSpotify: (Boolean) -> Unit = {},
    onToggleYtMusic: (Boolean) -> Unit = {},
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
    onDisconnectSpotify: () -> Unit = {},
    onOpenYtMusicSetup: () -> Unit = {},
    onDisconnectYtMusic: () -> Unit = {},
    onOpenPlexLogin: () -> Unit = {},
    onRescanPlexLibrary: () -> Unit = {},
    onDisconnectPlex: () -> Unit = {},
    onOpenSubsonicLogin: () -> Unit = {},
    onRescanSubsonicLibrary: () -> Unit = {},
    onDisconnectSubsonic: () -> Unit = {},
    onSelectAlbumSortOrder: (AlbumSortOrder) -> Unit = {},
    onSelectDefaultLibraryTab: (DefaultLibraryTab) -> Unit = {},
    onRequestLocalAudioPermission: () -> Unit,
    onPickLocalFolder: () -> Unit,
    onRemoveLocalTreeUri: (String) -> Unit,
    onSelectScanMode: (ScanMode) -> Unit,
    onToggleFolderSelection: (String, Boolean) -> Unit,
    onRefreshFolders: () -> Unit,
    onStartScan: () -> Unit,
    onDeepHeaderScan: () -> Unit,
    onContinueToLibrary: () -> Unit,
    modifier: Modifier = Modifier
) {
    val settings = state.settings
    val canReadLocal = state.hasLocalAudioPermission || settings.localTreeUris.isNotEmpty()
    var selectedCategoryName by rememberSaveable { mutableStateOf<String?>(null) }
    val selectedCategory = selectedCategoryName?.let { name ->
        SettingsCategory.entries.firstOrNull { it.name == name }
    }

    val indexScrollState = rememberScrollState()

    BackHandler(enabled = !isStandaloneOnboarding && selectedCategory != null) {
        selectedCategoryName = null
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 600.dp)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Clean Header (no decorative icon beside Settings title)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (!isStandaloneOnboarding) {
                    IconButton(
                        onClick = {
                            if (selectedCategory != null) {
                                selectedCategoryName = null
                            } else {
                                onBack()
                            }
                        },
                        modifier = Modifier.testTag("settings_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back),
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                Text(
                    text = when {
                        isStandaloneOnboarding -> stringResource(R.string.app_name)
                        selectedCategory != null -> selectedCategory.title
                        else -> stringResource(R.string.settings_title)
                    },
                    style = if (isStandaloneOnboarding) {
                        MaterialTheme.typography.titleLarge
                    } else {
                        MaterialTheme.typography.headlineLarge
                    },
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (isStandaloneOnboarding) {
                // Onboarding Flow
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(indexScrollState)
                        .padding(vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = stringResource(R.string.local_hero_title),
                            style = MaterialTheme.typography.displayMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = stringResource(R.string.local_hero_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    InterfaceSelectorCard(
                        selectedMode = settings.interfaceMode,
                        onSelectInterfaceMode = onSelectInterfaceMode
                    )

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

                    Spacer(Modifier.height(8.dp))
                }

                // Onboarding Bottom CTA
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp, bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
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
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .testTag("onboarding_primary_cta")
                    ) {
                        Icon(
                            imageVector = if (canReadLocal) Icons.Outlined.Sync else Icons.Outlined.FolderOpen,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (canReadLocal) {
                                stringResource(R.string.local_cta_scan_open)
                            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                stringResource(R.string.local_action_allow_audio)
                            } else {
                                stringResource(R.string.local_action_add_folder)
                            },
                            style = MaterialTheme.typography.labelLarge
                        )
                    }

                    TextButton(
                        onClick = onContinueToLibrary,
                        modifier = Modifier.testTag("onboarding_skip_button")
                    ) {
                        Text(
                            text = stringResource(R.string.local_cta_skip),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else if (selectedCategory == null) {
                // Categorized Settings Index
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(indexScrollState)
                        .padding(vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    SettingsCategoryCard(
                        icon = Icons.Outlined.Palette,
                        title = SettingsCategory.APPEARANCE.title,
                        subtitle = "${settings.interfaceMode.displayName} • ${if (isDarkTheme) "Dark" else "Light"} • ${settings.albumSortOrder.displayName}",
                        onClick = { selectedCategoryName = SettingsCategory.APPEARANCE.name },
                        testTag = "settings_category_appearance"
                    )

                    SettingsCategoryCard(
                        icon = Icons.Outlined.PlayCircleOutline,
                        title = SettingsCategory.PLAYBACK.title,
                        subtitle = buildString {
                            append(if (settings.gaplessPlaybackEnabled) "Gapless On" else "Gapless Off")
                            append(" • Cache ${settings.plexStreamCacheLimit.displayName}")
                            append(" • Preload ${if (settings.plexPreloadNextCount == 0) "Off" else settings.plexPreloadNextCount}")
                        },
                        onClick = { selectedCategoryName = SettingsCategory.PLAYBACK.name },
                        testTag = "settings_category_playback"
                    )

                    SettingsCategoryCard(
                        icon = Icons.Outlined.FolderOpen,
                        title = SettingsCategory.LOCAL_MUSIC.title,
                        subtitle = if (settings.localMusicEnabled) {
                            "${state.tracks.count { !it.isSpotifyTrack && !it.isPlexTrack && !it.isSubsonicTrack }} local songs • ${if (settings.scanMode == ScanMode.FULL_SCAN) "Full scan" else "Selected folders"}"
                        } else {
                            "Disabled"
                        },
                        onClick = { selectedCategoryName = SettingsCategory.LOCAL_MUSIC.name },
                        testTag = "settings_category_local_music"
                    )

                    SettingsCategoryCard(
                        icon = Icons.Outlined.Dns,
                        title = SettingsCategory.PLEX.title,
                        subtitle = if (plexState.session.isConnected) {
                            buildString {
                                val srvName = plexState.session.serverName.ifBlank { "Connected" }
                                if (plexState.isServerReachable && !state.isOffline) {
                                    append(srvName)
                                } else {
                                    append("$srvName (Unreachable)")
                                }
                                append(" • ${settings.plexAudioQuality.displayName}")
                                if (plexState.offlineItems.isNotEmpty()) {
                                    append(" • ${plexState.offlineItems.size} offline (${formatByteSize(plexState.downloadedBytes)})")
                                }
                            }
                        } else {
                            "Server login, stream cache, preload & offline manager"
                        },
                        onClick = { selectedCategoryName = SettingsCategory.PLEX.name },
                        testTag = "settings_category_plex"
                    )

                    SettingsCategoryCard(
                        icon = Icons.Outlined.Dns,
                        title = SettingsCategory.SUBSONIC.title,
                        subtitle = if (subsonicState.session.isConnected) {
                            "${subsonicState.session.displayServerName} • ${subsonicState.trackCount} songs • ${settings.subsonicAudioQuality.displayName}"
                        } else {
                            "Navidrome, Subsonic, Airsonic & Gonic servers"
                        },
                        onClick = { selectedCategoryName = SettingsCategory.SUBSONIC.name },
                        testTag = "settings_category_subsonic"
                    )

                    SettingsCategoryCard(
                        icon = Icons.Filled.GraphicEq,
                        title = SettingsCategory.SPOTIFY.title,
                        subtitle = if (spotifyState.session.isAuthenticated) {
                            "${spotifyState.session.userDisplayName.ifBlank { "Connected" }} • ${settings.spotifyAudioQuality.displayName}"
                        } else {
                            "Account login & streaming quality"
                        },
                        accentTint = SpotifyGreen,
                        onClick = { selectedCategoryName = SettingsCategory.SPOTIFY.name },
                        testTag = "settings_category_spotify"
                    )

                    SettingsCategoryCard(
                        icon = Icons.Filled.LibraryMusic,
                        title = SettingsCategory.YTMUSIC.title,
                        subtitle = when {
                            settings.ytMusicEnabled && ytMusicState.session.isAuthenticated -> "Enabled • Signed in"
                            settings.ytMusicEnabled -> "Enabled • Browse mode"
                            else -> "InnerTube login, cookies & endpoint"
                        },
                        accentTint = YtMusicRed,
                        onClick = { selectedCategoryName = SettingsCategory.YTMUSIC.name },
                        testTag = "settings_category_ytmusic"
                    )

                    Spacer(Modifier.height(96.dp))
                }
            } else {
                // Dedicated Category Page
                val pageScrollState = rememberScrollState()
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(pageScrollState)
                        .padding(vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    when (selectedCategory) {
                        SettingsCategory.APPEARANCE -> AppearanceSettingsPage(
                            state = state,
                            isDarkTheme = isDarkTheme,
                            onSelectInterfaceMode = onSelectInterfaceMode,
                            onSelectAlbumSortOrder = onSelectAlbumSortOrder,
                            onSelectDefaultLibraryTab = onSelectDefaultLibraryTab,
                            onToggleTheme = onToggleTheme,
                            onToggleDynamicColor = onToggleDynamicColor
                        )
                        SettingsCategory.PLAYBACK -> PlaybackSettingsPage(
                            state = state,
                            plexState = plexState,
                            onToggleGaplessPlayback = onToggleGaplessPlayback,
                            onSelectPlexPreloadCount = onSelectPlexPreloadCount,
                            onSelectPlexStreamCacheLimit = onSelectPlexStreamCacheLimit,
                            onClearPlexStreamCache = onClearPlexStreamCache
                        )
                        SettingsCategory.LOCAL_MUSIC -> LocalMusicSettingsPage(
                            state = state,
                            canReadLocal = canReadLocal,
                            onToggleLocalMusic = onToggleLocalMusic,
                            onRequestLocalAudioPermission = onRequestLocalAudioPermission,
                            onPickLocalFolder = onPickLocalFolder,
                            onRemoveLocalTreeUri = onRemoveLocalTreeUri,
                            onSelectScanMode = onSelectScanMode,
                            onToggleFolderSelection = onToggleFolderSelection,
                            onRefreshFolders = onRefreshFolders,
                            onStartScan = onStartScan,
                            onDeepHeaderScan = onDeepHeaderScan
                        )
                        SettingsCategory.PLEX -> PlexSettingsPage(
                            state = state,
                            plexState = plexState,
                            imageLoader = imageLoader,
                            onTogglePlex = onTogglePlex,
                            onSelectPlexAudioQuality = onSelectPlexAudioQuality,
                            onSelectPlexStreamCacheLimit = onSelectPlexStreamCacheLimit,
                            onSelectPlexPreloadCount = onSelectPlexPreloadCount,
                            onClearPlexStreamCache = onClearPlexStreamCache,
                            onTogglePlexSaveOfflineLocally = onTogglePlexSaveOfflineLocally,
                            onPickPlexOfflineFolder = onPickPlexOfflineFolder,
                            onResetPlexOfflineFolder = onResetPlexOfflineFolder,
                            onOpenPlexLogin = onOpenPlexLogin,
                            onRescanPlexLibrary = onRescanPlexLibrary,
                            onDisconnectPlex = onDisconnectPlex,
                            onRemoveOfflinePlexTrack = onRemoveOfflinePlexTrack,
                            onRemoveOfflinePlexAlbum = onRemoveOfflinePlexAlbum,
                            onClearAllPlexOfflineDownloads = onClearAllPlexOfflineDownloads,
                            onOpenBatchDownloadAlbums = onOpenBatchDownloadAlbums
                        )
                        SettingsCategory.SUBSONIC -> SubsonicSettingsPage(
                            state = state,
                            subsonicState = subsonicState,
                            onToggleSubsonic = onToggleSubsonic,
                            onSelectSubsonicAudioQuality = onSelectSubsonicAudioQuality,
                            onOpenSubsonicLogin = onOpenSubsonicLogin,
                            onRescanSubsonicLibrary = onRescanSubsonicLibrary,
                            onDisconnectSubsonic = onDisconnectSubsonic
                        )
                        SettingsCategory.SPOTIFY -> SpotifySettingsPage(
                            state = state,
                            spotifyState = spotifyState,
                            onToggleSpotify = onToggleSpotify,
                            onSelectSpotifyAudioQuality = onSelectSpotifyAudioQuality,
                            onOpenSpotifySetupGuide = onOpenSpotifySetupGuide,
                            onDisconnectSpotify = onDisconnectSpotify
                        )
                        SettingsCategory.YTMUSIC -> YtMusicSettingsPage(
                            state = state,
                            ytMusicState = ytMusicState,
                            onToggleYtMusic = onToggleYtMusic,
                            onOpenYtMusicSetup = onOpenYtMusicSetup,
                            onDisconnectYtMusic = onDisconnectYtMusic
                        )
                    }
                    Spacer(Modifier.height(96.dp))
                }
            }
        }
    }
}

@Composable
private fun SettingsCategoryCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    testTag: String,
    accentTint: androidx.compose.ui.graphics.Color? = null
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(
                        accentTint?.copy(alpha = 0.16f)
                            ?: MaterialTheme.colorScheme.primaryContainer
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accentTint ?: MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(20.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = Icons.Outlined.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.ImageLoader
import com.example.R
import com.example.data.local.TrackEntity
import com.example.data.repository.AlbumSummary
import com.example.data.repository.ArtistSummary
import com.example.data.repository.CadenceRepository
import com.example.data.repository.GenreSummary
import com.example.data.repository.LibraryTab
import com.example.playback.PlaybackUiState
import com.example.spotify.SpotifyDiscoveryActions
import com.example.spotify.SpotifyUiState
import com.example.ui.CadenceLibraryState
import com.example.ui.components.CadenceArtwork
import com.example.ui.components.SyncProgressBanner
import com.example.ui.components.TrackOptionsSheet
import com.example.ui.components.formatDuration
import com.example.ui.screens.spotify.SpotifyCatalogSearchResultsView
import com.example.ui.screens.spotify.SpotifyHomeContent
import com.example.ui.screens.spotify.SpotifyPlaylistsContent
import com.example.ui.theme.CadenceMonoStyle

@Composable
fun MusicLibraryScreen(
    state: CadenceLibraryState,
    playbackState: PlaybackUiState,
    spotifyState: SpotifyUiState,
    isSpotifyActive: Boolean,
    spotifyActions: SpotifyDiscoveryActions,
    imageLoader: ImageLoader,
    onSelectTab: (LibraryTab) -> Unit,
    onToggleSearch: (Boolean) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onOpenFolders: () -> Unit,
    onScanAllAudio: () -> Unit,
    onOpenAlbum: (String) -> Unit,
    onOpenArtist: (String) -> Unit,
    onPlayTracks: (List<TrackEntity>, Int, Boolean) -> Unit,
    onPlayNext: (TrackEntity) -> Unit,
    onAddToQueue: (TrackEntity) -> Unit,
    onToggleFavorite: (TrackEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    var optionsTrack by remember { mutableStateOf<TrackEntity?>(null) }

    val query = state.searchQuery.trim().lowercase()
    val filteredAlbums = remember(state.albums, query) {
        if (query.isEmpty()) state.albums
        else state.albums.filter {
            it.name.lowercase().contains(query) || it.artist.lowercase().contains(query)
        }
    }
    val filteredArtists = remember(state.artists, query) {
        if (query.isEmpty()) state.artists
        else state.artists.filter {
            it.name.lowercase().contains(query) || it.genre.lowercase().contains(query)
        }
    }
    val filteredSongs = remember(state.tracks, query) {
        if (query.isEmpty()) state.tracks
        else state.tracks.filter {
            it.title.lowercase().contains(query) ||
                it.artist.lowercase().contains(query) ||
                it.album.lowercase().contains(query)
        }
    }
    val filteredGenres = remember(state.genres, query) {
        if (query.isEmpty()) state.genres
        else state.genres.filter { it.name.lowercase().contains(query) }
    }
    val filteredFavorites = remember(filteredSongs) {
        filteredSongs.filter { it.isFavorite }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .statusBarsPadding()
    ) {
        // Sticky Top App Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.library_title),
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.onSurface
            )

            IconButton(
                onClick = { onToggleSearch(!state.isSearchActive) },
                modifier = Modifier.testTag("library_search_button")
            ) {
                Icon(
                    imageVector = if (state.isSearchActive) Icons.Outlined.Close else Icons.Outlined.Search,
                    contentDescription = stringResource(R.string.cd_search_library),
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(22.dp)
                )
            }
        }

        // Expandable Live Search Bar
        if (state.isSearchActive) {
            OutlinedTextField(
                value = state.searchQuery,
                onValueChange = onSearchQueryChange,
                placeholder = {
                    Text(
                        stringResource(
                            if (isSpotifyActive) R.string.library_search_placeholder_spotify
                            else R.string.library_search_placeholder
                        )
                    )
                },
                singleLine = true,
                shape = RoundedCornerShape(28.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .testTag("library_search_input")
            )
        }

        // Category Pill Tabs (Home & Playlists strictly hidden when Spotify is off or logged out)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (isSpotifyActive) {
                LibraryCategoryTab(
                    label = stringResource(R.string.library_tab_home),
                    selected = state.selectedTab == LibraryTab.HOME,
                    onClick = { onSelectTab(LibraryTab.HOME) },
                    modifier = Modifier.testTag("tab_home")
                )
            }
            LibraryCategoryTab(
                label = stringResource(R.string.library_tab_artists),
                selected = state.selectedTab == LibraryTab.ARTISTS,
                onClick = { onSelectTab(LibraryTab.ARTISTS) },
                modifier = Modifier.testTag("tab_artists")
            )
            LibraryCategoryTab(
                label = stringResource(R.string.library_tab_albums),
                selected = state.selectedTab == LibraryTab.ALBUMS,
                onClick = { onSelectTab(LibraryTab.ALBUMS) },
                modifier = Modifier.testTag("tab_albums")
            )
            LibraryCategoryTab(
                label = stringResource(R.string.library_tab_songs),
                selected = state.selectedTab == LibraryTab.SONGS,
                onClick = { onSelectTab(LibraryTab.SONGS) },
                modifier = Modifier.testTag("tab_songs")
            )
            if (isSpotifyActive) {
                LibraryCategoryTab(
                    label = stringResource(R.string.library_tab_playlists),
                    selected = state.selectedTab == LibraryTab.PLAYLISTS,
                    onClick = { onSelectTab(LibraryTab.PLAYLISTS) },
                    modifier = Modifier.testTag("tab_playlists")
                )
            }
            LibraryCategoryTab(
                label = stringResource(R.string.library_tab_genres),
                selected = state.selectedTab == LibraryTab.GENRES,
                onClick = { onSelectTab(LibraryTab.GENRES) },
                modifier = Modifier.testTag("tab_genres")
            )
            LibraryCategoryTab(
                label = stringResource(R.string.library_tab_favorites),
                selected = state.selectedTab == LibraryTab.FAVORITES,
                onClick = { onSelectTab(LibraryTab.FAVORITES) },
                modifier = Modifier.testTag("tab_favorites")
            )
        }

        // Sync Banner
        SyncProgressBanner(
            syncStatus = state.syncStatus,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
        )

        // Main Library / Spotify Discovery Content
        val showSpotifyCatalogSearch = isSpotifyActive && state.isSearchActive && query.length >= 2
        if (showSpotifyCatalogSearch) {
            SpotifyCatalogSearchResultsView(
                query = state.searchQuery.trim(),
                localArtists = filteredArtists,
                localAlbums = filteredAlbums,
                localSongs = filteredSongs,
                spotifyState = spotifyState,
                currentTrackId = playbackState.currentTrack?.fileId,
                imageLoader = imageLoader,
                actions = spotifyActions,
                onOpenLocalArtist = onOpenArtist,
                onOpenLocalAlbum = onOpenAlbum,
                onPlayLocalTracks = { list, idx -> onPlayTracks(list, idx, false) },
                onToggleLocalFavorite = onToggleFavorite
            )
        } else if (isSpotifyActive && state.selectedTab == LibraryTab.HOME) {
            SpotifyHomeContent(
                spotifyState = spotifyState,
                currentTrackId = playbackState.currentTrack?.fileId,
                imageLoader = imageLoader,
                actions = spotifyActions
            )
        } else if (isSpotifyActive && state.selectedTab == LibraryTab.PLAYLISTS) {
            SpotifyPlaylistsContent(
                playlists = spotifyState.playlists,
                query = query,
                imageLoader = imageLoader,
                onOpenPlaylist = spotifyActions.onOpenPlaylist
            )
        } else if (state.tracks.isEmpty()) {
            LibraryEmptyState(
                selectedTab = state.selectedTab,
                onChooseFolders = onOpenFolders,
                onScanAllAudio = onScanAllAudio
            )
        } else {
            when (state.selectedTab) {
                LibraryTab.HOME,
                LibraryTab.PLAYLISTS,
                LibraryTab.ALBUMS -> AlbumsGridContent(
                    albums = filteredAlbums,
                    imageLoader = imageLoader,
                    onOpenAlbum = onOpenAlbum
                )
                LibraryTab.ARTISTS -> ArtistsListContent(
                    artists = filteredArtists,
                    imageLoader = imageLoader,
                    onOpenArtist = onOpenArtist
                )
                LibraryTab.SONGS -> SongsListContent(
                    songs = filteredSongs,
                    currentTrackId = playbackState.currentTrack?.fileId,
                    imageLoader = imageLoader,
                    onPlaySong = { index -> onPlayTracks(filteredSongs, index, false) },
                    onToggleFavorite = onToggleFavorite,
                    onOpenOptions = { optionsTrack = it }
                )
                LibraryTab.GENRES -> GenresGridContent(
                    genres = filteredGenres,
                    onPlayGenre = { genre -> onPlayTracks(genre.tracks, 0, true) }
                )
                LibraryTab.FAVORITES -> {
                    if (filteredFavorites.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 24.dp, vertical = 32.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = stringResource(R.string.library_empty_favorites),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    } else {
                        SongsListContent(
                            songs = filteredFavorites,
                            currentTrackId = playbackState.currentTrack?.fileId,
                            imageLoader = imageLoader,
                            onPlaySong = { index -> onPlayTracks(filteredFavorites, index, false) },
                            onToggleFavorite = onToggleFavorite,
                            onOpenOptions = { optionsTrack = it }
                        )
                    }
                }
            }
        }
    }

    optionsTrack?.let { selected ->
        TrackOptionsSheet(
            track = selected,
            imageLoader = imageLoader,
            onDismiss = { optionsTrack = null },
            onPlayNext = { onPlayNext(selected) },
            onAddToQueue = { onAddToQueue(selected) },
            onToggleFavorite = { onToggleFavorite(selected) },
            onGoToAlbum = {
                onOpenAlbum(CadenceRepository.albumKeyFor(CadenceRepository.primaryArtistFor(selected), selected.album))
            },
            onGoToArtist = {
                onOpenArtist(CadenceRepository.primaryArtistFor(selected))
            }
        )
    }
}

@Composable
private fun LibraryCategoryTab(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = CircleShape,
        color = if (selected) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainer
        },
        modifier = modifier
            .height(48.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 20.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) {
                    MaterialTheme.colorScheme.onSecondaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
            )
        }
    }
}

@Composable
private fun LibraryEmptyState(
    selectedTab: LibraryTab,
    onChooseFolders: () -> Unit,
    onScanAllAudio: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 32.dp),
        contentAlignment = Alignment.Center
    ) {
        if (selectedTab == LibraryTab.ALBUMS) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.widthIn(max = 300.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(80.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.LibraryMusic,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(36.dp)
                    )
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = stringResource(R.string.library_empty_title),
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = stringResource(R.string.library_empty_body_local),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }

                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 260.dp)
                ) {
                    Button(
                        onClick = onChooseFolders,
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("empty_choose_folders_button")
                    ) {
                        Icon(Icons.Outlined.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.library_empty_choose_local_folders),
                            style = MaterialTheme.typography.labelLarge
                        )
                    }

                    FilledTonalButton(
                        onClick = onScanAllAudio,
                        shape = CircleShape,
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("empty_scan_all_button")
                    ) {
                        Icon(Icons.Outlined.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.library_empty_scan_local),
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }
        } else {
            val emptyMessage = when (selectedTab) {
                LibraryTab.HOME -> stringResource(R.string.library_empty_title)
                LibraryTab.ARTISTS -> stringResource(R.string.library_empty_artists)
                LibraryTab.SONGS -> stringResource(R.string.library_empty_songs)
                LibraryTab.PLAYLISTS -> stringResource(R.string.library_empty_playlists)
                LibraryTab.GENRES -> stringResource(R.string.library_empty_genres)
                LibraryTab.FAVORITES -> stringResource(R.string.library_empty_favorites)
                LibraryTab.ALBUMS -> stringResource(R.string.library_empty_title)
            }
            Text(
                text = emptyMessage,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun AlbumsGridContent(
    albums: List<AlbumSummary>,
    imageLoader: ImageLoader,
    onOpenAlbum: (String) -> Unit
) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 156.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 104.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        items(albums, key = { it.key }) { album ->
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { onOpenAlbum(album.key) }
                    .testTag("album_card_${album.key}")
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CadenceArtwork(
                        artworkUrl = album.artworkUrl,
                        contentDescription = "${album.name} album artwork",
                        imageLoader = imageLoader,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f),
                        shape = RoundedCornerShape(8.dp),
                        fallbackLabel = album.name
                    )
                    Column {
                        Text(
                            text = album.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val meta = buildString {
                            if (album.year != null) append("${album.year} • ")
                            append("${album.trackCount} track")
                            if (album.trackCount != 1) append("s")
                        }
                        Text(
                            text = meta,
                            style = CadenceMonoStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ArtistsListContent(
    artists: List<ArtistSummary>,
    imageLoader: ImageLoader,
    onOpenArtist: (String) -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        items(artists, key = { it.name }) { artist ->
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { onOpenArtist(artist.name) }
                    .testTag("artist_row_${artist.name}")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        CadenceArtwork(
                            artworkUrl = artist.artworkUrl,
                            contentDescription = artist.name,
                            imageLoader = imageLoader,
                            modifier = Modifier.size(44.dp),
                            shape = CircleShape,
                            fallbackLabel = artist.name
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = artist.name,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val subtitle = buildString {
                                if (artist.genre.isNotBlank() && !artist.genre.equals("Local Audio", ignoreCase = true)) {
                                    append("${artist.genre} • ")
                                }
                                append("${artist.albumCount} album${if (artist.albumCount == 1) "" else "s"}")
                                append(" • ${artist.trackCount} track${if (artist.trackCount == 1) "" else "s"}")
                            }
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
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
    }
}

@Composable
private fun SongsListContent(
    songs: List<TrackEntity>,
    currentTrackId: String?,
    imageLoader: ImageLoader,
    onPlaySong: (Int) -> Unit,
    onToggleFavorite: (TrackEntity) -> Unit,
    onOpenOptions: (TrackEntity) -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        items(songs.indices.toList(), key = { songs[it].fileId }) { index ->
            val track = songs[index]
            val isCurrent = track.fileId == currentTrackId
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = if (isCurrent) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerLow
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { onPlaySong(index) }
                    .testTag("song_row_${track.fileId}")
            ) {
                Row(
                    modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (isCurrent) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Equalizer,
                                contentDescription = stringResource(R.string.cd_now_playing_equalizer),
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    } else {
                        CadenceArtwork(
                            artworkUrl = track.artworkUrl,
                            contentDescription = track.title,
                            imageLoader = imageLoader,
                            modifier = Modifier.size(42.dp),
                            shape = RoundedCornerShape(8.dp),
                            fallbackLabel = track.title
                        )
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = track.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = if (isCurrent) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${track.artist} • ${formatDuration(track.durationMs)} • ${track.formatLabel}",
                            style = CadenceMonoStyle,
                            color = if (isCurrent) {
                                MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    IconButton(
                        onClick = { onToggleFavorite(track) },
                        modifier = Modifier.testTag("song_favorite_${track.fileId}")
                    ) {
                        Icon(
                            imageVector = if (track.isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                            contentDescription = stringResource(R.string.cd_favorite),
                            tint = if (track.isFavorite) {
                                MaterialTheme.colorScheme.primary
                            } else if (isCurrent) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    IconButton(onClick = { onOpenOptions(track) }) {
                        Icon(
                            imageVector = Icons.Outlined.MoreVert,
                            contentDescription = stringResource(R.string.cd_track_options),
                            tint = if (isCurrent) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GenresGridContent(
    genres: List<GenreSummary>,
    onPlayGenre: (GenreSummary) -> Unit
) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 156.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 104.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        items(genres, key = { it.name }) { genre ->
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { onPlayGenre(genre) }
                    .testTag("genre_card_${genre.name}")
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = genre.name,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${genre.trackCount} tracks • ${genre.albumCount} albums",
                        style = CadenceMonoStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

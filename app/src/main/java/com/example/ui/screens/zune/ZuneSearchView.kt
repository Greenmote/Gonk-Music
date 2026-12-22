package com.example.ui.screens.zune

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.CircularProgressIndicator
import coil.ImageLoader
import com.example.R
import com.example.data.local.TrackEntity
import com.example.spotify.SpotifyDiscoveryActions
import com.example.spotify.SpotifyUiState
import com.example.ui.CadenceLibraryState
import com.example.ui.components.CadenceArtwork
import com.example.ui.theme.OpenSansFamily
import com.example.ytmusic.YtMusicDiscoveryActions
import com.example.ytmusic.YtMusicSearchFilter
import com.example.ytmusic.YtMusicSearchResults
import com.example.ytmusic.YtMusicShelfItem
import com.example.ytmusic.YtMusicUiState

private enum class ZuneSearchFilter(val label: String) {
    ALL("all"),
    SONGS("songs"),
    ARTISTS("artists"),
    ALBUMS("albums"),
    GENRES("genres")
}

/**
 * Zune HD Metro Search screen:
 * Pure OLED black canvas, oversized lowercase display title, razor-sharp 0.dp search box,
 * and live categorized results across artists, albums, songs, genres, Spotify, and YouTube Music.
 */
@Composable
internal fun ZuneSearchView(
    libraryState: CadenceLibraryState,
    spotifyState: SpotifyUiState = SpotifyUiState(),
    isSpotifyActive: Boolean = false,
    spotifyActions: SpotifyDiscoveryActions = SpotifyDiscoveryActions(),
    ytMusicState: YtMusicUiState = YtMusicUiState(),
    isYtMusicActive: Boolean = false,
    ytMusicActions: YtMusicDiscoveryActions = YtMusicDiscoveryActions(),
    currentPlayingTrackId: String?,
    accentColor: Color,
    imageLoader: ImageLoader,
    onBack: () -> Unit,
    onOpenArtist: (String) -> Unit,
    onOpenAlbum: (String) -> Unit,
    onOpenGenre: (String) -> Unit,
    onPlayTracks: (List<TrackEntity>, Int, Boolean) -> Unit,
    onToggleFavorite: (TrackEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    var query by rememberSaveable { mutableStateOf("") }
    var activeFilter by remember { mutableStateOf(ZuneSearchFilter.ALL) }
    var isInputFocused by remember { mutableStateOf(false) }

    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current

    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    val normalizedQuery = query.trim().lowercase()

    val matchedArtists = remember(libraryState.artists, normalizedQuery) {
        if (normalizedQuery.isEmpty()) emptyList()
        else libraryState.artists.filter {
            it.name.lowercase().contains(normalizedQuery) ||
                it.genre.lowercase().contains(normalizedQuery)
        }
    }

    val matchedAlbums = remember(libraryState.albums, normalizedQuery) {
        if (normalizedQuery.isEmpty()) emptyList()
        else libraryState.albums.filter {
            it.name.lowercase().contains(normalizedQuery) ||
                it.artist.lowercase().contains(normalizedQuery)
        }
    }

    val matchedSongs = remember(libraryState.tracks, normalizedQuery) {
        if (normalizedQuery.isEmpty()) emptyList()
        else libraryState.tracks.filter {
            it.title.lowercase().contains(normalizedQuery) ||
                it.artist.lowercase().contains(normalizedQuery) ||
                it.album.lowercase().contains(normalizedQuery) ||
                it.genre.lowercase().contains(normalizedQuery)
        }
    }

    val matchedGenres = remember(libraryState.genres, normalizedQuery) {
        if (normalizedQuery.isEmpty()) emptyList()
        else libraryState.genres.filter {
            it.name.lowercase().contains(normalizedQuery)
        }
    }

    val spotifyResults = if (isSpotifyActive && normalizedQuery.length >= 2) {
        spotifyState.searchResults
    } else {
        com.example.spotify.SpotifySearchResults()
    }
    val spotifyMatchesCount = spotifyResults.artists.size + spotifyResults.albums.size +
        spotifyResults.tracks.size + spotifyResults.playlists.size
    val ytMusicResults = if (isYtMusicActive && normalizedQuery.length >= 2) {
        ytMusicState.searchResults
    } else {
        YtMusicSearchResults()
    }
    val ytMusicMatchesCount = ytMusicResults.items.size
    val totalMatches = matchedArtists.size + matchedAlbums.size + matchedSongs.size +
        matchedGenres.size + spotifyMatchesCount + ytMusicMatchesCount

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ZuneColors.Background)
            .statusBarsPadding()
            .testTag("zune_search_root")
    ) {
        // Eyebrow back header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 6.dp, end = 16.dp, top = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag("zune_search_back")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.cd_back),
                    tint = Color.White,
                    modifier = Modifier.size(22.dp)
                )
            }
            ZuneSectionEyebrow(text = "SEARCH")
        }

        // Oversized Zune lowercase display title
        Text(
            text = "search",
            fontFamily = OpenSansFamily,
            fontSize = 44.sp,
            fontWeight = FontWeight.Light,
            letterSpacing = (-1.4).sp,
            color = ZuneColors.TextPrimary,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 10.dp)
        )

        // Sharp-edged Zune / Metro search field
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .heightIn(min = 50.dp)
                .background(ZuneColors.Surface, RectangleShape)
                .border(
                    width = 1.5.dp,
                    color = if (isInputFocused || query.isNotEmpty()) accentColor else Color.White.copy(alpha = 0.65f),
                    shape = RectangleShape
                )
                .padding(start = 12.dp, end = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.Search,
                contentDescription = null,
                tint = if (isInputFocused || query.isNotEmpty()) accentColor else ZuneColors.TextSecondary,
                modifier = Modifier.size(20.dp)
            )
            BasicTextField(
                value = query,
                onValueChange = {
                    query = it
                    if (it.isBlank()) activeFilter = ZuneSearchFilter.ALL
                    if (isSpotifyActive) spotifyActions.onSearchCatalog(it)
                    if (isYtMusicActive) ytMusicActions.onSearchQueryChange(it)
                },
                singleLine = true,
                textStyle = TextStyle(
                    fontFamily = OpenSansFamily,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Normal,
                    color = ZuneColors.TextPrimary
                ),
                cursorBrush = SolidColor(accentColor),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(
                    onSearch = {
                        keyboardController?.hide()
                        if (isYtMusicActive) ytMusicActions.onSubmitSearch(query)
                    }
                ),
                decorationBox = { inner ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (query.isEmpty()) {
                            Text(
                                text = when {
                                    isSpotifyActive -> "library & spotify catalog"
                                    isYtMusicActive -> "library & youtube music"
                                    else -> "artists, albums, songs, genres"
                                },
                                fontFamily = OpenSansFamily,
                                fontSize = 15.sp,
                                color = ZuneColors.TextMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        inner()
                    }
                },
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(focusRequester)
                    .onFocusChanged { isInputFocused = it.isFocused }
                    .testTag("zune_search_input")
            )
            if (query.isNotEmpty()) {
                IconButton(
                    onClick = {
                        query = ""
                        activeFilter = ZuneSearchFilter.ALL
                        if (isSpotifyActive) spotifyActions.onSearchCatalog("")
                        if (isYtMusicActive) ytMusicActions.onSearchQueryChange("")
                    },
                    modifier = Modifier.testTag("zune_search_clear")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = stringResource(R.string.cd_clear_search),
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        // YouTube Music filter strip (includes Podcasts & Episodes)
        if (isYtMusicActive && normalizedQuery.length >= 2) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                YtMusicSearchFilter.entries.forEach { filter ->
                    val selected = ytMusicState.searchFilter == filter
                    Box(
                        modifier = Modifier
                            .heightIn(min = 36.dp)
                            .clickable { ytMusicActions.onSelectSearchFilter(filter) }
                            .testTag("zune_ytm_search_filter_${filter.label}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = filter.label.uppercase(),
                            fontFamily = OpenSansFamily,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.4.sp,
                            color = if (selected) accentColor else ZuneColors.TextSecondary
                        )
                    }
                }
            }
        }

        // Scope filter strip when query has matches
        if (normalizedQuery.isNotEmpty() && totalMatches > 0) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(18.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ZuneSearchFilter.entries.forEach { filter ->
                    val count = when (filter) {
                        ZuneSearchFilter.ALL -> totalMatches
                        ZuneSearchFilter.SONGS -> matchedSongs.size
                        ZuneSearchFilter.ARTISTS -> matchedArtists.size
                        ZuneSearchFilter.ALBUMS -> matchedAlbums.size
                        ZuneSearchFilter.GENRES -> matchedGenres.size
                    }
                    if (filter == ZuneSearchFilter.ALL || count > 0) {
                        val selected = activeFilter == filter
                        Box(
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clickable { activeFilter = filter }
                                .testTag("zune_search_filter_${filter.label}"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "${filter.label.uppercase()} ($count)",
                                fontFamily = OpenSansFamily,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.6.sp,
                                color = if (selected) accentColor else ZuneColors.TextMuted
                            )
                        }
                    }
                }
            }
        } else {
            Spacer(Modifier.height(10.dp))
        }

        // Results / Empty states
        when {
            isYtMusicActive && normalizedQuery.length >= 2 -> {
                ZuneYtMusicSearchPane(
                    state = ytMusicState,
                    accentColor = accentColor,
                    imageLoader = imageLoader,
                    actions = ytMusicActions,
                    modifier = Modifier.weight(1f)
                )
            }

            !isSpotifyActive && !isYtMusicActive && libraryState.tracks.isEmpty() -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "your collection is empty",
                        fontFamily = OpenSansFamily,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Light,
                        color = ZuneColors.TextPrimary
                    )
                    Text(
                        text = "scan your local music in settings to search songs, albums, and artists here.",
                        fontFamily = OpenSansFamily,
                        fontSize = 14.sp,
                        color = ZuneColors.TextSecondary
                    )
                }
            }

            normalizedQuery.isEmpty() -> {
                LazyColumn(
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    item(key = "zune_search_summary") {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.padding(bottom = 12.dp)
                        ) {
                            ZuneSectionEyebrow(text = if (isSpotifyActive) "LIBRARY + SPOTIFY CATALOG" else "COLLECTION OVERVIEW")
                            Text(
                                text = "${libraryState.artists.size} artists • ${libraryState.albums.size} albums • ${libraryState.tracks.size} songs",
                                fontFamily = OpenSansFamily,
                                fontSize = 14.sp,
                                color = ZuneColors.TextSecondary
                            )
                        }
                    }

                    val quickAlbums = libraryState.albums.take(6)
                    if (quickAlbums.isNotEmpty()) {
                        item(key = "zune_search_recent_header") {
                            ZuneSectionEyebrow(
                                text = "JUMP TO ALBUMS",
                                color = accentColor,
                                modifier = Modifier.padding(top = 4.dp, bottom = 6.dp)
                            )
                        }
                        items(quickAlbums, key = { "quick_${it.key}" }) { album ->
                            ZuneSearchAlbumRow(
                                albumName = album.name,
                                artistName = album.artist,
                                artworkUrl = album.artworkUrl,
                                imageLoader = imageLoader,
                                onClick = {
                                    keyboardController?.hide()
                                    onOpenAlbum(album.key)
                                }
                            )
                        }
                    }
                }
            }

            totalMatches == 0 && !(isSpotifyActive && spotifyState.isSearchingCatalog) -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "no results",
                        fontFamily = OpenSansFamily,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Light,
                        color = ZuneColors.TextPrimary
                    )
                    Text(
                        text = "nothing matches \"${query.trim()}\".",
                        fontFamily = OpenSansFamily,
                        fontSize = 14.sp,
                        color = ZuneColors.TextSecondary
                    )
                }
            }

            else -> {
                val showArtists = (activeFilter == ZuneSearchFilter.ALL || activeFilter == ZuneSearchFilter.ARTISTS) && matchedArtists.isNotEmpty()
                val showAlbums = (activeFilter == ZuneSearchFilter.ALL || activeFilter == ZuneSearchFilter.ALBUMS) && matchedAlbums.isNotEmpty()
                val showSongs = (activeFilter == ZuneSearchFilter.ALL || activeFilter == ZuneSearchFilter.SONGS) && matchedSongs.isNotEmpty()
                val showGenres = (activeFilter == ZuneSearchFilter.ALL || activeFilter == ZuneSearchFilter.GENRES) && matchedGenres.isNotEmpty()

                LazyColumn(
                    contentPadding = PaddingValues(start = 20.dp, end = 12.dp, top = 4.dp, bottom = 28.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    if (isSpotifyActive && spotifyState.isSearchingCatalog) {
                        item(key = "zune_sp_searching") {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.padding(vertical = 8.dp)
                            ) {
                                CircularProgressIndicator(color = accentColor, modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                Text(
                                    text = "searching spotify catalog…",
                                    fontFamily = OpenSansFamily,
                                    fontSize = 13.sp,
                                    color = ZuneColors.TextSecondary
                                )
                            }
                        }
                    }

                    if (isSpotifyActive && spotifyResults.artists.isNotEmpty() &&
                        (activeFilter == ZuneSearchFilter.ALL || activeFilter == ZuneSearchFilter.ARTISTS)
                    ) {
                        item(key = "zune_sp_artists_h") {
                            ZuneSectionEyebrow(
                                text = "SPOTIFY ARTISTS",
                                color = accentColor,
                                modifier = Modifier.padding(top = 6.dp, bottom = 4.dp)
                            )
                        }
                        items(spotifyResults.artists, key = { "zsp_a_${it.id}" }) { artist ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 52.dp)
                                    .clickable {
                                        keyboardController?.hide()
                                        spotifyActions.onOpenArtist(artist)
                                    }
                                    .padding(vertical = 6.dp),
                                verticalArrangement = Arrangement.Center
                            ) {
                                Text(
                                    text = artist.name,
                                    fontFamily = OpenSansFamily,
                                    fontSize = 22.sp,
                                    fontWeight = FontWeight.Light,
                                    color = ZuneColors.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (artist.genres.isNotEmpty()) {
                                    Text(
                                        text = artist.genres.take(2).joinToString(" • ").lowercase(),
                                        fontFamily = OpenSansFamily,
                                        fontSize = 12.sp,
                                        color = ZuneColors.TextSecondary
                                    )
                                }
                            }
                        }
                    }

                    if (isSpotifyActive && spotifyResults.tracks.isNotEmpty() &&
                        (activeFilter == ZuneSearchFilter.ALL || activeFilter == ZuneSearchFilter.SONGS)
                    ) {
                        item(key = "zune_sp_tracks_h") {
                            ZuneSectionEyebrow(
                                text = "SPOTIFY SONGS",
                                color = accentColor,
                                modifier = Modifier.padding(top = 12.dp, bottom = 4.dp)
                            )
                        }
                        itemsIndexed(spotifyResults.tracks, key = { idx, t -> "zsp_t_${idx}_${t.uri}" }) { idx, track ->
                            ZuneSpotifyTrackRow(
                                track = track,
                                isPlaying = track.uri == currentPlayingTrackId,
                                isLiked = spotifyState.isUriSaved(track.uri),
                                accentColor = accentColor,
                                onClick = {
                                    keyboardController?.hide()
                                    spotifyActions.onPlayCatalogTracks(spotifyResults.tracks, idx, false)
                                },
                                onToggleLike = { spotifyActions.onToggleLikeTrack(track) }
                            )
                        }
                    }

                    if (isSpotifyActive && spotifyResults.albums.isNotEmpty() &&
                        (activeFilter == ZuneSearchFilter.ALL || activeFilter == ZuneSearchFilter.ALBUMS)
                    ) {
                        item(key = "zune_sp_albums_h") {
                            ZuneSectionEyebrow(
                                text = "SPOTIFY ALBUMS",
                                color = accentColor,
                                modifier = Modifier.padding(top = 12.dp, bottom = 4.dp)
                            )
                        }
                        items(spotifyResults.albums, key = { "zsp_al_${it.id}" }) { album ->
                            ZuneSearchAlbumRow(
                                albumName = album.name,
                                artistName = album.artists,
                                artworkUrl = album.imageUrl,
                                imageLoader = imageLoader,
                                onClick = {
                                    keyboardController?.hide()
                                    spotifyActions.onOpenAlbum(album)
                                }
                            )
                        }
                    }

                    if (isSpotifyActive && spotifyResults.playlists.isNotEmpty() && activeFilter == ZuneSearchFilter.ALL) {
                        item(key = "zune_sp_playlists_h") {
                            ZuneSectionEyebrow(
                                text = "SPOTIFY PLAYLISTS",
                                color = accentColor,
                                modifier = Modifier.padding(top = 12.dp, bottom = 4.dp)
                            )
                        }
                        items(spotifyResults.playlists, key = { "zsp_pl_${it.id}" }) { pl ->
                            ZuneSearchAlbumRow(
                                albumName = pl.name,
                                artistName = pl.ownerName.ifBlank { "${pl.totalTracks} songs" },
                                artworkUrl = pl.imageUrl,
                                imageLoader = imageLoader,
                                onClick = {
                                    keyboardController?.hide()
                                    spotifyActions.onOpenPlaylist(pl)
                                }
                            )
                        }
                    }

                    if (isYtMusicActive && ytMusicResults.isLoading) {
                        item(key = "zune_ytm_searching") {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.padding(vertical = 8.dp)
                            ) {
                                CircularProgressIndicator(color = accentColor, modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                Text(
                                    text = "searching youtube music…",
                                    fontFamily = OpenSansFamily,
                                    fontSize = 13.sp,
                                    color = ZuneColors.TextSecondary
                                )
                            }
                        }
                    }

                    if (isYtMusicActive && ytMusicResults.items.isNotEmpty()) {
                        val ytmHeader = when (ytMusicState.searchFilter) {
                            YtMusicSearchFilter.ALL -> "YOUTUBE MUSIC"
                            else -> "YOUTUBE MUSIC ${ytMusicState.searchFilter.label.uppercase()}"
                        }
                        item(key = "zune_ytm_results_h") {
                            ZuneSectionEyebrow(
                                text = ytmHeader,
                                color = accentColor,
                                modifier = Modifier.padding(top = 12.dp, bottom = 4.dp)
                            )
                        }
                        items(ytMusicResults.items, key = { "zytm_${it.id}" }) { item ->
                            when (item) {
                                is YtMusicShelfItem.Track -> ZuneSearchAlbumRow(
                                    albumName = item.title,
                                    artistName = item.subtitle,
                                    artworkUrl = item.thumbnailUrl,
                                    imageLoader = imageLoader,
                                    onClick = {
                                        keyboardController?.hide()
                                        ytMusicActions.onPlayTrack(item.track, null)
                                    }
                                )
                                is YtMusicShelfItem.Album -> ZuneSearchAlbumRow(
                                    albumName = item.title,
                                    artistName = item.subtitle,
                                    artworkUrl = item.thumbnailUrl,
                                    imageLoader = imageLoader,
                                    onClick = {
                                        keyboardController?.hide()
                                        ytMusicActions.onOpenAlbum(item.album.browseId)
                                    }
                                )
                                is YtMusicShelfItem.Artist -> Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 52.dp)
                                        .clickable {
                                            keyboardController?.hide()
                                            ytMusicActions.onOpenArtist(item.artist.browseId)
                                        }
                                        .padding(vertical = 6.dp),
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Text(
                                        text = item.title,
                                        fontFamily = OpenSansFamily,
                                        fontSize = 22.sp,
                                        fontWeight = FontWeight.Light,
                                        color = ZuneColors.TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (item.subtitle.isNotBlank()) {
                                        Text(
                                            text = item.subtitle.lowercase(),
                                            fontFamily = OpenSansFamily,
                                            fontSize = 12.sp,
                                            color = ZuneColors.TextSecondary
                                        )
                                    }
                                }
                                is YtMusicShelfItem.Playlist -> ZuneSearchAlbumRow(
                                    albumName = item.title,
                                    artistName = item.subtitle,
                                    artworkUrl = item.thumbnailUrl,
                                    imageLoader = imageLoader,
                                    onClick = {
                                        keyboardController?.hide()
                                        ytMusicActions.onOpenPlaylist(item.playlist.playlistId)
                                    }
                                )
                            }
                        }
                    }

                    if (showArtists) {
                        item(key = "header_artists") {
                            ZuneSectionEyebrow(
                                text = "ARTISTS",
                                color = accentColor,
                                modifier = Modifier.padding(top = 6.dp, bottom = 4.dp)
                            )
                        }
                        items(matchedArtists, key = { "artist_${it.name}" }) { artist ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 54.dp)
                                    .clickable {
                                        keyboardController?.hide()
                                        onOpenArtist(artist.name)
                                    }
                                    .padding(vertical = 6.dp)
                                    .testTag("zune_search_artist_${artist.name}"),
                                verticalArrangement = Arrangement.Center
                            ) {
                                Text(
                                    text = artist.name,
                                    fontFamily = OpenSansFamily,
                                    fontSize = 23.sp,
                                    fontWeight = FontWeight.Light,
                                    color = ZuneColors.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${artist.albumCount} albums • ${artist.trackCount} songs",
                                    fontFamily = OpenSansFamily,
                                    fontSize = 12.sp,
                                    color = ZuneColors.TextSecondary
                                )
                            }
                        }
                    }

                    if (showAlbums) {
                        item(key = "header_albums") {
                            ZuneSectionEyebrow(
                                text = "ALBUMS",
                                color = accentColor,
                                modifier = Modifier.padding(top = 14.dp, bottom = 6.dp)
                            )
                        }
                        items(matchedAlbums, key = { "album_${it.key}" }) { album ->
                            ZuneSearchAlbumRow(
                                albumName = album.name,
                                artistName = album.artist,
                                artworkUrl = album.artworkUrl,
                                imageLoader = imageLoader,
                                onClick = {
                                    keyboardController?.hide()
                                    onOpenAlbum(album.key)
                                },
                                modifier = Modifier.testTag("zune_search_album_${album.key}")
                            )
                        }
                    }

                    if (showSongs) {
                        item(key = "header_songs") {
                            ZuneSectionEyebrow(
                                text = "SONGS",
                                color = accentColor,
                                modifier = Modifier.padding(top = 14.dp, bottom = 4.dp)
                            )
                        }
                        itemsIndexed(matchedSongs, key = { _, t -> "song_${t.fileId}" }) { idx, track ->
                            ZuneTrackRow(
                                track = track,
                                isPlaying = track.fileId == currentPlayingTrackId,
                                accentColor = accentColor,
                                onClick = {
                                    keyboardController?.hide()
                                    onPlayTracks(matchedSongs, idx, false)
                                },
                                onToggleFavorite = { onToggleFavorite(track) }
                            )
                        }
                    }

                    if (showGenres) {
                        item(key = "header_genres") {
                            ZuneSectionEyebrow(
                                text = "GENRES",
                                color = accentColor,
                                modifier = Modifier.padding(top = 14.dp, bottom = 4.dp)
                            )
                        }
                        items(matchedGenres, key = { "genre_${it.name}" }) { genre ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 52.dp)
                                    .clickable {
                                        keyboardController?.hide()
                                        onOpenGenre(genre.name)
                                    }
                                    .padding(vertical = 6.dp)
                                    .testTag("zune_search_genre_${genre.name}"),
                                verticalArrangement = Arrangement.Center
                            ) {
                                Text(
                                    text = genre.name.lowercase(),
                                    fontFamily = OpenSansFamily,
                                    fontSize = 23.sp,
                                    fontWeight = FontWeight.Light,
                                    color = ZuneColors.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${genre.tracks.size} songs",
                                    fontFamily = OpenSansFamily,
                                    fontSize = 12.sp,
                                    color = ZuneColors.TextSecondary
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ZuneSearchAlbumRow(
    albumName: String,
    artistName: String,
    artworkUrl: String?,
    imageLoader: ImageLoader,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .clickable(onClick = onClick)
            .padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        CadenceArtwork(
            artworkUrl = artworkUrl,
            contentDescription = albumName,
            imageLoader = imageLoader,
            modifier = Modifier.size(50.dp),
            shape = RectangleShape,
            fallbackLabel = albumName
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = albumName,
                fontFamily = OpenSansFamily,
                fontSize = 17.sp,
                fontWeight = FontWeight.Normal,
                color = ZuneColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = artistName.lowercase(),
                fontFamily = OpenSansFamily,
                fontSize = 13.sp,
                color = ZuneColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

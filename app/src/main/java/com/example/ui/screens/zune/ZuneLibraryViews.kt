package com.example.ui.screens.zune

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.ImageLoader
import com.example.R
import com.example.data.local.TrackEntity
import com.example.data.repository.AlbumSummary
import com.example.data.repository.ArtistSummary
import com.example.data.repository.GenreSummary
import com.example.ui.CadenceLibraryState
import com.example.ui.components.CadenceArtwork
import com.example.ui.components.formatDuration
import com.example.ui.theme.OpenSansFamily
import com.example.ui.theme.SplineSansMonoFamily
import kotlinx.coroutines.launch

private val ZUNE_MUSIC_PIVOTS = listOf("artists", "albums", "songs", "genres", "favourites")
private val ZUNE_JUMP_LETTERS = listOf("#") + ('a'..'z').map { it.toString() }

private fun zuneGroupKey(label: String): String {
    val first = label.trim().firstOrNull()?.lowercaseChar() ?: return "#"
    return if (first in 'a'..'z') first.toString() else "#"
}

/**
 * Classic Zune HD Music Collection Pivot:
 * Oversized lowercase bleeding pivot headers ("artists  albums  songs  genres  favourites")
 * with swipeable HorizontalPager, hoisted scroll positions, and A-Z letter jump-grid.
 */
@Composable
internal fun ZuneMusicHubView(
    initialPivot: Int,
    libraryState: CadenceLibraryState,
    currentPlayingTrackId: String?,
    accentColor: Color,
    imageLoader: ImageLoader,
    artistsListState: LazyListState,
    albumsGridState: LazyGridState,
    songsListState: LazyListState,
    genresListState: LazyListState,
    favoritesListState: LazyListState,
    onPivotChanged: (Int) -> Unit,
    onBack: () -> Unit,
    onOpenArtist: (String) -> Unit,
    onOpenAlbum: (String) -> Unit,
    onOpenGenre: (String) -> Unit,
    onOpenSearch: () -> Unit,
    onOpenSettings: () -> Unit,
    onPlayTracks: (List<TrackEntity>, Int, Boolean) -> Unit,
    onToggleFavorite: (TrackEntity) -> Unit,
    onLongPressTrack: (TrackEntity) -> Unit = {},
    onLongPressAlbum: (AlbumSummary) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val pagerState = rememberPagerState(
        initialPage = initialPivot.coerceIn(0, ZUNE_MUSIC_PIVOTS.lastIndex),
        pageCount = { ZUNE_MUSIC_PIVOTS.size }
    )
    val scope = rememberCoroutineScope()
    val headerScroll = rememberScrollState()

    LaunchedEffect(pagerState.currentPage) {
        onPivotChanged(pagerState.currentPage)
        // Smoothly bring later pivot headers (genres / favourites) into view when selected
        val approxTargetPx = (pagerState.currentPage * 170).coerceAtLeast(0)
        headerScroll.animateScrollTo(approxTargetPx.coerceAtMost(headerScroll.maxValue))
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ZuneColors.Background)
            .statusBarsPadding()
            .testTag("zune_music_hub")
    ) {
        // Eyebrow back header + Search action
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 6.dp, end = 8.dp, top = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("zune_music_back")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.cd_back),
                        tint = Color.White,
                        modifier = Modifier.size(22.dp)
                    )
                }
                ZuneSectionEyebrow(text = "COLLECTION")
            }

            IconButton(
                onClick = onOpenSearch,
                modifier = Modifier.testTag("zune_hub_search_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Search,
                    contentDescription = stringResource(R.string.cd_search_library),
                    tint = Color.White,
                    modifier = Modifier.size(22.dp)
                )
            }
        }

        // Signature Zune HD Oversized Lowercase Pivot Header Bar (includes genres & favourites)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(headerScroll)
                .padding(start = 20.dp, end = 36.dp, bottom = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            ZUNE_MUSIC_PIVOTS.forEachIndexed { idx, label ->
                val isSelected = pagerState.currentPage == idx
                Text(
                    text = label,
                    fontFamily = OpenSansFamily,
                    fontSize = 38.sp,
                    fontWeight = FontWeight.Light,
                    letterSpacing = (-1.2).sp,
                    color = if (isSelected) ZuneColors.TextPrimary else ZuneColors.PivotInactive,
                    modifier = Modifier
                        .clickable { scope.launch { pagerState.animateScrollToPage(idx) } }
                        .padding(vertical = 2.dp)
                        .testTag("zune_pivot_$label")
                )
            }
        }

        if (libraryState.tracks.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "your collection is empty",
                        fontFamily = OpenSansFamily,
                        fontSize = 28.sp,
                        fontWeight = FontWeight.Light,
                        color = ZuneColors.TextPrimary
                    )
                    Text(
                        text = "open settings to scan local device music or pick folders.",
                        fontFamily = OpenSansFamily,
                        fontSize = 14.sp,
                        color = ZuneColors.TextSecondary
                    )
                    ZuneActionChip(
                        label = "open settings",
                        accentColor = accentColor,
                        isFilled = true,
                        onClick = onOpenSettings
                    )
                }
            }
            return@Column
        }

        HorizontalPager(
            state = pagerState,
            modifier = Modifier.weight(1f)
        ) { page ->
            when (page) {
                0 -> ZuneArtistsPivot(
                    artists = libraryState.artists,
                    listState = artistsListState,
                    imageLoader = imageLoader,
                    accentColor = accentColor,
                    onOpenArtist = onOpenArtist
                )
                1 -> ZuneAlbumsPivot(
                    albums = libraryState.albums,
                    gridState = albumsGridState,
                    imageLoader = imageLoader,
                    onOpenAlbum = onOpenAlbum,
                    onLongPressAlbum = onLongPressAlbum
                )
                2 -> ZuneSongsPivot(
                    tracks = libraryState.tracks,
                    listState = songsListState,
                    currentPlayingTrackId = currentPlayingTrackId,
                    accentColor = accentColor,
                    onPlayTracks = onPlayTracks,
                    onToggleFavorite = onToggleFavorite,
                    onLongPressTrack = onLongPressTrack
                )
                3 -> ZuneGenresPivot(
                    genres = libraryState.genres,
                    listState = genresListState,
                    onOpenGenre = onOpenGenre
                )
                4 -> ZuneFavoritesPivot(
                    tracks = libraryState.tracks,
                    listState = favoritesListState,
                    currentPlayingTrackId = currentPlayingTrackId,
                    accentColor = accentColor,
                    onPlayTracks = onPlayTracks,
                    onToggleFavorite = onToggleFavorite,
                    onLongPressTrack = onLongPressTrack
                )
            }
        }
    }
}

@Composable
private fun ZuneArtistsPivot(
    artists: List<ArtistSummary>,
    listState: LazyListState,
    imageLoader: ImageLoader,
    accentColor: Color,
    onOpenArtist: (String) -> Unit
) {
    val grouped = remember(artists) {
        artists.groupBy { zuneGroupKey(it.name) }
            .toSortedMap(compareBy<String> { if (it == "#") 0 else 1 }.thenBy { it })
    }
    val flatRows = remember(grouped) {
        buildList<Any> {
            grouped.forEach { (letter, list) ->
                add(letter)
                addAll(list)
            }
        }
    }
    val letterIndices = remember(flatRows) {
        buildMap<String, Int> {
            flatRows.forEachIndexed { idx, item ->
                if (item is String) put(item, idx)
            }
        }
    }

    val scope = rememberCoroutineScope()
    var showJumpGrid by remember { mutableStateOf(false) }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(flatRows, key = { item ->
                when (item) {
                    is String -> "header_$item"
                    is ArtistSummary -> "artist_${item.name}"
                    else -> item.hashCode()
                }
            }) { item ->
                when (item) {
                    is String -> {
                        // Iconic Zune HD square letter badge (tap to open A-Z Jump Grid)
                        Box(
                            modifier = Modifier
                                .padding(top = 12.dp, bottom = 4.dp)
                                .size(48.dp)
                                .border(1.5.dp, accentColor, RectangleShape)
                                .clickable { showJumpGrid = true }
                                .testTag("zune_letter_badge_$item"),
                            contentAlignment = Alignment.BottomStart
                        ) {
                            Text(
                                text = item,
                                fontFamily = OpenSansFamily,
                                fontSize = 24.sp,
                                fontWeight = FontWeight.Normal,
                                color = accentColor,
                                modifier = Modifier.padding(start = 8.dp, bottom = 4.dp)
                            )
                        }
                    }
                    is ArtistSummary -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp)
                                .clickable { onOpenArtist(item.name) }
                                .padding(vertical = 6.dp)
                                .testTag("zune_artist_row_${item.name}"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CadenceArtwork(
                                artworkUrl = item.artworkUrl,
                                contentDescription = item.name,
                                imageLoader = imageLoader,
                                modifier = Modifier.size(44.dp),
                                shape = CircleShape,
                                fallbackLabel = item.name
                            )
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
                                Text(
                                    text = item.name,
                                    fontFamily = OpenSansFamily,
                                    fontSize = 22.sp,
                                    fontWeight = FontWeight.Light,
                                    color = ZuneColors.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${item.albumCount} album${if (item.albumCount == 1) "" else "s"} • ${item.trackCount} song${if (item.trackCount == 1) "" else "s"}",
                                    fontFamily = OpenSansFamily,
                                    fontSize = 12.sp,
                                    color = ZuneColors.TextMuted
                                )
                            }
                        }
                    }
                }
            }
        }

        // Authentic Zune HD A-Z Alphabet Jump Grid overlay
        AnimatedVisibility(
            visible = showJumpGrid,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xF2000000))
                    .clickable { showJumpGrid = false }
                    .padding(horizontal = 20.dp, vertical = 12.dp)
                    .testTag("zune_alphabet_jump_grid")
            ) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(4),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(ZUNE_JUMP_LETTERS, key = { it }) { letter ->
                        val targetIdx = letterIndices[letter]
                        val isActive = targetIdx != null
                        Box(
                            modifier = Modifier
                                .aspectRatio(1f)
                                .background(if (isActive) accentColor else ZuneColors.Surface)
                                .then(
                                    if (isActive) {
                                        Modifier.clickable {
                                            showJumpGrid = false
                                            scope.launch { listState.scrollToItem(targetIdx!!) }
                                        }
                                    } else {
                                        Modifier
                                    }
                                )
                                .padding(10.dp),
                            contentAlignment = Alignment.BottomStart
                        ) {
                            Text(
                                text = letter,
                                fontFamily = OpenSansFamily,
                                fontSize = 28.sp,
                                fontWeight = FontWeight.Light,
                                color = if (isActive) Color.White else Color(0xFF383838)
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ZuneAlbumsPivot(
    albums: List<AlbumSummary>,
    gridState: LazyGridState,
    imageLoader: ImageLoader,
    onOpenAlbum: (String) -> Unit,
    onLongPressAlbum: (AlbumSummary) -> Unit
) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val columns = when {
            maxWidth >= 800.dp -> 4
            maxWidth >= 560.dp -> 3
            else -> 2
        }
        LazyVerticalGrid(
            state = gridState,
            columns = GridCells.Fixed(columns),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(albums, key = { it.key }) { album ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .combinedClickable(
                            onClick = { onOpenAlbum(album.key) },
                            onLongClick = {
                                if (album.tracks.any { it.isPlexTrack }) {
                                    onLongPressAlbum(album)
                                }
                            }
                        )
                        .testTag("zune_album_tile_${album.key}")
                ) {
                    CadenceArtwork(
                        artworkUrl = album.artworkUrl,
                        contentDescription = album.name,
                        imageLoader = imageLoader,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f),
                        shape = RectangleShape,
                        fallbackLabel = album.name
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = album.name,
                        fontFamily = OpenSansFamily,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Normal,
                        color = ZuneColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = album.artist.lowercase(),
                        fontFamily = OpenSansFamily,
                        fontSize = 12.sp,
                        color = ZuneColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun ZuneSongsPivot(
    tracks: List<TrackEntity>,
    listState: LazyListState,
    currentPlayingTrackId: String?,
    accentColor: Color,
    onPlayTracks: (List<TrackEntity>, Int, Boolean) -> Unit,
    onToggleFavorite: (TrackEntity) -> Unit,
    onLongPressTrack: (TrackEntity) -> Unit
) {
    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(start = 20.dp, end = 12.dp, top = 4.dp, bottom = 24.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item(key = "shuffle_all_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .clickable { onPlayTracks(tracks, 0, true) }
                    .padding(vertical = 8.dp)
                    .testTag("zune_songs_shuffle_all"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Shuffle,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = "shuffle all (${tracks.size})",
                    fontFamily = OpenSansFamily,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = accentColor
                )
            }
        }

        itemsIndexed(tracks, key = { _, track -> track.fileId }) { idx, track ->
            val isPlaying = track.fileId == currentPlayingTrackId
            ZuneTrackRow(
                track = track,
                isPlaying = isPlaying,
                accentColor = accentColor,
                onClick = { onPlayTracks(tracks, idx, false) },
                onLongClick = { if (track.isPlexTrack || track.isYtMusicTrack) onLongPressTrack(track) },
                onToggleFavorite = { onToggleFavorite(track) }
            )
        }
    }
}

@Composable
private fun ZuneGenresPivot(
    genres: List<GenreSummary>,
    listState: LazyListState,
    onOpenGenre: (String) -> Unit
) {
    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 24.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        items(genres, key = { it.name }) { genre ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 58.dp)
                    .clickable { onOpenGenre(genre.name) }
                    .padding(vertical = 8.dp)
                    .testTag("zune_genre_row_${genre.name}"),
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = genre.name.lowercase(),
                    fontFamily = OpenSansFamily,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Light,
                    color = ZuneColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${genre.trackCount} song${if (genre.trackCount == 1) "" else "s"}",
                    fontFamily = OpenSansFamily,
                    fontSize = 12.sp,
                    color = ZuneColors.TextMuted
                )
            }
        }
    }
}

@Composable
private fun ZuneFavoritesPivot(
    tracks: List<TrackEntity>,
    listState: LazyListState,
    currentPlayingTrackId: String?,
    accentColor: Color,
    onPlayTracks: (List<TrackEntity>, Int, Boolean) -> Unit,
    onToggleFavorite: (TrackEntity) -> Unit,
    onLongPressTrack: (TrackEntity) -> Unit
) {
    val favorites = remember(tracks) { tracks.filter { it.isFavorite } }
    if (favorites.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 32.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "no favourite songs yet",
                    fontFamily = OpenSansFamily,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Light,
                    color = ZuneColors.TextPrimary
                )
                Text(
                    text = "tap the heart icon on any song to pin it here.",
                    fontFamily = OpenSansFamily,
                    fontSize = 14.sp,
                    color = ZuneColors.TextSecondary
                )
            }
        }
        return
    }
    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(start = 20.dp, end = 12.dp, top = 4.dp, bottom = 24.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        itemsIndexed(favorites, key = { _, track -> track.fileId }) { idx, track ->
            ZuneTrackRow(
                track = track,
                isPlaying = track.fileId == currentPlayingTrackId,
                accentColor = accentColor,
                onClick = { onPlayTracks(favorites, idx, false) },
                onLongClick = { if (track.isPlexTrack || track.isYtMusicTrack) onLongPressTrack(track) },
                onToggleFavorite = { onToggleFavorite(track) }
            )
        }
    }
}

/**
 * Zune HD Artist Panorama Detail View:
 * Full-bleed darkened artist album art header fading into pure OLED black,
 * oversized lowercase artist title, horizontal album squares, and full tracklist.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ZuneArtistDetailView(
    artist: ArtistSummary?,
    listState: LazyListState = rememberLazyListState(),
    currentPlayingTrackId: String?,
    accentColor: Color,
    imageLoader: ImageLoader,
    onBack: () -> Unit,
    onOpenAlbum: (String) -> Unit,
    onPlayTracks: (List<TrackEntity>, Int, Boolean) -> Unit,
    onToggleFavorite: (TrackEntity) -> Unit,
    onLongPressTrack: (TrackEntity) -> Unit = {},
    onLongPressAlbum: (AlbumSummary) -> Unit = {},
    modifier: Modifier = Modifier
) {
    if (artist == null) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(ZuneColors.Background),
            contentAlignment = Alignment.Center
        ) {
            Text("artist not found", color = ZuneColors.TextSecondary, fontFamily = OpenSansFamily)
        }
        return
    }

    val heroArtUrl = artist.albums.firstOrNull { !it.artworkUrl.isNullOrBlank() }?.artworkUrl

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ZuneColors.Background)
            .testTag("zune_artist_detail")
    ) {
        // Atmospheric artist backdrop at top
        if (heroArtUrl != null) {
            CadenceArtwork(
                artworkUrl = heroArtUrl,
                contentDescription = "",
                imageLoader = imageLoader,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(270.dp)
                    .alpha(0.35f),
                shape = RectangleShape,
                fallbackLabel = artist.name
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(270.dp)
                    .background(
                        Brush.verticalGradient(
                            0f to Color(0x88000000),
                            0.6f to Color(0xBB000000),
                            1f to ZuneColors.Background
                        )
                    )
            )
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            contentPadding = PaddingValues(bottom = 28.dp)
        ) {
            item(key = "artist_header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 6.dp, end = 16.dp, top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("zune_artist_back")) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back),
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    ZuneSectionEyebrow(text = "ARTIST")
                }

                Column(
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = artist.name.lowercase(),
                        fontFamily = OpenSansFamily,
                        fontSize = 42.sp,
                        fontWeight = FontWeight.Light,
                        lineHeight = 46.sp,
                        letterSpacing = (-1.2).sp,
                        color = ZuneColors.TextPrimary
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        ZuneActionChip(
                            label = "play all",
                            accentColor = accentColor,
                            isFilled = true,
                            onClick = { onPlayTracks(artist.tracks, 0, false) }
                        )
                        ZuneActionChip(
                            label = "shuffle",
                            accentColor = accentColor,
                            isFilled = false,
                            onClick = { onPlayTracks(artist.tracks, 0, true) }
                        )
                    }
                }
            }

            if (artist.albums.isNotEmpty()) {
                item(key = "artist_albums_section") {
                    Column(modifier = Modifier.padding(top = 14.dp, bottom = 10.dp)) {
                        ZuneSectionEyebrow(
                            text = "ALBUMS (${artist.albums.size})",
                            color = accentColor,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
                        )
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 20.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(artist.albums, key = { it.key }) { album ->
                                Column(
                                    modifier = Modifier
                                        .width(142.dp)
                                        .combinedClickable(
                                            onClick = { onOpenAlbum(album.key) },
                                            onLongClick = {
                                                if (album.tracks.any { it.isPlexTrack }) {
                                                    onLongPressAlbum(album)
                                                }
                                            }
                                        )
                                ) {
                                    CadenceArtwork(
                                        artworkUrl = album.artworkUrl,
                                        contentDescription = album.name,
                                        imageLoader = imageLoader,
                                        modifier = Modifier.size(142.dp),
                                        shape = RectangleShape,
                                        fallbackLabel = album.name
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = album.name,
                                        fontFamily = OpenSansFamily,
                                        fontSize = 14.sp,
                                        color = ZuneColors.TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    album.year?.let { yr ->
                                        Text(
                                            text = yr.toString(),
                                            fontFamily = SplineSansMonoFamily,
                                            fontSize = 11.sp,
                                            color = ZuneColors.TextMuted
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item(key = "artist_songs_heading") {
                ZuneSectionEyebrow(
                    text = "SONGS (${artist.tracks.size})",
                    color = accentColor,
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 4.dp)
                )
            }

            itemsIndexed(artist.tracks, key = { _, t -> t.fileId }) { idx, track ->
                Box(modifier = Modifier.padding(start = 20.dp, end = 12.dp)) {
                    ZuneTrackRow(
                        track = track,
                        isPlaying = track.fileId == currentPlayingTrackId,
                        accentColor = accentColor,
                        onClick = { onPlayTracks(artist.tracks, idx, false) },
                        onLongClick = { if (track.isPlexTrack || track.isYtMusicTrack) onLongPressTrack(track) },
                        onToggleFavorite = { onToggleFavorite(track) }
                    )
                }
            }
        }
    }
}

/**
 * Zune HD Album Detail View.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ZuneAlbumDetailView(
    album: AlbumSummary?,
    listState: LazyListState = rememberLazyListState(),
    currentPlayingTrackId: String?,
    accentColor: Color,
    imageLoader: ImageLoader,
    onBack: () -> Unit,
    onOpenArtist: (String) -> Unit,
    onPlayTracks: (List<TrackEntity>, Int, Boolean) -> Unit,
    onToggleFavorite: (TrackEntity) -> Unit,
    onLongPressTrack: (TrackEntity) -> Unit = {},
    onLongPressAlbum: (AlbumSummary) -> Unit = {},
    modifier: Modifier = Modifier
) {
    if (album == null) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(ZuneColors.Background),
            contentAlignment = Alignment.Center
        ) {
            Text("album not found", color = ZuneColors.TextSecondary, fontFamily = OpenSansFamily)
        }
        return
    }

    LazyColumn(
        state = listState,
        modifier = modifier
            .fillMaxSize()
            .background(ZuneColors.Background)
            .statusBarsPadding()
            .testTag("zune_album_detail"),
        contentPadding = PaddingValues(bottom = 28.dp)
    ) {
        item(key = "album_top") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 6.dp, end = 16.dp, top = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("zune_album_back")) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.cd_back),
                        tint = Color.White,
                        modifier = Modifier.size(22.dp)
                    )
                }
                ZuneSectionEyebrow(text = "ALBUM")
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.Top
            ) {
                CadenceArtwork(
                    artworkUrl = album.artworkUrl,
                    contentDescription = album.name,
                    imageLoader = imageLoader,
                    modifier = Modifier
                        .size(124.dp)
                        .combinedClickable(
                            onClick = { onPlayTracks(album.tracks, 0, false) },
                            onLongClick = {
                                if (album.tracks.any { it.isPlexTrack }) {
                                    onLongPressAlbum(album)
                                }
                            }
                        ),
                    shape = RectangleShape,
                    fallbackLabel = album.name
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = album.name,
                        fontFamily = OpenSansFamily,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Light,
                        lineHeight = 29.sp,
                        color = ZuneColors.TextPrimary,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = album.artist.lowercase(),
                        fontFamily = OpenSansFamily,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = accentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .clickable { onOpenArtist(album.artist) }
                            .padding(vertical = 2.dp)
                    )
                    val meta = buildString {
                        album.year?.let { append("$it • ") }
                        if (album.discCount > 1) append("${album.discCount} discs • ")
                        append("${album.trackCount} songs")
                    }
                    Text(
                        text = meta,
                        fontFamily = OpenSansFamily,
                        fontSize = 12.sp,
                        color = ZuneColors.TextMuted
                    )
                }
            }

            Row(
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ZuneActionChip(
                    label = "play",
                    accentColor = accentColor,
                    isFilled = true,
                    onClick = { onPlayTracks(album.tracks, 0, false) }
                )
                ZuneActionChip(
                    label = "shuffle",
                    accentColor = accentColor,
                    isFilled = false,
                    onClick = { onPlayTracks(album.tracks, 0, true) }
                )
            }
        }

        val discGroups = album.tracks
            .withIndex()
            .groupBy { it.value.discNumber?.takeIf { d -> d > 0 } ?: 1 }

        discGroups.entries.forEachIndexed { discIdx, (discNum, discTracks) ->
            if (album.showsDiscHeaders) {
                item(key = "zune_disc_header_$discNum") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                start = 20.dp,
                                end = 20.dp,
                                top = if (discIdx == 0) 6.dp else 18.dp,
                                bottom = 4.dp
                            )
                            .testTag("zune_album_disc_header_$discNum"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "DISC $discNum",
                            fontFamily = OpenSansFamily,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.6.sp,
                            color = accentColor
                        )
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(1.dp)
                                .background(Color.White.copy(alpha = 0.14f))
                        )
                    }
                }
            }

            items(discTracks, key = { it.value.fileId }) { indexed ->
                val idx = indexed.index
                val track = indexed.value
                Box(modifier = Modifier.padding(start = 20.dp, end = 12.dp)) {
                    ZuneTrackRow(
                        track = track,
                        trackNumber = track.trackNumber ?: (idx + 1),
                        isPlaying = track.fileId == currentPlayingTrackId,
                        accentColor = accentColor,
                        onClick = { onPlayTracks(album.tracks, idx, false) },
                        onLongClick = { if (track.isPlexTrack || track.isYtMusicTrack) onLongPressTrack(track) },
                        onToggleFavorite = { onToggleFavorite(track) }
                    )
                }
            }
        }
    }
}

/**
 * Zune HD Genre Detail View.
 */
@Composable
internal fun ZuneGenreDetailView(
    genre: GenreSummary?,
    listState: LazyListState = rememberLazyListState(),
    currentPlayingTrackId: String?,
    accentColor: Color,
    onBack: () -> Unit,
    onPlayTracks: (List<TrackEntity>, Int, Boolean) -> Unit,
    onToggleFavorite: (TrackEntity) -> Unit,
    onLongPressTrack: (TrackEntity) -> Unit = {},
    modifier: Modifier = Modifier
) {
    if (genre == null) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(ZuneColors.Background),
            contentAlignment = Alignment.Center
        ) {
            Text("genre not found", color = ZuneColors.TextSecondary, fontFamily = OpenSansFamily)
        }
        return
    }

    LazyColumn(
        state = listState,
        modifier = modifier
            .fillMaxSize()
            .background(ZuneColors.Background)
            .statusBarsPadding(),
        contentPadding = PaddingValues(bottom = 28.dp)
    ) {
        item(key = "genre_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 6.dp, end = 16.dp, top = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("zune_genre_back")) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.cd_back),
                        tint = Color.White,
                        modifier = Modifier.size(22.dp)
                    )
                }
                ZuneSectionEyebrow(text = "GENRE")
            }

            Column(
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = genre.name.lowercase(),
                    fontFamily = OpenSansFamily,
                    fontSize = 42.sp,
                    fontWeight = FontWeight.Light,
                    letterSpacing = (-1.2).sp,
                    color = ZuneColors.TextPrimary
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ZuneActionChip(
                        label = "play all",
                        accentColor = accentColor,
                        isFilled = true,
                        onClick = { onPlayTracks(genre.tracks, 0, false) }
                    )
                    ZuneActionChip(
                        label = "shuffle",
                        accentColor = accentColor,
                        isFilled = false,
                        onClick = { onPlayTracks(genre.tracks, 0, true) }
                    )
                }
            }
        }

        itemsIndexed(genre.tracks, key = { _, t -> t.fileId }) { idx, track ->
            Box(modifier = Modifier.padding(start = 20.dp, end = 12.dp)) {
                ZuneTrackRow(
                    track = track,
                    isPlaying = track.fileId == currentPlayingTrackId,
                    accentColor = accentColor,
                    onClick = { onPlayTracks(genre.tracks, idx, false) },
                    onLongClick = { if (track.isPlexTrack || track.isYtMusicTrack) onLongPressTrack(track) },
                    onToggleFavorite = { onToggleFavorite(track) }
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ZuneTrackRow(
    track: TrackEntity,
    isPlaying: Boolean,
    accentColor: Color,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    trackNumber: Int? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (isPlaying) {
            Icon(
                imageVector = Icons.Filled.Equalizer,
                contentDescription = stringResource(R.string.cd_now_playing_equalizer),
                tint = accentColor,
                modifier = Modifier.size(18.dp)
            )
        } else if (trackNumber != null) {
            Text(
                text = trackNumber.toString().padStart(2, '0'),
                fontFamily = SplineSansMonoFamily,
                fontSize = 12.sp,
                color = ZuneColors.TextMuted,
                textAlign = TextAlign.End,
                modifier = Modifier.width(22.dp)
            )
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title,
                fontFamily = OpenSansFamily,
                fontSize = 18.sp,
                fontWeight = if (isPlaying) FontWeight.SemiBold else FontWeight.Light,
                color = if (isPlaying) accentColor else ZuneColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val metaText = buildString {
                append(track.artist.lowercase())
                append(" • ")
                append(formatDuration(track.durationMs))
                if (track.isDownloadedPlexTrack) append(" • offline")
            }
            Text(
                text = metaText,
                fontFamily = OpenSansFamily,
                fontSize = 12.sp,
                color = ZuneColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        IconButton(onClick = onToggleFavorite) {
            Icon(
                imageVector = if (track.isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                contentDescription = stringResource(R.string.cd_favorite),
                tint = if (track.isFavorite) accentColor else ZuneColors.TextMuted,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

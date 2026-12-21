package com.example.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Album
import androidx.compose.material.icons.outlined.DownloadDone
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Shuffle
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.ImageLoader
import com.example.data.local.PersistedHomePicks
import com.example.data.local.TrackEntity
import com.example.data.repository.AlbumSummary
import com.example.data.repository.ArtistSummary
import com.example.data.repository.CadenceRepository
import com.example.data.repository.GenreSummary
import com.example.spotify.SpotifyDiscoveryActions
import com.example.spotify.SpotifyUiState
import com.example.ui.CadenceLibraryState
import com.example.ui.components.CadenceArtwork
import com.example.ui.screens.spotify.SpotifyHomeContent
import kotlin.random.Random

/**
 * Mixed recently played entry supporting Songs, Albums, and Artists derived from playback history.
 */
@Immutable
sealed interface RecentlyPlayedEntry {
    val key: String

    @Immutable
    data class Song(
        val track: TrackEntity,
        val recentTrackIndex: Int
    ) : RecentlyPlayedEntry {
        override val key: String get() = "rp_song_${track.fileId}"
    }

    @Immutable
    data class Album(
        val album: AlbumSummary
    ) : RecentlyPlayedEntry {
        override val key: String get() = "rp_album_${album.key}"
    }

    @Immutable
    data class Artist(
        val artist: ArtistSummary
    ) : RecentlyPlayedEntry {
        override val key: String get() = "rp_artist_${artist.name}"
    }
}

/**
 * Deterministic random picks keyed ONLY on catalog content and [shuffleSeed] — never on
 * recently played history — so playing a song never reshuffles Rediscover Songs, Random Albums,
 * or Random Artists.
 */
@Immutable
data class HomeRandomPicks(
    val randomAlbums: List<AlbumSummary>,
    val randomArtists: List<ArtistSummary>,
    val rediscoverTracks: List<TrackEntity>
)

@Immutable
data class HomeStaticShelves(
    val favoriteTracks: List<TrackEntity>,
    val recentlyAddedAlbums: List<AlbumSummary>,
    val featuredGenres: List<GenreSummary>,
    val offlineAlbums: List<AlbumSummary>
)

fun buildHomeRandomPicks(
    tracks: List<TrackEntity>,
    albums: List<AlbumSummary>,
    artists: List<ArtistSummary>,
    shuffleSeed: Int
): HomeRandomPicks {
    val albumRng = Random(shuffleSeed * 31 + 17)
    val artistRng = Random(shuffleSeed * 47 + 89)
    val trackRng = Random(shuffleSeed * 73 + 131)

    return HomeRandomPicks(
        randomAlbums = albums.shuffled(albumRng).take(12),
        randomArtists = artists.shuffled(artistRng).take(12),
        rediscoverTracks = tracks.shuffled(trackRng).take(8)
    )
}

/**
 * Resolves persisted Home pick IDs against the current library catalog so app launch renders
 * the exact same picks stably without reshuffling as local/cloud caches hydrate.
 */
fun resolveHomeRandomPicks(
    persisted: PersistedHomePicks,
    tracks: List<TrackEntity>,
    albums: List<AlbumSummary>,
    artists: List<ArtistSummary>
): HomeRandomPicks {
    if (tracks.isEmpty() && albums.isEmpty() && artists.isEmpty()) {
        return HomeRandomPicks(emptyList(), emptyList(), emptyList())
    }
    val albumsByKey = albums.associateBy { it.key }
    val artistsByKey = artists.associateBy { CadenceRepository.normalizeArtistKey(it.name) }
    val tracksById = tracks.associateBy { it.fileId }

    val savedAlbums = persisted.randomAlbumKeys.mapNotNull { albumsByKey[it] }
    val savedArtists = persisted.randomArtistNames.mapNotNull {
        artistsByKey[CadenceRepository.normalizeArtistKey(it)]
    }
    val savedTracks = persisted.rediscoverTrackIds.mapNotNull { tracksById[it] }

    val fallback by lazy {
        buildHomeRandomPicks(tracks, albums, artists, persisted.shuffleSeed)
    }
    return HomeRandomPicks(
        randomAlbums = savedAlbums.ifEmpty { fallback.randomAlbums },
        randomArtists = savedArtists.ifEmpty { fallback.randomArtists },
        rediscoverTracks = savedTracks.ifEmpty { fallback.rediscoverTracks }
    )
}

fun buildHomeStaticShelves(
    tracks: List<TrackEntity>,
    albums: List<AlbumSummary>,
    genres: List<GenreSummary>
): HomeStaticShelves {
    val favoriteTracks = tracks.filter { it.isFavorite }.take(16)
    val recentlyAddedAlbums = albums
        .sortedByDescending { album ->
            album.tracks.maxOfOrNull { it.modifiedTime } ?: (album.year?.toString() ?: "")
        }
        .take(12)
    val offlineAlbums = albums
        .filter { album -> album.tracks.any { it.isDownloadedPlexTrack } }
        .take(10)
    val featuredGenres = genres
        .sortedByDescending { it.trackCount }
        .take(10)
    return HomeStaticShelves(
        favoriteTracks = favoriteTracks,
        recentlyAddedAlbums = recentlyAddedAlbums,
        featuredGenres = featuredGenres,
        offlineAlbums = offlineAlbums
    )
}

fun buildRecentlyPlayedEntries(
    recentTracks: List<TrackEntity>,
    albums: List<AlbumSummary>,
    artists: List<ArtistSummary>,
    maxItems: Int = 15
): List<RecentlyPlayedEntry> {
    if (recentTracks.isEmpty()) return emptyList()

    val albumsByKey = albums.associateBy { it.key }
    val albumsByName = albums.associateBy { it.name.trim().lowercase() }
    val artistsByKey = artists.associateBy { CadenceRepository.normalizeArtistKey(it.name) }

    val seenAlbumKeys = HashSet<String>()
    val seenArtistKeys = HashSet<String>()
    val recentAlbums = ArrayList<RecentlyPlayedEntry.Album>()
    val recentArtists = ArrayList<RecentlyPlayedEntry.Artist>()
    val recentSongs = ArrayList<RecentlyPlayedEntry.Song>(recentTracks.size)

    recentTracks.forEachIndexed { idx, track ->
        recentSongs.add(RecentlyPlayedEntry.Song(track = track, recentTrackIndex = idx))

        val primaryArtist = CadenceRepository.primaryArtistFor(track)
        val expectedAlbumKey = CadenceRepository.albumKeyFor(primaryArtist, track.album)
        val matchedAlbum = albumsByKey[expectedAlbumKey]
            ?: albumsByName[track.album.trim().lowercase()]
        if (matchedAlbum != null && seenAlbumKeys.add(matchedAlbum.key)) {
            recentAlbums.add(RecentlyPlayedEntry.Album(matchedAlbum))
        }

        val artistKey = CadenceRepository.normalizeArtistKey(primaryArtist)
        val matchedArtist = artistsByKey[artistKey]
            ?: artistsByKey[CadenceRepository.normalizeArtistKey(track.artist)]
        if (matchedArtist != null && seenArtistKeys.add(CadenceRepository.normalizeArtistKey(matchedArtist.name))) {
            recentArtists.add(RecentlyPlayedEntry.Artist(matchedArtist))
        }
    }

    val combined = ArrayList<RecentlyPlayedEntry>(maxItems)
    val maxRounds = maxOf(recentSongs.size, recentAlbums.size, recentArtists.size)
    for (i in 0 until maxRounds) {
        if (combined.size >= maxItems) break
        recentSongs.getOrNull(i)?.let { combined.add(it) }
        if (combined.size >= maxItems) break
        recentAlbums.getOrNull(i)?.let { combined.add(it) }
        if (combined.size >= maxItems) break
        recentArtists.getOrNull(i)?.let { combined.add(it) }
    }
    return combined
}

private enum class AndroidHomeSubMode(val label: String) {
    FOR_YOU("For You"),
    SPOTIFY("Spotify")
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LibraryHomeContent(
    state: CadenceLibraryState,
    currentTrackId: String?,
    spotifyState: SpotifyUiState,
    isSpotifyActive: Boolean,
    spotifyActions: SpotifyDiscoveryActions,
    imageLoader: ImageLoader,
    listState: LazyListState,
    onOpenAlbum: (String) -> Unit,
    onOpenArtist: (String) -> Unit,
    onPlayTracks: (List<TrackEntity>, Int, Boolean) -> Unit,
    onLongPressAlbum: (AlbumSummary) -> Unit,
    onLongPressTrack: (TrackEntity) -> Unit,
    onToggleFavorite: (TrackEntity) -> Unit,
    onChooseFolders: () -> Unit,
    onScanAllAudio: () -> Unit,
    onReshuffleHome: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var subMode by rememberSaveable { mutableStateOf(AndroidHomeSubMode.FOR_YOU) }

    val effectiveSubMode = if (isSpotifyActive) subMode else AndroidHomeSubMode.FOR_YOU
    val randomPicks = state.homeRandomPicks
    val staticShelves = state.homeStaticShelves
    val recentlyPlayedEntries = state.recentlyPlayedEntries
    val rediscoverPreview = remember(randomPicks) {
        randomPicks.rediscoverTracks.take(5)
    }
    val favoritesPreview = remember(staticShelves) {
        staticShelves.favoriteTracks.take(10)
    }

    // Hoisted horizontal shelf scroll states so vertical scrolling never recreates LazyListState
    val recentlyPlayedRowState = remember { LazyListState() }
    val randomAlbumsRowState = remember { LazyListState() }
    val randomArtistsRowState = remember { LazyListState() }
    val genresRowState = remember { LazyListState() }
    val favoritesRowState = remember { LazyListState() }
    val recentlyAddedRowState = remember { LazyListState() }
    val offlineRowState = remember { LazyListState() }

    if (effectiveSubMode == AndroidHomeSubMode.SPOTIFY && isSpotifyActive) {
        Column(modifier = modifier.fillMaxSize()) {
            HomeSubModeRow(
                selected = effectiveSubMode,
                onSelect = { subMode = it },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
            )
            SpotifyHomeContent(
                spotifyState = spotifyState,
                currentTrackId = currentTrackId,
                imageLoader = imageLoader,
                actions = spotifyActions,
                modifier = Modifier.weight(1f)
            )
        }
        return
    }

    if (state.tracks.isEmpty()) {
        Column(modifier = modifier.fillMaxSize()) {
            if (isSpotifyActive) {
                HomeSubModeRow(
                    selected = effectiveSubMode,
                    onSelect = { subMode = it },
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 24.dp, vertical = 32.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(76.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.LibraryMusic,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                    Text(
                        text = "Your Home Feed Awaits",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = "Scan local audio or connect a music server in Settings to see recently played songs, random albums, and artists here.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        FilledTonalButton(
                            onClick = onScanAllAudio,
                            modifier = Modifier.testTag("home_empty_scan_button")
                        ) {
                            Text("Scan Music")
                        }
                        TextButton(
                            onClick = onChooseFolders,
                            modifier = Modifier.testTag("home_empty_folders_button")
                        ) {
                            Text("Choose Folders")
                        }
                    }
                }
            }
        }
        return
    }

    val cardShape14 = remember { RoundedCornerShape(14.dp) }
    val cardShape12 = remember { RoundedCornerShape(12.dp) }
    val cardShape16 = remember { RoundedCornerShape(16.dp) }
    val cardShape20 = remember { RoundedCornerShape(20.dp) }
    val thumbShape10 = remember { RoundedCornerShape(10.dp) }

    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(top = 6.dp, bottom = 112.dp),
        modifier = modifier
            .fillMaxSize()
            .testTag("android_home_list")
    ) {
        if (isSpotifyActive) {
            item(key = "home_submode_row", contentType = "submode") {
                HomeSubModeRow(
                    selected = effectiveSubMode,
                    onSelect = { subMode = it },
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp)
                )
            }
        }

        // 1. Quick Mix Hero Strip
        item(key = "home_quick_mix", contentType = "quick_mix") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, bottom = 22.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Shuffle All Card
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(cardShape20)
                        .background(MaterialTheme.colorScheme.primaryContainer)
                        .clickable { onPlayTracks(state.tracks, 0, true) }
                        .padding(horizontal = 14.dp, vertical = 14.dp)
                        .testTag("home_shuffle_all_card"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Shuffle,
                            contentDescription = "Shuffle all songs",
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Shuffle All",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${state.tracks.size} songs",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f),
                            maxLines = 1
                        )
                    }
                }

                // Secondary quick card: Favourites Mix or Surprise Album
                val favs = staticShelves.favoriteTracks
                val surpriseAlbum = randomPicks.randomAlbums.firstOrNull()
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(cardShape20)
                        .background(MaterialTheme.colorScheme.secondaryContainer)
                        .clickable {
                            when {
                                favs.isNotEmpty() -> onPlayTracks(favs, 0, true)
                                surpriseAlbum != null -> onPlayTracks(surpriseAlbum.tracks, 0, false)
                            }
                        }
                        .padding(horizontal = 14.dp, vertical = 14.dp)
                        .testTag("home_secondary_mix_card"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.secondary),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (favs.isNotEmpty()) Icons.Filled.Favorite else Icons.Outlined.Album,
                            contentDescription = if (favs.isNotEmpty()) "Play favourites" else "Surprise album",
                            tint = MaterialTheme.colorScheme.onSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (favs.isNotEmpty()) "Favourites Mix" else "Surprise Album",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (favs.isNotEmpty()) {
                                "${favs.size} loved"
                            } else {
                                surpriseAlbum?.name ?: "Pick one"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.78f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // 2. Recently Played (Songs, Albums, and Artists)
        if (recentlyPlayedEntries.isNotEmpty()) {
            item(key = "home_recently_played_header", contentType = "section_header") {
                HomeSectionHeader(
                    title = "Recently Played",
                    actionLabel = "Play songs",
                    onAction = { onPlayTracks(state.recentlyPlayedTracks, 0, false) }
                )
            }
            item(key = "home_recently_played_row", contentType = "recent_shelf") {
                LazyRow(
                    state = recentlyPlayedRowState,
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp, bottom = 22.dp)
                        .height(186.dp)
                ) {
                    items(
                        items = recentlyPlayedEntries,
                        key = { it.key },
                        contentType = {
                            when (it) {
                                is RecentlyPlayedEntry.Song -> "rp_song"
                                is RecentlyPlayedEntry.Album -> "rp_album"
                                is RecentlyPlayedEntry.Artist -> "rp_artist"
                            }
                        }
                    ) { entry ->
                        when (entry) {
                            is RecentlyPlayedEntry.Song -> {
                                val track = entry.track
                                val isCurrent = track.fileId == currentTrackId
                                Column(
                                    modifier = Modifier
                                        .width(134.dp)
                                        .clip(cardShape14)
                                        .combinedClickable(
                                            onClick = { onPlayTracks(state.recentlyPlayedTracks, entry.recentTrackIndex, false) },
                                            onLongClick = { onLongPressTrack(track) }
                                        )
                                ) {
                                    Box(modifier = Modifier.size(134.dp)) {
                                        CadenceArtwork(
                                            artworkUrl = track.artworkUrl,
                                            contentDescription = track.title,
                                            imageLoader = imageLoader,
                                            modifier = Modifier.fillMaxSize(),
                                            shape = cardShape14,
                                            fallbackLabel = track.album,
                                            decodeSizePx = 288
                                        )
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.BottomEnd)
                                                .padding(6.dp)
                                                .size(28.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    if (isCurrent) {
                                                        MaterialTheme.colorScheme.primary
                                                    } else {
                                                        MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.9f)
                                                    }
                                                ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = if (isCurrent) Icons.Filled.Equalizer else Icons.Filled.PlayArrow,
                                                contentDescription = if (isCurrent) "Now playing" else "Play song",
                                                tint = if (isCurrent) {
                                                    MaterialTheme.colorScheme.onPrimary
                                                } else {
                                                    MaterialTheme.colorScheme.onSurface
                                                },
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                    Spacer(Modifier.height(8.dp))
                                    Text(
                                        text = track.title,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                                        color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "Song • ${track.artist}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            is RecentlyPlayedEntry.Album -> {
                                val album = entry.album
                                Column(
                                    modifier = Modifier
                                        .width(134.dp)
                                        .clip(cardShape14)
                                        .combinedClickable(
                                            onClick = { onOpenAlbum(album.key) },
                                            onLongClick = { onLongPressAlbum(album) }
                                        )
                                ) {
                                    CadenceArtwork(
                                        artworkUrl = album.artworkUrl,
                                        contentDescription = album.name,
                                        imageLoader = imageLoader,
                                        modifier = Modifier.size(134.dp),
                                        shape = cardShape14,
                                        fallbackLabel = album.name,
                                        decodeSizePx = 288
                                    )
                                    Spacer(Modifier.height(8.dp))
                                    Text(
                                        text = album.name,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "Album • ${album.artist}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            is RecentlyPlayedEntry.Artist -> {
                                val artist = entry.artist
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier
                                        .width(126.dp)
                                        .clip(cardShape14)
                                        .clickable { onOpenArtist(artist.name) }
                                ) {
                                    CadenceArtwork(
                                        artworkUrl = artist.artworkUrl,
                                        contentDescription = artist.name,
                                        imageLoader = imageLoader,
                                        modifier = Modifier.size(126.dp),
                                        shape = CircleShape,
                                        fallbackLabel = artist.name,
                                        decodeSizePx = 288
                                    )
                                    Spacer(Modifier.height(8.dp))
                                    Text(
                                        text = artist.name,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.Center
                                    )
                                    Text(
                                        text = "Artist",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 3. Random Albums
        if (randomPicks.randomAlbums.isNotEmpty()) {
            item(key = "home_random_albums_header", contentType = "section_header") {
                HomeSectionHeader(
                    title = "Random Albums",
                    actionLabel = "Reshuffle",
                    actionIcon = Icons.Outlined.Refresh,
                    onAction = onReshuffleHome,
                    actionTag = "home_reshuffle_albums_button"
                )
            }
            item(key = "home_random_albums_row", contentType = "album_shelf") {
                LazyRow(
                    state = randomAlbumsRowState,
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp, bottom = 22.dp)
                        .height(198.dp)
                ) {
                    items(
                        items = randomPicks.randomAlbums,
                        key = { "rand_alb_${it.key}" },
                        contentType = { "home_album_card" }
                    ) { album ->
                        HomeAlbumCard(
                            album = album,
                            imageLoader = imageLoader,
                            onClick = { onOpenAlbum(album.key) },
                            onLongClick = { onLongPressAlbum(album) }
                        )
                    }
                }
            }
        }

        // 4. Random Artists
        if (randomPicks.randomArtists.isNotEmpty()) {
            item(key = "home_random_artists_header", contentType = "section_header") {
                HomeSectionHeader(
                    title = "Random Artists",
                    actionLabel = "Reshuffle",
                    actionIcon = Icons.Outlined.Refresh,
                    onAction = onReshuffleHome
                )
            }
            item(key = "home_random_artists_row", contentType = "artist_shelf") {
                LazyRow(
                    state = randomArtistsRowState,
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp, bottom = 22.dp)
                        .height(152.dp)
                ) {
                    items(
                        items = randomPicks.randomArtists,
                        key = { "rand_art_${it.name}" },
                        contentType = { "home_artist_card" }
                    ) { artist ->
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .width(106.dp)
                                .clip(cardShape16)
                                .clickable { onOpenArtist(artist.name) }
                                .padding(vertical = 4.dp)
                        ) {
                            CadenceArtwork(
                                artworkUrl = artist.artworkUrl,
                                contentDescription = artist.name,
                                imageLoader = imageLoader,
                                modifier = Modifier.size(96.dp),
                                shape = CircleShape,
                                fallbackLabel = artist.name,
                                decodeSizePx = 288
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = artist.name,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = "${artist.albumCount} albums",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        // 5. Rediscover / Forgotten Gems (flattened directly into LazyColumn for smooth per-row virtualization)
        if (rediscoverPreview.isNotEmpty()) {
            item(key = "home_rediscover_header", contentType = "section_header") {
                HomeSectionHeader(
                    title = "Rediscover Songs",
                    actionLabel = "Play mix",
                    onAction = { onPlayTracks(randomPicks.rediscoverTracks, 0, false) }
                )
            }
            itemsIndexed(
                items = rediscoverPreview,
                key = { _, track -> "rediscover_${track.fileId}" },
                contentType = { _, _ -> "rediscover_row" }
            ) { idx, track ->
                val isCurrent = track.fileId == currentTrackId
                val isLast = idx == rediscoverPreview.lastIndex
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = 16.dp,
                            end = 16.dp,
                            top = if (idx == 0) 6.dp else 4.dp,
                            bottom = if (isLast) 22.dp else 0.dp
                        )
                        .clip(cardShape14)
                        .background(
                            if (isCurrent) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLow
                            }
                        )
                        .combinedClickable(
                            onClick = { onPlayTracks(randomPicks.rediscoverTracks, idx, false) },
                            onLongClick = { onLongPressTrack(track) }
                        )
                        .padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CadenceArtwork(
                        artworkUrl = track.artworkUrl,
                        contentDescription = track.title,
                        imageLoader = imageLoader,
                        modifier = Modifier.size(46.dp),
                        shape = thumbShape10,
                        fallbackLabel = track.album,
                        decodeSizePx = 144
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = track.title,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${track.artist} • ${track.album}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = { onToggleFavorite(track) }) {
                        Icon(
                            imageVector = if (track.isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                            contentDescription = if (track.isFavorite) "Remove from Favourites" else "Add to Favourites",
                            tint = if (track.isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }

        // 6. Explore Genres
        if (staticShelves.featuredGenres.isNotEmpty()) {
            item(key = "home_genres_header", contentType = "section_header") {
                HomeSectionHeader(title = "Explore Genres")
            }
            item(key = "home_genres_row", contentType = "genre_shelf") {
                LazyRow(
                    state = genresRowState,
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp, bottom = 22.dp)
                        .height(74.dp)
                ) {
                    items(
                        items = staticShelves.featuredGenres,
                        key = { "genre_${it.name}" },
                        contentType = { "genre_card" }
                    ) { genre ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier
                                .width(156.dp)
                                .height(74.dp)
                                .clip(cardShape16)
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                .clickable { onPlayTracks(genre.tracks, 0, true) }
                                .padding(10.dp)
                        ) {
                            CadenceArtwork(
                                artworkUrl = genre.artworkUrl,
                                contentDescription = genre.name,
                                imageLoader = imageLoader,
                                modifier = Modifier.size(48.dp),
                                shape = thumbShape10,
                                fallbackLabel = genre.name,
                                decodeSizePx = 144
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = genre.name,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${genre.trackCount} tracks",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }

        // 7. Your Favourites
        if (favoritesPreview.isNotEmpty()) {
            item(key = "home_favorites_header", contentType = "section_header") {
                HomeSectionHeader(
                    title = "Your Favourites",
                    actionLabel = "Shuffle",
                    onAction = { onPlayTracks(staticShelves.favoriteTracks, 0, true) }
                )
            }
            item(key = "home_favorites_row", contentType = "fav_shelf") {
                LazyRow(
                    state = favoritesRowState,
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp, bottom = 22.dp)
                        .height(176.dp)
                ) {
                    itemsIndexed(
                        items = favoritesPreview,
                        key = { _, track -> "fav_home_${track.fileId}" },
                        contentType = { _, _ -> "fav_card" }
                    ) { idx, track ->
                        Column(
                            modifier = Modifier
                                .width(126.dp)
                                .clip(cardShape12)
                                .combinedClickable(
                                    onClick = { onPlayTracks(staticShelves.favoriteTracks, idx, false) },
                                    onLongClick = { onLongPressTrack(track) }
                                )
                        ) {
                            Box(modifier = Modifier.size(126.dp)) {
                                CadenceArtwork(
                                    artworkUrl = track.artworkUrl,
                                    contentDescription = track.title,
                                    imageLoader = imageLoader,
                                    modifier = Modifier.fillMaxSize(),
                                    shape = cardShape12,
                                    fallbackLabel = track.album,
                                    decodeSizePx = 288
                                )
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(6.dp)
                                        .size(28.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.92f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.PlayArrow,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = track.title,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = track.artist,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // 8. Recently Added Albums
        if (staticShelves.recentlyAddedAlbums.isNotEmpty()) {
            item(key = "home_recently_added_header", contentType = "section_header") {
                HomeSectionHeader(title = "Recently Added")
            }
            item(key = "home_recently_added_row", contentType = "album_shelf") {
                LazyRow(
                    state = recentlyAddedRowState,
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp, bottom = 22.dp)
                        .height(198.dp)
                ) {
                    items(
                        items = staticShelves.recentlyAddedAlbums,
                        key = { "recent_add_${it.key}" },
                        contentType = { "home_album_card" }
                    ) { album ->
                        HomeAlbumCard(
                            album = album,
                            imageLoader = imageLoader,
                            onClick = { onOpenAlbum(album.key) },
                            onLongClick = { onLongPressAlbum(album) }
                        )
                    }
                }
            }
        }

        // 9. Offline & Ready (Plex downloaded albums)
        if (staticShelves.offlineAlbums.isNotEmpty()) {
            item(key = "home_offline_albums_header", contentType = "section_header") {
                HomeSectionHeader(
                    title = "Saved Offline",
                    actionIcon = Icons.Outlined.DownloadDone
                )
            }
            item(key = "home_offline_albums_row", contentType = "album_shelf") {
                LazyRow(
                    state = offlineRowState,
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp, bottom = 22.dp)
                        .height(198.dp)
                ) {
                    items(
                        items = staticShelves.offlineAlbums,
                        key = { "offline_alb_${it.key}" },
                        contentType = { "home_album_card" }
                    ) { album ->
                        HomeAlbumCard(
                            album = album,
                            imageLoader = imageLoader,
                            onClick = { onOpenAlbum(album.key) },
                            onLongClick = { onLongPressAlbum(album) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeSubModeRow(
    selected: AndroidHomeSubMode,
    onSelect: (AndroidHomeSubMode) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        AndroidHomeSubMode.entries.forEach { mode ->
            FilterChip(
                selected = selected == mode,
                onClick = { onSelect(mode) },
                label = { Text(mode.label) },
                modifier = Modifier.testTag("home_submode_${mode.name.lowercase()}")
            )
        }
    }
}

@Composable
private fun HomeSectionHeader(
    title: String,
    actionLabel: String? = null,
    actionIcon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    onAction: (() -> Unit)? = null,
    actionTag: String? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
        if (onAction != null && actionLabel != null) {
            TextButton(
                onClick = onAction,
                modifier = if (actionTag != null) Modifier.testTag(actionTag) else Modifier
            ) {
                if (actionIcon != null) {
                    Icon(
                        imageVector = actionIcon,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                }
                Text(actionLabel)
            }
        } else if (actionIcon != null) {
            Box(
                modifier = Modifier.size(48.dp),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = actionIcon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

private val HomeAlbumCardShape = RoundedCornerShape(14.dp)

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HomeAlbumCard(
    album: AlbumSummary,
    imageLoader: ImageLoader,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .width(146.dp)
            .clip(HomeAlbumCardShape)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
    ) {
        CadenceArtwork(
            artworkUrl = album.artworkUrl,
            contentDescription = album.name,
            imageLoader = imageLoader,
            modifier = Modifier.size(146.dp),
            shape = HomeAlbumCardShape,
            fallbackLabel = album.name,
            decodeSizePx = 288
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = album.name,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        val meta = remember(album.artist, album.year) {
            if (album.year != null) "${album.artist} • ${album.year}" else album.artist
        }
        Text(
            text = meta,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

package com.example.ui.screens

import android.os.Build
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode as AnimRepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.RepeatOne
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Shuffle
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.ImageLoader
import com.example.data.local.AlbumSortOrder
import com.example.data.local.AppInterfaceMode
import com.example.data.local.IpodChassisColor
import com.example.data.local.PlexAudioQuality
import com.example.data.local.PlexStreamCacheLimit
import com.example.data.local.SpotifyAudioQuality
import com.example.data.local.TrackEntity
import com.example.data.repository.AlbumSummary
import com.example.data.repository.RepeatMode
import com.example.data.repository.SyncStatus
import com.example.lyrics.LyricsUiState
import com.example.playback.PlaybackUiState
import com.example.plex.PlexUiState
import com.example.spotify.SpotifyDiscoveryActions
import com.example.spotify.SpotifyUiState
import com.example.subsonic.SubsonicAudioQuality
import com.example.subsonic.SubsonicUiState
import com.example.ui.CadenceLibraryState
import com.example.ui.components.CadenceArtwork
import com.example.ui.components.CadenceCastButton
import com.example.ui.components.IpodPlexDownloadProgressStrip
import com.example.ui.components.SyncedLyricsPane
import com.example.ui.components.formatDuration
import com.example.ui.theme.InstrumentSansFamily
import com.example.ui.theme.SplineSansMonoFamily
import com.example.ytmusic.YtMusicDiscoveryActions
import com.example.ytmusic.YtMusicShelfItem
import com.example.ytmusic.YtMusicUiState
import kotlinx.coroutines.delay

private sealed interface IpodPage {
    data object Home : IpodPage
    data object SpotifyHome : IpodPage
    data class SpotifyHomeSection(val sectionKey: String, val title: String) : IpodPage
    data object SpotifyPlaylists : IpodPage
    data object SpotifyPlaylistTracks : IpodPage
    data object SpotifySearch : IpodPage
    data object SpotifyArtist : IpodPage
    data object SpotifyArtistDiscography : IpodPage
    data object SpotifyAlbum : IpodPage
    data object YtMusicMenu : IpodPage
    data object YtMusicHome : IpodPage
    data object YtMusicSearch : IpodPage
    data class YtMusicShelfItems(val shelfIndex: Int, val title: String) : IpodPage
    data object YtMusicLibrary : IpodPage
    data object YtMusicLikedSongs : IpodPage
    data object YtMusicPlaylists : IpodPage
    data object YtMusicAlbums : IpodPage
    data object YtMusicArtists : IpodPage
    data object YtMusicPodcasts : IpodPage
    data object YtMusicArtistDetail : IpodPage
    data object YtMusicAlbumDetail : IpodPage
    data object YtMusicPlaylistDetail : IpodPage
    data object CoverFlow : IpodPage
    data object Artists : IpodPage
    data class ArtistAlbums(val artistName: String) : IpodPage
    data object Albums : IpodPage
    data class AlbumTracks(val albumKey: String, val albumTitle: String) : IpodPage
    data object Songs : IpodPage
    data object Genres : IpodPage
    data object Favorites : IpodPage
    data class GenreTracks(val genreName: String) : IpodPage
    data object NowPlaying : IpodPage
    data object Settings : IpodPage
    data object SettingsAppearance : IpodPage
    data object SettingsPlayback : IpodPage
    data object SettingsLocalMusic : IpodPage
    data object SettingsPlex : IpodPage
    data object SettingsSubsonic : IpodPage
    data object SettingsSpotify : IpodPage
    data object SettingsYtMusic : IpodPage
    data object InterfacePicker : IpodPage
    data object ChassisColorPicker : IpodPage
    data object SpotifyQualityPicker : IpodPage
    data object PlexQualityPicker : IpodPage
    data object SubsonicQualityPicker : IpodPage
    data object PlexCacheLimitPicker : IpodPage
    data object PlexPreloadPicker : IpodPage
    data object PlexOfflineManager : IpodPage
    data class PlexOfflineAlbumDetail(val albumKey: String, val albumName: String) : IpodPage
}

private fun IpodPage.isSpotifyOnlyPage(): Boolean = when (this) {
    IpodPage.SpotifyHome,
    is IpodPage.SpotifyHomeSection,
    IpodPage.SpotifyPlaylists,
    IpodPage.SpotifyPlaylistTracks,
    IpodPage.SpotifySearch,
    IpodPage.SpotifyArtist,
    IpodPage.SpotifyArtistDiscography,
    IpodPage.SpotifyAlbum -> true
    else -> false
}

private data class IpodMenuEntry(
    val id: String,
    val label: String,
    val subtitle: String? = null,
    val artworkUrl: String? = null,
    val showArtwork: Boolean = false,
    val swatchColor: Color? = null,
    val trailingValue: String? = null,
    val showChevron: Boolean = true,
    val isLikedAction: Boolean? = null,
    val onToggleLike: (() -> Unit)? = null,
    val onLongSelect: (() -> Unit)? = null,
    val onSelect: () -> Unit
)

@Composable
fun IpodModeScreen(
    libraryState: CadenceLibraryState,
    playbackState: PlaybackUiState,
    chassisColor: IpodChassisColor,
    isDarkMode: Boolean,
    darkThemeOverride: Boolean?,
    imageLoader: ImageLoader,
    onSelectInterfaceMode: (AppInterfaceMode) -> Unit,
    onSelectChassisColor: (IpodChassisColor) -> Unit,
    onCycleDarkMode: () -> Unit,
    spotifyConnected: Boolean = false,
    spotifyState: SpotifyUiState = SpotifyUiState(),
    spotifyActions: SpotifyDiscoveryActions = SpotifyDiscoveryActions(),
    ytMusicState: YtMusicUiState = YtMusicUiState(),
    ytMusicActions: YtMusicDiscoveryActions = YtMusicDiscoveryActions(),
    plexState: PlexUiState = PlexUiState(),
    plexConnected: Boolean = false,
    plexServerName: String = "",
    subsonicState: SubsonicUiState = SubsonicUiState(),
    lyricsState: LyricsUiState = LyricsUiState(),
    onRetryLyrics: () -> Unit = {},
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
    onRescanLocalLibrary: () -> Unit,
    onPickLocalFolder: () -> Unit,
    onRequestLocalAudioPermission: () -> Unit,
    onPlayTracks: (List<TrackEntity>, Int, Boolean) -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSkipNext: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleFavorite: (TrackEntity) -> Unit,
    onLongPressTrack: (TrackEntity) -> Unit = {},
    onLongPressAlbum: (AlbumSummary) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val isSpotifyActive = !libraryState.isOffline && libraryState.settings.spotifyEnabled && spotifyConnected
    val isYtMusicActive = libraryState.settings.ytMusicEnabled && !libraryState.settings.spotifyEnabled
    val pageStack = remember { mutableStateListOf<IpodPage>(IpodPage.Home) }
    val selectedIndexStack = remember { mutableStateListOf(0) }
    // Keeps each page's last highlighted row AND exact scroll position across push/pop transitions
    val lastSelectionByPage = remember { mutableMapOf<IpodPage, Int>() }
    val listStatesByPage = remember { mutableMapOf<IpodPage, LazyListState>() }
    // +1 = push forward (slide in from right), -1 = pop back (slide in from left)
    var navDirection by remember { mutableIntStateOf(1) }
    var spotifySearchQuery by remember { mutableStateOf("") }
    var ytMusicSearchQuery by remember { mutableStateOf("") }
    var spotifyArtistShowAllPopular by remember { mutableStateOf(false) }
    LaunchedEffect(spotifyState.selectedArtist?.id) {
        spotifyArtistShowAllPopular = false
    }

    // Cover Flow flip & track selection state
    var coverFlowFlipped by remember { mutableStateOf(false) }
    var coverFlowTrackIndex by remember { mutableIntStateOf(0) }

    // Classic iPod Now Playing center-button display modes: 0 = Artwork, 1 = Lyrics, 2 = Favourite
    var nowPlayingDisplayMode by remember { mutableIntStateOf(0) }
    LaunchedEffect(playbackState.currentTrack?.fileId) {
        if (nowPlayingDisplayMode == 2) {
            nowPlayingDisplayMode = 0
        }
    }

    // Strictly exit Spotify-only screens if Spotify is switched off or disconnected
    LaunchedEffect(isSpotifyActive) {
        if (!isSpotifyActive) {
            spotifySearchQuery = ""
            while (pageStack.size > 1 && pageStack.last().isSpotifyOnlyPage()) {
                pageStack.removeAt(pageStack.lastIndex)
                if (selectedIndexStack.size > 1) {
                    selectedIndexStack.removeAt(selectedIndexStack.lastIndex)
                }
            }
        }
    }

    val currentPage = pageStack.lastOrNull() ?: IpodPage.Home
    val currentSelection = selectedIndexStack.lastOrNull() ?: 0

    fun pushPage(page: IpodPage) {
        keyboardController?.hide()
        focusManager.clearFocus(force = true)
        if (nowPlayingDisplayMode == 2) nowPlayingDisplayMode = 0
        if (page == IpodPage.CoverFlow) {
            coverFlowFlipped = false
            coverFlowTrackIndex = 0
        }
        val initialIdx = when (page) {
            IpodPage.ChassisColorPicker -> IpodChassisColor.entries.indexOf(chassisColor).coerceAtLeast(0)
            IpodPage.InterfacePicker -> AppInterfaceMode.entries.indexOf(libraryState.settings.interfaceMode).coerceAtLeast(0)
            else -> 0
        }
        lastSelectionByPage[currentPage] = currentSelection
        navDirection = 1
        pageStack.add(page)
        selectedIndexStack.add(initialIdx)
        lastSelectionByPage[page] = initialIdx
    }

    fun popPage() {
        keyboardController?.hide()
        focusManager.clearFocus(force = true)
        if (currentPage == IpodPage.NowPlaying && nowPlayingDisplayMode != 0) {
            nowPlayingDisplayMode = 0
            return
        }
        if (currentPage == IpodPage.CoverFlow && coverFlowFlipped) {
            coverFlowFlipped = false
            coverFlowTrackIndex = 0
            return
        }
        nowPlayingDisplayMode = 0
        if (pageStack.size > 1) {
            lastSelectionByPage[currentPage] = currentSelection
            navDirection = -1
            pageStack.removeAt(pageStack.lastIndex)
            selectedIndexStack.removeAt(selectedIndexStack.lastIndex)
        } else if (playbackState.currentTrack != null && currentPage != IpodPage.NowPlaying) {
            pushPage(IpodPage.NowPlaying)
        }
    }

    fun setSelection(nextIndex: Int, size: Int) {
        if (size <= 0 || selectedIndexStack.isEmpty()) return
        val clamped = nextIndex.coerceIn(0, size - 1)
        selectedIndexStack[selectedIndexStack.lastIndex] = clamped
        lastSelectionByPage[currentPage] = clamped
    }

    fun stepSelection(delta: Int, size: Int) {
        if (size <= 0 || selectedIndexStack.isEmpty()) return
        val current = selectedIndexStack.last()
        val clamped = (current + delta).coerceIn(0, size - 1)
        selectedIndexStack[selectedIndexStack.lastIndex] = clamped
        lastSelectionByPage[currentPage] = clamped
    }

    BackHandler(
        enabled = pageStack.size > 1 ||
            (currentPage == IpodPage.CoverFlow && coverFlowFlipped) ||
            (currentPage == IpodPage.NowPlaying && nowPlayingDisplayMode != 0)
    ) {
        popPage()
    }

    fun menuItemsForPage(page: IpodPage): List<IpodMenuEntry> = when (page) {
        IpodPage.Home -> buildList {
            val favoritesCount = libraryState.tracks.count { it.isFavorite }
            if (isSpotifyActive) {
                add(
                    IpodMenuEntry("spotify_home", "Spotify Home") {
                        if (spotifyState.homeFeed.isEmpty && !spotifyState.homeFeed.isLoading) {
                            spotifyActions.onEnsureHomeLoaded()
                        }
                        pushPage(IpodPage.SpotifyHome)
                    }
                )
            }
            if (isYtMusicActive) {
                add(
                    IpodMenuEntry("ytmusic_home", "Recommendations") {
                        if (ytMusicState.homeFeed.isEmpty && !ytMusicState.homeFeed.isLoading) {
                            ytMusicActions.onRefreshHome()
                        }
                        pushPage(IpodPage.YtMusicHome)
                    }
                )
                add(
                    IpodMenuEntry("ytmusic_search", "Search") {
                        pushPage(IpodPage.YtMusicSearch)
                    }
                )
            }
            add(IpodMenuEntry("cover_flow", "Cover Flow", trailingValue = "${libraryState.albums.size}") { pushPage(IpodPage.CoverFlow) })
            add(IpodMenuEntry("artists", "Artists", trailingValue = "${libraryState.artists.size}") { pushPage(IpodPage.Artists) })
            add(IpodMenuEntry("albums", "Albums", trailingValue = "${libraryState.albums.size}") { pushPage(IpodPage.Albums) })
            add(IpodMenuEntry("songs", "Songs", trailingValue = "${libraryState.tracks.size}") { pushPage(IpodPage.Songs) })
            if (isSpotifyActive) {
                add(
                    IpodMenuEntry(
                        id = "spotify_playlists",
                        label = "Playlists",
                        trailingValue = "${spotifyState.playlists.size}"
                    ) {
                        pushPage(IpodPage.SpotifyPlaylists)
                    }
                )
            } else if (isYtMusicActive && ytMusicState.session.isAuthenticated) {
                add(
                    IpodMenuEntry(
                        id = "ytm_playlists",
                        label = "Playlists",
                        trailingValue = "${ytMusicState.library.playlists.size}"
                    ) {
                        if (!ytMusicState.library.hasLoaded && !ytMusicState.library.isLoading) {
                            ytMusicActions.onRefreshLibrary()
                        }
                        pushPage(IpodPage.YtMusicPlaylists)
                    }
                )
            }
            if (isYtMusicActive) {
                add(
                    IpodMenuEntry("ytmusic_podcasts_top", "Podcasts") {
                        if (ytMusicState.library.podcastShelves.isEmpty() && !ytMusicState.library.isLoadingPodcasts) {
                            ytMusicActions.onRefreshPodcasts()
                        }
                        pushPage(IpodPage.YtMusicPodcasts)
                    }
                )
            }
            add(IpodMenuEntry("genres", "Genres", trailingValue = "${libraryState.genres.size}") { pushPage(IpodPage.Genres) })
            add(IpodMenuEntry("favorites", "Favourites", trailingValue = "$favoritesCount") { pushPage(IpodPage.Favorites) })
            if (isSpotifyActive) {
                add(
                    IpodMenuEntry("spotify_search", "Search Spotify") {
                        pushPage(IpodPage.SpotifySearch)
                    }
                )
            }
            add(
                IpodMenuEntry("shuffle", "Shuffle Songs", showChevron = false) {
                    if (libraryState.tracks.isNotEmpty()) {
                        onPlayTracks(libraryState.tracks, 0, true)
                        pushPage(IpodPage.NowPlaying)
                    }
                }
            )
            if (playbackState.currentTrack != null) {
                add(IpodMenuEntry("now_playing", "Now Playing") { pushPage(IpodPage.NowPlaying) })
            }
            add(IpodMenuEntry("settings", "Settings") { pushPage(IpodPage.Settings) })
        }
        IpodPage.SpotifyHome -> buildList {
            val home = spotifyState.homeFeed
            if (home.needsScopeReconnect) {
                add(
                    IpodMenuEntry(
                        id = "sp_home_reconnect",
                        label = "Reconnect Spotify",
                        subtitle = "Enable personalized Home history & top artists",
                        showChevron = true,
                        onSelect = spotifyActions.onReconnectSpotify
                    )
                )
            }
            // Concise Quick Picks (up to 4) + structured category folders like real Spotify Home
            home.jumpBackIn.take(4).forEach { entry ->
                add(
                    IpodMenuEntry(
                        id = "sp_home_qp_${entry.id}",
                        label = entry.title,
                        subtitle = "Quick Pick • ${entry.subtitle}",
                        artworkUrl = entry.imageUrl,
                        showArtwork = true
                    ) {
                        when {
                            entry.playlist != null -> {
                                spotifyActions.onOpenPlaylist(entry.playlist)
                                pushPage(IpodPage.SpotifyPlaylistTracks)
                            }
                            entry.album != null -> {
                                spotifyActions.onOpenAlbum(entry.album)
                                pushPage(IpodPage.SpotifyAlbum)
                            }
                            entry.artist != null -> {
                                spotifyActions.onOpenArtist(entry.artist)
                                pushPage(IpodPage.SpotifyArtist)
                            }
                        }
                    }
                )
            }
            if (home.madeForYouPlaylists.isNotEmpty()) {
                add(
                    IpodMenuEntry(
                        id = "sp_sec_mfy",
                        label = "Made For You",
                        trailingValue = "${home.madeForYouPlaylists.size}"
                    ) { pushPage(IpodPage.SpotifyHomeSection("made_for_you", "Made For You")) }
                )
            }
            if (home.topArtists.isNotEmpty()) {
                add(
                    IpodMenuEntry(
                        id = "sp_sec_artists",
                        label = "Your Favorite Artists",
                        trailingValue = "${home.topArtists.size}"
                    ) { pushPage(IpodPage.SpotifyHomeSection("top_artists", "Favorite Artists")) }
                )
            }
            if (home.newReleases.isNotEmpty()) {
                add(
                    IpodMenuEntry(
                        id = "sp_sec_releases",
                        label = "New Releases For You",
                        trailingValue = "${home.newReleases.size}"
                    ) { pushPage(IpodPage.SpotifyHomeSection("new_releases", "New Releases")) }
                )
            }
            if (home.topTracks.isNotEmpty()) {
                add(
                    IpodMenuEntry(
                        id = "sp_sec_repeat",
                        label = "On Repeat",
                        trailingValue = "${home.topTracks.size}"
                    ) { pushPage(IpodPage.SpotifyHomeSection("on_repeat", "On Repeat")) }
                )
            }
            if (home.recentlyPlayedTracks.isNotEmpty()) {
                add(
                    IpodMenuEntry(
                        id = "sp_sec_recent",
                        label = "Recently Played",
                        trailingValue = "${home.recentlyPlayedTracks.size}"
                    ) { pushPage(IpodPage.SpotifyHomeSection("recently_played", "Recently Played")) }
                )
            }
            if (home.radioAndMixPlaylists.isNotEmpty()) {
                add(
                    IpodMenuEntry(
                        id = "sp_sec_radio",
                        label = "Recommended Radio",
                        trailingValue = "${home.radioAndMixPlaylists.size}"
                    ) { pushPage(IpodPage.SpotifyHomeSection("radio", "Recommended Radio")) }
                )
            }
            home.moreLikeShelves.forEachIndexed { idx, shelf ->
                if (shelf.artists.isNotEmpty()) {
                    add(
                        IpodMenuEntry(
                            id = "sp_sec_mla_$idx",
                            label = "More Like ${shelf.seedArtistName}",
                            trailingValue = "${shelf.artists.size}"
                        ) { pushPage(IpodPage.SpotifyHomeSection("more_like_$idx", "More Like ${shelf.seedArtistName}")) }
                    )
                }
            }
            add(
                IpodMenuEntry(
                    id = "sp_home_refresh",
                    label = if (home.isLoading) "Refreshing Home…" else "Refresh Home",
                    showChevron = false,
                    onSelect = spotifyActions.onRefreshHome
                )
            )
        }
        is IpodPage.SpotifyHomeSection -> buildList {
            val home = spotifyState.homeFeed
            when {
                page.sectionKey == "made_for_you" -> home.madeForYouPlaylists.forEach { pl ->
                    add(
                        IpodMenuEntry(
                            id = "sp_mfy_${pl.id}",
                            label = pl.name,
                            subtitle = "${pl.totalTracks} tracks",
                            artworkUrl = pl.imageUrl,
                            showArtwork = true
                        ) {
                            spotifyActions.onOpenPlaylist(pl)
                            pushPage(IpodPage.SpotifyPlaylistTracks)
                        }
                    )
                }
                page.sectionKey == "top_artists" -> home.topArtists.forEach { artist ->
                    add(
                        IpodMenuEntry(
                            id = "sp_art_${artist.id}",
                            label = artist.name,
                            subtitle = "Artist",
                            artworkUrl = artist.imageUrl,
                            showArtwork = true
                        ) {
                            spotifyActions.onOpenArtist(artist)
                            pushPage(IpodPage.SpotifyArtist)
                        }
                    )
                }
                page.sectionKey == "new_releases" -> home.newReleases.forEach { album ->
                    add(
                        IpodMenuEntry(
                            id = "sp_rel_${album.id}",
                            label = album.name,
                            subtitle = album.artists,
                            artworkUrl = album.imageUrl,
                            showArtwork = true,
                            trailingValue = album.releaseYear
                        ) {
                            spotifyActions.onOpenAlbum(album)
                            pushPage(IpodPage.SpotifyAlbum)
                        }
                    )
                }
                page.sectionKey == "on_repeat" -> home.topTracks.forEachIndexed { idx, track ->
                    add(
                        IpodMenuEntry(
                            id = "sp_rep_${idx}_${track.id}",
                            label = track.name,
                            subtitle = track.artists,
                            artworkUrl = track.albumArtUrl,
                            showArtwork = true,
                            trailingValue = formatDuration(track.durationMs),
                            showChevron = false,
                            isLikedAction = spotifyState.isUriSaved(track.uri),
                            onToggleLike = { spotifyActions.onToggleLikeTrack(track) }
                        ) {
                            spotifyActions.onPlayCatalogTracks(home.topTracks, idx, false)
                            pushPage(IpodPage.NowPlaying)
                        }
                    )
                }
                page.sectionKey == "recently_played" -> home.recentlyPlayedTracks.forEachIndexed { idx, track ->
                    add(
                        IpodMenuEntry(
                            id = "sp_rec_${idx}_${track.id}",
                            label = track.name,
                            subtitle = track.artists,
                            artworkUrl = track.albumArtUrl,
                            showArtwork = true,
                            trailingValue = formatDuration(track.durationMs),
                            showChevron = false,
                            isLikedAction = spotifyState.isUriSaved(track.uri),
                            onToggleLike = { spotifyActions.onToggleLikeTrack(track) }
                        ) {
                            spotifyActions.onPlayCatalogTracks(home.recentlyPlayedTracks, idx, false)
                            pushPage(IpodPage.NowPlaying)
                        }
                    )
                }
                page.sectionKey == "radio" -> home.radioAndMixPlaylists.forEach { pl ->
                    add(
                        IpodMenuEntry(
                            id = "sp_rad_${pl.id}",
                            label = pl.name,
                            subtitle = pl.ownerName.ifBlank { "Spotify Radio" },
                            artworkUrl = pl.imageUrl,
                            showArtwork = true
                        ) {
                            spotifyActions.onOpenPlaylist(pl)
                            pushPage(IpodPage.SpotifyPlaylistTracks)
                        }
                    )
                }
                page.sectionKey.startsWith("more_like_") -> {
                    val idx = page.sectionKey.removePrefix("more_like_").toIntOrNull() ?: 0
                    home.moreLikeShelves.getOrNull(idx)?.artists?.forEach { artist ->
                        add(
                            IpodMenuEntry(
                                id = "sp_mla_${idx}_${artist.id}",
                                label = artist.name,
                                subtitle = "Artist",
                                artworkUrl = artist.imageUrl,
                                showArtwork = true
                            ) {
                                spotifyActions.onOpenArtist(artist)
                                pushPage(IpodPage.SpotifyArtist)
                            }
                        )
                    }
                }
            }
        }
        IpodPage.SpotifyPlaylists -> spotifyState.playlists.map { pl ->
            IpodMenuEntry(
                id = "sp_pl_${pl.id}",
                label = pl.name,
                subtitle = pl.ownerName.ifBlank { "Spotify" },
                artworkUrl = pl.imageUrl,
                showArtwork = true,
                trailingValue = "${pl.totalTracks}"
            ) {
                spotifyActions.onOpenPlaylist(pl)
                pushPage(IpodPage.SpotifyPlaylistTracks)
            }
        }
        IpodPage.SpotifyPlaylistTracks -> buildList {
            val tracks = spotifyState.selectedPlaylistTracks
            if (tracks.isNotEmpty()) {
                add(
                    IpodMenuEntry("sp_pl_play_all", "Play All (${tracks.size})", showChevron = false) {
                        spotifyActions.onPlayCatalogTracks(tracks, 0, false)
                        pushPage(IpodPage.NowPlaying)
                    }
                )
                add(
                    IpodMenuEntry("sp_pl_shuffle_all", "Shuffle Playlist", showChevron = false) {
                        spotifyActions.onPlayCatalogTracks(tracks, 0, true)
                        pushPage(IpodPage.NowPlaying)
                    }
                )
            }
            tracks.forEachIndexed { idx, track ->
                add(
                    IpodMenuEntry(
                        id = "sp_plt_${idx}_${track.id}",
                        label = track.name,
                        subtitle = track.artists,
                        artworkUrl = track.albumArtUrl,
                        showArtwork = true,
                        trailingValue = formatDuration(track.durationMs),
                        showChevron = false,
                        isLikedAction = spotifyState.isUriSaved(track.uri),
                        onToggleLike = { spotifyActions.onToggleLikeTrack(track) }
                    ) {
                        spotifyActions.onPlayCatalogTracks(tracks, idx, false)
                        pushPage(IpodPage.NowPlaying)
                    }
                )
            }
        }
        IpodPage.SpotifySearch -> buildList {
            val results = spotifyState.searchResults
            results.artists.forEach { artist ->
                add(
                    IpodMenuEntry(
                        id = "sp_search_artist_${artist.id}",
                        label = artist.name,
                        subtitle = "Artist",
                        artworkUrl = artist.imageUrl,
                        showArtwork = true
                    ) {
                        spotifyActions.onOpenArtist(artist)
                        pushPage(IpodPage.SpotifyArtist)
                    }
                )
            }
            results.tracks.forEachIndexed { idx, track ->
                add(
                    IpodMenuEntry(
                        id = "sp_search_track_${idx}_${track.id}",
                        label = track.name,
                        subtitle = "Song • ${track.artists}",
                        artworkUrl = track.albumArtUrl,
                        showArtwork = true,
                        trailingValue = formatDuration(track.durationMs),
                        showChevron = false,
                        isLikedAction = spotifyState.isUriSaved(track.uri),
                        onToggleLike = { spotifyActions.onToggleLikeTrack(track) }
                    ) {
                        spotifyActions.onPlayCatalogTracks(results.tracks, idx, false)
                        pushPage(IpodPage.NowPlaying)
                    }
                )
            }
            results.albums.forEach { album ->
                add(
                    IpodMenuEntry(
                        id = "sp_search_album_${album.id}",
                        label = album.name,
                        subtitle = "Album • ${album.artists}",
                        artworkUrl = album.imageUrl,
                        showArtwork = true,
                        trailingValue = album.releaseYear
                    ) {
                        spotifyActions.onOpenAlbum(album)
                        pushPage(IpodPage.SpotifyAlbum)
                    }
                )
            }
            results.playlists.forEach { pl ->
                add(
                    IpodMenuEntry(
                        id = "sp_search_pl_${pl.id}",
                        label = pl.name,
                        subtitle = "Playlist • ${pl.ownerName.ifBlank { "Spotify" }}",
                        artworkUrl = pl.imageUrl,
                        showArtwork = true,
                        trailingValue = "${pl.totalTracks}"
                    ) {
                        spotifyActions.onOpenPlaylist(pl)
                        pushPage(IpodPage.SpotifyPlaylistTracks)
                    }
                )
            }
        }
        IpodPage.SpotifyArtist -> buildList {
            val artist = spotifyState.selectedArtist
            val topTracks = spotifyState.selectedArtistTopTracks
            val albums = spotifyState.selectedArtistAlbums
            if (artist != null) {
                val isFollowing = spotifyState.isUriSaved(artist.uri) ||
                    spotifyState.followedArtists.any { it.id == artist.id }
                if (topTracks.isNotEmpty()) {
                    add(
                        IpodMenuEntry(
                            id = "sp_artist_play_${artist.id}",
                            label = "Play Popular",
                            showChevron = false
                        ) {
                            spotifyActions.onPlayCatalogTracks(topTracks, 0, false)
                            pushPage(IpodPage.NowPlaying)
                        }
                    )
                    add(
                        IpodMenuEntry(
                            id = "sp_artist_shuffle_${artist.id}",
                            label = "Shuffle",
                            showChevron = false
                        ) {
                            spotifyActions.onPlayCatalogTracks(topTracks, 0, true)
                            pushPage(IpodPage.NowPlaying)
                        }
                    )
                }
                add(
                    IpodMenuEntry(
                        id = "sp_artist_follow_${artist.id}",
                        label = if (isFollowing) "Following" else "Follow",
                        trailingValue = if (isFollowing) "✓" else "+",
                        showChevron = false,
                        onSelect = { spotifyActions.onToggleFollowArtist(artist) }
                    )
                )
                // Top 5 Popular by default with See more / Show less toggle (matching real Spotify)
                val visiblePopular = if (spotifyArtistShowAllPopular) topTracks else topTracks.take(5)
                visiblePopular.forEachIndexed { idx, track ->
                    add(
                        IpodMenuEntry(
                            id = "sp_artist_top_${idx}_${track.id}",
                            label = "${idx + 1}. ${track.name}",
                            subtitle = "Popular • ${track.albumName}",
                            artworkUrl = track.albumArtUrl,
                            showArtwork = true,
                            trailingValue = formatDuration(track.durationMs),
                            showChevron = false,
                            isLikedAction = spotifyState.isUriSaved(track.uri),
                            onToggleLike = { spotifyActions.onToggleLikeTrack(track) }
                        ) {
                            spotifyActions.onPlayCatalogTracks(topTracks, idx, false)
                            pushPage(IpodPage.NowPlaying)
                        }
                    )
                }
                if (topTracks.size > 5) {
                    add(
                        IpodMenuEntry(
                            id = "sp_artist_more_popular",
                            label = if (spotifyArtistShowAllPopular) "Show Less Popular" else "See More Popular (${topTracks.size})",
                            showChevron = false,
                            onSelect = { spotifyArtistShowAllPopular = !spotifyArtistShowAllPopular }
                        )
                    )
                }
                // Latest Release highlight + compact Popular Releases + See Discography drill-down
                val sortedReleases = albums.sortedByDescending { it.releaseDate.orEmpty() }
                val latestRelease = sortedReleases.firstOrNull()
                if (latestRelease != null) {
                    add(
                        IpodMenuEntry(
                            id = "sp_artist_latest_${latestRelease.id}",
                            label = latestRelease.name,
                            subtitle = buildString {
                                append("Latest Release")
                                latestRelease.releaseYear?.let { append(" • $it") }
                            },
                            artworkUrl = latestRelease.imageUrl,
                            showArtwork = true
                        ) {
                            spotifyActions.onOpenAlbum(latestRelease)
                            pushPage(IpodPage.SpotifyAlbum)
                        }
                    )
                }
                val restReleases = sortedReleases.drop(1)
                restReleases.take(4).forEach { album ->
                    val saved = spotifyState.isUriSaved(album.uri) ||
                        spotifyState.savedAlbums.any { it.id == album.id }
                    add(
                        IpodMenuEntry(
                            id = "sp_artist_album_${album.id}",
                            label = album.name,
                            subtitle = buildString {
                                append(album.albumType?.replaceFirstChar { it.uppercase() } ?: "Album")
                                album.releaseYear?.let { append(" • $it") }
                                if (saved) append(" • Saved")
                            },
                            artworkUrl = album.imageUrl,
                            showArtwork = true
                        ) {
                            spotifyActions.onOpenAlbum(album)
                            pushPage(IpodPage.SpotifyAlbum)
                        }
                    )
                }
                if (albums.size > 5) {
                    add(
                        IpodMenuEntry(
                            id = "sp_artist_discography",
                            label = "See Discography",
                            trailingValue = "${albums.size}"
                        ) {
                            pushPage(IpodPage.SpotifyArtistDiscography)
                        }
                    )
                }
            }
        }
        IpodPage.SpotifyArtistDiscography -> {
            spotifyState.selectedArtistAlbums
                .sortedByDescending { it.releaseDate.orEmpty() }
                .map { album ->
                    val saved = spotifyState.isUriSaved(album.uri) ||
                        spotifyState.savedAlbums.any { it.id == album.id }
                    IpodMenuEntry(
                        id = "sp_disc_${album.id}",
                        label = album.name,
                        subtitle = buildString {
                            append(album.albumType?.replaceFirstChar { it.uppercase() } ?: "Album")
                            album.releaseYear?.let { append(" • $it") }
                            if (saved) append(" • Saved")
                        },
                        artworkUrl = album.imageUrl,
                        showArtwork = true
                    ) {
                        spotifyActions.onOpenAlbum(album)
                        pushPage(IpodPage.SpotifyAlbum)
                    }
                }
        }
        IpodPage.SpotifyAlbum -> buildList {
            val album = spotifyState.selectedAlbum
            val tracks = spotifyState.selectedAlbumTracks
            if (album != null) {
                val isSaved = spotifyState.isUriSaved(album.uri) ||
                    spotifyState.savedAlbums.any { it.id == album.id }
                if (tracks.isNotEmpty()) {
                    add(
                        IpodMenuEntry(
                            id = "sp_album_play_${album.id}",
                            label = "Play Album",
                            showChevron = false
                        ) {
                            spotifyActions.onPlayCatalogTracks(tracks, 0, false)
                            pushPage(IpodPage.NowPlaying)
                        }
                    )
                }
                add(
                    IpodMenuEntry(
                        id = "sp_album_save_${album.id}",
                        label = if (isSaved) "Saved in Library" else "Add Album to Library",
                        trailingValue = if (isSaved) "✓" else "+",
                        showChevron = false,
                        onSelect = { spotifyActions.onToggleSaveAlbum(album, tracks) }
                    )
                )
                tracks.forEachIndexed { idx, track ->
                    add(
                        IpodMenuEntry(
                            id = "sp_album_track_${idx}_${track.id}",
                            label = track.name,
                            subtitle = track.artists,
                            artworkUrl = track.albumArtUrl ?: album.imageUrl,
                            showArtwork = true,
                            trailingValue = formatDuration(track.durationMs),
                            showChevron = false,
                            isLikedAction = spotifyState.isUriSaved(track.uri),
                            onToggleLike = { spotifyActions.onToggleLikeTrack(track) }
                        ) {
                            spotifyActions.onPlayCatalogTracks(tracks, idx, false)
                            pushPage(IpodPage.NowPlaying)
                        }
                    )
                }
            }
        }
        IpodPage.Artists -> libraryState.artists.map { artist ->
            IpodMenuEntry(
                id = "artist_${artist.name}",
                label = artist.name,
                trailingValue = "${artist.albumCount}"
            ) {
                pushPage(IpodPage.ArtistAlbums(artist.name))
            }
        }
        is IpodPage.ArtistAlbums -> {
            val artist = libraryState.artists.firstOrNull { it.name == page.artistName }
            buildList {
                if (artist != null && artist.tracks.isNotEmpty()) {
                    add(
                        IpodMenuEntry("all_artist_songs", "All Songs (${artist.trackCount})", showChevron = false) {
                            onPlayTracks(artist.tracks, 0, false)
                            pushPage(IpodPage.NowPlaying)
                        }
                    )
                }
                artist?.albums?.forEach { album ->
                    val hasPlex = album.tracks.any { it.isPlexTrack || it.isYtMusicTrack }
                    add(
                        IpodMenuEntry(
                            id = "album_${album.key}",
                            label = album.name,
                            subtitle = album.year?.toString(),
                            artworkUrl = album.artworkUrl,
                            showArtwork = true,
                            trailingValue = "${album.trackCount}",
                            onLongSelect = if (hasPlex) ({ onLongPressAlbum(album) }) else null
                        ) {
                            pushPage(IpodPage.AlbumTracks(album.key, album.name))
                        }
                    )
                }
            }
        }
        IpodPage.Albums -> libraryState.albums.map { album ->
            val hasPlex = album.tracks.any { it.isPlexTrack || it.isYtMusicTrack }
            IpodMenuEntry(
                id = "album_${album.key}",
                label = album.name,
                subtitle = album.artist,
                artworkUrl = album.artworkUrl,
                showArtwork = true,
                trailingValue = "${album.trackCount}",
                onLongSelect = if (hasPlex) ({ onLongPressAlbum(album) }) else null
            ) {
                pushPage(IpodPage.AlbumTracks(album.key, album.name))
            }
        }
        is IpodPage.AlbumTracks -> {
            val album = libraryState.albums.firstOrNull { it.key == page.albumKey }
            album?.tracks?.mapIndexed { idx, track ->
                val discPrefix = if (album.showsDiscHeaders) {
                    "Disc ${track.discNumber?.takeIf { it > 0 } ?: 1} • "
                } else ""
                val subtitleText = buildString {
                    append(discPrefix)
                    append(track.artist)
                    if (track.isDownloadedPlexTrack) append(" • Offline")
                }
                IpodMenuEntry(
                    id = "track_${track.fileId}",
                    label = track.title,
                    subtitle = subtitleText,
                    artworkUrl = track.artworkUrl ?: album.artworkUrl,
                    showArtwork = true,
                    trailingValue = formatDuration(track.durationMs),
                    showChevron = false,
                    onLongSelect = if (track.isPlexTrack || track.isYtMusicTrack) ({ onLongPressTrack(track) }) else null
                ) {
                    onPlayTracks(album.tracks, idx, false)
                    pushPage(IpodPage.NowPlaying)
                }
            }.orEmpty()
        }
        IpodPage.Songs -> libraryState.tracks.mapIndexed { idx, track ->
            IpodMenuEntry(
                id = "song_${track.fileId}",
                label = track.title,
                subtitle = if (track.isDownloadedPlexTrack) "${track.artist} • Offline" else track.artist,
                artworkUrl = track.artworkUrl,
                showArtwork = true,
                trailingValue = formatDuration(track.durationMs),
                showChevron = false,
                onLongSelect = if (track.isPlexTrack || track.isYtMusicTrack) ({ onLongPressTrack(track) }) else null
            ) {
                onPlayTracks(libraryState.tracks, idx, false)
                pushPage(IpodPage.NowPlaying)
            }
        }
        IpodPage.Genres -> libraryState.genres.map { genre ->
            IpodMenuEntry(
                id = "genre_${genre.name}",
                label = genre.name,
                trailingValue = "${genre.trackCount}"
            ) {
                pushPage(IpodPage.GenreTracks(genre.name))
            }
        }
        IpodPage.Favorites -> {
            val favoriteTracks = libraryState.tracks.filter { it.isFavorite }
            favoriteTracks.mapIndexed { idx, track ->
                IpodMenuEntry(
                    id = "fav_${track.fileId}",
                    label = track.title,
                    subtitle = if (track.isDownloadedPlexTrack) "${track.artist} • Offline" else track.artist,
                    artworkUrl = track.artworkUrl,
                    showArtwork = true,
                    trailingValue = formatDuration(track.durationMs),
                    showChevron = false,
                    onLongSelect = if (track.isPlexTrack || track.isYtMusicTrack) ({ onLongPressTrack(track) }) else null
                ) {
                    onPlayTracks(favoriteTracks, idx, false)
                    pushPage(IpodPage.NowPlaying)
                }
            }
        }
        is IpodPage.GenreTracks -> {
            val genre = libraryState.genres.firstOrNull { it.name == page.genreName }
            genre?.tracks?.mapIndexed { idx, track ->
                IpodMenuEntry(
                    id = "gtrack_${track.fileId}",
                    label = track.title,
                    subtitle = if (track.isDownloadedPlexTrack) "${track.artist} • Offline" else track.artist,
                    artworkUrl = track.artworkUrl,
                    showArtwork = true,
                    trailingValue = formatDuration(track.durationMs),
                    showChevron = false,
                    onLongSelect = if (track.isPlexTrack || track.isYtMusicTrack) ({ onLongPressTrack(track) }) else null
                ) {
                    onPlayTracks(genre.tracks, idx, false)
                    pushPage(IpodPage.NowPlaying)
                }
            }.orEmpty()
        }
        IpodPage.Settings -> listOf(
            IpodMenuEntry(
                id = "cat_appearance",
                label = "Appearance",
                trailingValue = libraryState.settings.interfaceMode.displayName,
                showChevron = true,
                onSelect = { pushPage(IpodPage.SettingsAppearance) }
            ),
            IpodMenuEntry(
                id = "cat_playback",
                label = "Playback",
                trailingValue = if (libraryState.settings.gaplessPlaybackEnabled) "Gapless" else "Standard",
                showChevron = true,
                onSelect = { pushPage(IpodPage.SettingsPlayback) }
            ),
            IpodMenuEntry(
                id = "cat_local_music",
                label = "Local Music",
                trailingValue = if (libraryState.settings.localMusicEnabled) "On" else "Off",
                showChevron = true,
                onSelect = { pushPage(IpodPage.SettingsLocalMusic) }
            ),
            IpodMenuEntry(
                id = "cat_plex",
                label = "Plex",
                trailingValue = if (plexConnected) plexServerName.ifBlank { "Connected" } else if (libraryState.settings.plexEnabled) "Sign in" else "Off",
                showChevron = true,
                onSelect = { pushPage(IpodPage.SettingsPlex) }
            ),
            IpodMenuEntry(
                id = "cat_subsonic",
                label = "Subsonic / Navidrome",
                trailingValue = if (subsonicState.session.isConnected) subsonicState.session.displayServerName else if (libraryState.settings.subsonicEnabled) "Connect" else "Off",
                showChevron = true,
                onSelect = { pushPage(IpodPage.SettingsSubsonic) }
            ),
            IpodMenuEntry(
                id = "cat_spotify",
                label = "Spotify",
                trailingValue = if (spotifyConnected) "Connected" else if (libraryState.settings.spotifyEnabled) "Connect" else "Off",
                showChevron = true,
                onSelect = { pushPage(IpodPage.SettingsSpotify) }
            ),
            IpodMenuEntry(
                id = "cat_ytmusic",
                label = "YouTube Music",
                trailingValue = when {
                    libraryState.settings.ytMusicEnabled && ytMusicState.session.isAuthenticated -> "Signed In"
                    libraryState.settings.ytMusicEnabled -> "On"
                    else -> "Off"
                },
                showChevron = true,
                onSelect = { pushPage(IpodPage.SettingsYtMusic) }
            )
        )
        IpodPage.SettingsAppearance -> listOf(
            IpodMenuEntry(
                id = "interface_setting",
                label = "Interface",
                trailingValue = libraryState.settings.interfaceMode.displayName,
                showChevron = true,
                onSelect = { pushPage(IpodPage.InterfacePicker) }
            ),
            IpodMenuEntry(
                id = "chassis_finish",
                label = "Chassis Color",
                swatchColor = chassisColor.toPalette().swatch,
                trailingValue = chassisColor.displayName,
                showChevron = true,
                onSelect = { pushPage(IpodPage.ChassisColorPicker) }
            ),
            IpodMenuEntry(
                id = "dark_mode_setting",
                label = "Dark Mode",
                trailingValue = when (darkThemeOverride) {
                    false -> "Light"
                    true -> "Dark"
                    null -> "Device"
                },
                showChevron = false,
                onSelect = onCycleDarkMode
            ),
            IpodMenuEntry(
                id = "album_sort_setting",
                label = "Sort Albums",
                trailingValue = libraryState.settings.albumSortOrder.shortLabel,
                showChevron = false,
                onSelect = { onSelectAlbumSortOrder(libraryState.settings.albumSortOrder.toggle()) }
            )
        )
        IpodPage.SettingsPlayback -> listOf(
            IpodMenuEntry(
                id = "gapless_setting",
                label = "Gapless Playback",
                trailingValue = if (libraryState.settings.gaplessPlaybackEnabled) "On" else "Off",
                showChevron = false,
                onSelect = { onToggleGaplessPlayback(!libraryState.settings.gaplessPlaybackEnabled) }
            ),
            IpodMenuEntry(
                id = "shuffle_setting",
                label = "Shuffle",
                trailingValue = if (playbackState.shuffleEnabled) "Songs" else "Off",
                showChevron = false,
                onSelect = onToggleShuffle
            ),
            IpodMenuEntry(
                id = "repeat_setting",
                label = "Repeat",
                trailingValue = when (playbackState.repeatMode) {
                    RepeatMode.OFF -> "Off"
                    RepeatMode.ALL -> "All"
                    RepeatMode.ONE -> "One"
                },
                showChevron = false,
                onSelect = onCycleRepeat
            ),
            IpodMenuEntry(
                id = "preload_next_setting",
                label = "Preload Next Songs",
                trailingValue = if (libraryState.settings.plexPreloadNextCount == 0) "Off" else "${libraryState.settings.plexPreloadNextCount}",
                showChevron = true,
                onSelect = { pushPage(IpodPage.PlexPreloadPicker) }
            )
        )
        IpodPage.SettingsLocalMusic -> buildList {
            add(
                IpodMenuEntry(
                    id = "local_music_toggle",
                    label = "Local Music",
                    trailingValue = if (libraryState.settings.localMusicEnabled) "On" else "Off",
                    showChevron = false,
                    onSelect = { onToggleLocalMusic(!libraryState.settings.localMusicEnabled) }
                )
            )
            add(
                IpodMenuEntry(
                    id = "rescan",
                    label = "Rescan Local Music",
                    showChevron = false,
                    onSelect = onRescanLocalLibrary
                )
            )
            add(
                IpodMenuEntry(
                    id = "add_folder",
                    label = "Add Local Folder",
                    showChevron = false,
                    onSelect = onPickLocalFolder
                )
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !libraryState.hasLocalAudioPermission) {
                add(
                    IpodMenuEntry(
                        id = "allow_audio",
                        label = "Allow Audio Access",
                        showChevron = false,
                        onSelect = onRequestLocalAudioPermission
                    )
                )
            }
        }
        IpodPage.SettingsPlex -> buildList {
            val cacheUsedStr = Formatter.formatShortFileSize(context, plexState.streamCacheBytes)
            add(
                IpodMenuEntry(
                    id = "plex_toggle",
                    label = "Plex Server",
                    trailingValue = if (libraryState.settings.plexEnabled) "On" else "Off",
                    showChevron = false,
                    onSelect = { onTogglePlex(!libraryState.settings.plexEnabled) }
                )
            )
            add(
                IpodMenuEntry(
                    id = "plex_login",
                    label = "Plex Server Login",
                    subtitle = if (plexConnected && (!plexState.isServerReachable || libraryState.isOffline)) {
                        "Unreachable • Showing offline downloads only"
                    } else null,
                    trailingValue = if (plexConnected) {
                        val srv = plexServerName.ifBlank { "Connected" }
                        if (plexState.isServerReachable && !libraryState.isOffline) srv else "Offline"
                    } else {
                        "Sign in"
                    },
                    showChevron = true,
                    onSelect = onOpenPlexLogin
                )
            )
            if (plexConnected) {
                add(
                    IpodMenuEntry(
                        id = "plex_rescan",
                        label = "Rescan Plex Library",
                        showChevron = false,
                        onSelect = onRescanPlexLibrary
                    )
                )
            }
            add(
                IpodMenuEntry(
                    id = "plex_quality",
                    label = "Stream Quality",
                    trailingValue = libraryState.settings.plexAudioQuality.displayName,
                    showChevron = true,
                    onSelect = { pushPage(IpodPage.PlexQualityPicker) }
                )
            )
            add(
                IpodMenuEntry(
                    id = "plex_cache_limit",
                    label = "Stream Cache Limit",
                    subtitle = "Used: $cacheUsedStr (${plexState.streamCacheFileCount} files)",
                    trailingValue = libraryState.settings.plexStreamCacheLimit.displayName,
                    showChevron = true,
                    onSelect = { pushPage(IpodPage.PlexCacheLimitPicker) }
                )
            )
            add(
                IpodMenuEntry(
                    id = "plex_preload_setting",
                    label = "Preload Next Songs",
                    trailingValue = if (libraryState.settings.plexPreloadNextCount == 0) "Off" else "${libraryState.settings.plexPreloadNextCount}",
                    showChevron = true,
                    onSelect = { pushPage(IpodPage.PlexPreloadPicker) }
                )
            )
            add(
                IpodMenuEntry(
                    id = "plex_clear_cache",
                    label = "Clear Stream Cache",
                    trailingValue = cacheUsedStr,
                    showChevron = false,
                    onSelect = onClearPlexStreamCache
                )
            )
            val activeFolderLabel = com.example.plex.PlexDownloadManager.describeFolderUri(
                libraryState.settings.plexOfflineFolderUri
            )
            add(
                IpodMenuEntry(
                    id = "plex_save_offline_locally",
                    label = "Save Offline Locally",
                    subtitle = if (libraryState.settings.plexSaveOfflineLocally) {
                        "$activeFolderLabel (accessible to other apps)"
                    } else {
                        "App storage only"
                    },
                    trailingValue = if (libraryState.settings.plexSaveOfflineLocally) "Shared" else "App",
                    showChevron = false,
                    onSelect = { onTogglePlexSaveOfflineLocally(!libraryState.settings.plexSaveOfflineLocally) }
                )
            )
            add(
                IpodMenuEntry(
                    id = "plex_pick_offline_folder",
                    label = "Download Folder",
                    subtitle = activeFolderLabel,
                    trailingValue = if (libraryState.settings.plexOfflineFolderUri.isNullOrBlank()) "Choose" else "Change",
                    showChevron = true,
                    onSelect = onPickPlexOfflineFolder
                )
            )
            if (!libraryState.settings.plexOfflineFolderUri.isNullOrBlank()) {
                add(
                    IpodMenuEntry(
                        id = "plex_reset_offline_folder",
                        label = "Reset Download Folder",
                        subtitle = "Use default Music/Gonk Music",
                        trailingValue = "Default",
                        showChevron = false,
                        onSelect = onResetPlexOfflineFolder
                    )
                )
            }
            if (plexConnected) {
                val plexAlbumCount = libraryState.albums.count { album ->
                    album.tracks.any { it.isPlexTrack }
                }
                add(
                    IpodMenuEntry(
                        id = "plex_batch_download_albums",
                        label = "Batch Download Albums",
                        subtitle = "Select albums & conversion format",
                        trailingValue = if (plexAlbumCount > 0) "$plexAlbumCount" else "Open",
                        showChevron = true,
                        onSelect = onOpenBatchDownloadAlbums
                    )
                )
            }
            add(
                IpodMenuEntry(
                    id = "plex_offline_manager",
                    label = "Offline Media Manager",
                    subtitle = if (plexState.offlineItems.isNotEmpty()) {
                        val aCount = plexState.offlineAlbums.size
                        val sCount = plexState.offlineItems.size
                        "$aCount ${if (aCount == 1) "album" else "albums"} • $sCount ${if (sCount == 1) "song" else "songs"}"
                    } else {
                        "Manage downloaded albums & songs"
                    },
                    trailingValue = "${plexState.offlineItems.size}",
                    showChevron = true,
                    onSelect = { pushPage(IpodPage.PlexOfflineManager) }
                )
            )
        }
        IpodPage.SettingsSubsonic -> buildList {
            add(
                IpodMenuEntry(
                    id = "subsonic_toggle",
                    label = "Subsonic Server",
                    trailingValue = if (libraryState.settings.subsonicEnabled) "On" else "Off",
                    showChevron = false,
                    onSelect = { onToggleSubsonic(!libraryState.settings.subsonicEnabled) }
                )
            )
            add(
                IpodMenuEntry(
                    id = "subsonic_login",
                    label = "Server Login",
                    trailingValue = if (subsonicState.session.isConnected) subsonicState.session.displayServerName else "Connect",
                    showChevron = true,
                    onSelect = onOpenSubsonicLogin
                )
            )
            add(
                IpodMenuEntry(
                    id = "subsonic_quality",
                    label = "Stream Quality",
                    trailingValue = libraryState.settings.subsonicAudioQuality.displayName,
                    showChevron = true,
                    onSelect = { pushPage(IpodPage.SubsonicQualityPicker) }
                )
            )
            if (subsonicState.session.isConnected) {
                add(
                    IpodMenuEntry(
                        id = "subsonic_rescan",
                        label = if (subsonicState.isSyncingLibrary) "Syncing Library…" else "Rescan Library",
                        trailingValue = "${subsonicState.trackCount}",
                        showChevron = false,
                        onSelect = { if (!subsonicState.isSyncingLibrary) onRescanSubsonicLibrary() }
                    )
                )
                add(
                    IpodMenuEntry(
                        id = "subsonic_disconnect",
                        label = "Disconnect Server",
                        showChevron = false,
                        onSelect = onDisconnectSubsonic
                    )
                )
            }
        }
        IpodPage.SettingsSpotify -> listOf(
            IpodMenuEntry(
                id = "spotify_toggle",
                label = "Spotify",
                trailingValue = if (libraryState.settings.spotifyEnabled) "On" else "Off",
                showChevron = false,
                onSelect = { onToggleSpotify(!libraryState.settings.spotifyEnabled) }
            ),
            IpodMenuEntry(
                id = "spotify_quality",
                label = "Spotify Quality",
                trailingValue = libraryState.settings.spotifyAudioQuality.displayName,
                showChevron = true,
                onSelect = { pushPage(IpodPage.SpotifyQualityPicker) }
            ),
            IpodMenuEntry(
                id = "spotify_setup",
                label = "Spotify Setup",
                trailingValue = if (spotifyConnected) "Connected" else "Connect",
                showChevron = true,
                onSelect = onOpenSpotifySetupGuide
            )
        )
        IpodPage.SettingsYtMusic -> buildList {
            add(
                IpodMenuEntry(
                    id = "ytmusic_toggle",
                    label = "YouTube Music",
                    trailingValue = if (libraryState.settings.ytMusicEnabled) "On" else "Off",
                    showChevron = false,
                    onSelect = { onToggleYtMusic(!libraryState.settings.ytMusicEnabled) }
                )
            )
            add(
                IpodMenuEntry(
                    id = "ytmusic_setup",
                    label = "Setup & Sign In",
                    trailingValue = if (ytMusicState.session.isAuthenticated) "Signed In" else "Configure",
                    showChevron = true,
                    onSelect = onOpenYtMusicSetup
                )
            )
            if (ytMusicState.session.isAuthenticated) {
                add(
                    IpodMenuEntry(
                        id = "ytmusic_signout",
                        label = "Sign Out",
                        trailingValue = "Clear",
                        showChevron = false,
                        onSelect = onDisconnectYtMusic
                    )
                )
            }
        }
        IpodPage.YtMusicMenu -> listOf(
            IpodMenuEntry("ytm_home", "Home", showChevron = true) {
                if (ytMusicState.homeFeed.isEmpty && !ytMusicState.homeFeed.isLoading) {
                    ytMusicActions.onRefreshHome()
                }
                pushPage(IpodPage.YtMusicHome)
            },
            IpodMenuEntry("ytm_search", "Search", showChevron = true) {
                pushPage(IpodPage.YtMusicSearch)
            },
            IpodMenuEntry("ytm_library", "Library", showChevron = true) {
                if (ytMusicState.session.isAuthenticated && !ytMusicState.library.hasLoaded && !ytMusicState.library.isLoading) {
                    ytMusicActions.onRefreshLibrary()
                }
                pushPage(IpodPage.YtMusicLibrary)
            },
            IpodMenuEntry("ytm_refresh", "Refresh Home", showChevron = false) {
                ytMusicActions.onRefreshHome()
            }
        )
        IpodPage.YtMusicSearch -> {
            val suggestionEntries = ytMusicState.searchSuggestions.take(8).mapIndexed { idx, suggestion ->
                IpodMenuEntry(
                    id = "ytm_sug_$idx",
                    label = suggestion,
                    subtitle = "Suggestion",
                    showChevron = true,
                    onSelect = {
                        keyboardController?.hide()
                        focusManager.clearFocus(force = true)
                        ytMusicActions.onSubmitSearch(suggestion)
                    }
                )
            }
            val resultEntries = ytMusicState.searchResults.items.map { item ->
                when (item) {
                    is YtMusicShelfItem.Track -> IpodMenuEntry(
                        item.id, item.title, subtitle = item.subtitle,
                        artworkUrl = item.thumbnailUrl, showArtwork = true, showChevron = false
                    ) {
                        ytMusicActions.onPlayTrack(item.track, null)
                        pushPage(IpodPage.NowPlaying)
                    }
                    is YtMusicShelfItem.Album -> IpodMenuEntry(
                        item.id, item.title, subtitle = item.subtitle,
                        artworkUrl = item.thumbnailUrl, showArtwork = true, showChevron = true
                    ) {
                        ytMusicActions.onOpenAlbum(item.album.browseId)
                        pushPage(IpodPage.YtMusicAlbumDetail)
                    }
                    is YtMusicShelfItem.Artist -> IpodMenuEntry(
                        item.id, item.title, subtitle = item.subtitle,
                        artworkUrl = item.thumbnailUrl, showArtwork = true, showChevron = true
                    ) {
                        ytMusicActions.onOpenArtist(item.artist.browseId)
                        pushPage(IpodPage.YtMusicArtistDetail)
                    }
                    is YtMusicShelfItem.Playlist -> IpodMenuEntry(
                        item.id, item.title, subtitle = item.subtitle,
                        artworkUrl = item.thumbnailUrl, showArtwork = true, showChevron = true
                    ) {
                        ytMusicActions.onOpenPlaylist(item.playlist.playlistId)
                        pushPage(IpodPage.YtMusicPlaylistDetail)
                    }
                }
            }
            suggestionEntries + resultEntries
        }
        IpodPage.YtMusicHome -> when {
            ytMusicState.homeFeed.isLoading && ytMusicState.homeFeed.isEmpty -> listOf(
                IpodMenuEntry("ytm_loading", "Loading…", showChevron = false) {}
            )
            ytMusicState.homeFeed.errorMessage != null && ytMusicState.homeFeed.isEmpty -> listOf(
                IpodMenuEntry("ytm_error", "Retry", subtitle = ytMusicState.homeFeed.errorMessage, showChevron = false) {
                    ytMusicActions.onRefreshHome()
                }
            )
            else -> ytMusicState.homeFeed.shelves.mapIndexed { idx, shelf ->
                IpodMenuEntry(
                    id = "ytm_shelf_$idx",
                    label = shelf.title,
                    artworkUrl = shelf.items.firstNotNullOfOrNull { it.thumbnailUrl },
                    showArtwork = true,
                    trailingValue = "${shelf.items.size}",
                    showChevron = true,
                    onSelect = { pushPage(IpodPage.YtMusicShelfItems(idx, shelf.title)) }
                )
            }
        }
        is IpodPage.YtMusicShelfItems -> {
            val shelf = ytMusicState.homeFeed.shelves.getOrNull(page.shelfIndex)
            shelf?.items.orEmpty().map { item ->
                when (item) {
                    is YtMusicShelfItem.Track -> IpodMenuEntry(
                        item.id, item.title, subtitle = item.subtitle,
                        artworkUrl = item.thumbnailUrl, showArtwork = true, showChevron = false
                    ) {
                        ytMusicActions.onPlayTrack(item.track, null)
                        pushPage(IpodPage.NowPlaying)
                    }
                    is YtMusicShelfItem.Album -> IpodMenuEntry(
                        item.id, item.title, subtitle = item.subtitle,
                        artworkUrl = item.thumbnailUrl, showArtwork = true, showChevron = true
                    ) {
                        ytMusicActions.onOpenAlbum(item.album.browseId)
                        pushPage(IpodPage.YtMusicAlbumDetail)
                    }
                    is YtMusicShelfItem.Artist -> IpodMenuEntry(
                        item.id, item.title, subtitle = item.subtitle,
                        artworkUrl = item.thumbnailUrl, showArtwork = true, showChevron = true
                    ) {
                        ytMusicActions.onOpenArtist(item.artist.browseId)
                        pushPage(IpodPage.YtMusicArtistDetail)
                    }
                    is YtMusicShelfItem.Playlist -> IpodMenuEntry(
                        item.id, item.title, subtitle = item.subtitle,
                        artworkUrl = item.thumbnailUrl, showArtwork = true, showChevron = true
                    ) {
                        ytMusicActions.onOpenPlaylist(item.playlist.playlistId)
                        pushPage(IpodPage.YtMusicPlaylistDetail)
                    }
                }
            }.ifEmpty { listOf(IpodMenuEntry("ytm_empty", "No items", showChevron = false) {}) }
        }
        IpodPage.YtMusicLibrary -> if (!ytMusicState.session.isAuthenticated) {
            listOf(
                IpodMenuEntry("ytm_signin", "Sign In to YouTube Music", showChevron = true) {
                    onOpenYtMusicSetup()
                }
            )
        } else {
            listOf(
                IpodMenuEntry("ytm_liked", "Liked Songs", trailingValue = "${ytMusicState.library.likedSongs.size}") {
                    pushPage(IpodPage.YtMusicLikedSongs)
                },
                IpodMenuEntry("ytm_playlists", "Playlists", trailingValue = "${ytMusicState.library.playlists.size}") {
                    pushPage(IpodPage.YtMusicPlaylists)
                },
                IpodMenuEntry("ytm_albums", "Albums", trailingValue = "${ytMusicState.library.albums.size}") {
                    pushPage(IpodPage.YtMusicAlbums)
                },
                IpodMenuEntry("ytm_artists", "Artists", trailingValue = "${ytMusicState.library.artists.size}") {
                    pushPage(IpodPage.YtMusicArtists)
                },
                IpodMenuEntry("ytm_podcasts", "Podcasts") {
                    if (ytMusicState.library.podcastShelves.isEmpty() && !ytMusicState.library.isLoadingPodcasts) {
                        ytMusicActions.onRefreshPodcasts()
                    }
                    pushPage(IpodPage.YtMusicPodcasts)
                }
            )
        }
        IpodPage.YtMusicLikedSongs -> ytMusicState.library.likedSongs.mapIndexed { idx, track ->
            IpodMenuEntry(
                "ytm_liked_$idx", track.title, subtitle = track.artistDisplay,
                artworkUrl = track.bestThumbnailUrl, showArtwork = true, showChevron = false
            ) {
                ytMusicActions.onPlayTracks(ytMusicState.library.likedSongs, idx, false)
                pushPage(IpodPage.NowPlaying)
            }
        }.ifEmpty { listOf(IpodMenuEntry("ytm_liked_empty", "No liked songs", showChevron = false) {}) }
        IpodPage.YtMusicPlaylists -> ytMusicState.library.playlists.map { pl ->
            IpodMenuEntry(
                "ytm_pl_${pl.playlistId}", pl.title, subtitle = pl.author,
                artworkUrl = pl.bestThumbnailUrl, showArtwork = true, showChevron = true
            ) {
                ytMusicActions.onOpenPlaylist(pl.playlistId)
                pushPage(IpodPage.YtMusicPlaylistDetail)
            }
        }.ifEmpty { listOf(IpodMenuEntry("ytm_pl_empty", "No playlists", showChevron = false) {}) }
        IpodPage.YtMusicAlbums -> ytMusicState.library.albums.map { album ->
            IpodMenuEntry(
                "ytm_alb_${album.browseId}", album.title, subtitle = album.artistDisplay,
                artworkUrl = album.bestThumbnailUrl, showArtwork = true, showChevron = true
            ) {
                ytMusicActions.onOpenAlbum(album.browseId)
                pushPage(IpodPage.YtMusicAlbumDetail)
            }
        }.ifEmpty { listOf(IpodMenuEntry("ytm_alb_empty", "No albums", showChevron = false) {}) }
        IpodPage.YtMusicArtists -> ytMusicState.library.artists.map { artist ->
            IpodMenuEntry(
                "ytm_art_${artist.browseId}", artist.name,
                artworkUrl = artist.bestThumbnailUrl, showArtwork = true, showChevron = true
            ) {
                ytMusicActions.onOpenArtist(artist.browseId)
                pushPage(IpodPage.YtMusicArtistDetail)
            }
        }.ifEmpty { listOf(IpodMenuEntry("ytm_art_empty", "No artists", showChevron = false) {}) }
        IpodPage.YtMusicPodcasts -> {
            val podItems = ytMusicState.library.podcastShelves.flatMap { it.items }
            when {
                ytMusicState.library.isLoadingPodcasts && podItems.isEmpty() -> listOf(
                    IpodMenuEntry("ytm_pod_load", "Loading podcasts…", showChevron = false) {}
                )
                podItems.isEmpty() -> listOf(
                    IpodMenuEntry(
                        "ytm_pod_empty",
                        if (ytMusicState.session.isAuthenticated) "No followed podcasts" else "Sign in for podcasts",
                        showChevron = false
                    ) {
                        ytMusicActions.onRefreshPodcasts()
                    }
                )
                else -> podItems.map { item ->
                    when (item) {
                        is YtMusicShelfItem.Track -> IpodMenuEntry(
                            "pod_${item.id}", item.title, subtitle = item.subtitle,
                            artworkUrl = item.thumbnailUrl, showArtwork = true, showChevron = false
                        ) {
                            ytMusicActions.onPlayTrack(item.track, null)
                            pushPage(IpodPage.NowPlaying)
                        }
                        is YtMusicShelfItem.Playlist -> IpodMenuEntry(
                            "pod_${item.id}", item.title, subtitle = item.subtitle,
                            artworkUrl = item.thumbnailUrl, showArtwork = true, showChevron = true
                        ) {
                            ytMusicActions.onOpenPlaylist(item.playlist.playlistId)
                            pushPage(IpodPage.YtMusicPlaylistDetail)
                        }
                        is YtMusicShelfItem.Album -> IpodMenuEntry(
                            "pod_${item.id}", item.title, subtitle = item.subtitle,
                            artworkUrl = item.thumbnailUrl, showArtwork = true, showChevron = true
                        ) {
                            ytMusicActions.onOpenAlbum(item.album.browseId)
                            pushPage(IpodPage.YtMusicAlbumDetail)
                        }
                        is YtMusicShelfItem.Artist -> IpodMenuEntry(
                            "pod_${item.id}", item.title, subtitle = item.subtitle,
                            artworkUrl = item.thumbnailUrl, showArtwork = true, showChevron = true
                        ) {
                            ytMusicActions.onOpenArtist(item.artist.browseId)
                            pushPage(IpodPage.YtMusicArtistDetail)
                        }
                    }
                }
            }
        }
        IpodPage.YtMusicArtistDetail -> when {
            ytMusicState.isLoadingDetail -> listOf(IpodMenuEntry("ytm_det_load", "Loading…", showChevron = false) {})
            ytMusicState.selectedArtist == null -> listOf(IpodMenuEntry("ytm_det_err", ytMusicState.detailError ?: "Unavailable", showChevron = false) {})
            else -> buildList {
                val artist = ytMusicState.selectedArtist
                val topFive = artist.topSongs.take(5)
                if (artist.topSongs.isNotEmpty()) {
                    add(IpodMenuEntry("ytm_art_shuffle", "Shuffle Top Songs", showChevron = false) {
                        ytMusicActions.onPlayTracks(artist.topSongs, 0, true)
                        pushPage(IpodPage.NowPlaying)
                    })
                }
                topFive.forEachIndexed { idx, track ->
                    add(IpodMenuEntry(
                        "ytm_at_$idx", track.title, subtitle = "Top Song",
                        artworkUrl = track.bestThumbnailUrl, showArtwork = true, showChevron = false
                    ) {
                        ytMusicActions.onPlayTracks(topFive, idx, false)
                        pushPage(IpodPage.NowPlaying)
                    })
                }
                artist.albums.forEach { album ->
                    add(IpodMenuEntry(
                        "ytm_aa_${album.browseId}", album.title, subtitle = album.year ?: "Album",
                        artworkUrl = album.bestThumbnailUrl, showArtwork = true, showChevron = true
                    ) {
                        ytMusicActions.onOpenAlbum(album.browseId)
                        pushPage(IpodPage.YtMusicAlbumDetail)
                    })
                }
                artist.singles.forEach { single ->
                    add(IpodMenuEntry(
                        "ytm_as_${single.browseId}", single.title, subtitle = single.year ?: "Single / EP",
                        artworkUrl = single.bestThumbnailUrl, showArtwork = true, showChevron = true
                    ) {
                        ytMusicActions.onOpenAlbum(single.browseId)
                        pushPage(IpodPage.YtMusicAlbumDetail)
                    })
                }
                artist.relatedArtists.forEach { rel ->
                    add(IpodMenuEntry(
                        "ytm_ar_${rel.browseId}", rel.name, subtitle = "Related Artist",
                        artworkUrl = rel.bestThumbnailUrl, showArtwork = true, showChevron = true
                    ) {
                        ytMusicActions.onOpenArtist(rel.browseId)
                        pushPage(IpodPage.YtMusicArtistDetail)
                    })
                }
            }
        }
        IpodPage.YtMusicAlbumDetail -> when {
            ytMusicState.isLoadingDetail -> listOf(IpodMenuEntry("ytm_det_load", "Loading…", showChevron = false) {})
            ytMusicState.selectedAlbum == null -> listOf(IpodMenuEntry("ytm_det_err", ytMusicState.detailError ?: "Unavailable", showChevron = false) {})
            else -> buildList {
                val album = ytMusicState.selectedAlbum
                if (ytMusicState.session.isAuthenticated && !album.audioPlaylistId.isNullOrBlank()) {
                    val isSaved = ytMusicState.library.albums.any { it.browseId == album.browseId }
                    add(
                        IpodMenuEntry(
                            id = "ytm_alb_save_toggle",
                            label = if (isSaved) "Remove from YTM Library" else "Add to YTM Library",
                            showChevron = false,
                            onSelect = { ytMusicActions.onToggleSaveAlbum(album) }
                        )
                    )
                }
                album.tracks.forEachIndexed { idx, track ->
                    add(
                        IpodMenuEntry(
                            "ytm_albt_$idx", track.title, subtitle = track.durationText,
                            artworkUrl = track.bestThumbnailUrl ?: album.bestThumbnailUrl, showArtwork = true, showChevron = false
                        ) {
                            ytMusicActions.onPlayTracks(album.tracks, idx, false)
                            pushPage(IpodPage.NowPlaying)
                        }
                    )
                }
            }
        }
        IpodPage.YtMusicPlaylistDetail -> when {
            ytMusicState.isLoadingDetail -> listOf(IpodMenuEntry("ytm_det_load", "Loading…", showChevron = false) {})
            ytMusicState.selectedPlaylist == null -> listOf(IpodMenuEntry("ytm_det_err", ytMusicState.detailError ?: "Unavailable", showChevron = false) {})
            else -> ytMusicState.selectedPlaylist.tracks.mapIndexed { idx, track ->
                IpodMenuEntry(
                    "ytm_plt_$idx", track.title, subtitle = track.artistDisplay,
                    artworkUrl = track.bestThumbnailUrl ?: ytMusicState.selectedPlaylist.bestThumbnailUrl,
                    showArtwork = true, showChevron = false
                ) {
                    ytMusicActions.onPlayTracks(ytMusicState.selectedPlaylist.tracks, idx, false)
                    pushPage(IpodPage.NowPlaying)
                }
            }
        }
        IpodPage.InterfacePicker -> AppInterfaceMode.entries.map { mode ->
            IpodMenuEntry(
                id = "interface_${mode.name.lowercase()}",
                label = mode.displayName,
                trailingValue = if (mode == libraryState.settings.interfaceMode) "✓" else null,
                showChevron = false,
                onSelect = { onSelectInterfaceMode(mode) }
            )
        }
        IpodPage.ChassisColorPicker -> IpodChassisColor.entries.map { colorOption ->
            IpodMenuEntry(
                id = "chassis_${colorOption.name}",
                label = colorOption.displayName,
                swatchColor = colorOption.toPalette().swatch,
                trailingValue = if (colorOption == chassisColor) "✓" else null,
                showChevron = false,
                onSelect = { onSelectChassisColor(colorOption) }
            )
        }
        IpodPage.SpotifyQualityPicker -> SpotifyAudioQuality.entries.map { quality ->
            IpodMenuEntry(
                id = "spotify_quality_${quality.name.lowercase()}",
                label = quality.displayName,
                subtitle = quality.bitrateLabel,
                trailingValue = if (quality == libraryState.settings.spotifyAudioQuality) "✓" else null,
                showChevron = false,
                onSelect = { onSelectSpotifyAudioQuality(quality) }
            )
        }
        IpodPage.PlexQualityPicker -> PlexAudioQuality.entries.map { quality ->
            IpodMenuEntry(
                id = "plex_quality_${quality.name.lowercase()}",
                label = quality.displayName,
                subtitle = quality.description,
                trailingValue = if (quality == libraryState.settings.plexAudioQuality) "✓" else null,
                showChevron = false,
                onSelect = { onSelectPlexAudioQuality(quality) }
            )
        }
        IpodPage.SubsonicQualityPicker -> SubsonicAudioQuality.entries.map { quality ->
            IpodMenuEntry(
                id = "subsonic_quality_${quality.name.lowercase()}",
                label = quality.displayName,
                subtitle = quality.description,
                trailingValue = if (quality == libraryState.settings.subsonicAudioQuality) "✓" else null,
                showChevron = false,
                onSelect = { onSelectSubsonicAudioQuality(quality) }
            )
        }
        IpodPage.PlexCacheLimitPicker -> PlexStreamCacheLimit.entries.map { limit ->
            IpodMenuEntry(
                id = "plex_cache_limit_${limit.name.lowercase()}",
                label = limit.displayName,
                trailingValue = if (limit == libraryState.settings.plexStreamCacheLimit) "✓" else null,
                showChevron = false,
                onSelect = { onSelectPlexStreamCacheLimit(limit) }
            )
        }
        IpodPage.PlexPreloadPicker -> (0..3).map { count ->
            IpodMenuEntry(
                id = "plex_preload_$count",
                label = when (count) {
                    0 -> "Off"
                    1 -> "Next 1 song"
                    else -> "Next $count songs"
                },
                trailingValue = if (count == libraryState.settings.plexPreloadNextCount) "✓" else null,
                showChevron = false,
                onSelect = { onSelectPlexPreloadCount(count) }
            )
        }
        IpodPage.PlexOfflineManager -> buildList {
            val items = plexState.offlineItems
            val albums = plexState.offlineAlbums
            if (items.isNotEmpty()) {
                val totalStr = Formatter.formatShortFileSize(context, items.sumOf { it.fileSizeBytes })
                add(
                    IpodMenuEntry(
                        id = "plex_offline_delete_all",
                        label = "Delete All Offline (${items.size})",
                        subtitle = "${albums.size} ${if (albums.size == 1) "album" else "albums"} • Free $totalStr",
                        trailingValue = "Clear",
                        showChevron = false,
                        onSelect = onClearAllPlexOfflineDownloads
                    )
                )
            }
            albums.forEach { album ->
                val albumSizeStr = Formatter.formatShortFileSize(context, album.totalBytes)
                add(
                    IpodMenuEntry(
                        id = "plex_offline_album_${album.albumKey}",
                        label = album.albumName,
                        subtitle = "${album.artistName} • ${album.trackCount} ${if (album.trackCount == 1) "song" else "songs"} • $albumSizeStr • ${album.storageBadge}",
                        artworkUrl = album.artworkUrl,
                        showArtwork = true,
                        trailingValue = "Album",
                        showChevron = true,
                        onSelect = { pushPage(IpodPage.PlexOfflineAlbumDetail(album.albumKey, album.albumName)) }
                    )
                )
            }
            items.forEach { item ->
                val sizeStr = Formatter.formatShortFileSize(context, item.fileSizeBytes)
                add(
                    IpodMenuEntry(
                        id = "plex_offline_${item.fileId}",
                        label = item.title,
                        subtitle = "${item.artist} • $sizeStr • ${item.formatLabel} • ${item.storageBadge}",
                        trailingValue = "Delete",
                        showChevron = false,
                        onSelect = { onRemoveOfflinePlexTrack(item.fileId) }
                    )
                )
            }
        }
        is IpodPage.PlexOfflineAlbumDetail -> buildList {
            val album = plexState.offlineAlbums.firstOrNull { it.albumKey == page.albumKey }
            if (album != null) {
                val albumSizeStr = Formatter.formatShortFileSize(context, album.totalBytes)
                add(
                    IpodMenuEntry(
                        id = "plex_offline_delete_album_${album.albumKey}",
                        label = "Delete Entire Album (${album.trackCount} ${if (album.trackCount == 1) "song" else "songs"})",
                        subtitle = "${album.storageDetailLabel} • Free $albumSizeStr",
                        trailingValue = "Delete",
                        showChevron = false,
                        onSelect = {
                            onRemoveOfflinePlexAlbum(album.albumName, album.tracks.map { it.fileId })
                            popPage()
                        }
                    )
                )
                album.tracks.forEach { item ->
                    val sizeStr = Formatter.formatShortFileSize(context, item.fileSizeBytes)
                    add(
                        IpodMenuEntry(
                            id = "plex_offline_album_track_${item.fileId}",
                            label = item.title,
                            subtitle = "${item.storageBadge} • $sizeStr • ${item.formatLabel}",
                            trailingValue = "Delete",
                            showChevron = false,
                            onSelect = { onRemoveOfflinePlexTrack(item.fileId) }
                        )
                    )
                }
            }
        }
        IpodPage.CoverFlow, IpodPage.NowPlaying -> emptyList()
    }

    val menuItems: List<IpodMenuEntry> = remember(
        currentPage,
        libraryState.tracks,
        libraryState.albums,
        libraryState.artists,
        libraryState.genres,
        libraryState.hasLocalAudioPermission,
        libraryState.isOffline,
        playbackState.currentTrack,
        playbackState.isPlaying,
        playbackState.shuffleEnabled,
        playbackState.repeatMode,
        chassisColor,
        darkThemeOverride,
        libraryState.settings.interfaceMode,
        libraryState.settings.albumSortOrder,
        libraryState.settings.localMusicEnabled,
        libraryState.settings.spotifyEnabled,
        libraryState.settings.ytMusicEnabled,
        libraryState.settings.plexEnabled,
        libraryState.settings.subsonicEnabled,
        libraryState.settings.gaplessPlaybackEnabled,
        libraryState.settings.spotifyAudioQuality,
        libraryState.settings.plexAudioQuality,
        libraryState.settings.subsonicAudioQuality,
        libraryState.settings.plexStreamCacheLimit,
        libraryState.settings.plexPreloadNextCount,
        libraryState.settings.plexSaveOfflineLocally,
        libraryState.settings.plexOfflineFolderUri,
        spotifyConnected,
        ytMusicState,
        plexState,
        plexConnected,
        plexServerName,
        subsonicState,
        spotifyState,
        spotifyArtistShowAllPopular,
        spotifySearchQuery
    ) {
        menuItemsForPage(currentPage)
    }

    val safeSelectedIdx = when (currentPage) {
        IpodPage.CoverFlow -> if (libraryState.albums.isEmpty()) 0 else currentSelection.coerceIn(0, libraryState.albums.lastIndex)
        else -> if (menuItems.isEmpty()) 0 else currentSelection.coerceIn(0, menuItems.lastIndex)
    }

    fun titleForPage(page: IpodPage): String = when (page) {
        IpodPage.Home -> "iPod"
        IpodPage.SpotifyHome -> "Spotify Home"
        is IpodPage.SpotifyHomeSection -> page.title
        IpodPage.SpotifyPlaylists -> "Playlists"
        IpodPage.SpotifyPlaylistTracks -> spotifyState.selectedPlaylist?.name ?: "Playlist"
        IpodPage.SpotifySearch -> "Search Spotify"
        IpodPage.SpotifyArtist -> spotifyState.selectedArtist?.name ?: "Artist"
        IpodPage.SpotifyArtistDiscography -> "Discography"
        IpodPage.SpotifyAlbum -> spotifyState.selectedAlbum?.name ?: "Album"
        IpodPage.YtMusicMenu -> "Recommendations"
        IpodPage.YtMusicHome -> "Recommendations"
        IpodPage.YtMusicSearch -> "Search YTM"
        is IpodPage.YtMusicShelfItems -> page.title
        IpodPage.YtMusicLibrary -> "YTM Library"
        IpodPage.YtMusicLikedSongs -> "Liked Songs"
        IpodPage.YtMusicPlaylists -> "Playlists"
        IpodPage.YtMusicAlbums -> "Albums"
        IpodPage.YtMusicArtists -> "Artists"
        IpodPage.YtMusicPodcasts -> "Podcasts"
        IpodPage.YtMusicArtistDetail -> ytMusicState.selectedArtist?.name ?: "Artist"
        IpodPage.YtMusicAlbumDetail -> ytMusicState.selectedAlbum?.title ?: "Album"
        IpodPage.YtMusicPlaylistDetail -> ytMusicState.selectedPlaylist?.title ?: "Playlist"
        IpodPage.CoverFlow -> "Cover Flow"
        IpodPage.Artists -> "Artists"
        is IpodPage.ArtistAlbums -> page.artistName
        IpodPage.Albums -> "Albums"
        is IpodPage.AlbumTracks -> page.albumTitle
        IpodPage.Songs -> "Songs"
        IpodPage.Genres -> "Genres"
        IpodPage.Favorites -> "Favourites"
        is IpodPage.GenreTracks -> page.genreName
        IpodPage.NowPlaying -> if (nowPlayingDisplayMode == 1) "Lyrics" else "Now Playing"
        IpodPage.Settings -> "Settings"
        IpodPage.SettingsAppearance -> "Appearance"
        IpodPage.SettingsPlayback -> "Playback"
        IpodPage.SettingsLocalMusic -> "Local Music"
        IpodPage.SettingsPlex -> "Plex"
        IpodPage.SettingsSubsonic -> "Subsonic"
        IpodPage.SettingsSpotify -> "Spotify"
        IpodPage.SettingsYtMusic -> "YouTube Music"
        IpodPage.InterfacePicker -> "Interface"
        IpodPage.ChassisColorPicker -> "Chassis Color"
        IpodPage.SpotifyQualityPicker -> "Spotify Quality"
        IpodPage.PlexQualityPicker -> "Plex Quality"
        IpodPage.SubsonicQualityPicker -> "Subsonic Quality"
        IpodPage.PlexCacheLimitPicker -> "Stream Cache Limit"
        IpodPage.PlexPreloadPicker -> "Preload Next Songs"
        IpodPage.PlexOfflineManager -> "Offline Media"
        is IpodPage.PlexOfflineAlbumDetail -> page.albumName
    }

    val pageTitle = titleForPage(currentPage)

    val chassisPalette = chassisColor.toPalette()
    val animatedBodyTop by animateColorAsState(
        targetValue = chassisPalette.bodyTop,
        animationSpec = tween(260),
        label = "chassis_body_top"
    )
    val animatedBodyMid by animateColorAsState(
        targetValue = chassisPalette.bodyMid,
        animationSpec = tween(260),
        label = "chassis_body_mid"
    )
    val animatedBodyBottom by animateColorAsState(
        targetValue = chassisPalette.bodyBottom,
        animationSpec = tween(260),
        label = "chassis_body_bottom"
    )
    val chassisGradient = listOf(animatedBodyTop, animatedBodyMid, animatedBodyBottom)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(chassisGradient))
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("ipod_mode_root")
    ) {
        val isWideLandscape = maxWidth > maxHeight && maxWidth >= 600.dp

        val handleWheelScroll: (Int) -> Unit = { delta ->
            when (currentPage) {
                IpodPage.NowPlaying -> {
                    val activeTrack = playbackState.currentTrack
                    if (nowPlayingDisplayMode == 2 && activeTrack != null) {
                        if (delta > 0 && !activeTrack.isFavorite) {
                            onToggleFavorite(activeTrack)
                        } else if (delta < 0 && activeTrack.isFavorite) {
                            onToggleFavorite(activeTrack)
                        }
                    } else {
                        val dur = playbackState.durationMs
                        if (dur > 0L) {
                            val target = (playbackState.positionMs + delta * 5_000L).coerceIn(0L, dur)
                            onSeekTo(target)
                        }
                    }
                }
                IpodPage.CoverFlow -> {
                    val albums = libraryState.albums
                    if (albums.isNotEmpty()) {
                        if (coverFlowFlipped) {
                            val activeAlbum = albums[safeSelectedIdx.coerceIn(0, albums.lastIndex)]
                            if (activeAlbum.tracks.isNotEmpty()) {
                                coverFlowTrackIndex = (coverFlowTrackIndex + delta)
                                    .coerceIn(0, activeAlbum.tracks.lastIndex)
                            }
                        } else {
                            stepSelection(delta, albums.size)
                            coverFlowTrackIndex = 0
                        }
                    }
                }
                else -> {
                    stepSelection(delta, menuItems.size)
                }
            }
        }

        val handleSelect: () -> Unit = {
            when (currentPage) {
                IpodPage.NowPlaying -> {
                    val activeTrack = playbackState.currentTrack
                    if (activeTrack != null) {
                        // Authentic iPod Classic center-click cycle: Artwork -> Lyrics -> Favourite -> Artwork
                        nowPlayingDisplayMode = (nowPlayingDisplayMode + 1) % 3
                    }
                }
                IpodPage.CoverFlow -> {
                    val albums = libraryState.albums
                    if (albums.isNotEmpty()) {
                        val activeAlbum = albums[safeSelectedIdx.coerceIn(0, albums.lastIndex)]
                        if (coverFlowFlipped) {
                            if (activeAlbum.tracks.isNotEmpty()) {
                                val trackIdx = coverFlowTrackIndex.coerceIn(0, activeAlbum.tracks.lastIndex)
                                onPlayTracks(activeAlbum.tracks, trackIdx, false)
                                pushPage(IpodPage.NowPlaying)
                            }
                        } else {
                            coverFlowFlipped = true
                            coverFlowTrackIndex = 0
                        }
                    }
                }
                else -> {
                    menuItems.getOrNull(safeSelectedIdx)?.onSelect?.invoke()
                }
            }
        }

        val handlePrev: () -> Unit = {
            when {
                currentPage == IpodPage.CoverFlow && !coverFlowFlipped -> {
                    stepSelection(-1, libraryState.albums.size)
                    coverFlowTrackIndex = 0
                }
                currentPage == IpodPage.NowPlaying || playbackState.currentTrack != null -> onSkipPrevious()
                else -> stepSelection(-1, menuItems.size)
            }
        }

        val handleNext: () -> Unit = {
            when {
                currentPage == IpodPage.CoverFlow && !coverFlowFlipped -> {
                    stepSelection(1, libraryState.albums.size)
                    coverFlowTrackIndex = 0
                }
                currentPage == IpodPage.NowPlaying || playbackState.currentTrack != null -> onSkipNext()
                else -> stepSelection(1, menuItems.size)
            }
        }

        val lcdContent: @Composable (Modifier) -> Unit = { lcdModifier ->
            IpodLcdBezel(
                pageTitle = pageTitle,
                currentPage = currentPage,
                navDirection = navDirection,
                isDarkMode = isDarkMode,
                spotifyState = spotifyState,
                spotifySearchQuery = spotifySearchQuery,
                onSpotifySearchQueryChange = { q ->
                    spotifySearchQuery = q
                    spotifyActions.onSearchCatalog(q)
                },
                ytMusicState = ytMusicState,
                ytMusicSearchQuery = ytMusicSearchQuery,
                onYtMusicSearchQueryChange = { q ->
                    ytMusicSearchQuery = q
                    ytMusicActions.onSearchQueryChange(q)
                },
                menuItemsForPage = { page ->
                    if (page == currentPage) menuItems else menuItemsForPage(page)
                },
                selectedIndexForPage = { page, count ->
                    val raw = if (page == currentPage) currentSelection else (lastSelectionByPage[page] ?: 0)
                    if (count <= 0) 0 else raw.coerceIn(0, count - 1)
                },
                listStateForPage = { page ->
                    listStatesByPage.getOrPut(page) { LazyListState() }
                },
                coverFlowFlipped = coverFlowFlipped,
                coverFlowTrackIndex = coverFlowTrackIndex,
                nowPlayingDisplayMode = nowPlayingDisplayMode,
                lyricsState = lyricsState,
                plexState = plexState,
                libraryState = libraryState,
                playbackState = playbackState,
                imageLoader = imageLoader,
                onTapItem = { page, idx ->
                    if (page == currentPage) {
                        setSelection(idx, menuItems.size)
                        menuItems.getOrNull(idx)?.onSelect?.invoke()
                    }
                },
                onCoverFlowStep = { delta ->
                    stepSelection(delta, libraryState.albums.size)
                    coverFlowTrackIndex = 0
                },
                onCoverFlowSelectAlbum = { idx ->
                    setSelection(idx, libraryState.albums.size)
                    coverFlowTrackIndex = 0
                },
                onCoverFlowToggleFlip = {
                    coverFlowFlipped = !coverFlowFlipped
                    coverFlowTrackIndex = 0
                },
                onCoverFlowPlayTrack = { album, trackIdx ->
                    coverFlowTrackIndex = trackIdx
                    onPlayTracks(album.tracks, trackIdx, false)
                    pushPage(IpodPage.NowPlaying)
                },
                onToggleNowPlayingFavorite = {
                    playbackState.currentTrack?.let { track ->
                        onToggleFavorite(track)
                        nowPlayingDisplayMode = 0
                    }
                },
                onToggleNowPlayingLyrics = {
                    nowPlayingDisplayMode = if (nowPlayingDisplayMode == 1) 0 else 1
                },
                onSeekTo = onSeekTo,
                onRetryLyrics = onRetryLyrics,
                modifier = lcdModifier
            )
        }

        if (isWideLandscape) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 24.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(24.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                lcdContent(
                    Modifier
                        .weight(1.15f)
                        .fillMaxHeight()
                )
                IpodClickWheel(
                    chassisColor = chassisColor,
                    isPlaying = playbackState.isPlaying,
                    onScrollStep = handleWheelScroll,
                    onMenuClick = { popPage() },
                    onSelectClick = handleSelect,
                    onPreviousClick = handlePrev,
                    onNextClick = handleNext,
                    onPlayPauseClick = onTogglePlayPause,
                    modifier = Modifier
                        .weight(0.85f)
                        .fillMaxHeight()
                )
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 500.dp)
                    .align(Alignment.Center)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                lcdContent(
                    Modifier
                        .fillMaxWidth()
                        .weight(0.58f)
                )

                Spacer(Modifier.height(12.dp))

                IpodClickWheel(
                    chassisColor = chassisColor,
                    isPlaying = playbackState.isPlaying,
                    onScrollStep = handleWheelScroll,
                    onMenuClick = { popPage() },
                    onSelectClick = handleSelect,
                    onPreviousClick = handlePrev,
                    onNextClick = handleNext,
                    onPlayPauseClick = onTogglePlayPause,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(0.42f)
                )
            }
        }
    }
}

@Composable
private fun IpodLcdBezel(
    pageTitle: String,
    currentPage: IpodPage,
    navDirection: Int,
    isDarkMode: Boolean,
    spotifyState: SpotifyUiState,
    spotifySearchQuery: String,
    onSpotifySearchQueryChange: (String) -> Unit,
    ytMusicState: YtMusicUiState = YtMusicUiState(),
    ytMusicSearchQuery: String = "",
    onYtMusicSearchQueryChange: (String) -> Unit = {},
    menuItemsForPage: (IpodPage) -> List<IpodMenuEntry>,
    selectedIndexForPage: (IpodPage, Int) -> Int,
    listStateForPage: (IpodPage) -> LazyListState,
    coverFlowFlipped: Boolean,
    coverFlowTrackIndex: Int,
    nowPlayingDisplayMode: Int,
    lyricsState: LyricsUiState,
    plexState: PlexUiState,
    libraryState: CadenceLibraryState,
    playbackState: PlaybackUiState,
    imageLoader: ImageLoader,
    onTapItem: (IpodPage, Int) -> Unit,
    onCoverFlowStep: (Int) -> Unit,
    onCoverFlowSelectAlbum: (Int) -> Unit,
    onCoverFlowToggleFlip: () -> Unit,
    onCoverFlowPlayTrack: (com.example.data.repository.AlbumSummary, Int) -> Unit,
    onToggleNowPlayingFavorite: () -> Unit,
    onToggleNowPlayingLyrics: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onRetryLyrics: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isSyncing = libraryState.syncStatus is SyncStatus.Syncing
    val headerLabel = if (isSyncing) "Scanning…" else pageTitle
    val lcdBg = if (isDarkMode) Color(0xFF11151C) else Color(0xFFFDFEFF)
    val statusBarBrush = if (isDarkMode) {
        Brush.verticalGradient(listOf(Color(0xFF232934), Color(0xFF161B23)))
    } else {
        Brush.verticalGradient(listOf(Color(0xFFF7FAFD), Color(0xFFD5DCE6)))
    }
    val statusTextColor = if (isDarkMode) Color(0xFFF2F5FA) else Color(0xFF141920)
    val statusAccentColor = if (isDarkMode) Color(0xFF5FA8FA) else Color(0xFF1B6AC9)
    val dividerColor = if (isDarkMode) Color(0xFF2B3340) else Color(0xFFB4BDCB)
    val splitDividerColor = if (isDarkMode) Color(0xFF262E3A) else Color(0xFFD5DCE6)

    // Recessed glossy black bezel around the classic LCD screen
    Box(
        modifier = modifier
            .shadow(elevation = 6.dp, shape = RoundedCornerShape(18.dp))
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xFF141619))
            .border(1.5.dp, Color(0xFF454B54), RoundedCornerShape(18.dp))
            .padding(8.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(10.dp))
                .background(lcdBg)
        ) {
            // Clean Classic LCD Status Bar (no battery indicator, no exit icon)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(34.dp)
                    .background(statusBarBrush)
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier
                        .weight(1f)
                        .clipToBounds()
                ) {
                    if (playbackState.currentTrack != null) {
                        Icon(
                            imageVector = if (playbackState.isPlaying) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                            contentDescription = null,
                            tint = statusAccentColor,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                    AnimatedContent(
                        targetState = headerLabel,
                        transitionSpec = {
                            val dir = if (navDirection >= 0) 1 else -1
                            (slideInHorizontally(
                                animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
                                initialOffsetX = { fullWidth -> (fullWidth * 0.35f * dir).toInt() }
                            ) + fadeIn(tween(180))) togetherWith
                                (slideOutHorizontally(
                                    animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
                                    targetOffsetX = { fullWidth -> (-fullWidth * 0.35f * dir).toInt() }
                                ) + fadeOut(tween(150)))
                        },
                        label = "ipod_header_title"
                    ) { titleText ->
                        Text(
                            text = titleText,
                            fontFamily = InstrumentSansFamily,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = statusTextColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (playbackState.shuffleEnabled) {
                        Icon(
                            imageVector = Icons.Outlined.Shuffle,
                            contentDescription = null,
                            tint = statusAccentColor,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                    if (playbackState.repeatMode != RepeatMode.OFF) {
                        Icon(
                            imageVector = if (playbackState.repeatMode == RepeatMode.ONE) {
                                Icons.Outlined.RepeatOne
                            } else {
                                Icons.Outlined.Repeat
                            },
                            contentDescription = null,
                            tint = statusAccentColor,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }

            // Hairline divider under status bar
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(dividerColor)
            )

            IpodPlexDownloadProgressStrip(
                plexState = plexState,
                isDarkMode = isDarkMode
            )

            // Classic Apple iPod Horizontal Push / Pop Screen Transition
            AnimatedContent(
                targetState = currentPage,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clipToBounds(),
                transitionSpec = {
                    val dir = if (navDirection >= 0) 1 else -1
                    val spec = tween<androidx.compose.ui.unit.IntOffset>(
                        durationMillis = 240,
                        easing = FastOutSlowInEasing
                    )
                    slideInHorizontally(
                        animationSpec = spec,
                        initialOffsetX = { fullWidth -> fullWidth * dir }
                    ) togetherWith slideOutHorizontally(
                        animationSpec = spec,
                        targetOffsetX = { fullWidth -> -fullWidth * dir }
                    )
                },
                label = "ipod_lcd_page_transition"
            ) { animatedPage ->
                when (animatedPage) {
                    IpodPage.CoverFlow -> {
                        val albumIndex = selectedIndexForPage(animatedPage, libraryState.albums.size)
                        IpodCoverFlowContent(
                            albums = libraryState.albums,
                            selectedAlbumIndex = albumIndex,
                            isFlippedToTracks = coverFlowFlipped,
                            selectedTrackIndex = coverFlowTrackIndex,
                            currentPlayingTrackId = playbackState.currentTrack?.fileId,
                            isDarkMode = isDarkMode,
                            imageLoader = imageLoader,
                            onStepAlbum = onCoverFlowStep,
                            onSelectAlbumIndex = onCoverFlowSelectAlbum,
                            onToggleFlip = onCoverFlowToggleFlip,
                            onPlayAlbumTrack = onCoverFlowPlayTrack
                        )
                    }
                    IpodPage.NowPlaying -> {
                        IpodNowPlayingLcdContent(
                            playbackState = playbackState,
                            lyricsState = lyricsState,
                            isDarkMode = isDarkMode,
                            displayMode = nowPlayingDisplayMode,
                            imageLoader = imageLoader,
                            onToggleFavorite = onToggleNowPlayingFavorite,
                            onToggleLyrics = onToggleNowPlayingLyrics,
                            onSeekTo = onSeekTo,
                            onRetryLyrics = onRetryLyrics
                        )
                    }
                    IpodPage.Home -> {
                        val items = menuItemsForPage(animatedPage)
                        val selectedIdx = selectedIndexForPage(animatedPage, items.size)
                        // Iconic Split-View Home Screen (menu left, cover preview / collage right)
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(lcdBg)
                        ) {
                            IpodMenuList(
                                items = items,
                                selectedIndex = selectedIdx,
                                listState = listStateForPage(animatedPage),
                                emptyMessage = "No items",
                                isDarkMode = isDarkMode,
                                imageLoader = imageLoader,
                                onTapItem = { idx -> onTapItem(animatedPage, idx) },
                                modifier = Modifier
                                    .weight(0.56f)
                                    .fillMaxHeight()
                            )
                            Box(
                                modifier = Modifier
                                    .width(1.dp)
                                    .fillMaxHeight()
                                    .background(splitDividerColor)
                            )
                            IpodHomeRightPane(
                                libraryState = libraryState,
                                playbackState = playbackState,
                                isDarkMode = isDarkMode,
                                imageLoader = imageLoader,
                                modifier = Modifier
                                    .weight(0.44f)
                                    .fillMaxHeight()
                            )
                        }
                    }
                    IpodPage.SpotifySearch -> {
                        val items = menuItemsForPage(animatedPage)
                        val selectedIdx = selectedIndexForPage(animatedPage, items.size)
                        val searchBg = if (isDarkMode) Color(0xFF1A202B) else Color(0xFFEFF3F8)
                        val searchText = if (isDarkMode) Color(0xFFF0F4FA) else Color(0xFF141920)
                        val searchHint = if (isDarkMode) Color(0xFF8C97AA) else Color(0xFF6B7484)
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(lcdBg)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(searchBg)
                                    .padding(start = 10.dp, end = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Search,
                                    contentDescription = "Search Spotify",
                                    tint = searchHint,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(vertical = 10.dp),
                                    contentAlignment = Alignment.CenterStart
                                ) {
                                    if (spotifySearchQuery.isEmpty()) {
                                        Text(
                                            text = "Search Spotify catalog…",
                                            fontFamily = InstrumentSansFamily,
                                            fontSize = 13.sp,
                                            color = searchHint,
                                            maxLines = 1
                                        )
                                    }
                                    val spKeyboard = LocalSoftwareKeyboardController.current
                                    val spFocus = LocalFocusManager.current
                                    BasicTextField(
                                        value = spotifySearchQuery,
                                        onValueChange = onSpotifySearchQueryChange,
                                        singleLine = true,
                                        textStyle = TextStyle(
                                            fontFamily = InstrumentSansFamily,
                                            fontSize = 13.sp,
                                            color = searchText
                                        ),
                                        cursorBrush = SolidColor(statusAccentColor),
                                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                        keyboardActions = KeyboardActions(
                                            onSearch = {
                                                spKeyboard?.hide()
                                                spFocus.clearFocus(force = true)
                                            }
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("ipod_spotify_search_input")
                                    )
                                }
                                if (spotifyState.isSearchingCatalog) {
                                    CircularProgressIndicator(
                                        modifier = Modifier
                                            .padding(end = 10.dp)
                                            .size(14.dp),
                                        strokeWidth = 2.dp,
                                        color = statusAccentColor
                                    )
                                } else if (spotifySearchQuery.isNotEmpty()) {
                                    IconButton(
                                        onClick = { onSpotifySearchQueryChange("") },
                                        modifier = Modifier.testTag("ipod_spotify_search_clear")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Close,
                                            contentDescription = "Clear search",
                                            tint = searchHint,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(1.dp)
                                    .background(dividerColor)
                            )
                            val emptySearchMsg = when {
                                spotifySearchQuery.isBlank() ->
                                    "Type an artist, song, album, or playlist to search Spotify."
                                spotifyState.isSearchingCatalog ->
                                    "Searching Spotify catalog…"
                                !spotifyState.searchResults.errorMessage.isNullOrBlank() ->
                                    spotifyState.searchResults.errorMessage!!
                                else -> "No Spotify results for \"$spotifySearchQuery\"."
                            }
                            val spListKeyboard = LocalSoftwareKeyboardController.current
                            val spListFocus = LocalFocusManager.current
                            IpodMenuList(
                                items = items,
                                selectedIndex = selectedIdx,
                                listState = listStateForPage(animatedPage),
                                emptyMessage = emptySearchMsg,
                                isDarkMode = isDarkMode,
                                imageLoader = imageLoader,
                                onTapItem = { idx ->
                                    spListKeyboard?.hide()
                                    spListFocus.clearFocus(force = true)
                                    onTapItem(animatedPage, idx)
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .background(lcdBg)
                            )
                        }
                    }
                    IpodPage.YtMusicSearch -> {
                        val items = menuItemsForPage(animatedPage)
                        val selectedIdx = selectedIndexForPage(animatedPage, items.size)
                        val searchBg = if (isDarkMode) Color(0xFF1A202B) else Color(0xFFEFF3F8)
                        val searchText = if (isDarkMode) Color(0xFFF0F4FA) else Color(0xFF141920)
                        val searchHint = if (isDarkMode) Color(0xFF8C97AA) else Color(0xFF6B7484)
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(lcdBg)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(searchBg)
                                    .padding(start = 10.dp, end = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Search,
                                    contentDescription = "Search YouTube Music",
                                    tint = searchHint,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(vertical = 10.dp),
                                    contentAlignment = Alignment.CenterStart
                                ) {
                                    if (ytMusicSearchQuery.isEmpty()) {
                                        Text(
                                            text = "Search YouTube Music…",
                                            fontFamily = InstrumentSansFamily,
                                            fontSize = 13.sp,
                                            color = searchHint,
                                            maxLines = 1
                                        )
                                    }
                                    val ytmKeyboard = LocalSoftwareKeyboardController.current
                                    val ytmFocus = LocalFocusManager.current
                                    BasicTextField(
                                        value = ytMusicSearchQuery,
                                        onValueChange = onYtMusicSearchQueryChange,
                                        singleLine = true,
                                        textStyle = TextStyle(
                                            fontFamily = InstrumentSansFamily,
                                            fontSize = 13.sp,
                                            color = searchText
                                        ),
                                        cursorBrush = SolidColor(statusAccentColor),
                                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                        keyboardActions = KeyboardActions(
                                            onSearch = {
                                                ytmKeyboard?.hide()
                                                ytmFocus.clearFocus(force = true)
                                            }
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("ipod_ytmusic_search_input")
                                    )
                                }
                                if (ytMusicState.searchResults.isLoading) {
                                    CircularProgressIndicator(
                                        modifier = Modifier
                                            .padding(end = 10.dp)
                                            .size(14.dp),
                                        strokeWidth = 2.dp,
                                        color = statusAccentColor
                                    )
                                } else if (ytMusicSearchQuery.isNotEmpty()) {
                                    IconButton(
                                        onClick = { onYtMusicSearchQueryChange("") },
                                        modifier = Modifier.testTag("ipod_ytmusic_search_clear")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Close,
                                            contentDescription = "Clear search",
                                            tint = searchHint,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(1.dp)
                                    .background(dividerColor)
                            )
                            val emptySearchMsg = when {
                                ytMusicSearchQuery.isBlank() ->
                                    "Type an artist, song, album, or playlist to search YouTube Music."
                                ytMusicState.searchResults.isLoading ->
                                    "Searching YouTube Music…"
                                !ytMusicState.searchResults.errorMessage.isNullOrBlank() ->
                                    ytMusicState.searchResults.errorMessage!!
                                else -> "No YouTube Music results for \"$ytMusicSearchQuery\"."
                            }
                            val ytmListKeyboard = LocalSoftwareKeyboardController.current
                            val ytmListFocus = LocalFocusManager.current
                            IpodMenuList(
                                items = items,
                                selectedIndex = selectedIdx,
                                listState = listStateForPage(animatedPage),
                                emptyMessage = emptySearchMsg,
                                isDarkMode = isDarkMode,
                                imageLoader = imageLoader,
                                onTapItem = { idx ->
                                    ytmListKeyboard?.hide()
                                    ytmListFocus.clearFocus(force = true)
                                    onTapItem(animatedPage, idx)
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .background(lcdBg)
                            )
                        }
                    }
                    else -> {
                        val items = menuItemsForPage(animatedPage)
                        val selectedIdx = selectedIndexForPage(animatedPage, items.size)
                        val emptyMsg = when {
                            animatedPage == IpodPage.PlexOfflineManager ->
                                "No offline Plex songs downloaded.\nLong-press any Plex song or album to download."
                            animatedPage is IpodPage.PlexOfflineAlbumDetail ->
                                "All downloaded songs from this album have been removed."
                            animatedPage == IpodPage.SpotifyPlaylists ->
                                "No saved Spotify playlists found."
                            animatedPage == IpodPage.SpotifyPlaylistTracks ||
                                animatedPage == IpodPage.SpotifyArtist ||
                                animatedPage == IpodPage.SpotifyAlbum ->
                                if (spotifyState.isLoadingDetail) "Loading from Spotify…" else "No items available."
                            animatedPage == IpodPage.SpotifyHome ->
                                if (spotifyState.homeFeed.isLoading) "Loading Spotify Home…" else "No Spotify recommendations loaded."
                            animatedPage == IpodPage.Favorites ->
                                "No favourite songs yet.\nClick the center button while playing to favourite."
                            libraryState.tracks.isEmpty() ->
                                "No local music indexed yet.\nOpen Settings to add a folder or scan."
                            else -> "No items in this view."
                        }
                        IpodMenuList(
                            items = items,
                            selectedIndex = selectedIdx,
                            listState = listStateForPage(animatedPage),
                            emptyMessage = emptyMsg,
                            isDarkMode = isDarkMode,
                            imageLoader = imageLoader,
                            onTapItem = { idx -> onTapItem(animatedPage, idx) },
                            modifier = Modifier
                                .fillMaxSize()
                                .background(lcdBg)
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun IpodMenuList(
    items: List<IpodMenuEntry>,
    selectedIndex: Int,
    listState: LazyListState,
    emptyMessage: String,
    isDarkMode: Boolean,
    imageLoader: ImageLoader,
    onTapItem: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val primaryText = if (isDarkMode) Color(0xFFF0F4FA) else Color(0xFF171C24)
    val secondaryText = if (isDarkMode) Color(0xFF9BA6B8) else Color(0xFF5D6675)
    val trailingText = if (isDarkMode) Color(0xFF8F9BAE) else Color(0xFF667080)
    val chevronColor = if (isDarkMode) Color(0xFF7D899C) else Color(0xFF8C96A6)
    val artBorder = if (isDarkMode) Color(0xFF333C4B) else Color(0xFFCAD2DE)

    if (items.isEmpty()) {
        Box(
            modifier = modifier.padding(16.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = emptyMessage,
                fontFamily = InstrumentSansFamily,
                fontSize = 13.sp,
                color = secondaryText,
                textAlign = TextAlign.Center
            )
        }
        return
    }

    LaunchedEffect(selectedIndex, items.size) {
        if (selectedIndex in items.indices) {
            val layoutInfo = listState.layoutInfo
            val visibleItems = layoutInfo.visibleItemsInfo
            val currentItem = visibleItems.firstOrNull { it.index == selectedIndex }
            val viewportEnd = layoutInfo.viewportEndOffset
            when {
                currentItem == null -> {
                    val visibleCount = visibleItems.size.coerceAtLeast(1)
                    val targetFirst = if (selectedIndex < listState.firstVisibleItemIndex) {
                        selectedIndex
                    } else {
                        (selectedIndex - visibleCount + 1).coerceAtLeast(0)
                    }
                    listState.scrollToItem(index = targetFirst, scrollOffset = 0)
                }
                currentItem.offset < 0 -> {
                    listState.scrollToItem(index = selectedIndex, scrollOffset = 0)
                }
                currentItem.offset + currentItem.size > viewportEnd -> {
                    val visibleCount = (visibleItems.size - 1).coerceAtLeast(1)
                    val targetFirst = (selectedIndex - visibleCount + 1).coerceAtLeast(0)
                    listState.scrollToItem(index = targetFirst, scrollOffset = 0)
                }
            }
        }
    }

    val highlightGradient = Brush.verticalGradient(
        listOf(Color(0xFF53A3F5), Color(0xFF1F6FD6))
    )

    LazyColumn(
        state = listState,
        modifier = modifier
    ) {
        itemsIndexed(items, key = { idx, entry -> "${entry.id}_$idx" }) { index, entry ->
            val isSelected = index == selectedIndex
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .let { base ->
                        if (isSelected) base.background(highlightGradient) else base
                    }
                    .combinedClickable(
                        onClick = { onTapItem(index) },
                        onLongClick = entry.onLongSelect
                    )
                    .padding(horizontal = 10.dp, vertical = 6.dp)
                    .testTag("ipod_menu_item_${entry.id}"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (entry.showArtwork) {
                    CadenceArtwork(
                        artworkUrl = entry.artworkUrl,
                        contentDescription = entry.label,
                        imageLoader = imageLoader,
                        modifier = Modifier
                            .size(36.dp)
                            .border(
                                width = 0.5.dp,
                                color = if (isSelected) Color.White.copy(alpha = 0.5f) else artBorder,
                                shape = RoundedCornerShape(4.dp)
                            ),
                        shape = RoundedCornerShape(4.dp),
                        fallbackLabel = entry.label
                    )
                } else if (entry.swatchColor != null) {
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(entry.swatchColor)
                            .border(
                                width = 1.dp,
                                color = if (isSelected) Color.White else Color(0xFF8A95A5),
                                shape = CircleShape
                            )
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = entry.label,
                        fontFamily = InstrumentSansFamily,
                        fontSize = 14.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        color = if (isSelected) Color.White else primaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!entry.subtitle.isNullOrBlank()) {
                        Text(
                            text = entry.subtitle,
                            fontFamily = InstrumentSansFamily,
                            fontSize = 11.sp,
                            color = if (isSelected) Color.White.copy(alpha = 0.85f) else secondaryText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    if (entry.onToggleLike != null && entry.isLikedAction != null) {
                        IconButton(
                            onClick = entry.onToggleLike,
                            modifier = Modifier.testTag("ipod_like_${entry.id}")
                        ) {
                            Icon(
                                imageVector = if (entry.isLikedAction) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                                contentDescription = if (entry.isLikedAction) "Unlike song" else "Like song",
                                tint = when {
                                    isSelected -> Color.White
                                    entry.isLikedAction -> Color(0xFF1F6FD6)
                                    else -> chevronColor
                                },
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                    if (!entry.trailingValue.isNullOrBlank()) {
                        Text(
                            text = entry.trailingValue,
                            fontFamily = SplineSansMonoFamily,
                            fontSize = 11.sp,
                            color = if (isSelected) Color.White.copy(alpha = 0.9f) else trailingText
                        )
                    }
                    if (entry.showChevron) {
                        Icon(
                            imageVector = Icons.Filled.ChevronRight,
                            contentDescription = null,
                            tint = if (isSelected) Color.White else chevronColor,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun IpodHomeRightPane(
    libraryState: CadenceLibraryState,
    playbackState: PlaybackUiState,
    isDarkMode: Boolean,
    imageLoader: ImageLoader,
    modifier: Modifier = Modifier
) {
    val paneBrush = if (isDarkMode) {
        Brush.verticalGradient(listOf(Color(0xFF171C25), Color(0xFF10141B)))
    } else {
        Brush.verticalGradient(listOf(Color(0xFFF0F4FA), Color(0xFFE0E7F0)))
    }
    val paneTitleColor = if (isDarkMode) Color(0xFFF0F4FA) else Color(0xFF1A2029)
    val paneSubColor = if (isDarkMode) Color(0xFF9AA5B8) else Color(0xFF5A6473)

    val activeTrack = playbackState.currentTrack
    if (activeTrack != null) {
        Box(
            modifier = modifier
                .background(Color.Black)
                .clipToBounds()
                .testTag("ipod_home_panning_art_pane")
        ) {
            // Advance Ken Burns pan clock ONLY while playing; when paused the clock stops (0fps)
            // and the cover art remains frozen at its exact zoom/pan without snapping.
            var animTimeMs by remember { mutableLongStateOf(0L) }
            LaunchedEffect(playbackState.isPlaying) {
                if (!playbackState.isPlaying) return@LaunchedEffect
                var lastFrameMs = withFrameMillis { it }
                while (true) {
                    val nowMs = withFrameMillis { it }
                    val deltaMs = (nowMs - lastFrameMs).coerceIn(0L, 64L)
                    lastFrameMs = nowMs
                    animTimeMs += deltaMs
                }
            }

            Crossfade(
                targetState = activeTrack.artworkUrl to activeTrack.album,
                animationSpec = tween(durationMillis = 600),
                label = "ipod_home_art_crossfade",
                modifier = Modifier.fillMaxSize()
            ) { (artUrl, albumLabel) ->
                CadenceArtwork(
                    artworkUrl = artUrl,
                    contentDescription = activeTrack.title,
                    imageLoader = imageLoader,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val t = animTimeMs.toFloat()
                            val panXFraction = kotlin.math.sin(t / 5100f) * 0.08f
                            val panYFraction = kotlin.math.cos(t / 6400f) * 0.06f
                            val zoomScale = 1.24f + kotlin.math.sin(t / 5700f) * 0.04f
                            scaleX = zoomScale
                            scaleY = zoomScale
                            translationX = size.width * panXFraction
                            translationY = size.height * panYFraction
                        },
                    shape = RoundedCornerShape(0.dp),
                    fallbackLabel = albumLabel
                )
            }

            // Subtle classic iPod translucent bottom glass fade with track title & artist
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color.Black.copy(alpha = 0.55f),
                                Color.Black.copy(alpha = 0.82f)
                            )
                        )
                    )
                    .padding(horizontal = 8.dp, vertical = 8.dp)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = activeTrack.title,
                        fontFamily = InstrumentSansFamily,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = activeTrack.artist,
                        fontFamily = InstrumentSansFamily,
                        fontSize = 10.sp,
                        color = Color.White.copy(alpha = 0.82f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        return
    }

    // Idle state: static 0fps album cover showcase (no continuous GPU transitions when nothing is playing)
    val artPool = remember(libraryState.albums) {
        val withArt = libraryState.albums.filter { !it.artworkUrl.isNullOrBlank() }
        withArt.ifEmpty { libraryState.albums }
    }

    if (artPool.isEmpty()) {
        Column(
            modifier = modifier
                .background(paneBrush)
                .padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = "Gonk Music",
                fontFamily = InstrumentSansFamily,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = paneTitleColor,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "${libraryState.tracks.size} songs",
                fontFamily = InstrumentSansFamily,
                fontSize = 11.sp,
                color = paneSubColor,
                textAlign = TextAlign.Center
            )
        }
        return
    }

    val idleAlbum = remember(artPool) { artPool.first() }

    Box(
        modifier = modifier
            .background(Color.Black)
            .clipToBounds()
            .testTag("ipod_home_collage_pane")
    ) {
        CadenceArtwork(
            artworkUrl = idleAlbum.artworkUrl,
            contentDescription = idleAlbum.name,
            imageLoader = imageLoader,
            modifier = Modifier.fillMaxSize(),
            shape = RoundedCornerShape(0.dp),
            fallbackLabel = idleAlbum.name
        )
    }
}

@Composable
private fun IpodNowPlayingLcdContent(
    playbackState: PlaybackUiState,
    lyricsState: LyricsUiState,
    isDarkMode: Boolean,
    displayMode: Int,
    imageLoader: ImageLoader,
    onToggleFavorite: () -> Unit,
    onToggleLyrics: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onRetryLyrics: () -> Unit
) {
    val bgColor = if (isDarkMode) Color(0xFF11151C) else Color(0xFFFCFDFF)
    val primaryText = if (isDarkMode) Color(0xFFF2F5FA) else Color(0xFF12161D)
    val secondaryText = if (isDarkMode) Color(0xFFB3BDCE) else Color(0xFF424B58)
    val mutedText = if (isDarkMode) Color(0xFF8B97AA) else Color(0xFF6B7585)
    val accentColor = if (isDarkMode) Color(0xFF5FA8FA) else Color(0xFF1B6AC9)
    val trackBg = if (isDarkMode) Color(0xFF232B38) else Color(0xFFE1E6EE)
    val trackBorder = if (isDarkMode) Color(0xFF394457) else Color(0xFFB7C0CE)

    val track = playbackState.currentTrack
    if (track == null) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(bgColor)
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = "Nothing Playing",
                fontFamily = InstrumentSansFamily,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = primaryText
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Select a song or album to start playback.",
                fontFamily = InstrumentSansFamily,
                fontSize = 12.sp,
                color = mutedText,
                textAlign = TextAlign.Center
            )
        }
        return
    }

    val remainingMs = (playbackState.durationMs - playbackState.positionMs).coerceAtLeast(0L)
    val trackIndexLabel = if (playbackState.queue.isNotEmpty() && playbackState.currentIndex >= 0) {
        "${playbackState.currentIndex + 1} of ${playbackState.queue.size}"
    } else {
        "1 of 1"
    }
    val showLyrics = displayMode == 1
    val isFavoriteMode = displayMode == 2

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(bgColor)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // Track counter + favourite indicator + audio format / mode indicator
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = trackIndexLabel,
                    fontFamily = SplineSansMonoFamily,
                    fontSize = 11.sp,
                    color = mutedText
                )
                if (track.isFavorite) {
                    Icon(
                        imageVector = Icons.Filled.Favorite,
                        contentDescription = "Favourited",
                        tint = Color(0xFFE03E52),
                        modifier = Modifier.size(13.dp)
                    )
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = when {
                        showLyrics -> track.title
                        isFavoriteMode -> "Rating"
                        else -> track.audioSpecLabel
                    },
                    fontFamily = SplineSansMonoFamily,
                    fontSize = 10.sp,
                    color = accentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 4.dp)
                )
                if (!track.isYtMusicTrack) {
                    CadenceCastButton(
                        tint = accentColor,
                        modifier = Modifier.size(26.dp).testTag("ipod_np_cast")
                    )
                }
            }
        }

        // Adaptive Now Playing stage: Lyrics view OR Artwork showcase (tap artwork to toggle lyrics)
        Crossfade(
            targetState = showLyrics,
            animationSpec = tween(180),
            label = "ipod_now_playing_stage_mode",
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(vertical = 6.dp)
        ) { lyricsActive ->
            if (lyricsActive) {
                SyncedLyricsPane(
                    lyricsState = lyricsState,
                    positionMs = playbackState.positionMs,
                    onSeekTo = onSeekTo,
                    onRetry = onRetryLyrics,
                    activeColor = accentColor,
                    textColor = primaryText,
                    mutedColor = mutedText,
                    badgeContainerColor = trackBg,
                    fontFamily = InstrumentSansFamily,
                    activeFontSize = 15.sp,
                    inactiveFontSize = 13.sp,
                    centered = true,
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("ipod_now_playing_lyrics_pane")
                )
            } else {
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxSize()
                        .clickable(onClick = onToggleLyrics)
                        .testTag("ipod_now_playing_artwork_stage"),
                    contentAlignment = Alignment.Center
                ) {
                    val useStackedTallLayout = maxHeight >= 200.dp && maxWidth < maxHeight * 1.45f
                    if (useStackedTallLayout) {
                        val artSize = minOf(
                            maxWidth * 0.72f,
                            (maxHeight - 78.dp).coerceAtLeast(96.dp),
                            216.dp
                        )
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            CadenceArtwork(
                                artworkUrl = track.artworkUrl,
                                contentDescription = "${track.album} cover",
                                imageLoader = imageLoader,
                                modifier = Modifier
                                    .size(artSize)
                                    .shadow(6.dp, RoundedCornerShape(8.dp)),
                                shape = RoundedCornerShape(8.dp),
                                fallbackLabel = track.album
                            )
                            Spacer(Modifier.height(12.dp))
                            Text(
                                text = track.title,
                                fontFamily = InstrumentSansFamily,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                                color = primaryText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = track.artist,
                                fontFamily = InstrumentSansFamily,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                color = secondaryText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = track.album,
                                fontFamily = InstrumentSansFamily,
                                fontSize = 12.sp,
                                color = mutedText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center
                            )
                        }
                    } else {
                        val artSize = minOf(maxHeight * 0.90f, maxWidth * 0.44f).coerceAtLeast(72.dp)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CadenceArtwork(
                                artworkUrl = track.artworkUrl,
                                contentDescription = "${track.album} cover",
                                imageLoader = imageLoader,
                                modifier = Modifier
                                    .size(artSize)
                                    .shadow(4.dp, RoundedCornerShape(6.dp)),
                                shape = RoundedCornerShape(6.dp),
                                fallbackLabel = track.album
                            )

                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(
                                    text = track.title,
                                    fontFamily = InstrumentSansFamily,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = primaryText,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = track.artist,
                                    fontFamily = InstrumentSansFamily,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = secondaryText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = track.album,
                                    fontFamily = InstrumentSansFamily,
                                    fontSize = 12.sp,
                                    color = mutedText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        // Bottom Bar: Classic Glossy Blue Scrubber OR iPod Rating-style Favourite/Unfavourite Option
        Crossfade(
            targetState = isFavoriteMode,
            animationSpec = tween(180),
            label = "ipod_now_playing_bottom_mode"
        ) { showFavoriteOption ->
            if (showFavoriteOption) {
                val trackDivider = if (isDarkMode) Color(0xFF2B3442) else Color(0xFFD0D7E2)
                val recessedBg = if (isDarkMode) Color(0xFF171D27) else Color(0xFFF0F3F8)
                val activeSegmentBrush = Brush.verticalGradient(
                    listOf(Color(0xFF64B0F9), Color(0xFF1B6AC9))
                )
                val inactiveDotColor = if (isDarkMode) Color(0xFF4A5669) else Color(0xFFB0BAC8)
                val heartActiveColor = if (isDarkMode) Color(0xFF66B3FF) else Color(0xFF1B6AC9)

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ipod_now_playing_favorite_bar"),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(trackDivider)
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clickable(onClick = onToggleFavorite)
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        // Left classic iPod LCD rating pip + icon cluster
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            repeat(2) {
                                Box(
                                    modifier = Modifier
                                        .size(4.dp)
                                        .clip(CircleShape)
                                        .background(if (track.isFavorite) heartActiveColor else inactiveDotColor)
                                )
                            }
                            Icon(
                                imageVector = if (track.isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                                contentDescription = if (track.isFavorite) "Favourited" else "Not favourited",
                                tint = if (track.isFavorite) heartActiveColor else mutedText,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = if (track.isFavorite) "Favourited" else "Favourite",
                                fontFamily = InstrumentSansFamily,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = primaryText,
                                maxLines = 1
                            )
                        }

                        // Right authentic iPod Classic glossy aqua 2-state LCD toggle (Off | On)
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(recessedBg)
                                .border(1.dp, trackBorder, RoundedCornerShape(4.dp))
                                .padding(2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(
                                        if (!track.isFavorite) activeSegmentBrush
                                        else Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent))
                                    )
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Off",
                                    fontFamily = InstrumentSansFamily,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (!track.isFavorite) Color.White else mutedText
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(
                                        if (track.isFavorite) activeSegmentBrush
                                        else Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent))
                                    )
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "On",
                                    fontFamily = InstrumentSansFamily,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (track.isFavorite) Color.White else mutedText
                                )
                            }
                        }
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(trackBg)
                            .border(1.dp, trackBorder, RoundedCornerShape(3.dp))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(playbackState.progressFraction)
                                .fillMaxHeight()
                                .background(
                                    Brush.verticalGradient(
                                        listOf(Color(0xFF68B6FF), Color(0xFF1E71DA))
                                    )
                                )
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = formatDuration(playbackState.positionMs),
                            fontFamily = SplineSansMonoFamily,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = secondaryText
                        )
                        Text(
                            text = if (playbackState.durationMs > 0L) "-${formatDuration(remainingMs)}" else "--:--",
                            fontFamily = SplineSansMonoFamily,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = secondaryText
                        )
                    }
                }
            }
        }
    }
}

package com.example.ui.screens.wmp

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.ImageLoader
import com.example.R
import com.example.data.local.AppInterfaceMode
import com.example.data.local.SpotifyAudioQuality
import com.example.data.local.TrackEntity
import com.example.data.local.WmpAeroColor
import com.example.data.local.WmpVisualizerPreset
import com.example.data.repository.CadenceRepository
import com.example.data.repository.ScanMode
import androidx.compose.runtime.LaunchedEffect
import com.example.playback.PlaybackUiState
import com.example.spotify.SpotifyDiscoveryActions
import com.example.spotify.SpotifyUiState
import com.example.ui.CadenceLibraryState
import com.example.ui.theme.OpenSansFamily

private sealed interface WmpPage {
    data class Library(val category: WmpLibraryCategory = WmpLibraryCategory.ALBUMS) : WmpPage
    data class ArtistDetail(val artistName: String) : WmpPage
    data class AlbumDetail(val albumKey: String) : WmpPage
    data class GenreDetail(val genreName: String) : WmpPage
    data object SpotifyArtist : WmpPage
    data object SpotifyAlbum : WmpPage
    data object SpotifyPlaylist : WmpPage
    data object NowPlaying : WmpPage
    data object Settings : WmpPage
}

/**
 * Windows 7 Windows Media Player 12 UI mode:
 * Authentic 2-tier Windows 7 architecture:
 * - Tier 1: Live-blurred DWM Aero Glass Title/Address Bar with sapphire Back/Forward orbs,
 *   beveled Explorer Breadcrumb Address Bar, recessed Search Box, and round Settings orb.
 * - Tier 2 (Library): Iconic Pale-Ice Windows 7 Explorer Command Bar (`#F3F7FC -> #DBE6F4`)
 *   sitting seamlessly beneath the glass frame seam with hover/selected sky-glass buttons.
 * - Bottom Dock: Live-blurred Aero Glass Transport Bar with joined winged Play/Prev/Next cluster.
 */
@Composable
fun WmpModeScreen(
    libraryState: CadenceLibraryState,
    playbackState: PlaybackUiState,
    wmpAeroColor: WmpAeroColor,
    wmpVisualizer: WmpVisualizerPreset,
    imageLoader: ImageLoader,
    onSelectInterfaceMode: (AppInterfaceMode) -> Unit,
    onSelectAeroColor: (WmpAeroColor) -> Unit,
    onSelectVisualizer: (WmpVisualizerPreset) -> Unit,
    spotifyConnected: Boolean = false,
    spotifyState: SpotifyUiState = SpotifyUiState(),
    spotifyActions: SpotifyDiscoveryActions = SpotifyDiscoveryActions(),
    onToggleLocalMusic: (Boolean) -> Unit = {},
    onToggleSpotify: (Boolean) -> Unit = {},
    onToggleGaplessPlayback: (Boolean) -> Unit = {},
    onSelectSpotifyAudioQuality: (SpotifyAudioQuality) -> Unit = {},
    onOpenSpotifySetupGuide: () -> Unit = {},
    onSelectScanMode: (ScanMode) -> Unit,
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
    onJumpToQueueIndex: (Int) -> Unit,
    onRemoveFromQueue: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val isSpotifyActive = libraryState.settings.spotifyEnabled && spotifyConnected
    val palette = rememberAnimatedAeroPalette(wmpAeroColor)
    val backdropState = rememberAeroBackdropState()
    val density = LocalDensity.current

    // Live measured heights of the floating top & bottom chrome so scrollable content
    // starts/ends cleanly yet extends directly behind both glass panes when scrolling.
    var topChromeHeightDp by remember { mutableStateOf(156.dp) }
    var bottomChromeHeightDp by remember { mutableStateOf(128.dp) }

    // Real Windows 7 Explorer/WMP Back + Forward navigation history
    val history = remember { mutableStateListOf<WmpPage>(WmpPage.Library(WmpLibraryCategory.ALBUMS)) }
    var historyIndex by remember { mutableIntStateOf(0) }
    var searchQuery by remember { mutableStateOf("") }
    var lastLibraryCategory by remember { mutableStateOf(WmpLibraryCategory.ALBUMS) }

    val currentPage = history.getOrElse(historyIndex) { WmpPage.Library(lastLibraryCategory) }
    val canGoBack = historyIndex > 0
    val canGoForward = historyIndex < history.lastIndex

    fun navigateTo(page: WmpPage) {
        if (page == currentPage) return
        if (page is WmpPage.Library) {
            lastLibraryCategory = page.category
        }
        while (history.lastIndex > historyIndex) {
            history.removeAt(history.lastIndex)
        }
        history.add(page)
        historyIndex = history.lastIndex
    }

    fun goBack() {
        if (historyIndex > 0) {
            historyIndex--
        }
    }

    fun goForward() {
        if (historyIndex < history.lastIndex) {
            historyIndex++
        }
    }

    BackHandler(enabled = canGoBack) {
        goBack()
    }

    LaunchedEffect(isSpotifyActive) {
        if (!isSpotifyActive) {
            val cur = history.getOrNull(historyIndex)
            val isSpotifyOnlyPage = cur == WmpPage.SpotifyArtist ||
                cur == WmpPage.SpotifyAlbum ||
                cur == WmpPage.SpotifyPlaylist ||
                (cur is WmpPage.Library && (cur.category == WmpLibraryCategory.HOME || cur.category == WmpLibraryCategory.PLAYLISTS))
            if (isSpotifyOnlyPage) {
                history.clear()
                history.add(WmpPage.Library(WmpLibraryCategory.ALBUMS))
                historyIndex = 0
            }
        }
    }

    val wmpSpotifyActions = remember(spotifyActions) {
        spotifyActions.copy(
            onOpenArtist = { artist ->
                spotifyActions.onOpenArtist(artist)
                navigateTo(WmpPage.SpotifyArtist)
            },
            onOpenAlbum = { album ->
                spotifyActions.onOpenAlbum(album)
                navigateTo(WmpPage.SpotifyAlbum)
            },
            onOpenPlaylist = { playlist ->
                spotifyActions.onOpenPlaylist(playlist)
                navigateTo(WmpPage.SpotifyPlaylist)
            }
        )
    }

    val breadcrumbText = when (currentPage) {
        is WmpPage.Library -> "Library  ▸  Music  ▸  ${currentPage.category.label}"
        is WmpPage.ArtistDetail -> "Library  ▸  Artists  ▸  ${currentPage.artistName}"
        is WmpPage.AlbumDetail -> {
            val albumTitle = libraryState.albums.firstOrNull { it.key == currentPage.albumKey }?.name ?: "Album"
            "Library  ▸  Albums  ▸  $albumTitle"
        }
        is WmpPage.GenreDetail -> "Library  ▸  Genres  ▸  ${currentPage.genreName}"
        WmpPage.SpotifyArtist -> "Spotify  ▸  Artist  ▸  ${spotifyState.selectedArtist?.name ?: "Artist"}"
        WmpPage.SpotifyAlbum -> "Spotify  ▸  Album  ▸  ${spotifyState.selectedAlbum?.name ?: "Album"}"
        WmpPage.SpotifyPlaylist -> "Spotify  ▸  Playlist  ▸  ${spotifyState.selectedPlaylist?.name ?: "Playlist"}"
        WmpPage.NowPlaying -> "Now Playing"
        WmpPage.Settings -> "Control Panel  ▸  Personalization"
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("wmp_mode_root")
    ) {
        // =========================================================================
        // LAYER 1 (Recorded Live Backdrop): Aurora wallpaper + full-bleed scrollable
        // client views extending behind BOTH the top and bottom Aero Glass bars.
        // =========================================================================
        Box(
            modifier = Modifier
                .fillMaxSize()
                .recordAeroBackdrop(backdropState)
        ) {
            WmpFrutigerAeroBackdrop(palette = palette)

            AnimatedContent(
                targetState = currentPage,
                transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
                label = "wmp_page_transition",
                modifier = Modifier.fillMaxSize()
            ) { page ->
                when (page) {
                    is WmpPage.Library -> {
                        WmpLibraryBrowser(
                            category = page.category,
                            searchQuery = searchQuery,
                            libraryState = libraryState,
                            spotifyState = spotifyState,
                            isSpotifyActive = isSpotifyActive,
                            spotifyActions = wmpSpotifyActions,
                            currentPlayingTrackId = playbackState.currentTrack?.fileId,
                            palette = palette,
                            imageLoader = imageLoader,
                            topChromePadding = topChromeHeightDp,
                            bottomChromePadding = bottomChromeHeightDp,
                            onOpenArtist = { artistName -> navigateTo(WmpPage.ArtistDetail(artistName)) },
                            onOpenAlbum = { albumKey -> navigateTo(WmpPage.AlbumDetail(albumKey)) },
                            onOpenGenre = { genreName -> navigateTo(WmpPage.GenreDetail(genreName)) },
                            onOpenSettings = { navigateTo(WmpPage.Settings) },
                            onPlayTracks = onPlayTracks,
                            onToggleFavorite = onToggleFavorite
                        )
                    }
                    WmpPage.SpotifyArtist -> {
                        WmpSpotifyArtistDetailView(
                            spotifyState = spotifyState,
                            currentPlayingTrackId = playbackState.currentTrack?.fileId,
                            palette = palette,
                            imageLoader = imageLoader,
                            topChromePadding = topChromeHeightDp,
                            bottomChromePadding = bottomChromeHeightDp,
                            actions = wmpSpotifyActions
                        )
                    }
                    WmpPage.SpotifyAlbum -> {
                        WmpSpotifyAlbumDetailView(
                            spotifyState = spotifyState,
                            currentPlayingTrackId = playbackState.currentTrack?.fileId,
                            palette = palette,
                            imageLoader = imageLoader,
                            topChromePadding = topChromeHeightDp,
                            bottomChromePadding = bottomChromeHeightDp,
                            actions = wmpSpotifyActions
                        )
                    }
                    WmpPage.SpotifyPlaylist -> {
                        WmpSpotifyPlaylistDetailView(
                            spotifyState = spotifyState,
                            currentPlayingTrackId = playbackState.currentTrack?.fileId,
                            palette = palette,
                            imageLoader = imageLoader,
                            topChromePadding = topChromeHeightDp,
                            bottomChromePadding = bottomChromeHeightDp,
                            actions = wmpSpotifyActions
                        )
                    }
                    is WmpPage.ArtistDetail -> {
                        val targetKey = CadenceRepository.normalizeArtistKey(page.artistName)
                        val artist = libraryState.artists.firstOrNull {
                            CadenceRepository.normalizeArtistKey(it.name) == targetKey
                        }
                        WmpArtistDetailView(
                            artist = artist,
                            currentPlayingTrackId = playbackState.currentTrack?.fileId,
                            palette = palette,
                            imageLoader = imageLoader,
                            topChromePadding = topChromeHeightDp,
                            bottomChromePadding = bottomChromeHeightDp,
                            onOpenAlbum = { albumKey -> navigateTo(WmpPage.AlbumDetail(albumKey)) },
                            onPlayTracks = onPlayTracks,
                            onToggleFavorite = onToggleFavorite
                        )
                    }
                    is WmpPage.AlbumDetail -> {
                        val album = libraryState.albums.firstOrNull { it.key == page.albumKey }
                        WmpAlbumDetailView(
                            album = album,
                            currentPlayingTrackId = playbackState.currentTrack?.fileId,
                            palette = palette,
                            imageLoader = imageLoader,
                            topChromePadding = topChromeHeightDp,
                            bottomChromePadding = bottomChromeHeightDp,
                            onOpenArtist = { artistName -> navigateTo(WmpPage.ArtistDetail(artistName)) },
                            onPlayTracks = onPlayTracks,
                            onToggleFavorite = onToggleFavorite
                        )
                    }
                    is WmpPage.GenreDetail -> {
                        val genre = libraryState.genres.firstOrNull { it.name == page.genreName }
                        WmpGenreDetailView(
                            genre = genre,
                            currentPlayingTrackId = playbackState.currentTrack?.fileId,
                            palette = palette,
                            imageLoader = imageLoader,
                            topChromePadding = topChromeHeightDp,
                            bottomChromePadding = bottomChromeHeightDp,
                            onPlayTracks = onPlayTracks,
                            onToggleFavorite = onToggleFavorite
                        )
                    }
                    WmpPage.NowPlaying -> {
                        WmpNowPlayingView(
                            playbackState = playbackState,
                            palette = palette,
                            selectedVisualizer = wmpVisualizer,
                            imageLoader = imageLoader,
                            topChromePadding = topChromeHeightDp,
                            bottomChromePadding = bottomChromeHeightDp,
                            onSelectVisualizer = onSelectVisualizer,
                            onOpenArtist = { artistName -> navigateTo(WmpPage.ArtistDetail(artistName)) },
                            onToggleFavorite = onToggleFavorite,
                            onJumpToQueueIndex = onJumpToQueueIndex,
                            onRemoveFromQueue = onRemoveFromQueue
                        )
                    }
                    WmpPage.Settings -> {
                        WmpSettingsView(
                            libraryState = libraryState,
                            playbackState = playbackState,
                            selectedAeroColor = wmpAeroColor,
                            palette = palette,
                            topChromePadding = topChromeHeightDp,
                            bottomChromePadding = bottomChromeHeightDp,
                            onSelectInterfaceMode = onSelectInterfaceMode,
                            onSelectAeroColor = onSelectAeroColor,
                            spotifyConnected = spotifyConnected,
                            onToggleLocalMusic = onToggleLocalMusic,
                            onToggleSpotify = onToggleSpotify,
                            onToggleGaplessPlayback = onToggleGaplessPlayback,
                            onSelectSpotifyAudioQuality = onSelectSpotifyAudioQuality,
                            onOpenSpotifySetupGuide = onOpenSpotifySetupGuide,
                            onSelectScanMode = onSelectScanMode,
                            onRescanLocalLibrary = onRescanLocalLibrary,
                            onPickLocalFolder = onPickLocalFolder,
                            onRequestLocalAudioPermission = onRequestLocalAudioPermission,
                            onToggleShuffle = onToggleShuffle,
                            onCycleRepeat = onCycleRepeat
                        )
                    }
                }
            }
        }

        // =========================================================================
        // LAYER 2 (Top Floating Windows 7 Chrome):
        // Tier 1: Live-blurred DWM Aero Glass Bar (Nav Orbs + Breadcrumb + Search + Settings Orb)
        // Tier 2 (Library): Authentic Pale-Ice Windows 7 Explorer Command Bar (`#F3F7FC -> #DBE6F4`)
        // =========================================================================
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .onSizeChanged { size ->
                    if (size.height > 0) {
                        topChromeHeightDp = with(density) { size.height.toDp() }
                    }
                }
        ) {
            WmpAeroGlassSurface(
                backdropState = backdropState,
                palette = palette,
                tintAlpha = 0.44f,
                blurRadius = 16.dp,
                saturation = 1.65f,
                elevation = if (currentPage is WmpPage.Library) 2.dp else 8.dp,
                drawTopOuterEdge = false,
                drawBottomOuterEdge = true,
                modifier = Modifier.fillMaxWidth()
            ) {
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 6.dp, vertical = 5.dp)
                ) {
                    val isWideHeader = maxWidth >= 560.dp
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        // Row 1: Windows 7 Sapphire Back/Forward Orbs + Explorer Breadcrumb Bar + (Search on wide) + Round Settings Orb
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            WmpAeroNavOrb(
                                icon = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.cd_back),
                                enabled = canGoBack,
                                palette = palette,
                                onClick = { goBack() },
                                modifier = Modifier.testTag("wmp_nav_back")
                            )
                            WmpAeroNavOrb(
                                icon = Icons.AutoMirrored.Filled.ArrowForward,
                                contentDescription = "Navigate forward",
                                enabled = canGoForward,
                                palette = palette,
                                onClick = { goForward() },
                                modifier = Modifier.testTag("wmp_nav_forward")
                            )

                            WmpWin7BreadcrumbBar(
                                text = breadcrumbText,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(horizontal = 3.dp)
                            )

                            if (isWideHeader && currentPage is WmpPage.Library) {
                                WmpWin7SearchBox(
                                    query = searchQuery,
                                    onQueryChange = {
                                        searchQuery = it
                                        if (isSpotifyActive) spotifyActions.onSearchCatalog(it)
                                    },
                                    modifier = Modifier
                                        .width(208.dp)
                                        .padding(end = 3.dp)
                                )
                            }

                            WmpAeroGlassIconButton(
                                icon = Icons.Outlined.Settings,
                                contentDescription = stringResource(R.string.settings_title),
                                active = currentPage == WmpPage.Settings,
                                palette = palette,
                                isCircular = true,
                                onClick = {
                                    if (currentPage == WmpPage.Settings) goBack() else navigateTo(WmpPage.Settings)
                                },
                                modifier = Modifier.testTag("wmp_settings_button")
                            )
                        }

                        // Compact phones (Library only): Recessed Windows 7 Search Box directly inside the Aero Glass band
                        if (!isWideHeader && currentPage is WmpPage.Library) {
                            WmpWin7SearchBox(
                                query = searchQuery,
                                onQueryChange = {
                                    searchQuery = it
                                    if (isSpotifyActive) spotifyActions.onSearchCatalog(it)
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 6.dp)
                            )
                        }
                    }
                }
            }

            // Tier 2 (Library only): Authentic Windows 7 Explorer Pale-Ice Command Bar
            // Borderless navy text when idle; sky-glass beveled pills on select/hover/press!
            if (currentPage is WmpPage.Library) {
                val visibleCategories = remember(isSpotifyActive) {
                    if (isSpotifyActive) {
                        WmpLibraryCategory.entries
                    } else {
                        WmpLibraryCategory.entries.filterNot {
                            it == WmpLibraryCategory.HOME || it == WmpLibraryCategory.PLAYLISTS
                        }
                    }
                }
                WmpExplorerCommandBar {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        visibleCategories.forEach { cat ->
                            WmpCommandBarButton(
                                label = cat.label,
                                selected = currentPage.category == cat,
                                onClick = {
                                    if (cat == WmpLibraryCategory.HOME && isSpotifyActive) {
                                        spotifyActions.onRefreshHome()
                                    }
                                    navigateTo(WmpPage.Library(cat))
                                },
                                modifier = Modifier.testTag("wmp_cat_${cat.name.lowercase()}")
                            )
                        }
                        if (libraryState.tracks.isNotEmpty()) {
                            WmpCommandBarButton(
                                label = "Shuffle all",
                                leadingIcon = Icons.Outlined.Shuffle,
                                selected = false,
                                onClick = { onPlayTracks(libraryState.tracks, 0, true) },
                                modifier = Modifier.testTag("wmp_cmd_shuffle_all")
                            )
                        }
                    }
                }
            }
        }

        // =========================================================================
        // LAYER 3 (Bottom Floating Aero Glass Transport Dock): Live backdrop blur +
        // authentic WMP 12 Joined Winged Play Cluster + framed album art + scrubber.
        // =========================================================================
        WmpTransportDock(
            backdropState = backdropState,
            playbackState = playbackState,
            palette = palette,
            imageLoader = imageLoader,
            onSeekTo = onSeekTo,
            onTogglePlayPause = onTogglePlayPause,
            onSkipPrevious = onSkipPrevious,
            onSkipNext = onSkipNext,
            onToggleShuffle = onToggleShuffle,
            onCycleRepeat = onCycleRepeat,
            onOpenNowPlaying = { navigateTo(WmpPage.NowPlaying) },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .onSizeChanged { size ->
                    if (size.height > 0) {
                        bottomChromeHeightDp = with(density) { size.height.toDp() }
                    }
                }
        )
    }
}

/**
 * Exact Windows 7 Explorer Breadcrumb Address Bar (`AddressBand`):
 * 2.dp crisp corners, translucent luminous white-to-ice glass fill, subtle top bevel,
 * and dual 1px outer dark steel + 1px inner white border.
 */
@Composable
private fun WmpWin7BreadcrumbBar(
    text: String,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(2.dp)
    Box(
        modifier = modifier
            .height(30.dp)
            .clip(shape)
            .drawBehind {
                val cornerPx = 2.dp.toPx()
                val strokePx = 1.dp.toPx()
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        0f to Color.White.copy(alpha = 0.94f),
                        0.45f to Color(0xFFF3F8FD).copy(alpha = 0.88f),
                        0.50f to Color(0xFFE7F0FA).copy(alpha = 0.86f),
                        1f to Color(0xFFF4F8FD).copy(alpha = 0.90f)
                    ),
                    cornerRadius = CornerRadius(cornerPx)
                )
                drawWin7BevelBorder(
                    outerColor = Color(0xFF3A4C60).copy(alpha = 0.78f),
                    innerHighlightColor = Color.White.copy(alpha = 0.85f),
                    cornerRadiusPx = cornerPx,
                    strokePx = strokePx
                )
            }
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Text(
            text = text,
            fontFamily = OpenSansFamily,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = Win7Tokens.TextBody,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Exact Windows 7 Explorer / WMP 12 Recessed Search Box (`SearchBox`):
 * Crisp 2.dp corners, pure white fill with 1px top inset shadow (`#D5DCE4`),
 * steel-blue focus ring (`#3D7BAD`) when focused, italic `"Search"` cue text,
 * classic blue magnifying glass icon, and full 48.dp touch target clear button.
 */
@Composable
private fun WmpWin7SearchBox(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var isFocused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(2.dp)

    Row(
        modifier = modifier
            .height(30.dp)
            .clip(shape)
            .drawBehind {
                val cornerPx = 2.dp.toPx()
                val strokePx = 1.dp.toPx()
                drawRoundRect(
                    color = Color.White.copy(alpha = if (isFocused) 0.99f else 0.92f),
                    cornerRadius = CornerRadius(cornerPx)
                )
                // Authentic 1px top recessed inner shadow inside Windows 7 text inputs
                drawLine(
                    color = Color(0xFFD5DCE4),
                    start = Offset(strokePx, strokePx * 1.5f),
                    end = Offset(size.width - strokePx, strokePx * 1.5f),
                    strokeWidth = strokePx
                )
                drawWin7BevelBorder(
                    outerColor = if (isFocused) {
                        Color(0xFF3D7BAD)
                    } else {
                        Color(0xFF475C72).copy(alpha = 0.78f)
                    },
                    innerHighlightColor = if (isFocused) {
                        Color(0xFFB7D9F7).copy(alpha = 0.85f)
                    } else {
                        Color.White.copy(alpha = 0.65f)
                    },
                    cornerRadiusPx = cornerPx,
                    strokePx = strokePx
                )
            }
            .padding(start = 9.dp, end = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        BasicTextField(
            value = query,
            onValueChange = onQueryChange,
            singleLine = true,
            textStyle = TextStyle(
                fontFamily = OpenSansFamily,
                fontSize = 12.sp,
                color = Win7Tokens.TextBody
            ),
            cursorBrush = SolidColor(Color(0xFF1766C2)),
            decorationBox = { inner ->
                if (query.isEmpty()) {
                    Text(
                        text = "Search",
                        fontFamily = OpenSansFamily,
                        fontSize = 12.sp,
                        fontStyle = FontStyle.Italic,
                        color = Color(0xFF6D7B88)
                    )
                }
                inner()
            },
            modifier = Modifier
                .weight(1f)
                .onFocusChanged { isFocused = it.isFocused }
                .testTag("wmp_search_input")
        )
        if (query.isNotEmpty()) {
            IconButton(
                onClick = { onQueryChange("") },
                modifier = Modifier.testTag("wmp_search_clear")
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = stringResource(R.string.cd_clear_search),
                    tint = Color(0xFF435B75),
                    modifier = Modifier.size(14.dp)
                )
            }
        } else {
            Icon(
                imageVector = Icons.Outlined.Search,
                contentDescription = null,
                tint = Color(0xFF3A73A8),
                modifier = Modifier
                    .padding(end = 6.dp)
                    .size(15.dp)
            )
        }
    }
}

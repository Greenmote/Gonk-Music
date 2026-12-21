package com.example.spotify

import androidx.compose.runtime.Immutable

@Immutable
data class SpotifySession(
    val clientId: String = "",
    val accessToken: String = "",
    val refreshToken: String = "",
    val expiresAtMs: Long = 0L,
    val userDisplayName: String = "",
    val userProduct: String = ""
) {
    val isAuthenticated: Boolean
        get() = accessToken.isNotBlank() && clientId.isNotBlank()

    val isPremium: Boolean
        get() = userProduct.equals("premium", ignoreCase = true)

    fun isTokenExpiringSoon(nowMs: Long = System.currentTimeMillis()): Boolean =
        expiresAtMs <= nowMs + 60_000L
}

@Immutable
data class SpotifyUserProfile(
    val id: String,
    val displayName: String,
    val product: String,
    val imageUrl: String?
)

@Immutable
data class SpotifyTrackItem(
    val id: String,
    val uri: String,
    val name: String,
    val artists: String,
    val primaryArtistId: String?,
    val albumId: String?,
    val albumName: String,
    val albumArtist: String? = null,
    val albumArtUrl: String?,
    val releaseYear: Int? = null,
    val durationMs: Long,
    val trackNumber: Int = 0,
    val discNumber: Int = 0
)

@Immutable
data class SpotifyAlbumItem(
    val id: String,
    val uri: String,
    val name: String,
    val artists: String,
    val imageUrl: String?,
    val releaseYear: String?,
    val totalTracks: Int,
    val inlineTracks: List<SpotifyTrackItem> = emptyList(),
    val inlineTracksNextUrl: String? = null,
    val albumType: String? = null,
    val releaseDate: String? = null
)

@Immutable
data class SpotifyArtistItem(
    val id: String,
    val uri: String,
    val name: String,
    val imageUrl: String?,
    val followers: Int,
    val genres: List<String>
)

@Immutable
data class SpotifyPlaylistItem(
    val id: String,
    val uri: String,
    val name: String,
    val ownerName: String,
    val description: String,
    val imageUrl: String?,
    val totalTracks: Int
)

@Immutable
data class SpotifyDeviceItem(
    val id: String,
    val name: String,
    val type: String,
    val isActive: Boolean,
    val volumePercent: Int
)

@Immutable
data class SpotifyPageResult<T>(
    val items: List<T>,
    val nextUrl: String?,
    val total: Int,
    val nextCursor: String? = null
)

enum class SpotifySdkConnectionState {
    IDLE,
    INITIALIZING,
    READY,
    NOT_READY,
    ERROR
}

@Immutable
data class SpotifyPlaybackState(
    val sdkState: SpotifySdkConnectionState = SpotifySdkConnectionState.IDLE,
    val sdkDeviceId: String? = null,
    val activeDeviceId: String? = null,
    val activeDeviceName: String? = null,
    val availableDevices: List<SpotifyDeviceItem> = emptyList(),
    val currentTrackUri: String? = null,
    val currentTrackName: String? = null,
    val currentArtistName: String? = null,
    val currentAlbumName: String? = null,
    val currentAlbumArtUrl: String? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val volumePercent: Int = 85,
    val shuffleEnabled: Boolean = false,
    val repeatMode: com.example.data.repository.RepeatMode = com.example.data.repository.RepeatMode.OFF,
    val errorMessage: String? = null
) {
    val hasTrack: Boolean
        get() = !currentTrackName.isNullOrBlank()

    val isInAppSdkReady: Boolean
        get() = sdkState == SpotifySdkConnectionState.READY && !sdkDeviceId.isNullOrBlank()

    /** Strictly prefers the in-app Web Playback SDK device ID so playback never hijacks external Spotify apps. */
    val preferredDeviceId: String?
        get() = sdkDeviceId

    val progressFraction: Float
        get() = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
}

enum class SpotifyLibraryTab(val label: String) {
    LIKED_SONGS("Liked Songs"),
    ALBUMS("Albums"),
    ARTISTS("Artists"),
    PLAYLISTS("Playlists")
}

@Immutable
data class SpotifySearchResults(
    val query: String = "",
    val tracks: List<SpotifyTrackItem> = emptyList(),
    val artists: List<SpotifyArtistItem> = emptyList(),
    val albums: List<SpotifyAlbumItem> = emptyList(),
    val playlists: List<SpotifyPlaylistItem> = emptyList(),
    val errorMessage: String? = null
) {
    val isEmpty: Boolean
        get() = tracks.isEmpty() && artists.isEmpty() && albums.isEmpty() && playlists.isEmpty()
}

enum class SpotifyQuickPickKind {
    LIKED_SONGS,
    PLAYLIST,
    ALBUM,
    ARTIST
}

@Immutable
data class SpotifyQuickPickItem(
    val id: String,
    val title: String,
    val imageUrl: String?,
    val kind: SpotifyQuickPickKind,
    val playlist: SpotifyPlaylistItem? = null,
    val album: SpotifyAlbumItem? = null,
    val artist: SpotifyArtistItem? = null
)

@Immutable
data class SpotifyJumpBackInItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val imageUrl: String?,
    val playlist: SpotifyPlaylistItem? = null,
    val album: SpotifyAlbumItem? = null,
    val artist: SpotifyArtistItem? = null
)

@Immutable
data class SpotifyBecauseYouListenShelf(
    val seedArtistName: String,
    val seedArtistImageUrl: String? = null,
    val artists: List<SpotifyArtistItem> = emptyList(),
    val albums: List<SpotifyAlbumItem> = emptyList(),
    val playlists: List<SpotifyPlaylistItem> = emptyList()
) {
    val isEmpty: Boolean
        get() = artists.isEmpty() && albums.isEmpty() && playlists.isEmpty()
}

@Immutable
data class SpotifyRecentlyPlayedResponse(
    val tracks: List<SpotifyTrackItem> = emptyList(),
    val contextUris: List<String> = emptyList()
)

@Immutable
data class SpotifyHomeFeed(
    val quickPicks: List<SpotifyQuickPickItem> = emptyList(),
    val jumpBackIn: List<SpotifyJumpBackInItem> = emptyList(),
    val recentlyPlayedTracks: List<SpotifyTrackItem> = emptyList(),
    val topTracks: List<SpotifyTrackItem> = emptyList(),
    val topArtists: List<SpotifyArtistItem> = emptyList(),
    val madeForYouPlaylists: List<SpotifyPlaylistItem> = emptyList(),
    val radioAndMixPlaylists: List<SpotifyPlaylistItem> = emptyList(),
    val newReleases: List<SpotifyAlbumItem> = emptyList(),
    val moreLikeShelves: List<SpotifyBecauseYouListenShelf> = emptyList(),
    val recentlySavedAlbums: List<SpotifyAlbumItem> = emptyList(),
    val isLoading: Boolean = false,
    val hasLoaded: Boolean = false,
    val needsScopeReconnect: Boolean = false,
    val errorMessage: String? = null
) {
    val isEmpty: Boolean
        get() = quickPicks.isEmpty() &&
            jumpBackIn.isEmpty() &&
            recentlyPlayedTracks.isEmpty() &&
            topTracks.isEmpty() &&
            topArtists.isEmpty() &&
            madeForYouPlaylists.isEmpty() &&
            radioAndMixPlaylists.isEmpty() &&
            newReleases.isEmpty() &&
            moreLikeShelves.all { it.isEmpty } &&
            recentlySavedAlbums.isEmpty()
}

@Immutable
data class SpotifyUiState(
    val session: SpotifySession = SpotifySession(),
    val isAuthenticating: Boolean = false,
    val authError: String? = null,
    val showSetupGuide: Boolean = false,
    val selectedTab: SpotifyLibraryTab = SpotifyLibraryTab.LIKED_SONGS,
    val isLoadingLibrary: Boolean = false,
    val syncProgressLabel: String? = null,
    val syncProcessed: Int = 0,
    val syncTotal: Int = 0,
    val isLoadingMore: Boolean = false,
    val libraryError: String? = null,
    val likedSongs: List<SpotifyTrackItem> = emptyList(),
    val likedSongsNextUrl: String? = null,
    val likedSongsTotal: Int = 0,
    val savedAlbums: List<SpotifyAlbumItem> = emptyList(),
    val savedAlbumsNextUrl: String? = null,
    val followedArtists: List<SpotifyArtistItem> = emptyList(),
    val followedArtistsNextUrl: String? = null,
    val playlists: List<SpotifyPlaylistItem> = emptyList(),
    val playlistsNextUrl: String? = null,
    val savedLibraryStatus: Map<String, Boolean> = emptyMap(),
    val catalogSearchQuery: String = "",
    val isSearchingCatalog: Boolean = false,
    val searchResults: SpotifySearchResults = SpotifySearchResults(),
    val homeFeed: SpotifyHomeFeed = SpotifyHomeFeed(),
    val selectedAlbum: SpotifyAlbumItem? = null,
    val selectedAlbumTracks: List<SpotifyTrackItem> = emptyList(),
    val isLoadingDetail: Boolean = false,
    val isLoadingMoreArtistAlbums: Boolean = false,
    val selectedArtist: SpotifyArtistItem? = null,
    val selectedArtistTopTracks: List<SpotifyTrackItem> = emptyList(),
    val selectedArtistAlbums: List<SpotifyAlbumItem> = emptyList(),
    val selectedPlaylist: SpotifyPlaylistItem? = null,
    val selectedPlaylistTracks: List<SpotifyTrackItem> = emptyList(),
    val playback: SpotifyPlaybackState = SpotifyPlaybackState()
) {
    fun isUriSaved(uri: String): Boolean = savedLibraryStatus[uri] == true
}

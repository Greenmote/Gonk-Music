package com.example.spotify

import androidx.compose.runtime.Immutable

/**
 * Shared callback bundle for Spotify catalog search, Home recommendations, Playlists,
 * Artist/Album/Playlist detail browsing, and Follow/Save/Like actions across all 4 UI modes.
 */
@Immutable
data class SpotifyDiscoveryActions(
    val onSearchCatalog: (String) -> Unit = {},
    val onEnsureHomeLoaded: () -> Unit = {},
    val onRefreshHome: () -> Unit = {},
    val onOpenArtist: (SpotifyArtistItem) -> Unit = {},
    val onOpenAlbum: (SpotifyAlbumItem) -> Unit = {},
    val onOpenPlaylist: (SpotifyPlaylistItem) -> Unit = {},
    val onToggleFollowArtist: (SpotifyArtistItem) -> Unit = {},
    val onToggleSaveAlbum: (SpotifyAlbumItem, List<SpotifyTrackItem>) -> Unit = { _, _ -> },
    val onToggleLikeTrack: (SpotifyTrackItem) -> Unit = {},
    val onPlayCatalogTracks: (List<SpotifyTrackItem>, Int, Boolean) -> Unit = { _, _, _ -> },
    val onReconnectSpotify: () -> Unit = {}
)

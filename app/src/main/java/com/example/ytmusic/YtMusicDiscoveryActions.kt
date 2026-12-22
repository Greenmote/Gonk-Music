package com.example.ytmusic

import androidx.compose.runtime.Immutable

@Immutable
data class YtMusicDiscoveryActions(
    val onRefreshHome: () -> Unit = {},
    val onLoadMoreHome: () -> Unit = {},
    val onSearchQueryChange: (String) -> Unit = {},
    val onSelectSearchFilter: (YtMusicSearchFilter) -> Unit = {},
    val onSubmitSearch: (String) -> Unit = {},
    val onOpenArtist: (String) -> Unit = {},
    val onOpenAlbum: (String) -> Unit = {},
    val onOpenPlaylist: (String) -> Unit = {},
    val onLoadMorePlaylist: () -> Unit = {},
    val onSelectLibraryTab: (YtMusicLibrarySubTab) -> Unit = {},
    val onRefreshLibrary: () -> Unit = {},
    val onRefreshPodcasts: () -> Unit = {},
    val onPlayTrack: (YtMusicTrackItem, String?) -> Unit = { _, _ -> },
    val onPlayTracks: (List<YtMusicTrackItem>, Int, Boolean) -> Unit = { _, _, _ -> },
    val onToggleSaveAlbum: (YtMusicAlbumPage) -> Unit = {},
    val onLongPressTrack: (YtMusicTrackItem) -> Unit = {},
    val onLongPressAlbum: (YtMusicAlbumItem) -> Unit = {},
    val onOpenSetup: () -> Unit = {}
)

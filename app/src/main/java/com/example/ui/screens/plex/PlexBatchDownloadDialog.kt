package com.example.ui.screens.plex

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Album
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.StopCircle
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.ImageLoader
import com.example.R
import com.example.data.local.PlexAudioQuality
import com.example.data.local.PlexDownloadFormat
import com.example.data.repository.AlbumSummary
import com.example.plex.PlexUiState
import com.example.ui.components.CadenceArtwork

/**
 * Full-featured modal dialog for batch downloading multiple Plex albums from Settings
 * across all UI modes (Android, Windows, Zune, iPod).
 * Provides the exact same quality (Original, 320–64 kbps) and format (MP3, AAC/M4A,
 * Opus/OGG, OGG Vorbis) conversion selectors as single-album downloads, plus a search
 * filter, Select All toggle, and per-album offline badges.
 */
@Composable
fun PlexBatchAlbumDownloadDialog(
    albums: List<AlbumSummary>,
    plexState: PlexUiState,
    imageLoader: ImageLoader,
    defaultQuality: PlexAudioQuality = PlexAudioQuality.ORIGINAL,
    defaultFormat: PlexDownloadFormat = PlexDownloadFormat.MP3,
    onDismiss: () -> Unit,
    onDownloadAlbums: (List<AlbumSummary>, PlexAudioQuality, PlexDownloadFormat) -> Unit,
    onCancelActiveDownloads: () -> Unit = {}
) {
    val plexAlbums = remember(albums) {
        albums.filter { album -> album.tracks.any { it.isPlexTrack } }
    }
    var selectedQuality by remember(defaultQuality) { mutableStateOf(defaultQuality) }
    var selectedFormat by remember(defaultFormat) { mutableStateOf(defaultFormat) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedAlbumKeys by remember { mutableStateOf<Set<String>>(emptySet()) }

    val filteredAlbums by remember(plexAlbums, searchQuery) {
        derivedStateOf {
            val q = searchQuery.trim()
            if (q.isEmpty()) {
                plexAlbums
            } else {
                plexAlbums.filter { album ->
                    album.name.contains(q, ignoreCase = true) ||
                        album.artist.contains(q, ignoreCase = true)
                }
            }
        }
    }

    val selectedAlbums by remember(plexAlbums, selectedAlbumKeys) {
        derivedStateOf {
            plexAlbums.filter { it.key in selectedAlbumKeys }
        }
    }

    val selectedPlexTrackCount by remember(selectedAlbums) {
        derivedStateOf {
            selectedAlbums.sumOf { album -> album.tracks.count { it.isPlexTrack } }
        }
    }

    val visibleKeys = remember(filteredAlbums) { filteredAlbums.map { it.key }.toSet() }
    val selectedVisibleCount = remember(visibleKeys, selectedAlbumKeys) {
        visibleKeys.count { it in selectedAlbumKeys }
    }
    val selectAllState = when {
        visibleKeys.isEmpty() || selectedVisibleCount == 0 -> ToggleableState.Off
        selectedVisibleCount == visibleKeys.size -> ToggleableState.On
        else -> ToggleableState.Indeterminate
    }

    val notFullyDownloadedVisibleKeys = remember(filteredAlbums, plexState.downloadedTrackIds) {
        filteredAlbums
            .filter { album ->
                album.tracks.any { track ->
                    track.isPlexTrack &&
                        track.fileId !in plexState.downloadedTrackIds &&
                        !track.isDownloadedPlexTrack
                }
            }
            .map { it.key }
            .toSet()
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .widthIn(max = 560.dp)
                .fillMaxHeight(0.88f)
                .testTag("plex_batch_download_dialog")
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 8.dp, top = 14.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.plex_batch_download_title),
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (selectedAlbums.isEmpty()) {
                                "${plexAlbums.size} Plex album${if (plexAlbums.size == 1) "" else "s"} available"
                            } else {
                                "${selectedAlbums.size} of ${plexAlbums.size} selected • $selectedPlexTrackCount song${if (selectedPlexTrackCount == 1) "" else "s"}"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("plex_batch_download_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = stringResource(R.string.cd_close),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Active download status bar with stop button if a download is already running
                if (plexState.isDownloading) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = plexState.downloadStatusLabel ?: "Downloading from Plex…",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(
                                    onClick = onCancelActiveDownloads,
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("plex_batch_download_cancel_active_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.StopCircle,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = "Stop",
                                        color = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                            val progress = plexState.downloadOverallProgress
                            if (progress != null) {
                                LinearProgressIndicator(
                                    progress = { progress },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(4.dp)
                                        .clip(CircleShape)
                                )
                            } else {
                                LinearProgressIndicator(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(4.dp)
                                        .clip(CircleShape)
                                )
                            }
                        }
                    }
                }

                // Conversion options: identical quality & format selectors to single-album downloads
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        PlexDownloadQualitySelector(
                            selectedQuality = selectedQuality,
                            onSelectQuality = { selectedQuality = it }
                        )
                        if (selectedQuality != PlexAudioQuality.ORIGINAL) {
                            PlexDownloadFormatSelector(
                                selectedFormat = selectedFormat,
                                onSelectFormat = { selectedFormat = it }
                            )
                        }
                        Text(
                            text = if (selectedQuality == PlexAudioQuality.ORIGINAL) {
                                "Saves untouched original audio files for offline playback"
                            } else {
                                "Converts to ${selectedQuality.bitrateLabel} ${selectedFormat.displayName} with full metadata & artwork"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Search bar & Select All row
                if (plexAlbums.isNotEmpty()) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Filter albums or artists") },
                        singleLine = true,
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.Search,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp)
                            )
                        },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(
                                    onClick = { searchQuery = "" },
                                    modifier = Modifier.testTag("plex_batch_search_clear")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Close,
                                        contentDescription = "Clear search",
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                            .testTag("plex_batch_search_input")
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(enabled = visibleKeys.isNotEmpty()) {
                                    selectedAlbumKeys = if (selectAllState == ToggleableState.On) {
                                        selectedAlbumKeys - visibleKeys
                                    } else {
                                        selectedAlbumKeys + visibleKeys
                                    }
                                }
                                .padding(end = 12.dp)
                                .testTag("plex_batch_select_all_row"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TriStateCheckbox(
                                state = selectAllState,
                                onClick = {
                                    selectedAlbumKeys = if (selectAllState == ToggleableState.On) {
                                        selectedAlbumKeys - visibleKeys
                                    } else {
                                        selectedAlbumKeys + visibleKeys
                                    }
                                },
                                enabled = visibleKeys.isNotEmpty(),
                                modifier = Modifier.testTag("plex_batch_select_all_checkbox")
                            )
                            Text(
                                text = if (searchQuery.isBlank()) {
                                    "Select All (${filteredAlbums.size})"
                                } else {
                                    "Select All Shown (${filteredAlbums.size})"
                                },
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        if (notFullyDownloadedVisibleKeys.isNotEmpty() &&
                            notFullyDownloadedVisibleKeys.size < visibleKeys.size
                        ) {
                            TextButton(
                                onClick = {
                                    selectedAlbumKeys = selectedAlbumKeys + notFullyDownloadedVisibleKeys
                                },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("plex_batch_select_not_offline_button")
                            ) {
                                Text("Not Offline (${notFullyDownloadedVisibleKeys.size})")
                            }
                        } else if (selectedAlbumKeys.isNotEmpty()) {
                            TextButton(
                                onClick = { selectedAlbumKeys = emptySet() },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("plex_batch_clear_selection_button")
                            ) {
                                Text("Clear")
                            }
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                }

                // Scrollable album list
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    when {
                        plexAlbums.isEmpty() -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(28.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Album,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(44.dp)
                                )
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    text = if (plexState.session.isConnected) {
                                        "No Plex albums synced yet"
                                    } else {
                                        "Connect your Plex server first"
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = if (plexState.session.isConnected) {
                                        "Rescan your Plex library in Settings to list your albums here."
                                    } else {
                                        "Sign in to Plex in Settings to browse and batch download albums."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        filteredAlbums.isEmpty() -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(28.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Text(
                                    text = "No matching albums",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = "Try a different album or artist name.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        else -> {
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .testTag("plex_batch_album_list"),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                items(
                                    items = filteredAlbums,
                                    key = { it.key }
                                ) { album ->
                                    val isSelected = album.key in selectedAlbumKeys
                                    val plexTracks = album.tracks.filter { it.isPlexTrack }
                                    val offlineCount = plexTracks.count {
                                        it.fileId in plexState.downloadedTrackIds || it.isDownloadedPlexTrack
                                    }
                                    val isFullyOffline = plexTracks.isNotEmpty() && offlineCount == plexTracks.size
                                    val toggleAlbum = {
                                        selectedAlbumKeys = if (isSelected) {
                                            selectedAlbumKeys - album.key
                                        } else {
                                            selectedAlbumKeys + album.key
                                        }
                                    }

                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 60.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable(onClick = toggleAlbum)
                                            .padding(start = 4.dp, end = 12.dp, top = 6.dp, bottom = 6.dp)
                                            .testTag("plex_batch_album_row_${album.key}"),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Checkbox(
                                            checked = isSelected,
                                            onCheckedChange = { toggleAlbum() }
                                        )
                                        CadenceArtwork(
                                            artworkUrl = album.artworkUrl,
                                            contentDescription = "${album.name} album art",
                                            imageLoader = imageLoader,
                                            modifier = Modifier.size(44.dp),
                                            shape = RoundedCornerShape(8.dp),
                                            fallbackLabel = album.name,
                                            decodeSizePx = 128
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = album.name,
                                                style = MaterialTheme.typography.titleSmall,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "${album.artist} • ${plexTracks.size} song${if (plexTracks.size == 1) "" else "s"}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        if (isFullyOffline) {
                                            PlexOfflineBadge()
                                        } else if (offlineCount > 0) {
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = MaterialTheme.colorScheme.surfaceContainerHighest
                                            ) {
                                                Text(
                                                    text = "$offlineCount/${plexTracks.size}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

                // Sticky Bottom Action Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("plex_batch_download_cancel_button")
                    ) {
                        Text("Cancel")
                    }
                    Button(
                        onClick = {
                            onDownloadAlbums(selectedAlbums, selectedQuality, selectedFormat)
                            onDismiss()
                        },
                        enabled = selectedAlbums.isNotEmpty() && plexState.session.isConnected,
                        shape = CircleShape,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("plex_batch_download_confirm_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Download,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        val label = when {
                            selectedAlbums.isEmpty() -> "Select Albums"
                            selectedAlbums.size == plexAlbums.size && plexAlbums.size > 1 ->
                                "Download All (${selectedAlbums.size})"
                            else ->
                                "Download ${selectedAlbums.size} Album${if (selectedAlbums.size == 1) "" else "s"}"
                        }
                        Text(
                            text = label,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

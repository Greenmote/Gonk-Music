package com.example.ui.screens.plex

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.DownloadDone
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.PlaylistAdd
import androidx.compose.material.icons.outlined.QueuePlayNext
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.PlexAudioQuality
import com.example.data.local.PlexDownloadFormat
import com.example.data.local.TrackEntity
import com.example.data.repository.AlbumSummary

/**
 * Long-press action dialog for a Plex song in any UI mode (Modern, WMP, Zune, iPod).
 * Allows choosing download quality (Original, 320, 256, 192, 160, 128, 96, 64 kbps) and
 * transcoded format (MP3, AAC/M4A, Opus/OGG, OGG Vorbis), downloading the song for offline
 * playback with embedded metadata & artwork, or removing its downloaded copy.
 */
@Composable
fun PlexTrackDownloadDialog(
    track: TrackEntity,
    isDownloaded: Boolean,
    isDownloading: Boolean,
    defaultQuality: PlexAudioQuality = PlexAudioQuality.ORIGINAL,
    defaultFormat: PlexDownloadFormat = PlexDownloadFormat.MP3,
    onDismiss: () -> Unit,
    onDownload: (PlexAudioQuality, PlexDownloadFormat) -> Unit,
    onRemoveDownload: () -> Unit,
    onPlayNow: (() -> Unit)? = null,
    onPlayNext: (() -> Unit)? = null,
    onAddToQueue: (() -> Unit)? = null
) {
    var selectedQuality by remember(track.fileId, defaultQuality) { mutableStateOf(defaultQuality) }
    var selectedFormat by remember(track.fileId, defaultFormat) { mutableStateOf(defaultFormat) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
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
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                when {
                    isDownloading -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .padding(horizontal = 4.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp
                            )
                            Text(
                                text = "Downloading from Plex…",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    else -> {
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

                        val selectionLabel = if (selectedQuality == PlexAudioQuality.ORIGINAL) {
                            selectedQuality.displayName
                        } else {
                            "${selectedQuality.displayName} ${selectedFormat.shortLabel}"
                        }
                        PlexDialogActionRow(
                            icon = Icons.Outlined.Download,
                            label = if (isDownloaded) {
                                "Re-download ($selectionLabel)"
                            } else {
                                "${stringResource(R.string.plex_download_song)} ($selectionLabel)"
                            },
                            subtitle = if (selectedQuality == PlexAudioQuality.ORIGINAL) {
                                "Save untouched original audio for offline playback"
                            } else {
                                "Save ${selectedQuality.bitrateLabel} ${selectedFormat.displayName} with full tags & artwork"
                            },
                            onClick = {
                                onDownload(selectedQuality, selectedFormat)
                                onDismiss()
                            },
                            modifier = Modifier.testTag("plex_dialog_download_track")
                        )

                        if (isDownloaded) {
                            PlexDialogActionRow(
                                icon = Icons.Outlined.DeleteOutline,
                                label = stringResource(R.string.plex_remove_download),
                                subtitle = "Remove offline copy from this device",
                                isDestructive = true,
                                onClick = {
                                    onRemoveDownload()
                                    onDismiss()
                                },
                                modifier = Modifier.testTag("plex_dialog_remove_track")
                            )
                        }
                    }
                }

                if (onPlayNow != null || onPlayNext != null || onAddToQueue != null) {
                    Spacer(Modifier.height(2.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Spacer(Modifier.height(2.dp))
                }

                if (onPlayNow != null) {
                    PlexDialogActionRow(
                        icon = Icons.Outlined.PlayArrow,
                        label = "Play Now",
                        onClick = {
                            onPlayNow()
                            onDismiss()
                        }
                    )
                }
                if (onPlayNext != null) {
                    PlexDialogActionRow(
                        icon = Icons.Outlined.QueuePlayNext,
                        label = stringResource(R.string.action_play_next),
                        onClick = {
                            onPlayNext()
                            onDismiss()
                        }
                    )
                }
                if (onAddToQueue != null) {
                    PlexDialogActionRow(
                        icon = Icons.Outlined.PlaylistAdd,
                        label = stringResource(R.string.action_add_to_queue),
                        onClick = {
                            onAddToQueue()
                            onDismiss()
                        }
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Close")
            }
        }
    )
}

/**
 * Long-press action dialog for an album containing Plex tracks.
 * Supports selecting download quality (Original, 320–64 kbps) and transcoded format
 * (MP3, AAC/M4A, Opus/OGG, OGG Vorbis), downloading all Plex tracks in the album,
 * or removing offline copies.
 */
@Composable
fun PlexAlbumDownloadDialog(
    album: AlbumSummary,
    downloadedTrackIds: Set<String>,
    downloadingTrackIds: Set<String>,
    defaultQuality: PlexAudioQuality = PlexAudioQuality.ORIGINAL,
    defaultFormat: PlexDownloadFormat = PlexDownloadFormat.MP3,
    onDismiss: () -> Unit,
    onDownloadAlbum: (PlexAudioQuality, PlexDownloadFormat) -> Unit,
    onRemoveAlbumDownloads: () -> Unit,
    onPlayAlbum: (() -> Unit)? = null
) {
    var selectedQuality by remember(album.key, defaultQuality) { mutableStateOf(defaultQuality) }
    var selectedFormat by remember(album.key, defaultFormat) { mutableStateOf(defaultFormat) }
    val plexTracks = album.tracks.filter { it.isPlexTrack }
    val downloadedCount = plexTracks.count { it.fileId in downloadedTrackIds || it.isDownloadedPlexTrack }
    val isDownloadingAny = plexTracks.any { it.fileId in downloadingTrackIds }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = album.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${album.artist} • ${plexTracks.size} Plex song${if (plexTracks.size == 1) "" else "s"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (isDownloadingAny) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .padding(horizontal = 4.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp
                        )
                        Text(
                            text = "Downloading album ($downloadedCount/${plexTracks.size} saved)…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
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

                    val selectionLabel = if (selectedQuality == PlexAudioQuality.ORIGINAL) {
                        selectedQuality.displayName
                    } else {
                        "${selectedQuality.displayName} ${selectedFormat.shortLabel}"
                    }
                    PlexDialogActionRow(
                        icon = Icons.Outlined.Download,
                        label = "${stringResource(R.string.plex_download_album)} ($selectionLabel)",
                        subtitle = if (selectedQuality == PlexAudioQuality.ORIGINAL) {
                            "Save all ${plexTracks.size} songs in untouched original quality"
                        } else {
                            "Save all ${plexTracks.size} songs as ${selectedQuality.bitrateLabel} ${selectedFormat.displayName} with tags & artwork"
                        },
                        onClick = {
                            onDownloadAlbum(selectedQuality, selectedFormat)
                            onDismiss()
                        },
                        modifier = Modifier.testTag("plex_dialog_download_album")
                    )

                    if (downloadedCount > 0) {
                        PlexDialogActionRow(
                            icon = Icons.Outlined.DeleteOutline,
                            label = stringResource(R.string.plex_remove_album_downloads),
                            subtitle = "Remove $downloadedCount offline song${if (downloadedCount == 1) "" else "s"}",
                            isDestructive = true,
                            onClick = {
                                onRemoveAlbumDownloads()
                                onDismiss()
                            },
                            modifier = Modifier.testTag("plex_dialog_remove_album")
                        )
                    }
                }

                if (onPlayAlbum != null) {
                    Spacer(Modifier.height(2.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Spacer(Modifier.height(2.dp))
                    PlexDialogActionRow(
                        icon = Icons.Outlined.PlayArrow,
                        label = "Play Album",
                        onClick = {
                            onPlayAlbum()
                            onDismiss()
                        }
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Close")
            }
        }
    )
}

@Composable
internal fun PlexDownloadQualitySelector(
    selectedQuality: PlexAudioQuality,
    onSelectQuality: (PlexAudioQuality) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = "Download quality",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            PlexAudioQuality.entries.forEach { quality ->
                FilterChip(
                    selected = quality == selectedQuality,
                    onClick = { onSelectQuality(quality) },
                    label = { Text(quality.displayName) },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("plex_download_quality_${quality.name.lowercase()}")
                )
            }
        }
    }
}

@Composable
internal fun PlexDownloadFormatSelector(
    selectedFormat: PlexDownloadFormat,
    onSelectFormat: (PlexDownloadFormat) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = "Audio format",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            PlexDownloadFormat.entries.forEach { format ->
                FilterChip(
                    selected = format == selectedFormat,
                    onClick = { onSelectFormat(format) },
                    label = { Text(format.displayName) },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("plex_download_format_${format.name.lowercase()}")
                )
            }
        }
    }
}

/**
 * Compact badge shown next to downloaded Plex songs in Modern UI.
 */
@Composable
fun PlexOfflineBadge(modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.secondaryContainer
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.DownloadDone,
                contentDescription = stringResource(R.string.plex_offline_badge),
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(12.dp)
            )
            Text(
                text = stringResource(R.string.plex_offline_badge),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
        }
    }
}

@Composable
private fun PlexDialogActionRow(
    icon: ImageVector,
    label: String,
    subtitle: String? = null,
    isDestructive: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val contentColor = if (isDestructive) {
        MaterialTheme.colorScheme.error
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(22.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

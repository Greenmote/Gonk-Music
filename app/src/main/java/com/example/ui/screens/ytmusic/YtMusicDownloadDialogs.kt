package com.example.ui.screens.ytmusic

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.PlaylistAdd
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.DownloadDone
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.QueuePlayNext
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.TrackEntity
import com.example.data.repository.AlbumSummary

/**
 * Long-press action dialog for a YouTube Music song (shared across Modern, WMP, Zune, iPod).
 */
@Composable
fun YtMusicTrackDownloadDialog(
    track: TrackEntity,
    isDownloaded: Boolean,
    isDownloading: Boolean,
    onDismiss: () -> Unit,
    onDownload: () -> Unit,
    onRemoveDownload: () -> Unit,
    onPlayNow: (() -> Unit)? = null,
    onPlayNext: (() -> Unit)? = null,
    onAddToQueue: (() -> Unit)? = null
) {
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
                    text = if (track.album.isNotBlank()) "${track.artist} • ${track.album}" else track.artist,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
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
                                text = "Downloading from YouTube Music…",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    isDownloaded -> {
                        YtMusicActionRow(
                            icon = Icons.Outlined.DownloadDone,
                            label = "Downloaded for offline playback",
                            enabled = false,
                            onClick = {}
                        )
                        YtMusicActionRow(
                            icon = Icons.Outlined.DeleteOutline,
                            label = "Remove offline download",
                            isDestructive = true,
                            onClick = {
                                onRemoveDownload()
                                onDismiss()
                            }
                        )
                    }
                    else -> {
                        YtMusicActionRow(
                            icon = Icons.Outlined.Download,
                            label = "Download for offline playback",
                            onClick = {
                                onDownload()
                                onDismiss()
                            }
                        )
                    }
                }

                if (onPlayNow != null || onPlayNext != null || onAddToQueue != null) {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                }
                if (onPlayNow != null) {
                    YtMusicActionRow(
                        icon = Icons.Outlined.PlayArrow,
                        label = "Play now",
                        onClick = {
                            onPlayNow()
                            onDismiss()
                        }
                    )
                }
                if (onPlayNext != null) {
                    YtMusicActionRow(
                        icon = Icons.Outlined.QueuePlayNext,
                        label = "Play next",
                        onClick = {
                            onPlayNext()
                            onDismiss()
                        }
                    )
                }
                if (onAddToQueue != null) {
                    YtMusicActionRow(
                        icon = Icons.AutoMirrored.Outlined.PlaylistAdd,
                        label = "Add to queue",
                        onClick = {
                            onAddToQueue()
                            onDismiss()
                        }
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        }
    )
}

/**
 * Long-press action dialog for a YouTube Music album (shared across Modern, WMP, Zune, iPod).
 */
@Composable
fun YtMusicAlbumDownloadDialog(
    album: AlbumSummary,
    downloadedTrackIds: Set<String>,
    downloadingTrackIds: Set<String>,
    onDismiss: () -> Unit,
    onDownloadAlbum: () -> Unit,
    onRemoveAlbumDownloads: () -> Unit,
    onPlayAlbum: (() -> Unit)? = null
) {
    val ytmTracks = album.tracks.filter { it.isYtMusicTrack }
    val downloadedCount = ytmTracks.count { it.fileId in downloadedTrackIds }
    val isDownloading = ytmTracks.any { it.fileId in downloadingTrackIds }
    val allDownloaded = ytmTracks.isNotEmpty() && downloadedCount == ytmTracks.size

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
                    text = "${album.artist} • ${ytmTracks.size} song${if (ytmTracks.size == 1) "" else "s"}" +
                        if (downloadedCount > 0) " • $downloadedCount offline" else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (isDownloading) {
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
                            text = "Downloading album…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else if (!allDownloaded) {
                    val remaining = (ytmTracks.size - downloadedCount).coerceAtLeast(0)
                    YtMusicActionRow(
                        icon = Icons.Outlined.Download,
                        label = if (downloadedCount > 0) {
                            "Download remaining ($remaining)"
                        } else {
                            "Download album offline"
                        },
                        onClick = {
                            onDownloadAlbum()
                            onDismiss()
                        }
                    )
                }

                if (downloadedCount > 0) {
                    YtMusicActionRow(
                        icon = Icons.Outlined.DeleteOutline,
                        label = "Remove offline downloads ($downloadedCount)",
                        isDestructive = true,
                        onClick = {
                            onRemoveAlbumDownloads()
                            onDismiss()
                        }
                    )
                }

                if (onPlayAlbum != null) {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    YtMusicActionRow(
                        icon = Icons.Outlined.PlayArrow,
                        label = "Play album",
                        onClick = {
                            onPlayAlbum()
                            onDismiss()
                        }
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        }
    )
}

@Composable
private fun YtMusicActionRow(
    icon: ImageVector,
    label: String,
    isDestructive: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val contentColor = when {
        !enabled -> MaterialTheme.colorScheme.primary
        isDestructive -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.onSurface
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(22.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = contentColor
        )
    }
}

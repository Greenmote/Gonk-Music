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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Album
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.ImageLoader
import com.example.R
import com.example.data.local.TrackEntity
import com.example.data.repository.AlbumSummary
import com.example.playback.PlaybackUiState
import com.example.ui.components.CadenceArtwork
import com.example.ui.components.TrackOptionsSheet
import com.example.ui.components.formatDuration
import com.example.ui.screens.plex.PlexOfflineBadge
import com.example.ui.theme.CadenceMonoStyle
import java.util.Locale

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AlbumDetailScreen(
    album: AlbumSummary?,
    currentTrackId: String?,
    imageLoader: ImageLoader,
    onBack: () -> Unit,
    onOpenArtist: (String) -> Unit,
    onPlayTracks: (List<TrackEntity>, Int, Boolean) -> Unit,
    onPlayNext: (TrackEntity) -> Unit,
    onAddToQueue: (TrackEntity) -> Unit,
    onToggleFavorite: (TrackEntity) -> Unit,
    onLongPressTrack: (TrackEntity) -> Unit = {},
    onLongPressAlbum: (AlbumSummary) -> Unit = {},
    onDownloadPlexTrack: (TrackEntity) -> Unit = {},
    onRemovePlexDownload: (TrackEntity) -> Unit = {},
    modifier: Modifier = Modifier
) {
    var optionsTrack by remember { mutableStateOf<TrackEntity?>(null) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .statusBarsPadding()
    ) {
        // Contextual Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.weight(1f)
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("album_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = stringResource(R.string.cd_back),
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
                Text(
                    text = stringResource(R.string.album_screen_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (album == null) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = "Album not found in library.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            return@Column
        }

        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 112.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            // Borderless Album Hero
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CadenceArtwork(
                        artworkUrl = album.artworkUrl,
                        contentDescription = "${album.artist} — ${album.name} album artwork",
                        imageLoader = imageLoader,
                        modifier = Modifier
                            .size(240.dp)
                            .clip(RoundedCornerShape(28.dp))
                            .combinedClickable(
                                onClick = { onPlayTracks(album.tracks, 0, false) },
                                onLongClick = {
                                    if (album.tracks.any { it.isPlexTrack }) {
                                        onLongPressAlbum(album)
                                    }
                                }
                            ),
                        shape = RoundedCornerShape(28.dp),
                        fallbackLabel = album.name,
                        decodeSizePx = 0
                    )

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = album.name,
                            style = MaterialTheme.typography.displayMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center
                        )

                        Text(
                            text = album.artist,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { onOpenArtist(album.artist) }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                                .testTag("album_artist_link")
                        )

                        val metaLine = buildString {
                            if (album.year != null) append("${album.year} • ")
                            if (album.discCount > 1) append("${album.discCount} discs • ")
                            append("${album.trackCount} track${if (album.trackCount == 1) "" else "s"}")
                            append(" • ${album.formatLabel}")
                            if (album.folderPath.isNotBlank()) append(" • ${album.folderPath}")
                        }
                        Text(
                            text = metaLine,
                            style = CadenceMonoStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }

                    // Play & Shuffle Actions
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Button(
                            onClick = { onPlayTracks(album.tracks, 0, false) },
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("album_play_button")
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.album_action_play), style = MaterialTheme.typography.labelLarge)
                        }

                        FilledTonalButton(
                            onClick = { onPlayTracks(album.tracks, 0, true) },
                            shape = CircleShape,
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("album_shuffle_button")
                        ) {
                            Icon(Icons.Outlined.Shuffle, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.album_action_shuffle), style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }

            if (!album.showsDiscHeaders) {
                item {
                    Text(
                        text = stringResource(R.string.album_tracks_heading),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(bottom = 4.dp)
                    )
                }
            }

            val discGroups = album.tracks
                .withIndex()
                .groupBy { it.value.discNumber?.takeIf { d -> d > 0 } ?: 1 }

            discGroups.entries.forEachIndexed { discIdx, (discNum, discTracks) ->
                if (album.showsDiscHeaders) {
                    item(key = "album_disc_header_$discNum") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(
                                    top = if (discIdx == 0) 2.dp else 14.dp,
                                    bottom = 4.dp
                                )
                                .testTag("album_disc_header_$discNum"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Album,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Disc $discNum",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            HorizontalDivider(
                                modifier = Modifier.weight(1f),
                                color = MaterialTheme.colorScheme.outlineVariant
                            )
                        }
                    }
                }

                items(discTracks, key = { it.value.fileId }) { indexed ->
                    val index = indexed.index
                    val track = indexed.value
                    val isCurrent = currentTrackId == track.fileId
                    val rowBg = if (isCurrent) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLow
                    }
                    val titleColor = if (isCurrent) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    }
                    val subColor = if (isCurrent) {
                        MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.88f)
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }

                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = rowBg,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .combinedClickable(
                                onClick = { onPlayTracks(album.tracks, index, false) },
                                onLongClick = {
                                    if (track.isPlexTrack) {
                                        onLongPressTrack(track)
                                    } else {
                                        optionsTrack = track
                                    }
                                }
                            )
                            .testTag("album_track_row_${track.fileId}")
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier.width(24.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                if (isCurrent) {
                                    Icon(
                                        imageVector = Icons.Filled.Equalizer,
                                        contentDescription = stringResource(R.string.cd_now_playing_equalizer),
                                        tint = titleColor,
                                        modifier = Modifier.size(18.dp)
                                    )
                                } else {
                                    val num = track.trackNumber ?: (index + 1)
                                    Text(
                                        text = String.format(Locale.US, "%02d", num),
                                        style = CadenceMonoStyle,
                                        color = subColor
                                    )
                                }
                            }

                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = track.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = titleColor,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    if (track.isDownloadedPlexTrack) {
                                        PlexOfflineBadge()
                                    }
                                }
                                Text(
                                    text = formatDuration(track.durationMs),
                                    style = CadenceMonoStyle,
                                    color = subColor
                                )
                            }

                            IconButton(
                                onClick = { onToggleFavorite(track) },
                                modifier = Modifier.testTag("album_track_favorite_${track.fileId}")
                            ) {
                                Icon(
                                    imageVector = if (track.isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                                    contentDescription = stringResource(R.string.cd_favorite),
                                    tint = if (track.isFavorite) MaterialTheme.colorScheme.primary else subColor,
                                    modifier = Modifier.size(20.dp)
                                )
                            }

                            IconButton(onClick = { optionsTrack = track }) {
                                Icon(
                                    imageVector = Icons.Outlined.MoreVert,
                                    contentDescription = stringResource(R.string.cd_track_options),
                                    tint = subColor,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    optionsTrack?.let { selected ->
        TrackOptionsSheet(
            track = selected,
            imageLoader = imageLoader,
            onDismiss = { optionsTrack = null },
            onPlayNext = { onPlayNext(selected) },
            onAddToQueue = { onAddToQueue(selected) },
            onToggleFavorite = { onToggleFavorite(selected) },
            onGoToArtist = { onOpenArtist(selected.albumArtist.ifBlank { selected.artist }) },
            onDownloadPlexTrack = if (selected.isPlexTrack) {
                { onDownloadPlexTrack(selected) }
            } else null,
            onRemovePlexDownload = if (selected.isDownloadedPlexTrack) {
                { onRemovePlexDownload(selected) }
            } else null
        )
    }
}

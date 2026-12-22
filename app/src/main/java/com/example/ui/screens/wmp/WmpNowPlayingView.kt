package com.example.ui.screens.wmp

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.Album
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.QueueMusic
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.ImageLoader
import com.example.R
import com.example.data.local.TrackEntity
import com.example.data.local.WmpVisualizerPreset
import com.example.lyrics.LyricsUiState
import com.example.playback.PlaybackUiState
import com.example.ui.components.CadenceArtwork
import com.example.ui.components.CadenceCastButton
import com.example.ui.components.SyncedLyricsPane
import com.example.ui.components.formatDuration
import com.example.ui.theme.OpenSansFamily

/**
 * Windows Media Player 12 "Now Playing" Stage:
 * Full-bleed dark tinted Frutiger Aero backdrop with switchable Album Art Jewel-Case view,
 * animated Windows Media Player Visualizer, synced Lyrics, and Play Queue list.
 * Playback progress bar, timestamps, shuffle, repeat, and transport controls live directly
 * in the live-blurred bottom Aero Glass footer.
 */
@Composable
internal fun WmpNowPlayingView(
    playbackState: PlaybackUiState,
    lyricsState: LyricsUiState = LyricsUiState(),
    palette: WmpAeroPalette,
    selectedVisualizer: WmpVisualizerPreset,
    imageLoader: ImageLoader,
    topChromePadding: Dp,
    bottomChromePadding: Dp,
    onSelectVisualizer: (WmpVisualizerPreset) -> Unit,
    onOpenArtist: (String) -> Unit,
    onToggleFavorite: (TrackEntity) -> Unit,
    onJumpToQueueIndex: (Int) -> Unit,
    onRemoveFromQueue: (Int) -> Unit,
    onSeekTo: (Long) -> Unit = {},
    onRetryLyrics: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    // 0 = Album Art, 1 = Classic WMP Visualizer, 2 = Synced Lyrics, 3 = Play Queue
    var activeTab by remember { mutableIntStateOf(0) }
    val track = playbackState.currentTrack

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    0f to Color(0xFF0A1626).copy(alpha = 0.84f),
                    0.5f to palette.deep.copy(alpha = 0.78f),
                    1f to Color(0xFF070E18).copy(alpha = 0.88f)
                )
            )
            .testTag("wmp_now_playing_stage")
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(palette.glow.copy(alpha = 0.42f), Color.Transparent),
                    center = Offset(size.width * 0.5f, size.height * 0.42f),
                    radius = size.maxDimension * 0.54f
                ),
                radius = size.maxDimension * 0.54f,
                center = Offset(size.width * 0.5f, size.height * 0.42f)
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = topChromePadding)
        ) {
            // Mode strip: Art / Visualizer / Lyrics / List + Favorite
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.24f))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    item(key = "tab_art") {
                        WmpAeroGlossyButton(
                            label = "Art",
                            leadingIcon = Icons.Outlined.Album,
                            selected = activeTab == 0,
                            palette = palette,
                            onClick = { activeTab = 0 },
                            minHeight = 48.dp,
                            onGlassChrome = true,
                            modifier = Modifier.testTag("wmp_np_tab_art")
                        )
                    }
                    item(key = "tab_vis") {
                        WmpAeroGlossyButton(
                            label = "Visualizer",
                            leadingIcon = Icons.Outlined.GraphicEq,
                            selected = activeTab == 1,
                            palette = palette,
                            onClick = { activeTab = 1 },
                            minHeight = 48.dp,
                            onGlassChrome = true,
                            modifier = Modifier.testTag("wmp_np_tab_visualizer")
                        )
                    }
                    item(key = "tab_lyrics") {
                        WmpAeroGlossyButton(
                            label = "Lyrics",
                            leadingIcon = Icons.Rounded.Lyrics,
                            selected = activeTab == 2,
                            palette = palette,
                            onClick = { activeTab = 2 },
                            minHeight = 48.dp,
                            onGlassChrome = true,
                            modifier = Modifier.testTag("wmp_np_tab_lyrics")
                        )
                    }
                    item(key = "tab_queue") {
                        WmpAeroGlossyButton(
                            label = "List (${playbackState.queue.size})",
                            leadingIcon = Icons.Outlined.QueueMusic,
                            selected = activeTab == 3,
                            palette = palette,
                            onClick = { activeTab = 3 },
                            minHeight = 48.dp,
                            onGlassChrome = true,
                            modifier = Modifier.testTag("wmp_np_tab_queue")
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (track != null && !track.isYtMusicTrack) {
                        CadenceCastButton(
                            tint = Color.White.copy(alpha = 0.9f),
                            modifier = Modifier.testTag("wmp_np_cast")
                        )
                    }
                    if (track != null) {
                        IconButton(
                            onClick = { onToggleFavorite(track) },
                            modifier = Modifier.testTag("wmp_np_favorite")
                        ) {
                            Icon(
                                imageVector = if (track.isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                                contentDescription = stringResource(R.string.cd_favorite),
                                tint = if (track.isFavorite) Color(0xFFFF6E91) else Color.White.copy(alpha = 0.85f),
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }
            }

            if (track == null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottom = bottomChromePadding),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(24.dp)
                    ) {
                        Text(
                            text = "Windows Media Player",
                            fontFamily = OpenSansFamily,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Light,
                            color = Color.White
                        )
                        Text(
                            text = "Select an album or song from your Library to start playback.",
                            fontFamily = OpenSansFamily,
                            fontSize = 13.sp,
                            color = Color.White.copy(alpha = 0.72f),
                            textAlign = TextAlign.Center
                        )
                    }
                }
                return@Column
            }

            when (activeTab) {
                0 -> {
                    BoxWithConstraints(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(
                                start = 16.dp,
                                end = 16.dp,
                                top = 8.dp,
                                bottom = bottomChromePadding + 10.dp
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        val artSize = minOf(maxWidth * 0.92f, (maxHeight - 86.dp).coerceAtLeast(180.dp), 380.dp)
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(artSize)
                                    .shadow(16.dp, RoundedCornerShape(6.dp))
                                    .clip(RoundedCornerShape(6.dp))
                                    .border(1.dp, Color.White.copy(alpha = 0.55f), RoundedCornerShape(6.dp))
                            ) {
                                CadenceArtwork(
                                    artworkUrl = track.artworkUrl,
                                    contentDescription = track.album,
                                    imageLoader = imageLoader,
                                    modifier = Modifier.fillMaxSize(),
                                    shape = RoundedCornerShape(6.dp),
                                    fallbackLabel = track.album,
                                    decodeSizePx = 0
                                )
                            }

                            Spacer(Modifier.height(14.dp))

                            Text(
                                text = track.title,
                                fontFamily = OpenSansFamily,
                                fontSize = 19.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = track.artist,
                                fontFamily = OpenSansFamily,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                color = palette.glow,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .clickable { onOpenArtist(track.artist) }
                                    .padding(vertical = 2.dp)
                            )
                            Text(
                                text = "${track.album} • ${track.audioSpecLabel}",
                                fontFamily = OpenSansFamily,
                                fontSize = 12.sp,
                                color = Color.White.copy(alpha = 0.72f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }

                1 -> {
                    WmpAeroVisualizerPane(
                        track = track,
                        isPlaying = playbackState.isPlaying,
                        selectedPreset = selectedVisualizer,
                        palette = palette,
                        onSelectPreset = onSelectVisualizer,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(bottom = bottomChromePadding)
                    )
                }

                2 -> {
                    SyncedLyricsPane(
                        lyricsState = lyricsState,
                        positionMs = playbackState.positionMs,
                        onSeekTo = onSeekTo,
                        onRetry = onRetryLyrics,
                        activeColor = palette.glow,
                        textColor = Color.White,
                        mutedColor = Color.White.copy(alpha = 0.65f),
                        badgeContainerColor = Color.White.copy(alpha = 0.14f),
                        fontFamily = OpenSansFamily,
                        centered = true,
                        contentPadding = PaddingValues(
                            start = 18.dp,
                            end = 18.dp,
                            top = 12.dp,
                            bottom = bottomChromePadding + 20.dp
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    )
                }

                3 -> {
                    LazyColumn(
                        contentPadding = PaddingValues(
                            top = 10.dp,
                            bottom = bottomChromePadding + 14.dp,
                            start = 12.dp,
                            end = 12.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    ) {
                        itemsIndexed(playbackState.queue, key = { idx, t -> "${t.fileId}_$idx" }) { idx, item ->
                            val isCurrent = idx == playbackState.currentIndex
                            val rowShape = RoundedCornerShape(5.dp)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 50.dp)
                                    .clip(rowShape)
                                    .background(
                                        if (isCurrent) palette.glass.copy(alpha = 0.45f)
                                        else Color.White.copy(alpha = 0.08f)
                                    )
                                    .border(
                                        width = 1.dp,
                                        color = if (isCurrent) palette.glow.copy(alpha = 0.8f) else Color.White.copy(alpha = 0.12f),
                                        shape = rowShape
                                    )
                                    .clickable { onJumpToQueueIndex(idx) }
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                if (isCurrent) {
                                    Icon(
                                        imageVector = Icons.Filled.Equalizer,
                                        contentDescription = stringResource(R.string.cd_now_playing_equalizer),
                                        tint = Color(0xFF72F2FF),
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.title,
                                        fontFamily = OpenSansFamily,
                                        fontSize = 14.sp,
                                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${item.artist} • ${formatDuration(item.durationMs)}",
                                        fontFamily = OpenSansFamily,
                                        fontSize = 11.sp,
                                        color = Color.White.copy(alpha = 0.72f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (!isCurrent) {
                                    IconButton(onClick = { onRemoveFromQueue(idx) }) {
                                        Icon(
                                            imageVector = Icons.Filled.Close,
                                            contentDescription = "Remove from queue",
                                            tint = Color.White.copy(alpha = 0.7f),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

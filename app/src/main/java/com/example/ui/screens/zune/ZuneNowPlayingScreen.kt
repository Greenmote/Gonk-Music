package com.example.ui.screens.zune

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.RepeatOne
import androidx.compose.material.icons.outlined.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.ImageLoader
import com.example.R
import com.example.data.local.TrackEntity
import com.example.data.repository.RepeatMode
import com.example.playback.PlaybackUiState
import com.example.ui.components.CadenceArtwork
import com.example.ui.components.formatDuration
import com.example.ui.theme.OpenSansFamily
import com.example.ui.theme.SplineSansMonoFamily
import kotlinx.coroutines.launch

/**
 * Iconic Zune HD Now Playing screen:
 * Atmospheric full-bleed artwork backdrop with oversized artist watermark typography,
 * sharp-edged square cover, Zune accent artist metadata, thin scrubber bar,
 * circular outlined transport deck, and swipeable "up next" queue pivot.
 */
@Composable
internal fun ZuneNowPlayingScreen(
    playbackState: PlaybackUiState,
    accentColor: Color,
    imageLoader: ImageLoader,
    onBack: () -> Unit,
    onOpenArtist: (String) -> Unit,
    onSeekTo: (Long) -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSkipNext: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleFavorite: (TrackEntity) -> Unit,
    onJumpToQueueIndex: (Int) -> Unit,
    onRemoveFromQueue: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val track = playbackState.currentTrack
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { 2 })
    val scope = rememberCoroutineScope()

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ZuneColors.Background)
            .testTag("zune_now_playing_root")
    ) {
        // Full-bleed atmospheric dimmed album art backdrop
        if (track != null) {
            CadenceArtwork(
                artworkUrl = track.artworkUrl,
                contentDescription = "",
                imageLoader = imageLoader,
                modifier = Modifier
                    .fillMaxSize()
                    .alpha(0.32f)
                    .blur(26.dp),
                shape = RectangleShape,
                fallbackLabel = track.album
            )
            // Dramatic Zune OLED vignette gradient
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color(0xCC000000),
                            0.35f to Color(0x88000000),
                            0.72f to Color(0xEE000000),
                            1f to Color(0xFF000000)
                        )
                    )
            )
            // Iconic Zune HD oversized faint artist watermark sweeping across upper backdrop
            Text(
                text = track.artist.lowercase(),
                fontFamily = OpenSansFamily,
                fontSize = 86.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-3).sp,
                color = Color.White.copy(alpha = 0.06f),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Clip,
                modifier = Modifier
                    .statusBarsPadding()
                    .padding(top = 34.dp)
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            // Top bar with Back and Zune pivot switcher ("now playing" / "up next")
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 6.dp, end = 16.dp, top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("zune_np_back")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back),
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Text(
                        text = "now playing",
                        fontFamily = OpenSansFamily,
                        fontSize = 15.sp,
                        fontWeight = if (pagerState.currentPage == 0) FontWeight.SemiBold else FontWeight.Light,
                        color = if (pagerState.currentPage == 0) Color.White else ZuneColors.TextMuted,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clickable { scope.launch { pagerState.animateScrollToPage(0) } }
                            .padding(horizontal = 8.dp, vertical = 12.dp)
                    )
                    Text(
                        text = "up next (${playbackState.queue.size})",
                        fontFamily = OpenSansFamily,
                        fontSize = 15.sp,
                        fontWeight = if (pagerState.currentPage == 1) FontWeight.SemiBold else FontWeight.Light,
                        color = if (pagerState.currentPage == 1) accentColor else ZuneColors.TextMuted,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clickable { scope.launch { pagerState.animateScrollToPage(1) } }
                            .padding(horizontal = 8.dp, vertical = 12.dp)
                            .testTag("zune_np_queue_tab")
                    )
                }

                if (track != null) {
                    IconButton(
                        onClick = { onToggleFavorite(track) },
                        modifier = Modifier.testTag("zune_np_favorite")
                    ) {
                        Icon(
                            imageVector = if (track.isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                            contentDescription = stringResource(R.string.cd_favorite),
                            tint = if (track.isFavorite) accentColor else Color.White.copy(alpha = 0.78f),
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }

            if (track == null) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(24.dp)
                    ) {
                        Text(
                            text = "nothing playing",
                            fontFamily = OpenSansFamily,
                            fontSize = 30.sp,
                            fontWeight = FontWeight.Light,
                            color = ZuneColors.TextPrimary
                        )
                        Text(
                            text = "pick a song, album, or artist from your collection.",
                            fontFamily = OpenSansFamily,
                            fontSize = 14.sp,
                            color = ZuneColors.TextSecondary,
                            textAlign = TextAlign.Center
                        )
                    }
                }
                return@Column
            }

            HorizontalPager(
                state = pagerState,
                modifier = Modifier.weight(1f)
            ) { page ->
                if (page == 0) {
                    ZuneNowPlayingMainPage(
                        track = track,
                        playbackState = playbackState,
                        accentColor = accentColor,
                        imageLoader = imageLoader,
                        onOpenArtist = { onOpenArtist(track.artist) },
                        onSeekTo = onSeekTo,
                        onTogglePlayPause = onTogglePlayPause,
                        onSkipPrevious = onSkipPrevious,
                        onSkipNext = onSkipNext,
                        onToggleShuffle = onToggleShuffle,
                        onCycleRepeat = onCycleRepeat
                    )
                } else {
                    ZuneQueuePage(
                        playbackState = playbackState,
                        accentColor = accentColor,
                        onJumpToQueueIndex = onJumpToQueueIndex,
                        onRemoveFromQueue = onRemoveFromQueue
                    )
                }
            }
        }
    }
}

@Composable
private fun ZuneNowPlayingMainPage(
    track: TrackEntity,
    playbackState: PlaybackUiState,
    accentColor: Color,
    imageLoader: ImageLoader,
    onOpenArtist: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSkipNext: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit
) {
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubFraction by remember { mutableFloatStateOf(0f) }
    val displayFraction = if (isScrubbing) scrubFraction else playbackState.progressFraction
    val displayPosMs = if (isScrubbing && playbackState.durationMs > 0L) {
        (scrubFraction * playbackState.durationMs).toLong()
    } else {
        playbackState.positionMs
    }
    val remainingMs = (playbackState.durationMs - displayPosMs).coerceAtLeast(0L)

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        val isWide = maxWidth > maxHeight && maxWidth >= 560.dp
        val artSize = if (isWide) {
            minOf(maxHeight * 0.78f, maxWidth * 0.42f, 300.dp)
        } else {
            minOf(maxWidth * 0.84f, (maxHeight - 280.dp).coerceAtLeast(160.dp), 320.dp)
        }

        val infoAndControls: @Composable (Modifier) -> Unit = { colModifier ->
            Column(
                modifier = colModifier,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Iconic Zune HD left-aligned typographic track metadata
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = track.title,
                        fontFamily = OpenSansFamily,
                        fontSize = 28.sp,
                        fontWeight = FontWeight.Light,
                        lineHeight = 33.sp,
                        letterSpacing = (-0.6).sp,
                        color = ZuneColors.TextPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = track.artist.lowercase(),
                        fontFamily = OpenSansFamily,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Normal,
                        color = accentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .clickable(onClick = onOpenArtist)
                            .padding(vertical = 2.dp)
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = track.album.lowercase(),
                            fontFamily = OpenSansFamily,
                            fontSize = 13.sp,
                            color = ZuneColors.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = track.audioSpecLabel,
                            fontFamily = SplineSansMonoFamily,
                            fontSize = 10.sp,
                            color = ZuneColors.TextMuted
                        )
                    }
                }

                // Sleek Zune Scrubber
                Column {
                    Slider(
                        value = displayFraction.coerceIn(0f, 1f),
                        onValueChange = { next ->
                            isScrubbing = true
                            scrubFraction = next
                        },
                        onValueChangeFinished = {
                            if (playbackState.durationMs > 0L) {
                                onSeekTo((scrubFraction * playbackState.durationMs).toLong())
                            }
                            isScrubbing = false
                        },
                        colors = SliderDefaults.colors(
                            thumbColor = Color.White,
                            activeTrackColor = accentColor,
                            inactiveTrackColor = Color.White.copy(alpha = 0.22f)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("zune_np_scrubber")
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = formatDuration(displayPosMs),
                            fontFamily = SplineSansMonoFamily,
                            fontSize = 11.sp,
                            color = ZuneColors.TextSecondary
                        )
                        Text(
                            text = if (playbackState.durationMs > 0L) "-${formatDuration(remainingMs)}" else "--:--",
                            fontFamily = SplineSansMonoFamily,
                            fontSize = 11.sp,
                            color = ZuneColors.TextSecondary
                        )
                    }
                }

                // Zune HD Circular Outlined Transport Deck
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp, bottom = 8.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onToggleShuffle,
                        modifier = Modifier.testTag("zune_np_shuffle")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Shuffle,
                            contentDescription = stringResource(R.string.cd_shuffle),
                            tint = if (playbackState.shuffleEnabled) accentColor else ZuneColors.TextSecondary,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .clip(CircleShape)
                            .border(1.5.dp, Color.White.copy(alpha = 0.85f), CircleShape)
                            .clickable(onClick = onSkipPrevious)
                            .testTag("zune_np_prev"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.SkipPrevious,
                            contentDescription = stringResource(R.string.cd_skip_previous),
                            tint = Color.White,
                            modifier = Modifier.size(26.dp)
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(68.dp)
                            .clip(CircleShape)
                            .background(if (playbackState.isPlaying) accentColor.copy(alpha = 0.18f) else Color.Transparent)
                            .border(
                                width = 2.dp,
                                color = if (playbackState.isPlaying) accentColor else Color.White,
                                shape = CircleShape
                            )
                            .clickable(onClick = onTogglePlayPause)
                            .testTag("zune_np_play_pause"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (playbackState.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = stringResource(R.string.cd_play_pause),
                            tint = Color.White,
                            modifier = Modifier.size(34.dp)
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .clip(CircleShape)
                            .border(1.5.dp, Color.White.copy(alpha = 0.85f), CircleShape)
                            .clickable(onClick = onSkipNext)
                            .testTag("zune_np_next"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.SkipNext,
                            contentDescription = stringResource(R.string.cd_skip_next),
                            tint = Color.White,
                            modifier = Modifier.size(26.dp)
                        )
                    }

                    IconButton(
                        onClick = onCycleRepeat,
                        modifier = Modifier.testTag("zune_np_repeat")
                    ) {
                        Icon(
                            imageVector = if (playbackState.repeatMode == RepeatMode.ONE) {
                                Icons.Outlined.RepeatOne
                            } else {
                                Icons.Outlined.Repeat
                            },
                            contentDescription = stringResource(R.string.cd_repeat),
                            tint = if (playbackState.repeatMode != RepeatMode.OFF) accentColor else ZuneColors.TextSecondary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
        }

        if (isWide) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 820.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(28.dp)
            ) {
                CadenceArtwork(
                    artworkUrl = track.artworkUrl,
                    contentDescription = track.album,
                    imageLoader = imageLoader,
                    modifier = Modifier
                        .size(artSize)
                        .border(1.dp, Color.White.copy(alpha = 0.14f), RectangleShape),
                    shape = RectangleShape,
                    fallbackLabel = track.album
                )
                infoAndControls(Modifier.weight(1f))
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 480.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceEvenly
            ) {
                CadenceArtwork(
                    artworkUrl = track.artworkUrl,
                    contentDescription = track.album,
                    imageLoader = imageLoader,
                    modifier = Modifier
                        .size(artSize)
                        .border(1.dp, Color.White.copy(alpha = 0.14f), RectangleShape),
                    shape = RectangleShape,
                    fallbackLabel = track.album
                )
                infoAndControls(Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun ZuneQueuePage(
    playbackState: PlaybackUiState,
    accentColor: Color,
    onJumpToQueueIndex: (Int) -> Unit,
    onRemoveFromQueue: (Int) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 4.dp)
    ) {
        Text(
            text = "up next",
            fontFamily = OpenSansFamily,
            fontSize = 42.sp,
            fontWeight = FontWeight.Light,
            letterSpacing = (-1).sp,
            color = ZuneColors.TextPrimary
        )
        Spacer(Modifier.height(10.dp))
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            itemsIndexed(playbackState.queue, key = { idx, item -> "${item.fileId}_$idx" }) { idx, item ->
                val isCurrent = idx == playbackState.currentIndex
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .clickable { onJumpToQueueIndex(idx) }
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (isCurrent) {
                        Icon(
                            imageVector = Icons.Filled.Equalizer,
                            contentDescription = stringResource(R.string.cd_now_playing_equalizer),
                            tint = accentColor,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.title,
                            fontFamily = OpenSansFamily,
                            fontSize = 18.sp,
                            fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Light,
                            color = if (isCurrent) accentColor else ZuneColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${item.artist.lowercase()} • ${formatDuration(item.durationMs)}",
                            fontFamily = OpenSansFamily,
                            fontSize = 12.sp,
                            color = ZuneColors.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (!isCurrent) {
                        IconButton(onClick = { onRemoveFromQueue(idx) }) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = "Remove from queue",
                                tint = ZuneColors.TextMuted,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

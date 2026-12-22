package com.example.ui.screens.zune

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.input.pointer.pointerInput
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
import com.example.lyrics.LyricsUiState
import com.example.playback.PlaybackUiState
import com.example.ui.components.CadenceArtwork
import com.example.ui.components.CadenceCastButton
import com.example.ui.components.SyncedLyricsPane
import com.example.ui.components.formatDuration
import com.example.ui.theme.OpenSansFamily
import com.example.ui.theme.SplineSansMonoFamily
import kotlinx.coroutines.launch

/**
 * Iconic Zune HD Now Playing screen:
 * Atmospheric full-bleed artwork backdrop with oversized artist watermark typography,
 * sharp-edged square cover, Zune accent artist metadata, thin scrubber bar,
 * circular outlined transport deck, and swipeable "lyrics" + "up next" queue pivots.
 */
@Composable
internal fun ZuneNowPlayingScreen(
    playbackState: PlaybackUiState,
    lyricsState: LyricsUiState = LyricsUiState(),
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
    onRetryLyrics: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val track = playbackState.currentTrack
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { 3 })
    val scope = rememberCoroutineScope()

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ZuneColors.Background)
            .testTag("zune_now_playing_root")
    ) {
        // Full-bleed atmospheric dimmed album art backdrop (isolated from 500ms position ticks)
        if (track != null) {
            ZuneNowPlayingBackdrop(
                artworkUrl = track.artworkUrl,
                albumLabel = track.album,
                artistLabel = track.artist,
                imageLoader = imageLoader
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
                            .padding(horizontal = 7.dp, vertical = 12.dp)
                    )
                    Text(
                        text = "lyrics",
                        fontFamily = OpenSansFamily,
                        fontSize = 15.sp,
                        fontWeight = if (pagerState.currentPage == 1) FontWeight.SemiBold else FontWeight.Light,
                        color = if (pagerState.currentPage == 1) accentColor else ZuneColors.TextMuted,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clickable { scope.launch { pagerState.animateScrollToPage(1) } }
                            .padding(horizontal = 7.dp, vertical = 12.dp)
                            .testTag("zune_np_lyrics_tab")
                    )
                    Text(
                        text = "up next (${playbackState.queue.size})",
                        fontFamily = OpenSansFamily,
                        fontSize = 15.sp,
                        fontWeight = if (pagerState.currentPage == 2) FontWeight.SemiBold else FontWeight.Light,
                        color = if (pagerState.currentPage == 2) accentColor else ZuneColors.TextMuted,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clickable { scope.launch { pagerState.animateScrollToPage(2) } }
                            .padding(horizontal = 7.dp, vertical = 12.dp)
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
                when (page) {
                    0 -> {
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
                    }
                    1 -> {
                        SyncedLyricsPane(
                            lyricsState = lyricsState,
                            positionMs = playbackState.positionMs,
                            onSeekTo = onSeekTo,
                            onRetry = onRetryLyrics,
                            activeColor = accentColor,
                            textColor = ZuneColors.TextPrimary,
                            mutedColor = ZuneColors.TextSecondary,
                            badgeContainerColor = Color.White.copy(alpha = 0.1f),
                            fontFamily = OpenSansFamily,
                            activeFontSize = 23.sp,
                            inactiveFontSize = 18.sp
                        )
                    }
                    else -> {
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
            .padding(horizontal = 18.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        val isWide = maxWidth > maxHeight && maxWidth >= 560.dp
        val artSize = if (isWide) {
            minOf(maxHeight * 0.86f, maxWidth * 0.46f, 360.dp)
        } else {
            minOf(maxWidth, (maxHeight - 224.dp).coerceAtLeast(210.dp), 420.dp)
        }

        val infoAndControls: @Composable (Modifier) -> Unit = { colModifier ->
            Column(
                modifier = colModifier,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Iconic Zune HD left-aligned typographic track metadata
                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(
                        text = track.title,
                        fontFamily = OpenSansFamily,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Light,
                        lineHeight = 28.sp,
                        letterSpacing = (-0.5).sp,
                        color = ZuneColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = track.artist.lowercase(),
                            fontFamily = OpenSansFamily,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Normal,
                            color = accentColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .clickable(onClick = onOpenArtist)
                        )
                        Text(
                            text = track.audioSpecLabel,
                            fontFamily = SplineSansMonoFamily,
                            fontSize = 10.sp,
                            color = ZuneColors.TextMuted
                        )
                    }
                    Text(
                        text = track.album.lowercase(),
                        fontFamily = OpenSansFamily,
                        fontSize = 12.sp,
                        color = ZuneColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Authentic sleek Zune progress bar with elapsed & remaining numbers directly below
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    ZuneCompactScrubber(
                        fraction = displayFraction.coerceIn(0f, 1f),
                        accentColor = accentColor,
                        onScrub = { next ->
                            isScrubbing = true
                            scrubFraction = next
                        },
                        onScrubFinished = { finalFraction ->
                            if (playbackState.durationMs > 0L) {
                                onSeekTo((finalFraction * playbackState.durationMs).toLong())
                            }
                            isScrubbing = false
                        },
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

                // Zune HD Circular Outlined Transport Deck positioned lower on the page
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp, bottom = 4.dp),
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
                            .size(50.dp)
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
                            .size(64.dp)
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
                            modifier = Modifier.size(32.dp)
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(50.dp)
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
                    if (!track.isYtMusicTrack) {
                        CadenceCastButton(
                            tint = ZuneColors.TextPrimary,
                            modifier = Modifier.testTag("zune_np_cast")
                        )
                    }
                }
            }
        }

        if (isWide) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 860.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(24.dp)
            ) {
                CadenceArtwork(
                    artworkUrl = track.artworkUrl,
                    contentDescription = track.album,
                    imageLoader = imageLoader,
                    modifier = Modifier
                        .size(artSize)
                        .border(1.dp, Color.White.copy(alpha = 0.14f), RectangleShape),
                    shape = RectangleShape,
                    fallbackLabel = track.album,
                    decodeSizePx = 0
                )
                infoAndControls(Modifier.weight(1f))
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 520.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                CadenceArtwork(
                    artworkUrl = track.artworkUrl,
                    contentDescription = track.album,
                    imageLoader = imageLoader,
                    modifier = Modifier
                        .size(artSize)
                        .border(1.dp, Color.White.copy(alpha = 0.14f), RectangleShape),
                    shape = RectangleShape,
                    fallbackLabel = track.album,
                    decodeSizePx = 0
                )
                Spacer(Modifier.height(14.dp))
                infoAndControls(Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun ZuneCompactScrubber(
    fraction: Float,
    accentColor: Color,
    onScrub: (Float) -> Unit,
    onScrubFinished: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    var latestFraction by remember { mutableFloatStateOf(fraction) }
    Canvas(
        modifier = modifier
            .height(22.dp)
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val target = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                    latestFraction = target
                    onScrub(target)
                    onScrubFinished(target)
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        val target = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        latestFraction = target
                        onScrub(target)
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        val target = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        latestFraction = target
                        onScrub(target)
                    },
                    onDragEnd = { onScrubFinished(latestFraction) },
                    onDragCancel = { onScrubFinished(latestFraction) }
                )
            }
    ) {
        val barHeight = 3.dp.toPx()
        val cy = size.height / 2f
        val top = cy - barHeight / 2f
        drawRect(
            color = Color.White.copy(alpha = 0.22f),
            topLeft = Offset(0f, top),
            size = Size(size.width, barHeight)
        )
        val activeWidth = (size.width * fraction.coerceIn(0f, 1f)).coerceAtLeast(0f)
        drawRect(
            color = accentColor,
            topLeft = Offset(0f, top),
            size = Size(activeWidth, barHeight)
        )
        drawCircle(
            color = Color.White,
            radius = 5.dp.toPx(),
            center = Offset(
                activeWidth.coerceIn(5.dp.toPx(), (size.width - 5.dp.toPx()).coerceAtLeast(5.dp.toPx())),
                cy
            )
        )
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

@Composable
private fun ZuneNowPlayingBackdrop(
    artworkUrl: String?,
    albumLabel: String,
    artistLabel: String,
    imageLoader: ImageLoader
) {
    Box(modifier = Modifier.fillMaxSize()) {
        CadenceArtwork(
            artworkUrl = artworkUrl,
            contentDescription = "",
            imageLoader = imageLoader,
            modifier = Modifier
                .fillMaxSize()
                .alpha(0.32f)
                .blur(26.dp),
            shape = RectangleShape,
            fallbackLabel = albumLabel,
            decodeSizePx = 96
        )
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
        Text(
            text = artistLabel.lowercase(),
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
}


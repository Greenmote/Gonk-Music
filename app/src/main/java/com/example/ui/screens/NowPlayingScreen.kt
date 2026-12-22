package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.QueueMusic
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.RepeatOne
import androidx.compose.material.icons.outlined.Shuffle
import androidx.compose.material.icons.outlined.Speaker
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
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
import com.example.ui.theme.CadenceMonoStyle
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NowPlayingScreen(
    playbackState: PlaybackUiState,
    lyricsState: LyricsUiState = LyricsUiState(),
    imageLoader: ImageLoader,
    onCollapse: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSkipNext: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleFavorite: (TrackEntity) -> Unit,
    onJumpToQueueIndex: (Int) -> Unit,
    onRemoveFromQueue: (Int) -> Unit,
    onRefreshOutputDevice: () -> Unit,
    onRetryLyrics: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onCollapse)

    val track = playbackState.currentTrack ?: return
    var showQueueSheet by remember { mutableStateOf(false) }
    var showOutputSheet by remember { mutableStateOf(false) }
    var showLyrics by remember { mutableStateOf(false) }

    var isScrubbing by remember { mutableStateOf(false) }
    var scrubFraction by remember { mutableFloatStateOf(playbackState.progressFraction) }
    val displayFraction = if (isScrubbing) scrubFraction else playbackState.progressFraction
    val displayPosMs = if (isScrubbing) (scrubFraction * playbackState.durationMs).toLong() else playbackState.positionMs

    val coroutineScope = rememberCoroutineScope()
    val dragOffsetY = remember { Animatable(0f) }
    val dismissThresholdPx = with(LocalDensity.current) { 120.dp.toPx() }
    val lyricsBackdropAlpha by animateFloatAsState(
        targetValue = if (showLyrics) 0.78f else 0f,
        animationSpec = tween(durationMillis = 320),
        label = "now_playing_lyrics_scrim_alpha"
    )

    val overlayPrimaryText = Color.White
    val overlaySecondaryText = Color.White.copy(alpha = 0.78f)
    val overlaySubtleContainer = Color.White.copy(alpha = 0.14f)
    val overlayAccentPill = Color.White.copy(alpha = 0.24f)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .offset { IntOffset(0, dragOffsetY.value.roundToInt()) }
            .background(Color(0xFF0B0C10))
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onVerticalDrag = { _, dragAmount ->
                        val next = (dragOffsetY.value + dragAmount).coerceAtLeast(0f)
                        coroutineScope.launch { dragOffsetY.snapTo(next) }
                    },
                    onDragEnd = {
                        if (dragOffsetY.value >= dismissThresholdPx) {
                            onCollapse()
                        } else {
                            coroutineScope.launch {
                                dragOffsetY.animateTo(
                                    targetValue = 0f,
                                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow)
                                )
                            }
                        }
                    },
                    onDragCancel = {
                        coroutineScope.launch {
                            dragOffsetY.animateTo(
                                targetValue = 0f,
                                animationSpec = spring(stiffness = Spring.StiffnessMediumLow)
                            )
                        }
                    }
                )
            }
            .testTag("now_playing_root"),
        contentAlignment = Alignment.TopCenter
    ) {
        val upperArtHeight = minOf(maxWidth, maxHeight * 0.54f)
        NowPlayingBackdropLayers(
            artworkUrl = track.artworkUrl,
            albumLabel = track.album,
            artistLabel = track.artist,
            upperArtHeight = upperArtHeight,
            imageLoader = imageLoader
        )

        // Additional atmospheric dim layer when synced lyrics are expanded
        if (lyricsBackdropAlpha > 0.01f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF0A0B0F).copy(alpha = lyricsBackdropAlpha))
            )
        }

        // Responsive section spacing so controls breathe comfortably without crowding the artwork
        val isCompactHeight = maxHeight < 700.dp
        val horizontalMargin = if (isCompactHeight) 20.dp else 24.dp
        val bottomMargin = if (isCompactHeight) 10.dp else 18.dp
        val trackToScrubberGap = if (isCompactHeight) 12.dp else 18.dp
        val scrubberToTransportGap = if (isCompactHeight) 16.dp else 22.dp
        val transportToUtilityGap = if (isCompactHeight) 16.dp else 24.dp

        // Foreground controls safely padded inside status & navigation bars
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 560.dp)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(
                    start = horizontalMargin,
                    end = horizontalMargin,
                    top = 8.dp,
                    bottom = bottomMargin
                )
        ) {
            // Minimal Top Bar: Collapse button, centered drag pill, and Lyrics toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onCollapse,
                    modifier = Modifier.testTag("now_playing_collapse_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.KeyboardArrowDown,
                        contentDescription = stringResource(R.string.cd_collapse_now_playing),
                        tint = overlayPrimaryText,
                        modifier = Modifier.size(28.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .width(40.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.45f))
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    if (!track.isYtMusicTrack) {
                        CadenceCastButton(
                            tint = overlayPrimaryText,
                            modifier = Modifier.testTag("now_playing_cast_button")
                        )
                    }
                    IconButton(
                        onClick = { showLyrics = !showLyrics },
                        modifier = Modifier.testTag("now_playing_lyrics_button")
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(if (showLyrics) overlayAccentPill else Color.Transparent),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Lyrics,
                                contentDescription = if (showLyrics) "Show album artwork" else "Show lyrics",
                                tint = overlayPrimaryText,
                                modifier = Modifier.size(23.dp)
                            )
                        }
                    }
                }
            }

            // Upper Showcase Area: unobstructed full-screen artwork OR floating live synced lyrics
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                if (showLyrics) {
                    SyncedLyricsPane(
                        lyricsState = lyricsState,
                        positionMs = displayPosMs,
                        onSeekTo = onSeekTo,
                        onRetry = onRetryLyrics,
                        activeColor = Color.White,
                        textColor = Color.White.copy(alpha = 0.86f),
                        mutedColor = Color.White.copy(alpha = 0.62f),
                        badgeContainerColor = Color.White.copy(alpha = 0.16f),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 14.dp),
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            Spacer(modifier = Modifier.height(if (isCompactHeight) 8.dp else 12.dp))

            // Track Title + Artist • Album + Heart Favourite button
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.headlineLarge,
                        color = overlayPrimaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${track.artist} • ${track.album}",
                        style = MaterialTheme.typography.titleMedium,
                        color = overlaySecondaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = { onToggleFavorite(track) },
                    modifier = Modifier.testTag("now_playing_favorite_button")
                ) {
                    Icon(
                        imageVector = if (track.isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                        contentDescription = stringResource(R.string.cd_favorite),
                        tint = if (track.isFavorite) {
                            Color(0xFFFF5C7A)
                        } else {
                            overlaySecondaryText
                        },
                        modifier = Modifier.size(26.dp)
                    )
                }
            }

            // Playback error message if needed
            if (!playbackState.playbackError.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = playbackState.playbackError,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.errorContainer,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Spacer(modifier = Modifier.height(trackToScrubberGap))

            // Progress Scrubber + Timing Row
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Slider(
                    value = displayFraction,
                    onValueChange = { value ->
                        isScrubbing = true
                        scrubFraction = value
                    },
                    onValueChangeFinished = {
                        val targetMs = (scrubFraction * playbackState.durationMs).toLong()
                        isScrubbing = false
                        onSeekTo(targetMs)
                    },
                    enabled = playbackState.durationMs > 0L,
                    colors = SliderDefaults.colors(
                        thumbColor = Color.White,
                        activeTrackColor = Color.White,
                        inactiveTrackColor = Color.White.copy(alpha = 0.28f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("now_playing_scrubber")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = formatDuration(displayPosMs),
                        style = CadenceMonoStyle,
                        color = overlaySecondaryText
                    )
                    Text(
                        text = track.audioSpecLabel,
                        style = CadenceMonoStyle,
                        color = overlaySecondaryText
                    )
                    Text(
                        text = formatDuration(playbackState.durationMs),
                        style = CadenceMonoStyle,
                        color = overlaySecondaryText
                    )
                }
            }

            Spacer(modifier = Modifier.height(scrubberToTransportGap))

            // Transport Controls: Shuffle, Previous, Play/Pause, Next, Repeat
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = if (isCompactHeight) 2.dp else 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onToggleShuffle,
                    modifier = Modifier.testTag("now_playing_shuffle_button")
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(
                                if (playbackState.shuffleEnabled) {
                                    overlayAccentPill
                                } else {
                                    Color.Transparent
                                }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Shuffle,
                            contentDescription = stringResource(R.string.cd_shuffle),
                            tint = if (playbackState.shuffleEnabled) {
                                overlayPrimaryText
                            } else {
                                overlaySecondaryText
                            },
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                IconButton(
                    onClick = onSkipPrevious,
                    modifier = Modifier.testTag("now_playing_previous_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.SkipPrevious,
                        contentDescription = stringResource(R.string.cd_skip_previous),
                        tint = overlayPrimaryText,
                        modifier = Modifier.size(34.dp)
                    )
                }

                Surface(
                    onClick = onTogglePlayPause,
                    shape = RoundedCornerShape(28.dp),
                    color = Color.White,
                    contentColor = Color(0xFF0F1116),
                    modifier = Modifier
                        .width(80.dp)
                        .height(64.dp)
                        .testTag("now_playing_play_pause_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (playbackState.isBuffering) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(26.dp),
                                strokeWidth = 2.6.dp,
                                color = Color(0xFF0F1116)
                            )
                        } else {
                            Icon(
                                imageVector = if (playbackState.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                contentDescription = stringResource(R.string.cd_play_pause),
                                modifier = Modifier.size(34.dp)
                            )
                        }
                    }
                }

                IconButton(
                    onClick = onSkipNext,
                    modifier = Modifier.testTag("now_playing_next_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.SkipNext,
                        contentDescription = stringResource(R.string.cd_skip_next),
                        tint = overlayPrimaryText,
                        modifier = Modifier.size(34.dp)
                    )
                }

                IconButton(
                    onClick = onCycleRepeat,
                    modifier = Modifier.testTag("now_playing_repeat_button")
                ) {
                    val repeatActive = playbackState.repeatMode != RepeatMode.OFF
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(
                                if (repeatActive) {
                                    overlayAccentPill
                                } else {
                                    Color.Transparent
                                }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (playbackState.repeatMode == RepeatMode.ONE) {
                                Icons.Outlined.RepeatOne
                            } else {
                                Icons.Outlined.Repeat
                            },
                            contentDescription = stringResource(R.string.cd_repeat),
                            tint = if (repeatActive) {
                                overlayPrimaryText
                            } else {
                                overlaySecondaryText
                            },
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(transportToUtilityGap))

            // Bottom Utility Pill Row: Output Device + Up Next Queue
            Surface(
                shape = CircleShape,
                color = overlaySubtleContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .height(48.dp)
                            .clip(CircleShape)
                            .clickable {
                                onRefreshOutputDevice()
                                showOutputSheet = true
                            }
                            .padding(horizontal = 14.dp)
                            .testTag("now_playing_output_button"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Speaker,
                            contentDescription = null,
                            tint = overlaySecondaryText,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = playbackState.outputDeviceName,
                            style = MaterialTheme.typography.labelSmall,
                            color = overlaySecondaryText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Row(
                        modifier = Modifier
                            .height(48.dp)
                            .clip(CircleShape)
                            .clickable { showQueueSheet = true }
                            .padding(horizontal = 14.dp)
                            .testTag("now_playing_queue_button"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.QueueMusic,
                            contentDescription = null,
                            tint = overlaySecondaryText,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = stringResource(R.string.now_playing_up_next),
                            style = MaterialTheme.typography.labelSmall,
                            color = overlaySecondaryText
                        )
                    }
                }
            }
        }
    }

    // Queue Modal Sheet
    if (showQueueSheet) {
        ModalBottomSheet(
            onDismissRequest = { showQueueSheet = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp)
            ) {
                Text(
                    text = stringResource(R.string.now_playing_queue_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(bottom = 12.dp)
                )

                LazyColumn(
                    contentPadding = PaddingValues(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.height(340.dp)
                ) {
                    itemsIndexed(playbackState.queue, key = { idx, item -> "${item.fileId}_$idx" }) { index, item ->
                        val isCurrent = index == playbackState.currentIndex
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (isCurrent) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainer
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onJumpToQueueIndex(index) }
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                if (isCurrent) {
                                    Icon(
                                        imageVector = Icons.Filled.Equalizer,
                                        contentDescription = stringResource(R.string.cd_now_playing_equalizer),
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = if (isCurrent) {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${item.artist} • ${formatDuration(item.durationMs)}",
                                        style = CadenceMonoStyle,
                                        color = if (isCurrent) {
                                            MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        }
                                    )
                                }
                                if (!isCurrent && playbackState.queue.size > 1) {
                                    IconButton(onClick = { onRemoveFromQueue(index) }) {
                                        Icon(
                                            imageVector = Icons.Outlined.Close,
                                            contentDescription = "Remove from queue",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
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

    // Output Device Info Sheet
    if (showOutputSheet) {
        ModalBottomSheet(
            onDismissRequest = { showOutputSheet = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = stringResource(R.string.now_playing_output_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Speaker,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        Column {
                            Text(
                                text = playbackState.outputDeviceName,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            Text(
                                text = "Playing ${track.audioSpecLabel} offline via Media3 ExoPlayer",
                                style = CadenceMonoStyle,
                                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f)
                            )
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun NowPlayingBackdropLayers(
    artworkUrl: String?,
    albumLabel: String,
    artistLabel: String,
    upperArtHeight: androidx.compose.ui.unit.Dp,
    imageLoader: ImageLoader
) {
    Box(modifier = Modifier.fillMaxSize()) {
        // Layer 1: Full-screen blurred atmospheric artwork wash (96px decode slashes GPU blur work)
        AnimatedContent(
            targetState = artworkUrl to albumLabel,
            transitionSpec = { fadeIn(tween(380)) togetherWith fadeOut(tween(380)) },
            label = "now_playing_blurred_backdrop",
            modifier = Modifier.fillMaxSize()
        ) { (artUrl, album) ->
            CadenceArtwork(
                artworkUrl = artUrl,
                contentDescription = "",
                imageLoader = imageLoader,
                modifier = Modifier
                    .fillMaxSize()
                    .blur(radius = 48.dp, edgeTreatment = BlurredEdgeTreatment.Unbounded),
                shape = RectangleShape,
                fallbackLabel = album,
                decodeSizePx = 96
            )
        }

        // Rich dark tint over the blurred lower backdrop so controls & lyrics stay crisp
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color(0xFF0A0B0F).copy(alpha = 0.28f),
                        0.45f to Color(0xFF0A0B0F).copy(alpha = 0.56f),
                        0.72f to Color(0xFF0A0B0F).copy(alpha = 0.78f),
                        1.0f to Color(0xFF0A0B0F).copy(alpha = 0.90f)
                    )
                )
        )

        // Layer 2: Crisp, unstretched album artwork capped at 1080px to avoid giant texture uploads
        AnimatedContent(
            targetState = artworkUrl to albumLabel,
            transitionSpec = { fadeIn(tween(380)) togetherWith fadeOut(tween(380)) },
            label = "now_playing_upper_artwork",
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 68.dp)
                .fillMaxWidth()
                .height(upperArtHeight)
                .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                .drawWithContent {
                    drawContent()
                    drawRect(
                        brush = Brush.verticalGradient(
                            0.0f to Color.Transparent,
                            0.07f to Color.Black,
                            0.74f to Color.Black,
                            0.90f to Color.Black.copy(alpha = 0.42f),
                            1.0f to Color.Transparent
                        ),
                        blendMode = BlendMode.DstIn
                    )
                }
        ) { (artUrl, album) ->
            CadenceArtwork(
                artworkUrl = artUrl,
                contentDescription = "$artistLabel — $album album cover artwork",
                imageLoader = imageLoader,
                modifier = Modifier.fillMaxSize(),
                shape = RectangleShape,
                fallbackLabel = album,
                decodeSizePx = 1080
            )
        }

        // Top subtle vignette so status bar & top action controls stay readable over bright covers
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(140.dp)
                .background(
                    Brush.verticalGradient(
                        0.0f to Color.Black.copy(alpha = 0.54f),
                        0.55f to Color.Black.copy(alpha = 0.18f),
                        1.0f to Color.Transparent
                    )
                )
        )
    }
}


package com.example.ui.screens

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil.ImageLoader
import com.example.data.repository.AlbumSummary
import com.example.ui.components.CadenceArtwork
import com.example.ui.components.formatDuration
import com.example.ui.theme.InstrumentSansFamily
import com.example.ui.theme.SplineSansMonoFamily
import kotlin.math.abs
import kotlin.math.sign

/**
 * Classic Apple iPod Cover Flow stage:
 * 3D perspective album carousel with glossy floor reflections and an interactive
 * flip-around tracklist card when selecting the centered album.
 */
@Composable
fun IpodCoverFlowContent(
    albums: List<AlbumSummary>,
    selectedAlbumIndex: Int,
    isFlippedToTracks: Boolean,
    selectedTrackIndex: Int,
    currentPlayingTrackId: String?,
    isDarkMode: Boolean,
    imageLoader: ImageLoader,
    onStepAlbum: (Int) -> Unit,
    onSelectAlbumIndex: (Int) -> Unit,
    onToggleFlip: () -> Unit,
    onPlayAlbumTrack: (AlbumSummary, Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val stageBgBrush = if (isDarkMode) {
        Brush.verticalGradient(
            0f to Color(0xFF090C11),
            0.66f to Color(0xFF10141C),
            1f to Color(0xFF181E29)
        )
    } else {
        Brush.verticalGradient(
            0f to Color(0xFFFDFEFF),
            0.68f to Color(0xFFF4F7FB),
            1f to Color(0xFFE7EDF5)
        )
    }
    val emptyTextColor = if (isDarkMode) Color(0xFFB3BCC9) else Color(0xFF5A6370)
    val titleColor = if (isDarkMode) Color.White else Color(0xFF141920)
    val subtitleColor = if (isDarkMode) Color(0xFFB3BCC9) else Color(0xFF5A6473)

    if (albums.isEmpty()) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(stageBgBrush)
                .padding(16.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "No albums indexed yet.\nOpen Settings to scan local music.",
                fontFamily = InstrumentSansFamily,
                fontSize = 13.sp,
                color = emptyTextColor,
                textAlign = TextAlign.Center
            )
        }
        return
    }

    val safeAlbumIndex = selectedAlbumIndex.coerceIn(0, albums.lastIndex)
    val activeAlbum = albums[safeAlbumIndex]
    val latestOnStepAlbum by rememberUpdatedState(onStepAlbum)
    val latestIsFlipped by rememberUpdatedState(isFlippedToTracks)

    val animatedIndex by animateFloatAsState(
        targetValue = safeAlbumIndex.toFloat(),
        animationSpec = spring(
            dampingRatio = 0.82f,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "cover_flow_index"
    )

    val flipDegrees by animateFloatAsState(
        targetValue = if (isFlippedToTracks) 180f else 0f,
        animationSpec = spring(
            dampingRatio = 0.85f,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "cover_flow_flip"
    )

    val density = LocalDensity.current.density
    var dragAccum by remember { mutableFloatStateOf(0f) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(stageBgBrush)
            .pointerInput(Unit) {
                val swipeStepPx = 56.dp.toPx()
                detectHorizontalDragGestures(
                    onDragStart = { dragAccum = 0f },
                    onDragEnd = { dragAccum = 0f },
                    onDragCancel = { dragAccum = 0f },
                    onHorizontalDrag = { _, dragAmount ->
                        if (latestIsFlipped) return@detectHorizontalDragGestures
                        dragAccum += dragAmount
                        while (dragAccum <= -swipeStepPx) {
                            dragAccum += swipeStepPx
                            latestOnStepAlbum(1)
                        }
                        while (dragAccum >= swipeStepPx) {
                            dragAccum -= swipeStepPx
                            latestOnStepAlbum(-1)
                        }
                    }
                )
            }
            .testTag("ipod_cover_flow_stage"),
        contentAlignment = Alignment.Center
    ) {
        if (flipDegrees > 90f) {
            // Expanded flipped album tracklist card filling almost the full Cover Flow LCD stage
            IpodCoverFlowTrackCard(
                album = activeAlbum,
                selectedTrackIndex = selectedTrackIndex,
                currentPlayingTrackId = currentPlayingTrackId,
                isDarkMode = isDarkMode,
                imageLoader = imageLoader,
                onFlipBack = onToggleFlip,
                onPlayTrack = { idx -> onPlayAlbumTrack(activeAlbum, idx) },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 6.dp, vertical = 6.dp)
                    .graphicsLayer {
                        cameraDistance = 16f * density
                        rotationY = flipDegrees - 180f
                    }
            )
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                // 3D Cover Carousel
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    val coverSizeDp = minOf(maxHeight * 0.62f, maxWidth * 0.54f, 184.dp).coerceAtLeast(92.dp)
                    val reflectionHeightDp = (coverSizeDp * 0.34f).coerceAtLeast(24.dp)
                    val coverSizePx = with(LocalDensity.current) { coverSizeDp.toPx() }

                    // Draw covers from farthest to nearest so the center cover layers cleanly on top
                    val minVisible = (safeAlbumIndex - 4).coerceAtLeast(0)
                    val maxVisible = (safeAlbumIndex + 4).coerceAtMost(albums.lastIndex)
                    val visibleIndices = (minVisible..maxVisible)
                        .sortedByDescending { abs(it - animatedIndex) }

                    visibleIndices.forEach { index ->
                    val album = albums[index]
                    val rel = index - animatedIndex
                    val absRel = abs(rel)
                    val isCenter = index == safeAlbumIndex

                    val rotY = when {
                        absRel < 0.02f -> 0f
                        absRel < 1f -> -sign(rel) * (absRel * 62f)
                        else -> -sign(rel) * 62f
                    }
                    val scale = (1f - (absRel.coerceAtMost(1f) * 0.18f) - ((absRel - 1f).coerceAtLeast(0f) * 0.04f))
                        .coerceAtLeast(0.68f)

                    val tx = if (absRel <= 1f) {
                        rel * coverSizePx * 0.68f
                    } else {
                        sign(rel) * (coverSizePx * 0.68f + (absRel - 1f) * coverSizePx * 0.27f)
                    }

                    val itemAlpha = (1f - (absRel - 2.4f).coerceAtLeast(0f) * 0.45f).coerceIn(0f, 1f)
                    val dimAlpha = (absRel.coerceAtMost(1f) * 0.24f + (absRel - 1f).coerceAtLeast(0f) * 0.08f)
                        .coerceIn(0f, 0.55f)

                    val centerExtraRotation = if (isCenter) flipDegrees else 0f

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .zIndex(10f - absRel)
                            .graphicsLayer {
                                cameraDistance = 14f * density
                                translationX = tx
                                scaleX = scale
                                scaleY = scale
                                rotationY = rotY + centerExtraRotation
                                alpha = itemAlpha
                            }
                            .clickable {
                                if (isCenter) {
                                    onToggleFlip()
                                } else {
                                    onSelectAlbumIndex(index)
                                }
                            }
                            .testTag("cover_flow_album_$index")
                    ) {
                        // Album Artwork Card
                        Box(
                            modifier = Modifier
                                .size(coverSizeDp)
                                .clip(RoundedCornerShape(4.dp))
                                .border(
                                    width = if (isCenter) 1.dp else 0.5.dp,
                                    color = if (isDarkMode) {
                                        Color.White.copy(alpha = if (isCenter) 0.35f else 0.16f)
                                    } else {
                                        Color(0xFF9AA5B6).copy(alpha = if (isCenter) 0.85f else 0.45f)
                                    },
                                    shape = RoundedCornerShape(4.dp)
                                )
                        ) {
                            CadenceArtwork(
                                artworkUrl = album.artworkUrl,
                                contentDescription = "${album.name} by ${album.artist}",
                                imageLoader = imageLoader,
                                modifier = Modifier.fillMaxSize(),
                                shape = RoundedCornerShape(4.dp),
                                fallbackLabel = album.name
                            )
                            if (dimAlpha > 0.01f) {
                                val appliedDim = if (isDarkMode) dimAlpha else dimAlpha * 0.45f
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(Color.Black.copy(alpha = appliedDim))
                                )
                            }
                        }

                        Spacer(Modifier.height(1.dp))

                        // Classic Apple glossy floor reflection
                        Box(
                            modifier = Modifier
                                .size(width = coverSizeDp, height = reflectionHeightDp)
                                .clip(RoundedCornerShape(4.dp))
                        ) {
                            CadenceArtwork(
                                artworkUrl = album.artworkUrl,
                                contentDescription = "",
                                imageLoader = imageLoader,
                                modifier = Modifier
                                    .size(coverSizeDp)
                                    .graphicsLayer {
                                        scaleY = -1f
                                        alpha = if (isDarkMode) 0.38f else 0.30f
                                    },
                                shape = RoundedCornerShape(4.dp),
                                fallbackLabel = album.name
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        if (isDarkMode) {
                                            Brush.verticalGradient(
                                                0f to Color(0x440D1118),
                                                0.55f to Color(0xCC121721),
                                                1f to Color(0xFF171D28)
                                            )
                                        } else {
                                            Brush.verticalGradient(
                                                0f to Color(0x44F4F7FB),
                                                0.55f to Color(0xCCECF1F8),
                                                1f to Color(0xFFE7EDF5)
                                            )
                                        }
                                    )
                            )
                        }
                    }
                }
            }
                // Bottom Album Caption
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = activeAlbum.name,
                        fontFamily = InstrumentSansFamily,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = titleColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = "${activeAlbum.artist} • ${safeAlbumIndex + 1} of ${albums.size}",
                        fontFamily = InstrumentSansFamily,
                        fontSize = 11.sp,
                        color = subtitleColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

@Composable
private fun IpodCoverFlowTrackCard(
    album: AlbumSummary,
    selectedTrackIndex: Int,
    currentPlayingTrackId: String?,
    isDarkMode: Boolean,
    imageLoader: ImageLoader,
    onFlipBack: () -> Unit,
    onPlayTrack: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val safeTrackIdx = if (album.tracks.isEmpty()) 0 else selectedTrackIndex.coerceIn(0, album.tracks.lastIndex)
    val listState = rememberLazyListState()

    LaunchedEffect(safeTrackIdx, album.tracks.size) {
        if (safeTrackIdx in album.tracks.indices) {
            val layoutInfo = listState.layoutInfo
            val visible = layoutInfo.visibleItemsInfo
            val currentItem = visible.firstOrNull { it.index == safeTrackIdx }
            val viewportEnd = layoutInfo.viewportEndOffset
            if (currentItem == null || currentItem.offset < 0 || currentItem.offset + currentItem.size > viewportEnd) {
                listState.scrollToItem(safeTrackIdx, 0)
            }
        }
    }

    val highlightGradient = Brush.verticalGradient(
        listOf(Color(0xFF53A3F5), Color(0xFF1F6FD6))
    )
    val cardBg = if (isDarkMode) Color(0xF5151A22) else Color(0xF5F6F9FC)
    val cardBorder = if (isDarkMode) Color(0xFF343D4D) else Color(0xFF9EA8B8)
    val headerBrush = if (isDarkMode) {
        Brush.verticalGradient(listOf(Color(0xFF232A36), Color(0xFF191F29)))
    } else {
        Brush.verticalGradient(listOf(Color(0xFFEDF2F8), Color(0xFFD2DAE5)))
    }
    val dividerColor = if (isDarkMode) Color(0xFF2D3645) else Color(0xFFB5BFCB)
    val primaryText = if (isDarkMode) Color(0xFFF0F4FA) else Color(0xFF141920)
    val secondaryText = if (isDarkMode) Color(0xFF9BA6B8) else Color(0xFF535E6E)

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(cardBg)
            .border(1.dp, cardBorder, RoundedCornerShape(10.dp))
            .testTag("cover_flow_track_card")
    ) {
        // Card Header (tap to flip back to album art)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .background(headerBrush)
                .clickable(onClick = onFlipBack)
                .padding(horizontal = 10.dp, vertical = 6.dp)
                .testTag("cover_flow_track_card_header"),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CadenceArtwork(
                artworkUrl = album.artworkUrl,
                contentDescription = album.name,
                imageLoader = imageLoader,
                modifier = Modifier
                    .size(34.dp)
                    .border(0.5.dp, cardBorder, RoundedCornerShape(4.dp)),
                shape = RoundedCornerShape(4.dp),
                fallbackLabel = album.name
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = album.name,
                    fontFamily = InstrumentSansFamily,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = primaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = album.artist,
                    fontFamily = InstrumentSansFamily,
                    fontSize = 11.sp,
                    color = secondaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = "${album.trackCount} tracks",
                fontFamily = SplineSansMonoFamily,
                fontSize = 10.sp,
                color = secondaryText
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(dividerColor)
        )

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize()
        ) {
            itemsIndexed(album.tracks, key = { _, track -> track.fileId }) { idx, track ->
                val isSelected = idx == safeTrackIdx
                val isPlaying = track.fileId == currentPlayingTrackId
                val currentDisc = track.discNumber?.takeIf { it > 0 } ?: 1
                val prevDisc = if (idx > 0) {
                    album.tracks[idx - 1].discNumber?.takeIf { it > 0 } ?: 1
                } else null
                val showDiscBanner = album.showsDiscHeaders && (idx == 0 || currentDisc != prevDisc)

                Column(modifier = Modifier.fillMaxWidth()) {
                    if (showDiscBanner) {
                        Text(
                            text = "Disc $currentDisc",
                            fontFamily = InstrumentSansFamily,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = secondaryText,
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(dividerColor.copy(alpha = 0.35f))
                                .padding(horizontal = 10.dp, vertical = 3.dp)
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .let { base -> if (isSelected) base.background(highlightGradient) else base }
                            .clickable { onPlayTrack(idx) }
                            .padding(horizontal = 10.dp, vertical = 7.dp)
                            .testTag("cover_flow_track_${track.fileId}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (isPlaying) {
                            Icon(
                                imageVector = Icons.Filled.Equalizer,
                                contentDescription = null,
                                tint = if (isSelected) Color.White else Color(0xFF4FA2F8),
                                modifier = Modifier.size(14.dp)
                            )
                        } else {
                            Text(
                                text = "${track.trackNumber ?: (idx + 1)}",
                                fontFamily = SplineSansMonoFamily,
                                fontSize = 11.sp,
                                color = if (isSelected) Color.White.copy(alpha = 0.85f) else secondaryText
                            )
                        }

                        Text(
                            text = track.title,
                            fontFamily = InstrumentSansFamily,
                            fontSize = 13.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelected) Color.White else primaryText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )

                        Text(
                            text = formatDuration(track.durationMs),
                            fontFamily = SplineSansMonoFamily,
                            fontSize = 11.sp,
                            color = if (isSelected) Color.White.copy(alpha = 0.9f) else secondaryText
                        )
                    }
                }
            }
        }
    }
}

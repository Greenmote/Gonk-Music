package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.lyrics.LrcParser
import com.example.lyrics.LyricsUiState
import kotlin.math.abs

/**
 * Reusable synced & plain lyrics viewer adapted across Android, WMP, Zune, and iPod Now Playing screens.
 * Features spring-driven scale/lift/opacity transitions, viewport-centered smooth auto-scrolling,
 * soft top/bottom edge fade, animated instrumental interludes, and tap-to-seek for time-synced lines.
 */
@Composable
fun SyncedLyricsPane(
    lyricsState: LyricsUiState,
    positionMs: Long,
    onSeekTo: (Long) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    activeColor: Color = MaterialTheme.colorScheme.primary,
    textColor: Color = MaterialTheme.colorScheme.onSurface,
    mutedColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    badgeContainerColor: Color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
    fontFamily: FontFamily? = null,
    activeFontSize: TextUnit = 22.sp,
    inactiveFontSize: TextUnit = 18.sp,
    centered: Boolean = false,
    showSourceBadge: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 14.dp)
) {
    val lyrics = lyricsState.lyrics
    val listState = rememberLazyListState()
    var lastManualTouchMs by remember { mutableLongStateOf(0L) }
    val density = LocalDensity.current

    LaunchedEffect(listState.isScrollInProgress) {
        if (listState.isScrollInProgress) {
            lastManualTouchMs = System.currentTimeMillis()
        }
    }

    val activeIndex = remember(lyrics, positionMs) {
        lyrics?.activeLineIndex(positionMs) ?: -1
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .testTag("lyrics_pane")
    ) {
        val viewportHeightPx = with(density) { maxHeight.toPx() }
        val headerItemCount = if (showSourceBadge) 1 else 0

        // Smoothly glide the active lyric line into the upper-middle focus zone (~30% from top)
        LaunchedEffect(activeIndex, lyrics?.trackFileId, viewportHeightPx) {
            if (lyrics != null && lyrics.isSynced && activeIndex >= 0) {
                val now = System.currentTimeMillis()
                if (now - lastManualTouchMs > 3_500L) {
                    val targetListIndex = (activeIndex + headerItemCount).coerceAtLeast(0)
                    val desiredTopOffsetPx = -(viewportHeightPx * 0.28f).toInt()
                    runCatching {
                        listState.animateScrollToItem(
                            index = targetListIndex,
                            scrollOffset = desiredTopOffsetPx
                        )
                    }
                }
            }
        }

        when {
            lyricsState.isLoading -> {
                Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator(
                        color = activeColor,
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.size(30.dp)
                    )
                    Text(
                        text = "Loading lyrics…",
                        style = MaterialTheme.typography.bodyMedium,
                        fontFamily = fontFamily,
                        color = mutedColor
                    )
                }
            }

            lyrics == null || lyrics.lines.isEmpty() -> {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(horizontal = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lyrics,
                        contentDescription = null,
                        tint = mutedColor.copy(alpha = 0.7f),
                        modifier = Modifier.size(34.dp)
                    )
                    Text(
                        text = lyricsState.errorMessage ?: "No lyrics found for this track",
                        style = MaterialTheme.typography.bodyMedium,
                        fontFamily = fontFamily,
                        color = mutedColor,
                        textAlign = TextAlign.Center
                    )
                    OutlinedButton(
                        onClick = onRetry,
                        modifier = Modifier.testTag("lyrics_retry_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.size(6.dp))
                        Text("Try again", fontFamily = fontFamily)
                    }
                }
            }

            else -> {
                val inactiveScaleRatio = remember(activeFontSize, inactiveFontSize) {
                    if (activeFontSize.value > 0f && inactiveFontSize.value > 0f) {
                        (inactiveFontSize.value / activeFontSize.value).coerceIn(0.76f, 0.94f)
                    } else {
                        0.86f
                    }
                }
                val distantScaleRatio = (inactiveScaleRatio - 0.04f).coerceAtLeast(0.74f)
                val edgeFadeModifier = Modifier
                    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                    .drawWithContent {
                        drawContent()
                        drawRect(
                            brush = Brush.verticalGradient(
                                0.0f to Color.Transparent,
                                0.09f to Color.Black,
                                0.87f to Color.Black,
                                1.0f to Color.Transparent
                            ),
                            blendMode = BlendMode.DstIn
                        )
                    }

                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .then(edgeFadeModifier),
                    contentPadding = contentPadding,
                    verticalArrangement = Arrangement.spacedBy(if (lyrics.isSynced) 14.dp else 8.dp)
                ) {
                    if (showSourceBadge) {
                        item(key = "lyrics_source_header") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 6.dp),
                                horizontalArrangement = if (centered) Arrangement.Center else Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    color = badgeContainerColor,
                                    shape = RoundedCornerShape(999.dp)
                                ) {
                                    val syncSuffix = if (lyrics.isSynced) " • Synced" else " • Plain"
                                    Text(
                                        text = "${lyrics.source.badgeLabel}$syncSuffix",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontFamily = fontFamily,
                                        color = mutedColor,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                                if (!centered && lyrics.isSynced) {
                                    Text(
                                        text = "Tap a line to seek",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontFamily = fontFamily,
                                        color = mutedColor.copy(alpha = 0.75f)
                                    )
                                }
                            }
                        }
                    }

                    itemsIndexed(
                        items = lyrics.lines,
                        key = { idx, line -> "${lyrics.trackFileId}_${idx}_${line.timestampMs ?: -1L}" }
                    ) { index, line ->
                        val cleanedText = remember(line.text) {
                            val sanitized = LrcParser.sanitizeLyricLineText(line.text)
                            if (line.text == "♪") "♪" else sanitized
                        }
                        val isActive = lyrics.isSynced && index == activeIndex
                        val isPast = lyrics.isSynced && activeIndex >= 0 && index < activeIndex
                        val distance = if (lyrics.isSynced && activeIndex >= 0) abs(index - activeIndex) else 0

                        val animatedScale by animateFloatAsState(
                            targetValue = when {
                                !lyrics.isSynced -> 1f
                                isActive -> 1.0f
                                distance == 1 -> inactiveScaleRatio
                                else -> distantScaleRatio
                            },
                            animationSpec = spring(
                                dampingRatio = 0.80f,
                                stiffness = Spring.StiffnessLow
                            ),
                            label = "lyricLineScale"
                        )

                        val animatedAlpha by animateFloatAsState(
                            targetValue = when {
                                !lyrics.isSynced -> 1f
                                isActive -> 1f
                                distance == 1 && !isPast -> 0.72f
                                distance == 1 && isPast -> 0.48f
                                isPast -> 0.34f
                                distance == 2 -> 0.56f
                                else -> 0.42f
                            },
                            animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing),
                            label = "lyricLineAlpha"
                        )

                        val animatedLiftPx by animateFloatAsState(
                            targetValue = when {
                                !lyrics.isSynced -> 0f
                                isActive -> 0f
                                isPast -> -4f
                                else -> 5f
                            },
                            animationSpec = spring(
                                dampingRatio = 0.82f,
                                stiffness = Spring.StiffnessLow
                            ),
                            label = "lyricLineLift"
                        )

                        val lineColor by animateColorAsState(
                            targetValue = when {
                                isActive -> activeColor
                                !lyrics.isSynced -> textColor
                                isPast -> mutedColor
                                else -> textColor
                            },
                            animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
                            label = "lyricLineColor"
                        )

                        val ts = line.timestampMs
                        val lineModifier = (if (ts != null) {
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    lastManualTouchMs = 0L
                                    onSeekTo(ts)
                                }
                                .padding(horizontal = 6.dp, vertical = 6.dp)
                        } else {
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        }).graphicsLayer {
                            scaleX = animatedScale
                            scaleY = animatedScale
                            alpha = animatedAlpha
                            translationY = animatedLiftPx
                            transformOrigin = TransformOrigin(if (centered) 0.5f else 0f, 0.5f)
                        }

                        if (cleanedText.isBlank()) {
                            Spacer(Modifier.height(10.dp))
                        } else if (cleanedText == "♪" && lyrics.isSynced) {
                            InstrumentalBreakDots(
                                isActive = isActive,
                                activeColor = activeColor,
                                mutedColor = mutedColor,
                                centered = centered,
                                modifier = lineModifier
                            )
                        } else {
                            Text(
                                text = cleanedText,
                                fontFamily = fontFamily,
                                fontSize = if (lyrics.isSynced) activeFontSize else inactiveFontSize,
                                lineHeight = if (lyrics.isSynced) activeFontSize * 1.32f else inactiveFontSize * 1.36f,
                                fontWeight = if (isActive) FontWeight.Bold else FontWeight.SemiBold,
                                color = lineColor,
                                textAlign = if (centered) TextAlign.Center else TextAlign.Start,
                                modifier = lineModifier
                            )
                        }
                    }

                    item(key = "lyrics_bottom_spacer") {
                        Spacer(Modifier.height((maxHeight * 0.42f).coerceAtLeast(80.dp)))
                    }
                }
            }
        }
    }
}

@Composable
private fun InstrumentalBreakDots(
    isActive: Boolean,
    activeColor: Color,
    mutedColor: Color,
    centered: Boolean,
    modifier: Modifier = Modifier
) {
    if (!isActive) {
        Row(
            modifier = modifier.padding(vertical = 4.dp),
            horizontalArrangement = if (centered) Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally) else Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            repeat(3) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .graphicsLayer {
                            scaleX = 0.85f
                            scaleY = 0.85f
                            alpha = 0.35f
                        }
                        .clip(CircleShape)
                        .background(mutedColor)
                )
            }
        }
        return
    }

    val transition = rememberInfiniteTransition(label = "instrumental_dots")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 3f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "instrumental_phase"
    )

    Row(
        modifier = modifier.padding(vertical = 4.dp),
        horizontalArrangement = if (centered) Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally) else Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        repeat(3) { dotIndex ->
            val dist = abs(phase - dotIndex)
            val dotIntensity = (1f - (dist / 1.1f).coerceIn(0f, 1f))
            val dotScale = 0.85f + dotIntensity * 0.4f
            val dotAlpha = 0.45f + dotIntensity * 0.55f
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .graphicsLayer {
                        scaleX = dotScale
                        scaleY = dotScale
                        alpha = dotAlpha
                    }
                    .clip(CircleShape)
                    .background(activeColor)
            )
        }
    }
}

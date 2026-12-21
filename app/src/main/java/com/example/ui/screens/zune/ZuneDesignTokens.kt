package com.example.ui.screens.zune

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.ImageLoader
import com.example.R
import com.example.playback.PlaybackUiState
import com.example.ui.components.CadenceArtwork
import com.example.ui.theme.OpenSansFamily

internal object ZuneColors {
    val Background = Color(0xFF000000)
    val Surface = Color(0xFF101010)
    val SurfaceElevated = Color(0xFF191919)
    val Hairline = Color(0xFF282828)
    val TextPrimary = Color(0xFFFFFFFF)
    val TextSecondary = Color(0xFFA6A6A6)
    val TextMuted = Color(0xFF666666)
    val PivotInactive = Color(0xFF565656)
    val ZunePink = Color(0xFFEC008C)
    val ZuneOrange = Color(0xFFF15A22)
}

internal fun zuneSignatureBrush(accent: Color): Brush = Brush.linearGradient(
    colors = listOf(accent, ZuneColors.ZuneOrange)
)

/**
 * Minimalist Zune HD bottom transport bar pinned above system navigation insets.
 * Uses sharp 0.dp album art, a 2.dp accent progress hairline, and thin circular transport buttons.
 */
@Composable
internal fun ZuneMiniNowPlayingBar(
    playbackState: PlaybackUiState,
    accentColor: Color,
    imageLoader: ImageLoader,
    onOpenNowPlaying: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    modifier: Modifier = Modifier
) {
    val track = playbackState.currentTrack ?: return
    val remainingMs = (playbackState.durationMs - playbackState.positionMs).coerceAtLeast(0L)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(Color(0xFF0C0C0C))
            .navigationBarsPadding()
            .testTag("zune_mini_player")
    ) {
        // 2.dp razor-sharp Zune progress hairline
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(2.dp)
                .background(ZuneColors.Hairline)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(playbackState.progressFraction.coerceIn(0f, 1f))
                    .fillMaxHeight()
                    .background(accentColor)
            )
        }

        // Elapsed & time remaining numbers tucked cleanly right below the progress bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 1.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = com.example.ui.components.formatDuration(playbackState.positionMs),
                fontFamily = com.example.ui.theme.SplineSansMonoFamily,
                fontSize = 9.sp,
                lineHeight = 11.sp,
                color = ZuneColors.TextMuted
            )
            Text(
                text = if (playbackState.durationMs > 0L) "-${com.example.ui.components.formatDuration(remainingMs)}" else "--:--",
                fontFamily = com.example.ui.theme.SplineSansMonoFamily,
                fontSize = 9.sp,
                lineHeight = 11.sp,
                color = ZuneColors.TextMuted
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onOpenNowPlaying)
                .padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            CadenceArtwork(
                artworkUrl = track.artworkUrl,
                contentDescription = track.title,
                imageLoader = imageLoader,
                modifier = Modifier.size(38.dp),
                shape = RectangleShape,
                fallbackLabel = track.album
            )

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    fontFamily = OpenSansFamily,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Normal,
                    color = ZuneColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = track.artist.lowercase(),
                    fontFamily = OpenSansFamily,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = accentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            IconButton(
                onClick = onTogglePlayPause,
                modifier = Modifier.testTag("zune_mini_play_pause")
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .border(1.5.dp, Color.White, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (playbackState.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = stringResource(R.string.cd_play_pause),
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            IconButton(
                onClick = onSkipNext,
                modifier = Modifier.testTag("zune_mini_next")
            ) {
                Icon(
                    imageVector = Icons.Filled.SkipNext,
                    contentDescription = stringResource(R.string.cd_skip_next),
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
internal fun ZuneSectionEyebrow(
    text: String,
    color: Color = ZuneColors.TextSecondary,
    modifier: Modifier = Modifier
) {
    Text(
        text = text.uppercase(),
        fontFamily = OpenSansFamily,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.8.sp,
        color = color,
        modifier = modifier
    )
}

@Composable
internal fun ZuneActionChip(
    label: String,
    accentColor: Color,
    isFilled: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .height(48.dp)
            .let { base ->
                if (isFilled) {
                    base.background(accentColor, RoundedCornerShape(0.dp))
                } else {
                    base.border(1.5.dp, Color.White.copy(alpha = 0.75f), RoundedCornerShape(0.dp))
                }
            }
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label.lowercase(),
            fontFamily = OpenSansFamily,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color.White
        )
    }
}

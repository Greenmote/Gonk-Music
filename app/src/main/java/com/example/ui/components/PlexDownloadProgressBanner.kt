package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Downloading
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.plex.PlexUiState
import com.example.ui.theme.CadenceMonoStyle
import com.example.ui.theme.InstrumentSansFamily
import com.example.ui.theme.OpenSansFamily
import com.example.ui.theme.SplineSansMonoFamily

/**
 * Material 3 live download progress banner shown in the Android UI whenever Plex offline downloads
 * are active.
 */
@Composable
fun PlexDownloadProgressBanner(
    plexState: PlexUiState,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = plexState.isDownloading,
        enter = expandVertically() + fadeIn(),
        exit = shrinkVertically() + fadeOut(),
        modifier = modifier
    ) {
        val overallProgress = plexState.downloadOverallProgress
        val label = plexState.downloadStatusLabel ?: "Downloading from Plex…"
        val pctLabel = overallProgress?.let { "${(it * 100f).toInt()}%" }
            ?: if (plexState.downloadTotalCount > 1) {
                "${plexState.downloadCompletedCount}/${plexState.downloadTotalCount}"
            } else {
                "…"
            }

        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.secondaryContainer,
            tonalElevation = 3.dp,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("plex_download_progress_banner")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Downloading,
                        contentDescription = "Downloading from Plex",
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = pctLabel,
                        style = CadenceMonoStyle,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                if (overallProgress != null) {
                    LinearProgressIndicator(
                        progress = { overallProgress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(99.dp)),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.16f)
                    )
                } else {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(99.dp)),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.16f)
                    )
                }
            }
        }
    }
}

/**
 * Windows 7 Aero-styled live download progress bar for WMP 12 UI.
 */
@Composable
fun WmpPlexDownloadProgressStrip(
    plexState: PlexUiState,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = plexState.isDownloading,
        enter = expandVertically() + fadeIn(),
        exit = shrinkVertically() + fadeOut(),
        modifier = modifier
    ) {
        val overallProgress = plexState.downloadOverallProgress
        val label = plexState.downloadStatusLabel ?: "Downloading from Plex…"
        val pctLabel = overallProgress?.let { "${(it * 100f).toInt()}%" }
            ?: if (plexState.downloadTotalCount > 1) {
                "${plexState.downloadCompletedCount}/${plexState.downloadTotalCount}"
            } else {
                "…"
            }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        0f to Color(0xF0EAF4FE),
                        1f to Color(0xF2D3E6FA)
                    )
                )
                .border(1.dp, Color(0x9979A8D6))
                .padding(horizontal = 12.dp, vertical = 7.dp)
                .testTag("wmp_plex_download_progress"),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Downloading,
                    contentDescription = "Downloading from Plex",
                    tint = Color(0xFF005AA8),
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = label,
                    fontFamily = OpenSansFamily,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFF1A2B3C),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = pctLabel,
                    fontFamily = SplineSansMonoFamily,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF005AA8)
                )
            }
            if (overallProgress != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(Color(0xFFDCE6F0))
                        .border(0.75.dp, Color(0xFF9EB5CC), RoundedCornerShape(3.dp))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(overallProgress.coerceIn(0.02f, 1f))
                            .fillMaxHeight()
                            .background(
                                Brush.verticalGradient(
                                    0f to Color(0xFF6FE07E),
                                    0.45f to Color(0xFF28B844),
                                    1f to Color(0xFF198A2E)
                                )
                            )
                    )
                }
            } else {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(3.dp)),
                    color = Color(0xFF28B844),
                    trackColor = Color(0xFFDCE6F0)
                )
            }
        }
    }
}

/**
 * Zune HD Metro OLED live download progress strip.
 */
@Composable
fun ZunePlexDownloadProgressStrip(
    plexState: PlexUiState,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = plexState.isDownloading,
        enter = expandVertically() + fadeIn(),
        exit = shrinkVertically() + fadeOut(),
        modifier = modifier
    ) {
        val overallProgress = plexState.downloadOverallProgress
        val label = (plexState.downloadStatusLabel ?: "downloading from plex…").lowercase()
        val pctLabel = overallProgress?.let { "${(it * 100f).toInt()}%" }
            ?: if (plexState.downloadTotalCount > 1) {
                "${plexState.downloadCompletedCount}/${plexState.downloadTotalCount}"
            } else {
                "…"
            }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF121212))
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .testTag("zune_plex_download_progress"),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Downloading,
                    contentDescription = "Downloading from Plex",
                    tint = accentColor,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = label,
                    fontFamily = OpenSansFamily,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Normal,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = pctLabel,
                    fontFamily = SplineSansMonoFamily,
                    fontSize = 11.sp,
                    color = accentColor
                )
            }
            if (overallProgress != null) {
                LinearProgressIndicator(
                    progress = { overallProgress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp),
                    color = accentColor,
                    trackColor = Color(0xFF2D2D2D)
                )
            } else {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp),
                    color = accentColor,
                    trackColor = Color(0xFF2D2D2D)
                )
            }
        }
    }
}

/**
 * Classic iPod LCD-styled compact download progress strip displayed inside the LCD viewport.
 */
@Composable
fun IpodPlexDownloadProgressStrip(
    plexState: PlexUiState,
    isDarkMode: Boolean,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = plexState.isDownloading,
        enter = expandVertically() + fadeIn(),
        exit = shrinkVertically() + fadeOut(),
        modifier = modifier
    ) {
        val overallProgress = plexState.downloadOverallProgress
        val label = plexState.downloadStatusLabel ?: "Downloading from Plex…"
        val pctLabel = overallProgress?.let { "${(it * 100f).toInt()}%" }
            ?: if (plexState.downloadTotalCount > 1) {
                "${plexState.downloadCompletedCount}/${plexState.downloadTotalCount}"
            } else {
                "…"
            }
        val bg = if (isDarkMode) Color(0xFF1D2430) else Color(0xFFEAF2FC)
        val borderCol = if (isDarkMode) Color(0xFF334155) else Color(0xFFB5CBE4)
        val textCol = if (isDarkMode) Color(0xFFF1F5F9) else Color(0xFF15202B)
        val barCol = if (isDarkMode) Color(0xFF5FA8FF) else Color(0xFF1E74DF)
        val trackCol = if (isDarkMode) Color(0xFF334155) else Color(0xFFCBD9EA)

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(bg)
                .padding(horizontal = 8.dp, vertical = 4.dp)
                .testTag("ipod_plex_download_progress"),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Downloading,
                    contentDescription = "Downloading from Plex",
                    tint = barCol,
                    modifier = Modifier.size(12.dp)
                )
                Text(
                    text = label,
                    fontFamily = InstrumentSansFamily,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = textCol,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = pctLabel,
                    fontFamily = SplineSansMonoFamily,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = barCol
                )
            }
            if (overallProgress != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(trackCol)
                        .border(0.5.dp, borderCol, RoundedCornerShape(2.dp))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(overallProgress.coerceIn(0.02f, 1f))
                            .fillMaxHeight()
                            .background(barCol)
                    )
                }
            } else {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp)),
                    color = barCol,
                    trackColor = trackCol
                )
            }
        }
    }
}

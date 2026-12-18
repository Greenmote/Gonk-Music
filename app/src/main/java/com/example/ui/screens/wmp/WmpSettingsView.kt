package com.example.ui.screens.wmp

import android.os.Build
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.AppInterfaceMode
import com.example.data.local.SpotifyAudioQuality
import com.example.data.local.WmpAeroColor
import com.example.data.repository.RepeatMode
import com.example.data.repository.ScanMode
import com.example.data.repository.SyncStatus
import com.example.playback.PlaybackUiState
import com.example.ui.CadenceLibraryState
import com.example.ui.theme.OpenSansFamily

/**
 * Authentic Windows 7 Control Panel / "Window Color and Appearance" Settings screen:
 * Crisp pure white `#FFFFFF` Control Panel canvas with `#003399` cobalt headings,
 * hairline `#D9E3EE` rules, glossy Windows 7 Aero radio buttons, exact `aero.msstyles`
 * PushButtons, and beveled glass Window Color swatches.
 */
@Composable
internal fun WmpSettingsView(
    libraryState: CadenceLibraryState,
    playbackState: PlaybackUiState,
    selectedAeroColor: WmpAeroColor,
    palette: WmpAeroPalette,
    topChromePadding: Dp,
    bottomChromePadding: Dp,
    onSelectInterfaceMode: (AppInterfaceMode) -> Unit,
    onSelectAeroColor: (WmpAeroColor) -> Unit,
    spotifyConnected: Boolean = false,
    onToggleLocalMusic: (Boolean) -> Unit = {},
    onToggleSpotify: (Boolean) -> Unit = {},
    onToggleGaplessPlayback: (Boolean) -> Unit = {},
    onSelectSpotifyAudioQuality: (SpotifyAudioQuality) -> Unit = {},
    onOpenSpotifySetupGuide: () -> Unit = {},
    onSelectScanMode: (ScanMode) -> Unit,
    onRescanLocalLibrary: () -> Unit,
    onPickLocalFolder: () -> Unit,
    onRequestLocalAudioPermission: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scrollState = rememberScrollState()
    val settings = libraryState.settings

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    0f to Color(0xFFF3F8FE),
                    0.18f to Color.White,
                    0.90f to Color.White,
                    1f to Color(0xFFF3F8FE)
                )
            )
            .testTag("wmp_settings_root"),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 620.dp)
                .verticalScroll(scrollState)
                .padding(
                    start = 18.dp,
                    end = 18.dp,
                    top = topChromePadding + 16.dp,
                    bottom = bottomChromePadding + 18.dp
                ),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            // Section 1: Windows 7 Window Color and Appearance (14 Official Aero Glass Swatches)
            WmpControlPanelSection(
                title = "Change the color of your window borders",
                subtitle = "Current color: ${selectedAeroColor.displayName}"
            ) {
                val rows = WmpAeroColor.entries.chunked(4)
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    rows.forEach { rowColors ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            rowColors.forEach { colorOption ->
                                val isSelected = colorOption == selectedAeroColor
                                WmpWin7GlassSwatch(
                                    colorOption = colorOption,
                                    isSelected = isSelected,
                                    onClick = { onSelectAeroColor(colorOption) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            repeat(4 - rowColors.size) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }

            HorizontalDivider(thickness = 1.dp, color = Win7Tokens.DividerLight)

            // Section 2: Unified Interface Picker (Modern App / iPod / Zune / Windows Media Player)
            WmpControlPanelSection(
                title = "Interface",
                subtitle = "Switch between Modern App, iPod, Zune, or Windows Media Player"
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    AppInterfaceMode.entries.forEach { mode ->
                        val isSelected = settings.interfaceMode == mode
                        WmpWin7ExplorerItemSurface(
                            selected = isSelected,
                            onClick = { onSelectInterfaceMode(mode) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("wmp_interface_option_${mode.name.lowercase()}")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 52.dp)
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                WmpWin7RadioButton(selected = isSelected)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = mode.displayName,
                                        fontFamily = OpenSansFamily,
                                        fontSize = 14.sp,
                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                        color = Win7Tokens.TextBody
                                    )
                                    Text(
                                        text = mode.subtitle,
                                        fontFamily = OpenSansFamily,
                                        fontSize = 12.sp,
                                        color = Win7Tokens.TextSecondary
                                    )
                                }
                            }
                        }
                    }
                }
            }

            HorizontalDivider(thickness = 1.dp, color = Win7Tokens.DividerLight)

            // Section 3: Local Library Management
            WmpControlPanelSection(
                title = "Music Library",
                subtitle = when (val status = libraryState.syncStatus) {
                    is SyncStatus.Syncing -> status.label
                    is SyncStatus.Error -> status.message
                    SyncStatus.Idle -> "${libraryState.tracks.size} songs • ${libraryState.albums.size} albums • ${libraryState.artists.size} artists"
                }
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        WmpAeroGlossyButton(
                            label = "Local Music: ${if (settings.localMusicEnabled) "On" else "Off"}",
                            selected = settings.localMusicEnabled,
                            palette = palette,
                            onClick = { onToggleLocalMusic(!settings.localMusicEnabled) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("wmp_settings_local_music")
                        )
                        WmpAeroGlossyButton(
                            label = "Spotify: ${if (settings.spotifyEnabled) "On" else "Off"}",
                            selected = settings.spotifyEnabled,
                            palette = palette,
                            onClick = { onToggleSpotify(!settings.spotifyEnabled) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("wmp_settings_spotify")
                        )
                    }

                    WmpAeroGlossyButton(
                        label = "Spotify quality: ${settings.spotifyAudioQuality.displayName} (${settings.spotifyAudioQuality.bitrateLabel})",
                        selected = false,
                        palette = palette,
                        onClick = { onSelectSpotifyAudioQuality(settings.spotifyAudioQuality.next()) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("wmp_settings_spotify_quality")
                    )

                    Text(
                        text = "In-app Spotify playback uses the Web Playback SDK (up to 256 kbps AAC on Premium).",
                        fontFamily = OpenSansFamily,
                        fontSize = 11.sp,
                        color = Win7Tokens.TextSecondary
                    )

                    WmpAeroGlossyButton(
                        label = if (spotifyConnected) "Spotify Setup Guide (Connected)" else "Connect Spotify / Setup Guide",
                        selected = false,
                        palette = palette,
                        onClick = onOpenSpotifySetupGuide,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("wmp_settings_spotify_setup")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        WmpAeroGlossyButton(
                            label = "Rescan library",
                            selected = true,
                            palette = palette,
                            onClick = onRescanLocalLibrary,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("wmp_settings_rescan")
                        )
                        WmpAeroGlossyButton(
                            label = "Add folder",
                            selected = false,
                            palette = palette,
                            onClick = onPickLocalFolder,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("wmp_settings_add_folder")
                        )
                    }

                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !libraryState.hasLocalAudioPermission) {
                        WmpAeroGlossyButton(
                            label = "Allow device audio access",
                            selected = true,
                            palette = palette,
                            onClick = onRequestLocalAudioPermission,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("wmp_settings_allow_audio")
                        )
                    }

                    WmpAeroGlossyButton(
                        label = "Scan scope: ${if (settings.scanMode == ScanMode.FULL_SCAN) "All local audio" else "Selected folders"}",
                        selected = false,
                        palette = palette,
                        onClick = {
                            val next = if (settings.scanMode == ScanMode.FULL_SCAN) {
                                ScanMode.SELECTED_FOLDERS
                            } else {
                                ScanMode.FULL_SCAN
                            }
                            onSelectScanMode(next)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("wmp_settings_scan_mode")
                    )
                }
            }

            HorizontalDivider(thickness = 1.dp, color = Win7Tokens.DividerLight)

            // Section 4: Playback Options
            WmpControlPanelSection(
                title = "Playback Options",
                subtitle = "Configure Windows Media Player gapless playback, shuffle, and repeat"
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    WmpAeroGlossyButton(
                        label = "Gapless playback: ${if (settings.gaplessPlaybackEnabled) "On" else "Off"}",
                        selected = settings.gaplessPlaybackEnabled,
                        palette = palette,
                        onClick = { onToggleGaplessPlayback(!settings.gaplessPlaybackEnabled) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("wmp_settings_gapless")
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        WmpAeroGlossyButton(
                            label = "Shuffle: ${if (playbackState.shuffleEnabled) "On" else "Off"}",
                            selected = playbackState.shuffleEnabled,
                            palette = palette,
                            onClick = onToggleShuffle,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("wmp_settings_shuffle")
                        )
                        WmpAeroGlossyButton(
                            label = "Repeat: ${when (playbackState.repeatMode) {
                                RepeatMode.OFF -> "Off"
                                RepeatMode.ALL -> "All"
                                RepeatMode.ONE -> "One"
                            }}",
                            selected = playbackState.repeatMode != RepeatMode.OFF,
                            palette = palette,
                            onClick = onCycleRepeat,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("wmp_settings_repeat")
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
        }
    }
}

@Composable
private fun WmpControlPanelSection(
    title: String,
    subtitle: String,
    content: @Composable () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = title,
                fontFamily = OpenSansFamily,
                fontSize = 16.sp,
                fontWeight = FontWeight.Normal,
                color = Win7Tokens.ControlPanelHeading // Iconic Windows 7 Control Panel #003399 heading
            )
            Text(
                text = subtitle,
                fontFamily = OpenSansFamily,
                fontSize = 12.sp,
                color = Win7Tokens.TextSecondary
            )
        }
        content()
    }
}

/**
 * Exact Windows 7 `aero.msstyles` RadioButton:
 * Glossy recessed circular well with silver-to-white gradient, `#707070`/`#3C7FB1` rim,
 * and luminous jewel-sapphire inner sphere when checked.
 */
@Composable
private fun WmpWin7RadioButton(
    selected: Boolean,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(16.dp)) {
        val radius = size.minDimension / 2f
        val strokePx = 1.dp.toPx()

        // Recessed circular shell fill
        drawCircle(
            brush = Brush.radialGradient(
                colors = if (selected) {
                    listOf(Color.White, Color(0xFFE5F4FD), Color(0xFFCDE9FB))
                } else {
                    listOf(Color.White, Color(0xFFF3F3F3), Color(0xFFE2E2E2))
                },
                center = Offset(size.width * 0.42f, size.height * 0.38f),
                radius = radius * 1.15f
            ),
            radius = radius - strokePx * 0.5f
        )

        // Outer crisp Win7 steel/blue rim
        drawCircle(
            color = if (selected) Win7Tokens.BtnHoverBorder else Color(0xFF8E8F8F),
            radius = radius - strokePx * 0.5f,
            style = Stroke(width = strokePx)
        )

        // Luminous cobalt-cyan jewel sphere when selected
        if (selected) {
            val dotRadius = radius * 0.44f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF9BE8FF),
                        Color(0xFF1F7ED6),
                        Color(0xFF0A3970)
                    ),
                    center = Offset(size.width * 0.42f, size.height * 0.36f),
                    radius = dotRadius * 1.3f
                ),
                radius = dotRadius
            )
        }
    }
}

/**
 * Authentic Windows 7 "Window Color and Appearance" beveled glossy Aero Glass swatch tile:
 * Dual dark outer + luminous white inner bevel, smooth light-to-dark glass sheen,
 * curved upper glass highlight, and crisp sky-blue selection frame with 48.dp touch target.
 */
@Composable
private fun WmpWin7GlassSwatch(
    colorOption: WmpAeroColor,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val isHovered by interactionSource.collectIsHoveredAsState()
    val activeGlow by animateFloatAsState(
        targetValue = when {
            isSelected || isPressed -> 1f
            isHovered -> 0.72f
            else -> 0f
        },
        animationSpec = tween(durationMillis = if (isPressed) 70 else 200),
        label = "swatch_glow"
    )

    val glass = Color(colorOption.glassHex)
    val deep = Color(colorOption.deepHex)
    val glow = Color(colorOption.glowHex)
    val outerShape = RoundedCornerShape(4.dp)
    val tileShape = RoundedCornerShape(3.dp)

    Column(
        modifier = modifier
            .heightIn(min = 68.dp)
            .clip(outerShape)
            .drawBehind {
                if (activeGlow > 0.01f) {
                    val cornerPx = 4.dp.toPx()
                    val strokePx = 1.dp.toPx()
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            0f to Win7Tokens.SelectTop.copy(alpha = activeGlow),
                            1f to Win7Tokens.SelectMidBottom.copy(alpha = activeGlow)
                        ),
                        cornerRadius = CornerRadius(cornerPx)
                    )
                    drawWin7BevelBorder(
                        outerColor = Win7Tokens.SelectBorderFocused.copy(alpha = activeGlow),
                        innerHighlightColor = Color.White.copy(alpha = 0.85f * activeGlow),
                        cornerRadiusPx = cornerPx,
                        strokePx = strokePx
                    )
                }
            }
            .hoverable(interactionSource)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(5.dp)
            .testTag("wmp_aero_color_${colorOption.name.lowercase()}"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1.24f)
                .clip(tileShape)
                .drawBehind {
                    val cornerPx = 3.dp.toPx()
                    val strokePx = 1.dp.toPx()

                    // Smooth light-to-dark Windows 7 Aero Glass swatch gradient
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            0f to glow,
                            0.42f to glass,
                            0.85f to deep,
                            1f to deep.copy(alpha = 0.96f)
                        ),
                        cornerRadius = CornerRadius(cornerPx)
                    )

                    // Subtle glossy upper glass sheen (smooth optical curvature)
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            0f to Color.White.copy(alpha = 0.44f),
                            0.46f to Color.White.copy(alpha = 0.14f),
                            0.52f to Color.Transparent,
                            1f to Color.Black.copy(alpha = 0.12f)
                        ),
                        cornerRadius = CornerRadius(cornerPx)
                    )

                    // Dual Windows 7 glass tile bevel (dark outer frame + luminous white inner rim)
                    drawWin7BevelBorder(
                        outerColor = Color.Black.copy(alpha = if (isSelected) 0.56f else 0.38f),
                        innerHighlightColor = Color.White.copy(alpha = 0.72f),
                        cornerRadiusPx = cornerPx,
                        strokePx = strokePx
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            if (isSelected) {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = "${colorOption.displayName} selected",
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        Text(
            text = colorOption.displayName,
            fontFamily = OpenSansFamily,
            fontSize = 11.sp,
            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
            color = Win7Tokens.TextBody,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}

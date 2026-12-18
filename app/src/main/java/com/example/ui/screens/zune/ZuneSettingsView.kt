package com.example.ui.screens.zune

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.local.AppInterfaceMode
import com.example.data.local.SpotifyAudioQuality
import com.example.data.local.ZuneAccentColor
import com.example.data.repository.RepeatMode
import com.example.data.repository.ScanMode
import com.example.data.repository.SyncStatus
import com.example.playback.PlaybackUiState
import com.example.ui.CadenceLibraryState
import com.example.ui.theme.OpenSansFamily

/**
 * Zune HD Settings view with the unified Interface picker (Modern App, iPod, Zune, WMP),
 * Zune accent swatches, local/Spotify library tools, and playback toggles.
 */
@Composable
internal fun ZuneSettingsView(
    libraryState: CadenceLibraryState,
    playbackState: PlaybackUiState,
    accentColor: Color,
    selectedAccent: ZuneAccentColor,
    onBack: () -> Unit,
    onSelectInterfaceMode: (AppInterfaceMode) -> Unit,
    onSelectAccentColor: (ZuneAccentColor) -> Unit,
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
            .background(ZuneColors.Background),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 620.dp)
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            // Back bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 6.dp, end = 16.dp, top = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("zune_settings_back")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.cd_back),
                        tint = ZuneColors.TextPrimary,
                        modifier = Modifier.size(22.dp)
                    )
                }
                ZuneSectionEyebrow(text = "KERN MUSIC")
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(scrollState)
                    .padding(horizontal = 20.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(26.dp)
            ) {
                Text(
                    text = "settings",
                    fontFamily = OpenSansFamily,
                    fontSize = 48.sp,
                    fontWeight = FontWeight.Light,
                    letterSpacing = (-1.2).sp,
                    color = ZuneColors.TextPrimary
                )

                // Interface Picker (Modern App / iPod / Zune)
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    ZuneSectionEyebrow(text = "INTERFACE", color = accentColor)
                    AppInterfaceMode.entries.forEach { mode ->
                        val isSelected = settings.interfaceMode == mode
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp)
                                .background(if (isSelected) ZuneColors.SurfaceElevated else ZuneColors.Surface)
                                .clickable { onSelectInterfaceMode(mode) }
                                .testTag("zune_interface_option_${mode.name.lowercase()}"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(4.dp)
                                    .height(56.dp)
                                    .background(if (isSelected) accentColor else Color.Transparent)
                            )
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(horizontal = 14.dp, vertical = 10.dp)
                            ) {
                                Text(
                                    text = mode.displayName.lowercase(),
                                    fontFamily = OpenSansFamily,
                                    fontSize = 21.sp,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Light,
                                    color = if (isSelected) ZuneColors.TextPrimary else ZuneColors.TextSecondary
                                )
                                Text(
                                    text = mode.subtitle,
                                    fontFamily = OpenSansFamily,
                                    fontSize = 12.sp,
                                    color = ZuneColors.TextMuted
                                )
                            }
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Filled.Check,
                                    contentDescription = null,
                                    tint = accentColor,
                                    modifier = Modifier
                                        .padding(end = 14.dp)
                                        .size(20.dp)
                                )
                            }
                        }
                    }
                }

                // Zune Accent Color Swatches
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    ZuneSectionEyebrow(text = "ACCENT COLOR", color = accentColor)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ZuneAccentColor.entries.forEach { option ->
                            val swatch = Color(option.hex)
                            val isSelected = option == selectedAccent
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .background(swatch)
                                    .then(
                                        if (isSelected) {
                                            Modifier.border(2.5.dp, Color.White)
                                        } else {
                                            Modifier
                                        }
                                    )
                                    .clickable { onSelectAccentColor(option) }
                                    .testTag("zune_accent_${option.name.lowercase()}"),
                                contentAlignment = Alignment.Center
                            ) {
                                if (isSelected) {
                                    Icon(
                                        imageVector = Icons.Filled.Check,
                                        contentDescription = option.displayName,
                                        tint = Color.White,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Local Music Library
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ZuneSectionEyebrow(text = "MUSIC COLLECTION", color = accentColor)
                    val syncStatus = libraryState.syncStatus
                    val statusSummary = when (syncStatus) {
                        is SyncStatus.Syncing -> syncStatus.label
                        is SyncStatus.Error -> syncStatus.message
                        SyncStatus.Idle -> "${libraryState.tracks.size} songs • ${libraryState.albums.size} albums • ${libraryState.artists.size} artists"
                    }
                    Text(
                        text = statusSummary,
                        fontFamily = OpenSansFamily,
                        fontSize = 13.sp,
                        color = ZuneColors.TextSecondary
                    )

                    ZuneSettingRow(
                        title = "local music",
                        value = if (settings.localMusicEnabled) "on" else "off",
                        accentColor = accentColor,
                        onClick = { onToggleLocalMusic(!settings.localMusicEnabled) },
                        testTag = "zune_settings_local_music"
                    )
                    ZuneSettingRow(
                        title = "spotify",
                        value = if (settings.spotifyEnabled) "on" else "off",
                        accentColor = accentColor,
                        onClick = { onToggleSpotify(!settings.spotifyEnabled) },
                        testTag = "zune_settings_spotify"
                    )
                    ZuneSettingRow(
                        title = "spotify quality",
                        value = "${settings.spotifyAudioQuality.displayName.lowercase()} (${settings.spotifyAudioQuality.bitrateLabel.lowercase()})",
                        accentColor = accentColor,
                        onClick = { onSelectSpotifyAudioQuality(settings.spotifyAudioQuality.next()) },
                        testTag = "zune_settings_spotify_quality"
                    )
                    Text(
                        text = "in-app spotify uses web playback sdk (up to 256 kbps aac on premium)",
                        fontFamily = OpenSansFamily,
                        fontSize = 11.sp,
                        color = ZuneColors.TextMuted
                    )
                    ZuneSettingRow(
                        title = "spotify setup",
                        value = if (spotifyConnected) "connected" else "connect",
                        accentColor = accentColor,
                        onClick = onOpenSpotifySetupGuide,
                        testTag = "zune_settings_spotify_setup"
                    )
                    ZuneSettingRow(
                        title = "rescan local music",
                        value = if (syncStatus is SyncStatus.Syncing) "scanning…" else "now",
                        accentColor = accentColor,
                        onClick = onRescanLocalLibrary,
                        testTag = "zune_settings_rescan"
                    )
                    ZuneSettingRow(
                        title = "add local folder",
                        value = "${settings.localTreeUris.size} added",
                        accentColor = accentColor,
                        onClick = onPickLocalFolder,
                        testTag = "zune_settings_add_folder"
                    )
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !libraryState.hasLocalAudioPermission) {
                        ZuneSettingRow(
                            title = "allow audio access",
                            value = "grant",
                            accentColor = accentColor,
                            onClick = onRequestLocalAudioPermission,
                            testTag = "zune_settings_allow_audio"
                        )
                    }
                    ZuneSettingRow(
                        title = "scan scope",
                        value = if (settings.scanMode == ScanMode.FULL_SCAN) "all audio" else "selected folders",
                        accentColor = accentColor,
                        onClick = {
                            val next = if (settings.scanMode == ScanMode.FULL_SCAN) {
                                ScanMode.SELECTED_FOLDERS
                            } else {
                                ScanMode.FULL_SCAN
                            }
                            onSelectScanMode(next)
                        },
                        testTag = "zune_settings_scan_mode"
                    )
                }

                // Playback settings
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ZuneSectionEyebrow(text = "PLAYBACK", color = accentColor)
                    ZuneSettingRow(
                        title = "gapless playback",
                        value = if (settings.gaplessPlaybackEnabled) "on" else "off",
                        accentColor = accentColor,
                        onClick = { onToggleGaplessPlayback(!settings.gaplessPlaybackEnabled) },
                        testTag = "zune_settings_gapless"
                    )
                    ZuneSettingRow(
                        title = "shuffle",
                        value = if (playbackState.shuffleEnabled) "on" else "off",
                        accentColor = accentColor,
                        onClick = onToggleShuffle,
                        testTag = "zune_settings_shuffle"
                    )
                    ZuneSettingRow(
                        title = "repeat",
                        value = when (playbackState.repeatMode) {
                            RepeatMode.OFF -> "off"
                            RepeatMode.ALL -> "all"
                            RepeatMode.ONE -> "one"
                        },
                        accentColor = accentColor,
                        onClick = onCycleRepeat,
                        testTag = "zune_settings_repeat"
                    )
                }

                Spacer(Modifier.height(32.dp))
            }
        }
    }
}

@Composable
private fun ZuneSettingRow(
    title: String,
    value: String,
    accentColor: Color,
    onClick: () -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp)
            .testTag(testTag),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            fontFamily = OpenSansFamily,
            fontSize = 21.sp,
            fontWeight = FontWeight.Light,
            color = ZuneColors.TextPrimary
        )
        Text(
            text = value,
            fontFamily = OpenSansFamily,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = accentColor
        )
    }
}

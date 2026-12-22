package com.example.ui.components

import androidx.annotation.OptIn
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.media3.cast.MediaRouteButton
import androidx.media3.common.util.UnstableApi

/**
 * Shared Jetpack Media3 Compose Cast route button styled with [tint].
 * Opens the system Cast device picker and transfers/keeps playback on the Cast receiver
 * across track changes via [androidx.media3.cast.CastPlayer].
 */
@OptIn(UnstableApi::class)
@Composable
fun CadenceCastButton(
    tint: Color = LocalContentColor.current,
    modifier: Modifier = Modifier
) {
    CompositionLocalProvider(LocalContentColor provides tint) {
        MediaRouteButton(modifier = modifier)
    }
}

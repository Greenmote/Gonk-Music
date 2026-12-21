package com.example.ui.screens.spotify

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.spotify.SpotifyAuthManager
import com.example.spotify.SpotifyUiState
import com.example.ui.theme.CadenceMonoStyle
import kotlinx.coroutines.delay

internal val SpotifyGreen = Color(0xFF1DB954)
internal val SpotifyGreenDark = Color(0xFF158A3E)

/**
 * Connect Spotify & Interactive 5-Step Personal Tier Setup Walkthrough:
 * Guides the user through configuring a Spotify Developer Personal-tier app,
 * copying the exact Redirect URI, saving their Client ID inline, and authenticating via PKCE.
 */
@Composable
fun SpotifySetupScreen(
    state: SpotifyUiState,
    showBackButton: Boolean,
    onBack: () -> Unit,
    onSaveClientId: (String) -> Unit,
    onLoginWithSpotify: (String) -> Unit,
    onSubmitManualCallback: (String) -> Unit,
    onDisconnect: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scrollState = rememberScrollState()

    var clientIdInput by remember(state.session.clientId) { mutableStateOf(state.session.clientId) }
    var copiedUri by remember { mutableStateOf(false) }
    var showManualPaste by remember { mutableStateOf(false) }
    var manualCallbackUrl by remember { mutableStateOf("") }

    val isClientIdValid = SpotifyAuthManager.isValidClientId(clientIdInput)

    LaunchedEffect(copiedUri) {
        if (copiedUri) {
            delay(2_200L)
            copiedUri = false
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .testTag("spotify_setup_screen"),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 620.dp)
                .statusBarsPadding()
                .verticalScroll(scrollState)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (showBackButton) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("spotify_setup_back")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(listOf(SpotifyGreen, SpotifyGreenDark))
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.GraphicEq,
                        contentDescription = null,
                        tint = Color.Black,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.spotify_connect_title),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Personal Tier • OAuth 2.0 PKCE + Web Playback SDK",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Connected Status Banner (if opening Setup Guide while already connected)
            if (state.session.isAuthenticated) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = SpotifyGreen.copy(alpha = 0.14f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, SpotifyGreen.copy(alpha = 0.4f), RoundedCornerShape(16.dp))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Connected as ${state.session.userDisplayName.ifBlank { "Spotify User" }}",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (state.session.isPremium) "Spotify Premium • Playback enabled" else "Account tier: ${state.session.userProduct.ifBlank { "Connected" }}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        TextButton(
                            onClick = onDisconnect,
                            modifier = Modifier.testTag("spotify_setup_disconnect")
                        ) {
                            Text(
                                text = stringResource(R.string.spotify_disconnect),
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }

            // Auth error callout if present
            if (!state.authError.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = state.authError,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }

            // Step 1: Open Spotify Developer Dashboard
            WalkthroughStepCard(
                stepNumber = 1,
                title = "Open the Spotify Developer Dashboard",
                body = "Sign in with your Spotify account at developer.spotify.com/dashboard to configure your Personal tier app."
            ) {
                FilledTonalButton(
                    onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse(SpotifyAuthManager.DASHBOARD_URL))
                            )
                        }
                    },
                    shape = CircleShape,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("spotify_open_dashboard_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.spotify_open_dashboard))
                }
            }

            // Step 2: Create Personal Tier App
            WalkthroughStepCard(
                stepNumber = 2,
                title = "Create an app (Personal tier)",
                body = "Click \"Create app\", enter any app name and description (for example \"Gonk Music\"), select Web API & Web Playback SDK, and leave the app in the Personal tier."
            )

            // Step 3: Copy Exact Redirect URI
            WalkthroughStepCard(
                stepNumber = 3,
                title = "Add this Redirect URI in Spotify Dashboard",
                body = "Copy the exact Redirect URI below, paste it into the Redirect URIs field in your Spotify app settings, click Add, and click Save."
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = SpotifyAuthManager.REDIRECT_URI,
                            style = CadenceMonoStyle.copy(fontSize = 13.sp),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("spotify_redirect_uri_text")
                        )
                        IconButton(
                            onClick = {
                                clipboard.setText(AnnotatedString(SpotifyAuthManager.REDIRECT_URI))
                                copiedUri = true
                            },
                            modifier = Modifier.testTag("spotify_copy_redirect_uri")
                        ) {
                            Icon(
                                imageVector = if (copiedUri) Icons.Filled.Check else Icons.Filled.ContentCopy,
                                contentDescription = stringResource(R.string.spotify_copy_uri),
                                tint = if (copiedUri) SpotifyGreen else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
                if (copiedUri) {
                    Text(
                        text = stringResource(R.string.spotify_copied_uri),
                        style = MaterialTheme.typography.labelMedium,
                        color = SpotifyGreen
                    )
                }
            }

            // Step 4: Paste Client ID directly in walkthrough & Log in with Spotify
            WalkthroughStepCard(
                stepNumber = 4,
                title = "Paste your Spotify Client ID",
                body = "Open Settings in your Spotify Dashboard, copy the Client ID (no Client Secret is needed for PKCE), and paste it below to enable sign-in."
            ) {
                OutlinedTextField(
                    value = clientIdInput,
                    onValueChange = { clientIdInput = it.trim() },
                    label = { Text(stringResource(R.string.spotify_client_id_label)) },
                    placeholder = { Text(stringResource(R.string.spotify_client_id_placeholder)) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Filled.Key,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    singleLine = true,
                    isError = clientIdInput.isNotBlank() && !isClientIdValid,
                    supportingText = {
                        if (clientIdInput.isNotBlank() && !isClientIdValid) {
                            Text("Client ID should be 16–64 alphanumeric characters.")
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("spotify_client_id_input")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilledTonalButton(
                        onClick = { onSaveClientId(clientIdInput) },
                        enabled = isClientIdValid,
                        shape = CircleShape,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("spotify_save_client_id_button")
                    ) {
                        Text(stringResource(R.string.spotify_save_client_id))
                    }

                    Button(
                        onClick = { onLoginWithSpotify(clientIdInput) },
                        enabled = isClientIdValid && !state.isAuthenticating,
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SpotifyGreen,
                            contentColor = Color.Black
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("spotify_login_button")
                    ) {
                        if (state.isAuthenticating) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = Color.Black
                            )
                        } else {
                            Text(
                                text = stringResource(R.string.spotify_login_button),
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // Step 5: Spotify Premium & SDK Note
            WalkthroughStepCard(
                stepNumber = 5,
                title = "Playback requires Spotify Premium",
                body = stringResource(R.string.spotify_premium_note)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Info,
                        contentDescription = null,
                        tint = SpotifyGreen,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Scopes: Liked Songs, Albums, Artists, Playlists, Library Save/Remove, and Playback",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Optional manual callback URL paste helper if a custom browser doesn't auto-redirect
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { showManualPaste = !showManualPaste }
                            .padding(vertical = 8.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Link,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = if (showManualPaste) "Hide manual callback entry" else "Browser didn't return automatically? Paste redirect URL",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    AnimatedVisibility(visible = showManualPaste) {
                        Column(
                            modifier = Modifier.padding(top = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = manualCallbackUrl,
                                onValueChange = { manualCallbackUrl = it },
                                label = { Text("Callback URL (kernmusic://spotify-callback?code=...)") },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("spotify_manual_callback_input")
                            )
                            FilledTonalButton(
                                onClick = { onSubmitManualCallback(manualCallbackUrl) },
                                enabled = manualCallbackUrl.isNotBlank() && !state.isAuthenticating,
                                shape = CircleShape,
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("spotify_manual_callback_submit")
                            ) {
                                Text("Complete Login")
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun WalkthroughStepCard(
    stepNumber: Int,
    title: String,
    body: String,
    extraContent: (@Composable () -> Unit)? = null
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(SpotifyGreen.copy(alpha = 0.18f))
                        .border(1.dp, SpotifyGreen.copy(alpha = 0.55f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stepNumber.toString(),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = SpotifyGreen
                    )
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (extraContent != null) {
                extraContent()
            }
        }
    }
}

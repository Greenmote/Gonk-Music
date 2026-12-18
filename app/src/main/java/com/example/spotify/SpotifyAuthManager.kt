package com.example.spotify

import android.content.Context
import android.net.Uri
import android.util.Base64
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.TimeUnit

private val Context.spotifyDataStore by preferencesDataStore(name = "spotify_session_prefs")

/**
 * Delivers incoming OAuth redirect URIs from MainActivity (onCreate / onNewIntent)
 * to the active ViewModel without leaking tokens into intents or logs.
 */
object SpotifyOAuthCallbackBus {
    private val _callbacks = MutableSharedFlow<Uri>(replay = 1, extraBufferCapacity = 4)
    val callbacks: SharedFlow<Uri> = _callbacks.asSharedFlow()

    fun emit(uri: Uri) {
        if (uri.scheme == SpotifyAuthManager.REDIRECT_SCHEME && uri.host == SpotifyAuthManager.REDIRECT_HOST) {
            _callbacks.tryEmit(uri)
        }
    }

    fun clearReplay() {
        _callbacks.resetReplayCache()
    }
}

/**
 * Handles OAuth 2.0 Authorization Code with PKCE (RFC 7636) for Spotify Personal Tier apps,
 * app-private session persistence, CSRF state verification, and thread-safe automatic token refresh.
 */
class SpotifyAuthManager(
    private val context: Context,
    private val httpClient: OkHttpClient = defaultHttpClient()
) {
    private val refreshMutex = Mutex()
    private val json = Json { ignoreUnknownKeys = true }

    private object Keys {
        val CLIENT_ID = stringPreferencesKey("spotify_client_id")
        val ACCESS_TOKEN = stringPreferencesKey("spotify_access_token")
        val REFRESH_TOKEN = stringPreferencesKey("spotify_refresh_token")
        val EXPIRES_AT_MS = longPreferencesKey("spotify_expires_at_ms")
        val USER_DISPLAY_NAME = stringPreferencesKey("spotify_user_display_name")
        val USER_PRODUCT = stringPreferencesKey("spotify_user_product")
        val PENDING_VERIFIER = stringPreferencesKey("spotify_pending_verifier")
        val PENDING_STATE = stringPreferencesKey("spotify_pending_state")
    }

    val sessionFlow: Flow<SpotifySession> = context.spotifyDataStore.data.map { prefs ->
        SpotifySession(
            clientId = prefs[Keys.CLIENT_ID].orEmpty(),
            accessToken = prefs[Keys.ACCESS_TOKEN].orEmpty(),
            refreshToken = prefs[Keys.REFRESH_TOKEN].orEmpty(),
            expiresAtMs = prefs[Keys.EXPIRES_AT_MS] ?: 0L,
            userDisplayName = prefs[Keys.USER_DISPLAY_NAME].orEmpty(),
            userProduct = prefs[Keys.USER_PRODUCT].orEmpty()
        )
    }

    suspend fun currentSession(): SpotifySession = sessionFlow.first()

    suspend fun saveClientId(rawClientId: String): Result<String> {
        val trimmed = rawClientId.trim()
        if (!isValidClientId(trimmed)) {
            return Result.failure(
                IllegalArgumentException("Enter a valid Spotify Client ID (16–64 letters/numbers).")
            )
        }
        context.spotifyDataStore.edit { prefs ->
            prefs[Keys.CLIENT_ID] = trimmed
        }
        return Result.success(trimmed)
    }

    suspend fun updateUserProfile(displayName: String, product: String) {
        context.spotifyDataStore.edit { prefs ->
            prefs[Keys.USER_DISPLAY_NAME] = displayName
            prefs[Keys.USER_PRODUCT] = product
        }
    }

    /**
     * Generates a fresh RFC 7636 PKCE verifier/challenge and CSRF state token,
     * persists them privately until the callback returns, and builds the Spotify authorize URI.
     */
    suspend fun buildAuthorizationUri(clientIdOverride: String? = null): Result<Uri> {
        val session = currentSession()
        val clientId = (clientIdOverride ?: session.clientId).trim()
        if (!isValidClientId(clientId)) {
            return Result.failure(
                IllegalArgumentException("Save your Spotify Client ID in Step 4 before logging in.")
            )
        }

        val codeVerifier = generateSecureRandomToken(64)
        val codeChallenge = computeS256Challenge(codeVerifier)
        val state = generateSecureRandomToken(32)

        context.spotifyDataStore.edit { prefs ->
            prefs[Keys.CLIENT_ID] = clientId
            prefs[Keys.PENDING_VERIFIER] = codeVerifier
            prefs[Keys.PENDING_STATE] = state
        }

        val authUri = Uri.parse(AUTHORIZE_ENDPOINT)
            .buildUpon()
            .appendQueryParameter("client_id", clientId)
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("redirect_uri", REDIRECT_URI)
            .appendQueryParameter("code_challenge_method", "S256")
            .appendQueryParameter("code_challenge", codeChallenge)
            .appendQueryParameter("state", state)
            .appendQueryParameter("scope", REQUIRED_SCOPES)
            .appendQueryParameter("show_dialog", "true")
            .build()

        return Result.success(authUri)
    }

    /**
     * Validates the returned OAuth redirect URI (verifying state with constant-time comparison)
     * and exchanges the authorization code + PKCE verifier for access and refresh tokens.
     */
    suspend fun handleAuthCallback(callbackUri: Uri): Result<SpotifySession> {
        val error = callbackUri.getQueryParameter("error")
        if (!error.isNullOrBlank()) {
            clearPendingAuth()
            return Result.failure(
                IllegalStateException(
                    if (error == "access_denied") "Spotify login was cancelled."
                    else "Spotify authorization error: $error"
                )
            )
        }

        val code = callbackUri.getQueryParameter("code")?.trim()
        val returnedState = callbackUri.getQueryParameter("state")?.trim()
        if (code.isNullOrBlank() || returnedState.isNullOrBlank()) {
            return Result.failure(
                IllegalArgumentException("Missing authorization code or state in Spotify redirect.")
            )
        }

        val prefs = context.spotifyDataStore.data.first()
        val expectedState = prefs[Keys.PENDING_STATE].orEmpty()
        val verifier = prefs[Keys.PENDING_VERIFIER].orEmpty()
        val clientId = prefs[Keys.CLIENT_ID].orEmpty()

        // Always clear pending verifier/state immediately after reading to prevent replay
        clearPendingAuth()

        if (expectedState.isBlank() || verifier.isBlank() || clientId.isBlank()) {
            return Result.failure(
                IllegalStateException("No pending Spotify login session. Please tap Log in with Spotify again.")
            )
        }

        val stateMatches = MessageDigest.isEqual(
            expectedState.toByteArray(Charsets.UTF_8),
            returnedState.toByteArray(Charsets.UTF_8)
        )
        if (!stateMatches) {
            return Result.failure(
                SecurityException("Security verification failed (OAuth state mismatch). Please try logging in again.")
            )
        }

        return exchangeCodeForTokens(
            clientId = clientId,
            code = code,
            codeVerifier = verifier
        )
    }

    /**
     * Returns a fresh valid access token, transparently refreshing via refresh_token if expired
     * or expiring within 60 seconds.
     */
    suspend fun getValidAccessToken(forceRefresh: Boolean = false): Result<String> {
        val session = currentSession()
        if (!session.isAuthenticated) {
            return Result.failure(IllegalStateException("Not connected to Spotify."))
        }
        if (!forceRefresh && !session.isTokenExpiringSoon()) {
            return Result.success(session.accessToken)
        }

        return refreshMutex.withLock {
            // Re-read inside lock in case another coroutine already refreshed the token
            val latest = currentSession()
            if (!latest.isAuthenticated) {
                return@withLock Result.failure(IllegalStateException("Not connected to Spotify."))
            }
            if (!forceRefresh && !latest.isTokenExpiringSoon()) {
                return@withLock Result.success(latest.accessToken)
            }
            if (latest.refreshToken.isBlank()) {
                return@withLock Result.failure(
                    IllegalStateException("Spotify session expired. Please reconnect Spotify.")
                )
            }
            refreshAccessToken(latest.clientId, latest.refreshToken).map { it.accessToken }
        }
    }

    suspend fun signOut(keepClientId: Boolean = true) {
        context.spotifyDataStore.edit { prefs ->
            prefs.remove(Keys.ACCESS_TOKEN)
            prefs.remove(Keys.REFRESH_TOKEN)
            prefs.remove(Keys.EXPIRES_AT_MS)
            prefs.remove(Keys.USER_DISPLAY_NAME)
            prefs.remove(Keys.USER_PRODUCT)
            prefs.remove(Keys.PENDING_VERIFIER)
            prefs.remove(Keys.PENDING_STATE)
            if (!keepClientId) {
                prefs.remove(Keys.CLIENT_ID)
            }
        }
        SpotifyOAuthCallbackBus.clearReplay()
    }

    private suspend fun clearPendingAuth() {
        context.spotifyDataStore.edit { prefs ->
            prefs.remove(Keys.PENDING_VERIFIER)
            prefs.remove(Keys.PENDING_STATE)
        }
    }

    private suspend fun exchangeCodeForTokens(
        clientId: String,
        code: String,
        codeVerifier: String
    ): Result<SpotifySession> = withContext(Dispatchers.IO) {
        val body = FormBody.Builder()
            .add("grant_type", "authorization_code")
            .add("code", code)
            .add("redirect_uri", REDIRECT_URI)
            .add("client_id", clientId)
            .add("code_verifier", codeVerifier)
            .build()

        executeTokenRequest(clientId = clientId, existingRefreshToken = "", formBody = body)
    }

    private suspend fun refreshAccessToken(
        clientId: String,
        refreshToken: String
    ): Result<SpotifySession> = withContext(Dispatchers.IO) {
        val body = FormBody.Builder()
            .add("grant_type", "refresh_token")
            .add("refresh_token", refreshToken)
            .add("client_id", clientId)
            .build()

        executeTokenRequest(clientId = clientId, existingRefreshToken = refreshToken, formBody = body)
    }

    private suspend fun executeTokenRequest(
        clientId: String,
        existingRefreshToken: String,
        formBody: FormBody
    ): Result<SpotifySession> {
        return try {
            val request = Request.Builder()
                .url(TOKEN_ENDPOINT)
                .post(formBody)
                .header("Accept", "application/json")
                .build()

            httpClient.newCall(request).execute().use { response ->
                val rawBody = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val errorDetail = runCatching {
                        val obj = json.parseToJsonElement(rawBody).jsonObject
                        obj["error_description"]?.jsonPrimitive?.content
                            ?: obj["error"]?.jsonPrimitive?.content
                    }.getOrNull()
                    return Result.failure(
                        IllegalStateException(
                            errorDetail?.takeIf { it.isNotBlank() }
                                ?: "Spotify authentication failed (HTTP ${response.code})."
                        )
                    )
                }

                val root = json.parseToJsonElement(rawBody).jsonObject
                val accessToken = root["access_token"]?.jsonPrimitive?.content.orEmpty()
                if (accessToken.isBlank()) {
                    return Result.failure(IllegalStateException("Spotify returned an empty access token."))
                }
                val newRefreshToken = root["refresh_token"]?.jsonPrimitive?.content
                    ?.takeIf { it.isNotBlank() }
                    ?: existingRefreshToken
                val expiresInSec = root["expires_in"]?.jsonPrimitive?.longOrNull ?: 3600L
                val expiresAtMs = System.currentTimeMillis() + (expiresInSec * 1000L)

                context.spotifyDataStore.edit { prefs ->
                    prefs[Keys.CLIENT_ID] = clientId
                    prefs[Keys.ACCESS_TOKEN] = accessToken
                    if (newRefreshToken.isNotBlank()) {
                        prefs[Keys.REFRESH_TOKEN] = newRefreshToken
                    }
                    prefs[Keys.EXPIRES_AT_MS] = expiresAtMs
                }

                Result.success(currentSession())
            }
        } catch (e: Exception) {
            Result.failure(
                IllegalStateException(e.localizedMessage ?: "Network error contacting Spotify Accounts.")
            )
        }
    }

    companion object {
        const val REDIRECT_SCHEME = "kernmusic"
        const val REDIRECT_HOST = "spotify-callback"
        const val REDIRECT_URI = "$REDIRECT_SCHEME://$REDIRECT_HOST"
        const val DASHBOARD_URL = "https://developer.spotify.com/dashboard"

        private const val AUTHORIZE_ENDPOINT = "https://accounts.spotify.com/authorize"
        private const val TOKEN_ENDPOINT = "https://accounts.spotify.com/api/token"

        val REQUIRED_SCOPE_LIST = listOf(
            "user-library-read",
            "user-library-modify",
            "playlist-read-private",
            "playlist-read-collaborative",
            "user-follow-read",
            "user-follow-modify",
            "user-read-private",
            "user-top-read",
            "user-read-recently-played",
            "streaming",
            "user-read-playback-state",
            "user-modify-playback-state",
            "user-read-currently-playing"
        )
        val REQUIRED_SCOPES: String = REQUIRED_SCOPE_LIST.joinToString(" ")

        private val CLIENT_ID_REGEX = Regex("^[A-Za-z0-9]{16,64}$")

        fun isValidClientId(clientId: String): Boolean = CLIENT_ID_REGEX.matches(clientId.trim())

        fun generateSecureRandomToken(byteCount: Int): String {
            val bytes = ByteArray(byteCount)
            SecureRandom().nextBytes(bytes)
            return Base64.encodeToString(
                bytes,
                Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
            )
        }

        fun computeS256Challenge(codeVerifier: String): String {
            val digest = MessageDigest.getInstance("SHA-256")
                .digest(codeVerifier.toByteArray(Charsets.US_ASCII))
            return Base64.encodeToString(
                digest,
                Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
            )
        }

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .build()
    }
}

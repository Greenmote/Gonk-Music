package com.example.plex

import android.content.Context
import android.net.Uri
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit

private val Context.plexSessionDataStore by preferencesDataStore(name = "plex_session_prefs")

/**
 * Handles Plex.tv PIN OAuth authentication, server discovery, direct LAN/HTTPS server verification,
 * and app-private session persistence. Never logs tokens or authenticated URLs.
 */
class PlexAuthManager(
    private val context: Context,
    private val httpClient: OkHttpClient = defaultHttpClient()
) {

    private object Keys {
        val CLIENT_ID = stringPreferencesKey("plex_client_id")
        val AUTH_TOKEN = stringPreferencesKey("plex_auth_token")
        val SERVER_ACCESS_TOKEN = stringPreferencesKey("plex_server_access_token")
        val USERNAME = stringPreferencesKey("plex_username")
        val SERVER_NAME = stringPreferencesKey("plex_server_name")
        val SERVER_BASE_URL = stringPreferencesKey("plex_server_base_url")
        val SERVER_MACHINE_ID = stringPreferencesKey("plex_server_machine_id")
    }

    val sessionFlow: Flow<PlexSession> = context.plexSessionDataStore.data.map { prefs ->
        PlexSession(
            clientId = prefs[Keys.CLIENT_ID].orEmpty(),
            authToken = prefs[Keys.AUTH_TOKEN].orEmpty(),
            serverAccessToken = prefs[Keys.SERVER_ACCESS_TOKEN].orEmpty(),
            username = prefs[Keys.USERNAME].orEmpty(),
            serverName = prefs[Keys.SERVER_NAME].orEmpty(),
            serverBaseUrl = prefs[Keys.SERVER_BASE_URL].orEmpty(),
            serverMachineId = prefs[Keys.SERVER_MACHINE_ID].orEmpty()
        )
    }

    suspend fun getOrCreateClientId(): String {
        val current = context.plexSessionDataStore.data.first()[Keys.CLIENT_ID]
        if (!current.isNullOrBlank()) return current
        val generated = "kern-music-${UUID.randomUUID()}"
        context.plexSessionDataStore.edit { prefs ->
            prefs[Keys.CLIENT_ID] = generated
        }
        return generated
    }

    suspend fun readSession(): PlexSession {
        val clientId = getOrCreateClientId()
        return sessionFlow.first().copy(clientId = clientId)
    }

    suspend fun saveAccountToken(authToken: String, username: String) {
        val clientId = getOrCreateClientId()
        context.plexSessionDataStore.edit { prefs ->
            prefs[Keys.CLIENT_ID] = clientId
            prefs[Keys.AUTH_TOKEN] = authToken.trim()
            if (username.isNotBlank()) {
                prefs[Keys.USERNAME] = username.trim()
            }
        }
    }

    suspend fun saveConnectedServer(
        serverName: String,
        serverBaseUrl: String,
        serverAccessToken: String,
        serverMachineId: String,
        accountToken: String? = null,
        username: String? = null
    ) {
        val validatedUrl = validateServerUrl(serverBaseUrl)
            ?: throw IllegalArgumentException("Invalid Plex server URL. Use http:// or https://.")
        val clientId = getOrCreateClientId()
        context.plexSessionDataStore.edit { prefs ->
            prefs[Keys.CLIENT_ID] = clientId
            prefs[Keys.SERVER_NAME] = serverName.trim().ifBlank { "Plex Server" }
            prefs[Keys.SERVER_BASE_URL] = validatedUrl
            prefs[Keys.SERVER_ACCESS_TOKEN] = serverAccessToken.trim()
            prefs[Keys.SERVER_MACHINE_ID] = serverMachineId.trim()
            if (!accountToken.isNullOrBlank()) {
                prefs[Keys.AUTH_TOKEN] = accountToken.trim()
            }
            if (!username.isNullOrBlank()) {
                prefs[Keys.USERNAME] = username.trim()
            }
        }
    }

    suspend fun clearSession() {
        val clientId = getOrCreateClientId()
        context.plexSessionDataStore.edit { prefs ->
            prefs.clear()
            prefs[Keys.CLIENT_ID] = clientId
        }
    }

    /**
     * Step 1 of official Plex.tv OAuth PIN sign-in flow.
     */
    suspend fun requestPin(): Result<PlexPinSession> = withContext(Dispatchers.IO) {
        runCatching {
            val clientId = getOrCreateClientId()
            val req = Request.Builder()
                .url("$PLEX_TV_BASE/api/v2/pins?strong=true")
                .post("".toRequestBody(null))
                .applyPlexHeaders(clientId)
                .build()

            httpClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Could not start Plex sign-in (HTTP ${resp.code}).")
                }
                val json = JSONObject(body)
                val pinId = json.optLong("id", -1L)
                val code = json.optString("code", "").trim()
                val expiresInSec = json.optLong("expiresIn", 300L).coerceAtLeast(60L)
                if (pinId <= 0L || code.isBlank()) {
                    throw IllegalStateException("Plex sign-in returned an invalid PIN response.")
                }
                val encodedClientId = URLEncoder.encode(clientId, Charsets.UTF_8.name())
                val encodedCode = URLEncoder.encode(code, Charsets.UTF_8.name())
                val encodedProduct = URLEncoder.encode(PLEX_PRODUCT_NAME, Charsets.UTF_8.name())
                val authUrl = "$PLEX_AUTH_APP_URL#?clientID=$encodedClientId&code=$encodedCode&context%5Bdevice%5D%5Bproduct%5D=$encodedProduct"
                PlexPinSession(
                    pinId = pinId,
                    code = code,
                    authUrl = authUrl,
                    expiresAtMs = System.currentTimeMillis() + expiresInSec * 1_000L
                )
            }
        }
    }

    /**
     * Step 2 of Plex.tv PIN flow: polls for the user's auth token once authorized in browser.
     */
    suspend fun pollPinForToken(pin: PlexPinSession): Result<String?> = withContext(Dispatchers.IO) {
        runCatching {
            val clientId = getOrCreateClientId()
            val encodedCode = URLEncoder.encode(pin.code, Charsets.UTF_8.name())
            val req = Request.Builder()
                .url("$PLEX_TV_BASE/api/v2/pins/${pin.pinId}?code=$encodedCode")
                .get()
                .applyPlexHeaders(clientId)
                .build()

            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    if (resp.code == 404) {
                        throw IllegalStateException("Plex sign-in session expired. Please try again.")
                    }
                    return@use null
                }
                val json = JSONObject(resp.body?.string().orEmpty())
                val token = json.optString("authToken", "").trim()
                token.takeIf { it.isNotBlank() && it != "null" }
            }
        }
    }

    suspend fun fetchAccountUsername(authToken: String): String = withContext(Dispatchers.IO) {
        runCatching {
            val clientId = getOrCreateClientId()
            val req = Request.Builder()
                .url("$PLEX_TV_BASE/api/v2/user")
                .get()
                .applyPlexHeaders(clientId, authToken)
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use ""
                val json = JSONObject(resp.body?.string().orEmpty())
                json.optString("username", "").ifBlank {
                    json.optString("title", "").ifBlank { json.optString("email", "") }
                }.trim()
            }
        }.getOrDefault("")
    }

    /**
     * Fetches the user's accessible Plex Media Servers via plex.tv resources API.
     */
    suspend fun discoverServers(authToken: String): Result<List<PlexServerResource>> = withContext(Dispatchers.IO) {
        runCatching {
            val clientId = getOrCreateClientId()
            val req = Request.Builder()
                .url("$PLEX_TV_BASE/api/v2/resources?includeHttps=1&includeRelay=1")
                .get()
                .applyPlexHeaders(clientId, authToken)
                .build()

            httpClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Could not list Plex servers (HTTP ${resp.code}).")
                }
                val array = JSONArray(body)
                buildList {
                    for (i in 0 until array.length()) {
                        val obj = array.optJSONObject(i) ?: continue
                        val provides = obj.optString("provides", "")
                        if (!provides.contains("server", ignoreCase = true)) continue
                        val name = obj.optString("name", "Plex Server").trim().ifBlank { "Plex Server" }
                        val machineId = obj.optString("clientIdentifier", "").trim()
                        val accessToken = obj.optString("accessToken", "").trim().ifBlank { authToken }
                        val owned = obj.optBoolean("owned", false)
                        val connArray = obj.optJSONArray("connections") ?: JSONArray()
                        val connections = buildList {
                            for (c in 0 until connArray.length()) {
                                val cObj = connArray.optJSONObject(c) ?: continue
                                val rawUri = cObj.optString("uri", "")
                                val safeUri = validateServerUrl(rawUri) ?: continue
                                add(
                                    PlexServerConnection(
                                        uri = safeUri,
                                        local = cObj.optBoolean("local", false),
                                        relay = cObj.optBoolean("relay", false)
                                    )
                                )
                            }
                        }
                        if (connections.isNotEmpty()) {
                            add(
                                PlexServerResource(
                                    name = name,
                                    clientIdentifier = machineId,
                                    accessToken = accessToken,
                                    owned = owned,
                                    connections = connections
                                )
                            )
                        }
                    }
                }.sortedByDescending { it.owned }
            }
        }
    }

    /**
     * Tests candidate server connections in priority order (direct HTTPS -> local -> remote -> relay)
     * and returns the first reachable server base URL.
     */
    suspend fun resolveBestConnection(server: PlexServerResource): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val clientId = getOrCreateClientId()
            val probeClient = httpClient.newBuilder()
                .connectTimeout(4, TimeUnit.SECONDS)
                .readTimeout(4, TimeUnit.SECONDS)
                .build()

            val ordered = server.connections.sortedWith(
                compareBy<PlexServerConnection>(
                    { it.relay },
                    { !it.uri.startsWith("https://", ignoreCase = true) },
                    { !it.local }
                )
            )

            for (conn in ordered) {
                val safeUrl = validateServerUrl(conn.uri) ?: continue
                val ok = runCatching {
                    val req = Request.Builder()
                        .url("$safeUrl/library/sections")
                        .get()
                        .applyPlexHeaders(clientId, server.accessToken)
                        .build()
                    probeClient.newCall(req).execute().use { resp ->
                        resp.isSuccessful
                    }
                }.getOrDefault(false)
                if (ok) {
                    return@runCatching safeUrl
                }
            }

            // Fallback to the first validated HTTPS or direct URI if probe timed out on slow WAN
            ordered.firstOrNull()?.uri
                ?: throw IllegalStateException("Could not reach ${server.name}. Check your network connection.")
        }
    }

    /**
     * Verifies a manually entered Plex Server URL + X-Plex-Token and returns server metadata.
     */
    suspend fun verifyDirectServer(rawUrl: String, rawToken: String): Result<VerifiedDirectServer> =
        withContext(Dispatchers.IO) {
            runCatching {
                val safeUrl = validateServerUrl(rawUrl)
                    ?: throw IllegalArgumentException("Enter a valid http:// or https:// Plex server URL (for example http://192.168.1.10:32400).")
                val token = rawToken.trim()
                if (token.isBlank()) {
                    throw IllegalArgumentException("Enter your X-Plex-Token to authenticate with the server.")
                }
                val clientId = getOrCreateClientId()

                // Verify token works against /library/sections first
                val sectionsReq = Request.Builder()
                    .url("$safeUrl/library/sections")
                    .get()
                    .applyPlexHeaders(clientId, token)
                    .build()
                httpClient.newCall(sectionsReq).execute().use { resp ->
                    if (resp.code == 401 || resp.code == 403) {
                        throw IllegalStateException("Plex rejected the token (HTTP ${resp.code}). Verify your X-Plex-Token.")
                    }
                    if (!resp.isSuccessful) {
                        throw IllegalStateException("Could not connect to Plex server (HTTP ${resp.code}).")
                    }
                }

                // Fetch friendly server name & machineIdentifier from root /
                var serverName = Uri.parse(safeUrl).host ?: "Plex Server"
                var machineId = ""
                runCatching {
                    val rootReq = Request.Builder()
                        .url("$safeUrl/")
                        .get()
                        .applyPlexHeaders(clientId, token)
                        .build()
                    httpClient.newCall(rootReq).execute().use { resp ->
                        if (resp.isSuccessful) {
                            val mc = JSONObject(resp.body?.string().orEmpty())
                                .optJSONObject("MediaContainer")
                            val friendly = mc?.optString("friendlyName", "")?.trim().orEmpty()
                            if (friendly.isNotBlank()) serverName = friendly
                            machineId = mc?.optString("machineIdentifier", "")?.trim().orEmpty()
                        }
                    }
                }

                VerifiedDirectServer(
                    serverName = serverName,
                    baseUrl = safeUrl,
                    machineId = machineId,
                    token = token
                )
            }
        }

    data class VerifiedDirectServer(
        val serverName: String,
        val baseUrl: String,
        val machineId: String,
        val token: String
    )

    companion object {
        const val PLEX_TV_BASE = "https://plex.tv"
        const val PLEX_AUTH_APP_URL = "https://app.plex.tv/auth"
        const val PLEX_PRODUCT_NAME = "Gonk Music"
        const val PLEX_VERSION = "1.0"

        /**
         * Validates and normalizes a user-supplied or discovered Plex server URL.
         * Strictly permits only http:// or https:// schemes with a non-blank host,
         * rejects embedded userinfo credentials, and strips query/fragment/trailing slashes.
         */
        fun validateServerUrl(raw: String): String? {
            val trimmed = raw.trim()
            if (trimmed.isBlank()) return null
            val lower = trimmed.lowercase(Locale.US)
            if (!lower.startsWith("http://") && !lower.startsWith("https://")) {
                return null
            }
            val parsed = trimmed.toHttpUrlOrNull() ?: return null
            if (parsed.host.isBlank()) return null
            if (parsed.username.isNotBlank() || parsed.password.isNotBlank()) return null

            val clean = parsed.newBuilder()
                .query(null)
                .fragment(null)
                .build()
                .toString()
                .trimEnd('/')
            return clean.takeIf { it.isNotBlank() }
        }

        internal fun Request.Builder.applyPlexHeaders(
            clientId: String,
            token: String? = null
        ): Request.Builder {
            header("Accept", "application/json")
            header("X-Plex-Product", PLEX_PRODUCT_NAME)
            header("X-Plex-Version", PLEX_VERSION)
            header("X-Plex-Client-Identifier", clientId.ifBlank { "kern-music-android" })
            header("X-Plex-Platform", "Android")
            header("X-Plex-Device", "Android")
            if (!token.isNullOrBlank()) {
                header("X-Plex-Token", token)
            }
            return this
        }

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }
}

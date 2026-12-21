package com.example.subsonic

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.net.URI
import java.security.MessageDigest
import java.security.SecureRandom

private val Context.subsonicAuthDataStore by preferencesDataStore(name = "subsonic_session_prefs")

/**
 * Stores Subsonic / Navidrome server credentials privately in app-private DataStore and
 * generates salted MD5 auth tokens (`t = md5(password + salt)`) per the official Subsonic v1.16.1
 * specification so raw passwords are never sent in request query strings.
 */
class SubsonicAuthManager(private val context: Context) {

    private object Keys {
        val SERVER_URL = stringPreferencesKey("server_url")
        val USERNAME = stringPreferencesKey("username")
        val PASSWORD = stringPreferencesKey("password")
        val SERVER_TYPE = stringPreferencesKey("server_type")
        val SERVER_VERSION = stringPreferencesKey("server_version")
        val OPEN_SUBSONIC = booleanPreferencesKey("open_subsonic")
    }

    val sessionFlow: Flow<SubsonicSession> = context.subsonicAuthDataStore.data.map { prefs ->
        SubsonicSession(
            serverUrl = prefs[Keys.SERVER_URL].orEmpty(),
            username = prefs[Keys.USERNAME].orEmpty(),
            password = prefs[Keys.PASSWORD].orEmpty(),
            serverType = prefs[Keys.SERVER_TYPE].orEmpty(),
            serverVersion = prefs[Keys.SERVER_VERSION].orEmpty(),
            openSubsonic = prefs[Keys.OPEN_SUBSONIC] ?: false
        )
    }

    suspend fun saveSession(session: SubsonicSession) {
        context.subsonicAuthDataStore.edit { prefs ->
            prefs[Keys.SERVER_URL] = session.serverUrl
            prefs[Keys.USERNAME] = session.username
            prefs[Keys.PASSWORD] = session.password
            prefs[Keys.SERVER_TYPE] = session.serverType
            prefs[Keys.SERVER_VERSION] = session.serverVersion
            prefs[Keys.OPEN_SUBSONIC] = session.openSubsonic
        }
    }

    suspend fun clearSession() {
        context.subsonicAuthDataStore.edit { prefs ->
            prefs.clear()
        }
    }

    companion object {
        const val API_VERSION = "1.16.1"
        const val CLIENT_NAME = "GonkMusic"
        private val secureRandom = SecureRandom()

        /**
         * Validates and normalizes a Subsonic / Navidrome server URL.
         * Accepts http:// (for LAN/self-hosted instances) or https:// and strips trailing `/rest` or `/`.
         */
        fun normalizeServerUrl(rawInput: String): String? {
            val trimmed = rawInput.trim()
            if (trimmed.isBlank()) return null
            val withScheme = if (trimmed.startsWith("http://", ignoreCase = true) ||
                trimmed.startsWith("https://", ignoreCase = true)
            ) {
                trimmed
            } else {
                "https://$trimmed"
            }
            val uri = runCatching { URI(withScheme) }.getOrNull() ?: return null
            val scheme = uri.scheme?.lowercase() ?: return null
            if (scheme != "http" && scheme != "https") return null
            if (uri.host.isNullOrBlank()) return null

            var cleaned = withScheme.trimEnd('/')
            if (cleaned.endsWith("/rest", ignoreCase = true)) {
                cleaned = cleaned.dropLast(5).trimEnd('/')
            }
            return cleaned
        }

        /**
         * Generates a salted MD5 Subsonic auth token pair `(salt, token)`.
         */
        fun generateAuthToken(password: String): Pair<String, String> {
            val saltBytes = ByteArray(8)
            secureRandom.nextBytes(saltBytes)
            val salt = saltBytes.joinToString("") { "%02x".format(it) }
            val token = md5Hex(password + salt)
            return salt to token
        }

        /**
         * Deterministic salted token for stable cacheable URLs (cover art / stream) scoped to a key,
         * still using Subsonic salted MD5 without exposing raw passwords in URLs.
         */
        fun generateStableAuthToken(password: String, scopeKey: String): Pair<String, String> {
            val salt = md5Hex("gonk:$scopeKey").take(12)
            val token = md5Hex(password + salt)
            return salt to token
        }

        private fun md5Hex(input: String): String {
            val digest = MessageDigest.getInstance("MD5").digest(input.toByteArray(Charsets.UTF_8))
            return digest.joinToString("") { "%02x".format(it) }
        }
    }
}

package com.example.ytmusic

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.security.MessageDigest

private val Context.ytMusicDataStore by preferencesDataStore(name = "ytmusic_session_prefs")

/**
 * Manages optional YouTube Music session cookies and proxy/base URL configuration.
 * No user-supplied YouTube Data API key is required.
 */
class YtMusicAuthManager(private val context: Context) {

    private object Keys {
        val RAW_COOKIE = stringPreferencesKey("ytmusic_raw_cookie")
        val BASE_URL = stringPreferencesKey("ytmusic_base_url")
        val ACCOUNT_NAME = stringPreferencesKey("ytmusic_account_name")
    }

    val sessionFlow: Flow<YtMusicSession> = context.ytMusicDataStore.data.map { prefs ->
        YtMusicSession(
            rawCookie = prefs[Keys.RAW_COOKIE].orEmpty(),
            baseUrl = prefs[Keys.BASE_URL].orEmpty().ifBlank { YtMusicSession.DEFAULT_BASE_URL },
            accountName = prefs[Keys.ACCOUNT_NAME].orEmpty()
        )
    }

    suspend fun currentSession(): YtMusicSession = sessionFlow.first()

    suspend fun saveCookies(rawCookie: String): Result<YtMusicSession> {
        val trimmed = rawCookie.trim()
        if (trimmed.isBlank()) {
            return Result.failure(IllegalArgumentException("Paste your music.youtube.com Cookie header string."))
        }
        val sapisid = YtMusicSession.extractSapisidFromCookie(trimmed)
        if (sapisid.isNullOrBlank()) {
            return Result.failure(
                IllegalArgumentException(
                    "Cookie string is missing SAPISID (or __Secure-3PAPISID). Copy the full Cookie header from music.youtube.com."
                )
            )
        }
        context.ytMusicDataStore.edit { prefs ->
            prefs[Keys.RAW_COOKIE] = trimmed
        }
        return Result.success(currentSession())
    }

    suspend fun clearCookies() {
        context.ytMusicDataStore.edit { prefs ->
            prefs.remove(Keys.RAW_COOKIE)
            prefs.remove(Keys.ACCOUNT_NAME)
        }
    }

    suspend fun saveBaseUrl(baseUrl: String) {
        val normalized = baseUrl.trim().trimEnd('/').ifBlank { YtMusicSession.DEFAULT_BASE_URL }
        context.ytMusicDataStore.edit { prefs ->
            prefs[Keys.BASE_URL] = normalized
        }
    }

    suspend fun updateAccountName(name: String) {
        context.ytMusicDataStore.edit { prefs ->
            prefs[Keys.ACCOUNT_NAME] = name
        }
    }

    companion object {
        /**
         * Builds the YouTube Music SAPISIDHASH Authorization header:
         * `SAPISIDHASH <unix_timestamp_sec>_<sha1_hex("<ts> <sapisid> <origin>")>`
         */
        fun computeSapisidHash(
            sapisid: String,
            origin: String = YtMusicSession.ORIGIN,
            timestampSec: Long = System.currentTimeMillis() / 1000L
        ): String {
            val payload = "$timestampSec $sapisid $origin"
            val digest = MessageDigest.getInstance("SHA-1")
                .digest(payload.toByteArray(Charsets.UTF_8))
            val hex = digest.joinToString("") { "%02x".format(it) }
            return "SAPISIDHASH ${timestampSec}_$hex"
        }

        fun buildAuthHeaders(
            session: YtMusicSession,
            origin: String = YtMusicSession.ORIGIN,
            timestampSec: Long = System.currentTimeMillis() / 1000L
        ): Map<String, String> {
            val headers = mutableMapOf<String, String>()
            val sapisid = session.sapisid
            if (session.rawCookie.isNotBlank() && !sapisid.isNullOrBlank()) {
                headers["Cookie"] = session.rawCookie
                headers["Authorization"] = computeSapisidHash(
                    sapisid = sapisid,
                    origin = origin,
                    timestampSec = timestampSec
                )
            }
            return headers
        }
    }
}

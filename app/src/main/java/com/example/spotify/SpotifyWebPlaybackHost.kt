package com.example.spotify

import android.annotation.SuppressLint
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/**
 * Callback events emitted from the Spotify Web Playback SDK running inside the secure WebView host.
 */
sealed interface SpotifySdkEvent {
    data class Ready(val deviceId: String) : SpotifySdkEvent
    data class NotReady(val deviceId: String) : SpotifySdkEvent
    data class PlayerStateChanged(
        val trackUri: String?,
        val trackName: String?,
        val artistName: String?,
        val albumName: String?,
        val albumArtUrl: String?,
        val isPlaying: Boolean,
        val positionMs: Long,
        val durationMs: Long,
        val volumePercent: Int
    ) : SpotifySdkEvent
    data class Error(val category: String, val message: String) : SpotifySdkEvent
}

@Stable
class SpotifyWebSdkController {
    private val mainHandler = Handler(Looper.getMainLooper())
    internal var webView: WebView? = null

    fun activateElement() {
        evalJs("window.__kernSpotify && window.__kernSpotify.activateElement();")
    }

    fun togglePlay() {
        evalJs("window.__kernSpotify && window.__kernSpotify.togglePlay();")
    }

    fun pause() {
        evalJs("window.__kernSpotify && window.__kernSpotify.pause();")
    }

    fun resume() {
        evalJs("window.__kernSpotify && window.__kernSpotify.resume();")
    }

    fun previousTrack() {
        evalJs("window.__kernSpotify && window.__kernSpotify.previousTrack();")
    }

    fun nextTrack() {
        evalJs("window.__kernSpotify && window.__kernSpotify.nextTrack();")
    }

    fun seek(positionMs: Long) {
        val safePos = positionMs.coerceAtLeast(0L)
        evalJs("window.__kernSpotify && window.__kernSpotify.seek($safePos);")
    }

    fun setVolume(volumePercent: Int) {
        val ratio = (volumePercent.coerceIn(0, 100) / 100.0)
        evalJs("window.__kernSpotify && window.__kernSpotify.setVolume($ratio);")
    }

    fun setAudioQualityPreference(qualityKey: String) {
        val quoted = org.json.JSONObject.quote(qualityKey)
        evalJs("window.__kernSpotify && window.__kernSpotify.setAudioQuality($quoted);")
    }

    fun reconnect() {
        evalJs("window.__kernSpotify && window.__kernSpotify.reconnect();")
    }

    fun disconnect() {
        evalJs("window.__kernSpotify && window.__kernSpotify.disconnect();")
    }

    @Volatile
    private var lastWebViewActive: Boolean? = null

    fun setWebViewActive(active: Boolean) {
        if (lastWebViewActive == active) return
        lastWebViewActive = active
        mainHandler.post {
            val view = webView ?: return@post
            runCatching {
                if (active) {
                    view.onResume()
                    view.resumeTimers()
                } else {
                    view.onPause()
                }
            }
        }
    }

    private fun evalJs(script: String) {
        mainHandler.post {
            webView?.evaluateJavascript(script, null)
        }
    }

    companion object {
        /**
         * Spotify's Web Playback SDK explicitly blocks mobile Android User-Agents.
         * Using a standard desktop Chrome UA enables the in-app Chromium/Widevine audio engine
         * inside Android WebView so playback stays natively inside Gonk Music instead of
         * falling back to the external Spotify Android app.
         */
        const val DESKTOP_CHROME_USER_AGENT =
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
    }
}

/**
 * Headless Android WebView host loading `https://sdk.scdn.co/spotify-player.js`
 * and registering Gonk Music as an in-app Spotify Connect Web Playback SDK device once authenticated.
 *
 * Security hardening:
 * - Only grants Widevine DRM (`RESOURCE_PROTECTED_MEDIA_ID`) to trusted Spotify origins.
 * - Blocks navigation away from Spotify SDK domains via `shouldOverrideUrlLoading`.
 * - Requests fresh OAuth access tokens dynamically via Kotlin bridge rather than embedding tokens in URLs.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun SpotifyWebPlaybackHost(
    isAuthenticated: Boolean,
    controller: SpotifyWebSdkController,
    onProvideToken: (callback: (String) -> Unit) -> Unit,
    onSdkEvent: (SpotifySdkEvent) -> Unit,
    modifier: Modifier = Modifier
) {
    if (!isAuthenticated) {
        DisposableEffect(Unit) {
            controller.disconnect()
            controller.webView = null
            onDispose {}
        }
        return
    }

    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val json = remember { Json { ignoreUnknownKeys = true } }
    val currentProvideToken by rememberUpdatedState(onProvideToken)
    val currentSdkEvent by rememberUpdatedState(onSdkEvent)

    AndroidView(
        factory = { context ->
            WebView(context).apply {
                val webView = this
                CookieManager.getInstance().apply {
                    setAcceptCookie(true)
                    setAcceptThirdPartyCookies(webView, true)
                }
                settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    databaseEnabled = true
                    mediaPlaybackRequiresUserGesture = false
                    javaScriptCanOpenWindowsAutomatically = false
                    userAgentString = SpotifyWebSdkController.DESKTOP_CHROME_USER_AGENT
                    mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    allowFileAccess = false
                    allowContentAccess = false
                }
                webChromeClient = object : WebChromeClient() {
                    override fun onPermissionRequest(request: PermissionRequest) {
                        val originHost = request.origin?.host.orEmpty().lowercase()
                        val isTrustedOrigin = originHost == "sdk.scdn.co" ||
                            originHost.endsWith(".scdn.co") ||
                            originHost.endsWith(".spotify.com") ||
                            originHost == "spotify.com"
                        val drmResources = request.resources.filter {
                            it == PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID
                        }.toTypedArray()

                        if (isTrustedOrigin && drmResources.isNotEmpty()) {
                            request.grant(drmResources)
                        } else {
                            request.deny()
                        }
                    }
                }
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                        val host = request?.url?.host.orEmpty().lowercase()
                        val scheme = request?.url?.scheme.orEmpty().lowercase()
                        val allowed = scheme == "https" && (
                            host == "sdk.scdn.co" ||
                                host.endsWith(".scdn.co") ||
                                host.endsWith(".spotify.com")
                            )
                        return !allowed
                    }
                }
                val jsBridge = SpotifyJsBridge(
                    mainHandler = mainHandler,
                    json = json,
                    controller = controller,
                    onProvideToken = { cb -> currentProvideToken(cb) },
                    onSdkEvent = { event -> currentSdkEvent(event) }
                )
                addJavascriptInterface(jsBridge, "KernSpotifyBridge")
                controller.webView = this
                loadDataWithBaseURL(
                    "https://sdk.scdn.co/",
                    SPOTIFY_PLAYER_HTML,
                    "text/html",
                    "UTF-8",
                    null
                )
            }
        },
        onRelease = { view ->
            controller.disconnect()
            controller.webView = null
            view.removeJavascriptInterface("KernSpotifyBridge")
            view.stopLoading()
            view.destroy()
        },
        // Keep tiny non-zero alpha so Android WebView never pauses JS timers/audio rendering
        modifier = modifier
            .size(1.dp)
            .alpha(0.01f)
    )
}

private class SpotifyJsBridge(
    private val mainHandler: Handler,
    private val json: Json,
    private val controller: SpotifyWebSdkController,
    private val onProvideToken: (callback: (String) -> Unit) -> Unit,
    private val onSdkEvent: (SpotifySdkEvent) -> Unit
) {
    @JavascriptInterface
    fun requestToken() {
        onProvideToken { token ->
            val quotedToken = org.json.JSONObject.quote(token)
            mainHandler.post {
                controller.webView?.evaluateJavascript(
                    "window.__kernResolveToken && window.__kernResolveToken($quotedToken);",
                    null
                )
            }
        }
    }

    @JavascriptInterface
    fun onReady(deviceId: String) {
        val cleaned = deviceId.trim()
        if (cleaned.isNotBlank()) {
            mainHandler.post { onSdkEvent(SpotifySdkEvent.Ready(cleaned)) }
        }
    }

    @JavascriptInterface
    fun onNotReady(deviceId: String) {
        mainHandler.post { onSdkEvent(SpotifySdkEvent.NotReady(deviceId.trim())) }
    }

    @JavascriptInterface
    fun onSdkError(category: String, message: String) {
        val friendly = when (category) {
            "account_error" -> "Spotify Premium is required for in-app playback via the Web Playback SDK."
            "authentication_error" -> "Spotify authentication error. Try reconnecting your account in Settings."
            "initialization_error" -> "In-app Spotify player could not initialize DRM audio on this device: $message"
            "autoplay_failed" -> "Tap Play again to activate in-app Spotify audio."
            else -> message.ifBlank { "In-app Spotify playback error." }
        }
        mainHandler.post { onSdkEvent(SpotifySdkEvent.Error(category, friendly)) }
    }

    @JavascriptInterface
    fun onStateChanged(stateJson: String) {
        runCatching {
            val obj = json.parseToJsonElement(stateJson).jsonObject
            val event = SpotifySdkEvent.PlayerStateChanged(
                trackUri = obj["uri"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() },
                trackName = obj["name"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() },
                artistName = obj["artists"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() },
                albumName = obj["album"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() },
                albumArtUrl = obj["artUrl"]?.jsonPrimitive?.content?.takeIf { it.startsWith("https://") },
                isPlaying = !(obj["paused"]?.jsonPrimitive?.booleanOrNull ?: true),
                positionMs = obj["position"]?.jsonPrimitive?.longOrNull ?: 0L,
                durationMs = obj["duration"]?.jsonPrimitive?.longOrNull ?: 0L,
                volumePercent = (((obj["volume"]?.jsonPrimitive?.doubleOrNull ?: 0.85) * 100.0).toInt()).coerceIn(0, 100)
            )
            mainHandler.post { onSdkEvent(event) }
        }
    }
}

private const val SPOTIFY_PLAYER_HTML = """
<!DOCTYPE html>
<html>
<head>
  <meta charset="utf-8" />
  <title>Gonk Music Spotify Player</title>
</head>
<body>
<script>
  (function() {
    var pendingTokenCallbacks = [];
    var player = null;
    var currentVolume = 0.85;

    window.__kernResolveToken = function(token) {
      var list = pendingTokenCallbacks.slice();
      pendingTokenCallbacks = [];
      for (var i = 0; i < list.length; i++) {
        try { list[i](token); } catch (e) {}
      }
    };

    function activateAudio() {
      if (player && typeof player.activateElement === 'function') {
        try { player.activateElement(); } catch (e) {}
      }
    }

    function initPlayer() {
      if (typeof Spotify === 'undefined' || !Spotify.Player) return;
      try {
        if (player) {
          try { player.disconnect(); } catch (e) {}
        }
        player = new Spotify.Player({
          name: 'Gonk Music',
          getOAuthToken: function(cb) {
            pendingTokenCallbacks.push(cb);
            if (window.KernSpotifyBridge) {
              window.KernSpotifyBridge.requestToken();
            }
          },
          volume: currentVolume
        });

        player.addListener('ready', function(data) {
          activateAudio();
          if (window.KernSpotifyBridge && data && data.device_id) {
            window.KernSpotifyBridge.onReady(data.device_id);
          }
        });

        player.addListener('not_ready', function(data) {
          if (window.KernSpotifyBridge && data && data.device_id) {
            window.KernSpotifyBridge.onNotReady(data.device_id);
          }
        });

        player.addListener('autoplay_failed', function() {
          activateAudio();
          if (window.KernSpotifyBridge) {
            window.KernSpotifyBridge.onSdkError('autoplay_failed', 'Autoplay blocked by browser policy');
          }
        });

        player.addListener('initialization_error', function(err) {
          if (window.KernSpotifyBridge) {
            window.KernSpotifyBridge.onSdkError('initialization_error', (err && err.message) || 'Initialization failed');
          }
        });

        player.addListener('authentication_error', function(err) {
          if (window.KernSpotifyBridge) {
            window.KernSpotifyBridge.onSdkError('authentication_error', (err && err.message) || 'Authentication failed');
          }
        });

        player.addListener('account_error', function(err) {
          if (window.KernSpotifyBridge) {
            window.KernSpotifyBridge.onSdkError('account_error', (err && err.message) || 'Spotify Premium required');
          }
        });

        player.addListener('playback_error', function(err) {
          if (window.KernSpotifyBridge) {
            window.KernSpotifyBridge.onSdkError('playback_error', (err && err.message) || 'Playback error');
          }
        });

        player.addListener('player_state_changed', function(state) {
          if (!state || !window.KernSpotifyBridge) return;
          var track = state.track_window && state.track_window.current_track;
          var artists = [];
          if (track && track.artists) {
            for (var i = 0; i < track.artists.length; i++) {
              if (track.artists[i] && track.artists[i].name) artists.push(track.artists[i].name);
            }
          }
          var artUrl = '';
          if (track && track.album && track.album.images && track.album.images.length > 0) {
            artUrl = track.album.images[0].url || '';
          }
          var emitState = function(vol) {
            window.KernSpotifyBridge.onStateChanged(JSON.stringify({
              uri: track ? (track.uri || '') : '',
              name: track ? (track.name || '') : '',
              artists: artists.join(', '),
              album: track && track.album ? (track.album.name || '') : '',
              artUrl: artUrl,
              paused: !!state.paused,
              position: state.position || 0,
              duration: state.duration || (track ? (track.duration_ms || 0) : 0),
              volume: vol
            }));
          };
          player.getVolume().then(function(vol) {
            currentVolume = vol;
            emitState(vol);
          }).catch(function() {
            emitState(currentVolume);
          });
        });

        player.connect();
      } catch (e) {
        if (window.KernSpotifyBridge) {
          window.KernSpotifyBridge.onSdkError('initialization_error', String(e));
        }
      }
    }

    window.onSpotifyWebPlaybackSDKReady = function() {
      initPlayer();
    };

    window.__kernSpotify = {
      activateElement: function() { activateAudio(); },
      togglePlay: function() { activateAudio(); if (player) player.togglePlay(); },
      pause: function() { if (player) player.pause(); },
      resume: function() { activateAudio(); if (player) player.resume(); },
      previousTrack: function() { activateAudio(); if (player) player.previousTrack(); },
      nextTrack: function() { activateAudio(); if (player) player.nextTrack(); },
      seek: function(ms) { if (player) player.seek(ms); },
      setVolume: function(v) {
        currentVolume = v;
        if (player) player.setVolume(v);
      },
      setAudioQuality: function(q) {
        window.__kernSpotifyQuality = q;
      },
      reconnect: function() {
        initPlayer();
      },
      disconnect: function() {
        if (player) {
          try { player.disconnect(); } catch (e) {}
          player = null;
        }
      }
    };
  })();
</script>
<script src="https://sdk.scdn.co/spotify-player.js" async></script>
</body>
</html>
"""

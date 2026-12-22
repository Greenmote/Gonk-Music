package com.example.ytmusic

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.View
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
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

/**
 * Events emitted from the hidden YouTube IFrame Player API host.
 */
sealed interface YtMusicWebPlayerEvent {
    data object Ready : YtMusicWebPlayerEvent
    data class StateChanged(
        val isPlaying: Boolean,
        val isBuffering: Boolean,
        val isEnded: Boolean,
        val positionMs: Long,
        val durationMs: Long
    ) : YtMusicWebPlayerEvent
    data class Error(val code: Int, val message: String) : YtMusicWebPlayerEvent
}

/**
 * Controls the embedded YouTube IFrame Player used as a full-length playback fallback
 * whenever YouTube enforces the ~1 MB (1:04) PO-token cutoff on direct `googlevideo.com` URLs.
 */
@Stable
class YtMusicWebPlayerController {
    private val mainHandler = Handler(Looper.getMainLooper())
    internal var webView: BackgroundAudioWebView? = null

    @Volatile
    private var isReady: Boolean = false

    @Volatile
    private var allowBackgroundAudio: Boolean = false

    @Volatile
    private var lastLoadedVideoId: String? = null

    @Volatile
    private var pendingVideoId: String? = null

    @Volatile
    private var pendingStartSec: Double = 0.0

    @Volatile
    private var pendingPrecacheVideoId: String? = null

    @Volatile
    private var pollingEnabled: Boolean = true

    private var pendingSeekRunnable: Runnable? = null

    fun setBackgroundAudioEnabled(enabled: Boolean) {
        if (allowBackgroundAudio == enabled && webView?.allowBackgroundAudio == enabled) return
        allowBackgroundAudio = enabled
        mainHandler.post {
            val view = webView ?: return@post
            val wasEnabled = view.allowBackgroundAudio
            view.allowBackgroundAudio = enabled
            if (enabled && !wasEnabled) {
                runCatching {
                    view.onResume()
                    view.resumeTimers()
                }
            }
        }
    }

    internal fun markReady() {
        isReady = true
        evalJs("window.__gonkYt && window.__gonkYt.setPollingEnabled($pollingEnabled);")
        val pending = pendingVideoId
        val startSec = pendingStartSec
        if (!pending.isNullOrBlank()) {
            pendingVideoId = null
            pendingStartSec = 0.0
            lastLoadedVideoId = pending
            val quoted = org.json.JSONObject.quote(pending)
            evalJs("window.__gonkYt && window.__gonkYt.loadAndPlay($quoted, $startSec);")
        }
        val pendingPrecache = pendingPrecacheVideoId
        if (!pendingPrecache.isNullOrBlank()) {
            pendingPrecacheVideoId = null
            val quoted = org.json.JSONObject.quote(pendingPrecache)
            evalJs("window.__gonkYt && window.__gonkYt.precacheNext($quoted);")
        }
    }

    internal fun markReset() {
        isReady = false
        lastLoadedVideoId = null
    }

    @Volatile
    private var loadedPlaylistIds: List<String> = emptyList()

    fun loadPlaylist(videoIds: List<String>, startIndex: Int = 0) {
        val clean = videoIds.map { it.trim() }.filter { it.isNotEmpty() }
        if (clean.isEmpty()) return
        val safeIdx = startIndex.coerceIn(0, clean.lastIndex)
        if (!isReady || webView == null) {
            pendingVideoId = clean[safeIdx]
            pendingStartSec = 0.0
            loadedPlaylistIds = emptyList()
            return
        }
        if (loadedPlaylistIds == clean) {
            lastLoadedVideoId = clean[safeIdx]
            evalJs("window.__gonkYt && window.__gonkYt.playVideoAt($safeIdx);")
            return
        }
        loadedPlaylistIds = clean
        lastLoadedVideoId = clean[safeIdx]
        val arrJson = org.json.JSONArray(clean).toString()
        evalJs("window.__gonkYt && window.__gonkYt.loadPlaylist($arrJson, $safeIdx);")
    }

    fun isInLoadedPlaylist(videoId: String): Boolean = loadedPlaylistIds.contains(videoId.trim())

    fun nextVideo() {
        evalJs("window.__gonkYt && window.__gonkYt.nextVideo();")
    }

    fun previousVideo() {
        evalJs("window.__gonkYt && window.__gonkYt.previousVideo();")
    }

    fun loadAndPlay(videoId: String, startPositionMs: Long = 0L) {
        val safeId = videoId.trim()
        if (safeId.isEmpty()) return
        val startSec = (startPositionMs.coerceAtLeast(0L)) / 1000.0
        if (!isReady || webView == null) {
            pendingVideoId = safeId
            pendingStartSec = startSec
            return
        }
        loadedPlaylistIds = emptyList()
        lastLoadedVideoId = safeId
        val quoted = org.json.JSONObject.quote(safeId)
        evalJs("window.__gonkYt && window.__gonkYt.loadAndPlay($quoted, $startSec);")
    }

    fun precacheNext(videoId: String) {
        val safeId = videoId.trim()
        if (safeId.isEmpty()) return
        if (!isReady || webView == null) {
            pendingPrecacheVideoId = safeId
            return
        }
        val quoted = org.json.JSONObject.quote(safeId)
        evalJs("window.__gonkYt && window.__gonkYt.precacheNext($quoted);")
    }

    fun clearPrecache() {
        pendingPrecacheVideoId = null
        evalJs("window.__gonkYt && window.__gonkYt.clearPrecache();")
    }

    fun resumeOrReload(videoId: String, positionMs: Long) {
        val safeId = videoId.trim()
        if (safeId.isEmpty()) return
        if (!isReady || webView == null || lastLoadedVideoId != safeId) {
            loadAndPlay(safeId, positionMs)
        } else {
            play()
        }
    }

    fun play() {
        evalJs("window.__gonkYt && window.__gonkYt.play();")
    }

    fun pause() {
        evalJs("window.__gonkYt && window.__gonkYt.pause();")
    }

    fun seekTo(positionMs: Long) {
        val seconds = (positionMs.coerceAtLeast(0L)) / 1000.0
        pendingSeekRunnable?.let { mainHandler.removeCallbacks(it) }
        val runnable = Runnable {
            pendingSeekRunnable = null
            webView?.evaluateJavascript("window.__gonkYt && window.__gonkYt.seekTo($seconds);", null)
        }
        pendingSeekRunnable = runnable
        mainHandler.postDelayed(runnable, SEEK_DEBOUNCE_MS)
    }

    fun stop() {
        pendingSeekRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingSeekRunnable = null
        pendingVideoId = null
        pendingStartSec = 0.0
        lastLoadedVideoId = null
        evalJs("window.__gonkYt && window.__gonkYt.stop();")
    }

    fun setWebViewActive(active: Boolean) {
        mainHandler.post {
            val view = webView ?: return@post
            view.allowBackgroundAudio = allowBackgroundAudio
            runCatching {
                if (active || allowBackgroundAudio) {
                    view.onResume()
                    view.resumeTimers()
                } else {
                    view.onPause()
                }
            }
        }
    }

    fun setPollingEnabled(enabled: Boolean) {
        pollingEnabled = enabled
        if (!isReady || webView == null) return
        evalJs("window.__gonkYt && window.__gonkYt.setPollingEnabled($enabled);")
    }

    private fun evalJs(script: String) {
        mainHandler.post {
            webView?.evaluateJavascript(script, null)
        }
    }

    companion object {
        private const val SEEK_DEBOUNCE_MS = 120L
    }
}

internal class BackgroundAudioWebView(context: Context) : WebView(context) {
    @Volatile
    var allowBackgroundAudio: Boolean = false

    override fun onWindowVisibilityChanged(visibility: Int) {
        if (allowBackgroundAudio && visibility != View.VISIBLE) {
            super.onWindowVisibilityChanged(View.VISIBLE)
        } else {
            super.onWindowVisibilityChanged(visibility)
        }
    }
}

private class GonkYtBridge(
    private val controller: YtMusicWebPlayerController,
    private val onEvent: (YtMusicWebPlayerEvent) -> Unit
) {
    @JavascriptInterface
    fun onReady() {
        android.util.Log.i("YtMusicWebPlayer", "YouTube IFrame player ready")
        controller.markReady()
        onEvent(YtMusicWebPlayerEvent.Ready)
    }

    @JavascriptInterface
    fun onState(
        isPlaying: Boolean,
        isBuffering: Boolean,
        isEnded: Boolean,
        positionMs: Long,
        durationMs: Long
    ) {
        onEvent(
            YtMusicWebPlayerEvent.StateChanged(
                isPlaying = isPlaying,
                isBuffering = isBuffering,
                isEnded = isEnded,
                positionMs = positionMs.coerceAtLeast(0L),
                durationMs = durationMs.coerceAtLeast(0L)
            )
        )
    }

    @JavascriptInterface
    fun onError(code: Int) {
        android.util.Log.w("YtMusicWebPlayer", "YouTube IFrame player error code=$code")
        val msg = when (code) {
            2 -> "Invalid YouTube video ID."
            5 -> "HTML5 player error."
            100 -> "Track not found or removed."
            101, 150 -> "Track cannot be played in embedded player."
            else -> "YouTube player error ($code)."
        }
        onEvent(YtMusicWebPlayerEvent.Error(code, msg))
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun YtMusicWebPlayerHost(
    enabled: Boolean,
    controller: YtMusicWebPlayerController,
    onEvent: (YtMusicWebPlayerEvent) -> Unit
) {
    if (!enabled) return

    val currentOnEvent by rememberUpdatedState(onEvent)

    val bridge = remember(controller) {
        GonkYtBridge(controller) { event -> currentOnEvent(event) }
    }

    DisposableEffect(controller) {
        onDispose {
            controller.stop()
            controller.markReset()
            controller.webView?.apply {
                removeJavascriptInterface("GonkYtBridge")
                destroy()
            }
            controller.webView = null
        }
    }

    AndroidView(
        modifier = Modifier
            .size(1.dp)
            .alpha(0.01f),
        factory = { ctx ->
            BackgroundAudioWebView(ctx).apply {
                controller.webView = this
                val appOrigin = "https://${ctx.packageName}/"
                CookieManager.getInstance().setAcceptCookie(true)
                CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    loadsImagesAutomatically = true
                    mediaPlaybackRequiresUserGesture = false
                    mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                    cacheMode = WebSettings.LOAD_DEFAULT
                    // Strip the `; wv` WebView token while keeping the device's real Chromium version
                    val defaultUa = userAgentString.orEmpty()
                    if (defaultUa.isNotBlank()) {
                        userAgentString = defaultUa.replace("; wv", "")
                    }
                }
                webChromeClient = WebChromeClient()
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(
                        view: WebView?,
                        request: WebResourceRequest?
                    ): Boolean {
                        val host = request?.url?.host?.lowercase().orEmpty()
                        return !(host.endsWith("youtube.com") ||
                            host.endsWith("youtube-nocookie.com") ||
                            host.endsWith("youtu.be") ||
                            host.endsWith("ytimg.com") ||
                            host.endsWith("googlevideo.com") ||
                            host.endsWith("google.com") ||
                            host.endsWith("gstatic.com"))
                    }
                }
                addJavascriptInterface(bridge, "GonkYtBridge")
                loadDataWithBaseURL(
                    appOrigin,
                    ytIframePlayerHtml(appOrigin.trimEnd('/')),
                    "text/html",
                    "UTF-8",
                    null
                )
            }
        }
    )
}

private fun ytIframePlayerHtml(origin: String): String = """
<!DOCTYPE html>
<html>
<head>
<meta charset="utf-8" />
<meta name="viewport" content="width=device-width, initial-scale=1.0" />
<meta name="referrer" content="strict-origin-when-cross-origin" />
<link rel="preconnect" href="https://www.youtube.com" />
<link rel="preconnect" href="https://www.googlevideo.com" crossorigin />
<link rel="dns-prefetch" href="https://www.googlevideo.com" />
<link rel="dns-prefetch" href="https://i.ytimg.com" />
<link rel="dns-prefetch" href="https://s.ytimg.com" />
<link rel="preload" as="script" href="https://www.youtube.com/iframe_api" />
<style>html,body,#player{margin:0;padding:0;width:100%;height:100%;background:#000;overflow:hidden;}</style>
</head>
<body>
<div id="player"></div>
<script>
  (function() {
    var player = null;
    var ready = false;
    var activeVideoId = null;
    var isTransitioning = false;
    var pendingPlayId = null;
    var pendingStartSec = 0;
    var pollingEnabled = true;
    var timer = null;
    var rampTimer = null;

    function clearRamp() {
      if (rampTimer) {
        clearInterval(rampTimer);
        rampTimer = null;
      }
    }

    function rampVolumeIn(p) {
      clearRamp();
      if (!p) return;
      var vol = 0;
      try {
        p.unMute();
        p.setVolume(0);
      } catch (e) {}
      rampTimer = setInterval(function() {
        vol += 35;
        if (vol >= 100) {
          vol = 100;
          clearRamp();
        }
        try { p.setVolume(vol); } catch (e) { clearRamp(); }
      }, 20);
    }

    function silencePlayer(p) {
      if (!p) return;
      try {
        p.mute();
        p.pauseVideo();
        p.stopVideo();
      } catch (e) {}
    }

    function emit(playing, buffering, ended) {
      if (!player || !window.GonkYtBridge) return;
      var pos = 0;
      var dur = 0;
      try { pos = Math.round((player.getCurrentTime() || 0) * 1000); } catch (e) {}
      try { dur = Math.round((player.getDuration() || 0) * 1000); } catch (e) {}
      window.GonkYtBridge.onState(!!playing, !!buffering, !!ended, pos, dur);
    }

    function isMatchingVideo(expectedId) {
      if (!expectedId || !player) return true;
      try {
        var data = player.getVideoData && player.getVideoData();
        if (data && data.video_id) {
          return data.video_id === expectedId;
        }
      } catch (e) {}
      return true;
    }

    function startPolling() {
      if (timer || !pollingEnabled) return;
      timer = setInterval(function() {
        if (!player) return;
        var st = -1;
        try { st = player.getPlayerState(); } catch (e) {}
        if (st === 1) {
          emit(true, false, false);
        }
      }, 500);
    }

    function stopPolling() {
      if (timer) {
        clearInterval(timer);
        timer = null;
      }
    }

    function loadVideoNow(videoId, startSec) {
      if (!ready || !player) {
        pendingPlayId = videoId;
        pendingStartSec = startSec;
        return;
      }
      var switching = !!activeVideoId && activeVideoId !== videoId;
      activeVideoId = videoId;
      isTransitioning = true;
      stopPolling();
      clearRamp();
      if (switching) {
        silencePlayer(player);
      }
      try {
        player.loadVideoById(startSec > 0 ? { videoId: videoId, startSeconds: startSec } : videoId);
      } catch (e) {
        isTransitioning = false;
      }
    }

    window.onYouTubeIframeAPIReady = function() {
      player = new YT.Player('player', {
        height: '100%',
        width: '100%',
        host: 'https://www.youtube.com',
        playerVars: {
          enablejsapi: 1,
          autoplay: 1,
          controls: 0,
          playsinline: 1,
          modestbranding: 1,
          rel: 0,
          origin: '$origin'
        },
        events: {
          onReady: function() {
            ready = true;
            if (window.GonkYtBridge) window.GonkYtBridge.onReady();
            if (pendingPlayId) {
              var id = pendingPlayId;
              var sec = pendingStartSec;
              pendingPlayId = null;
              pendingStartSec = 0;
              loadVideoNow(id, sec);
            }
          },
          onStateChange: function(e) {
            if (e.data === 1) {
              if (!isMatchingVideo(activeVideoId)) return;
              var wasTransitioning = isTransitioning;
              isTransitioning = false;
              if (wasTransitioning) {
                rampVolumeIn(player);
              } else {
                try { player.unMute(); player.setVolume(100); } catch (err) {}
              }
              startPolling();
              emit(true, false, false);
            } else if (e.data === 3) {
              if (activeVideoId && !isMatchingVideo(activeVideoId)) return;
              emit(false, true, false);
            } else if (e.data === 2) {
              if (isTransitioning) return;
              stopPolling();
              emit(false, false, false);
            } else if (e.data === 0) {
              if (isTransitioning || !isMatchingVideo(activeVideoId)) return;
              stopPolling();
              emit(false, false, true);
            } else {
              if (isTransitioning) return;
              emit(false, false, false);
            }
          },
          onError: function(e) {
            clearRamp();
            isTransitioning = false;
            stopPolling();
            if (window.GonkYtBridge) window.GonkYtBridge.onError((e && e.data) || -1);
          }
        }
      });
    };

    window.__gonkYt = {
      loadAndPlay: function(videoId, startSec) {
        var sec = (typeof startSec === 'number' && startSec > 0) ? startSec : 0;
        if (!ready || !player) {
          pendingPlayId = videoId;
          pendingStartSec = sec;
          return;
        }
        loadVideoNow(videoId, sec);
      },
      loadPlaylist: function(videoIds, startIndex) {
        if (!ready || !player || !videoIds || !videoIds.length) return;
        var idx = (typeof startIndex === 'number' && startIndex >= 0 && startIndex < videoIds.length) ? startIndex : 0;
        activeVideoId = videoIds[idx];
        isTransitioning = true;
        stopPolling();
        clearRamp();
        try {
          player.setVolume(0);
          player.unMute();
          player.loadPlaylist(videoIds, idx, 0);
        } catch (e) {
          isTransitioning = false;
        }
      },
      playVideoAt: function(index) {
        if (!ready || !player) return;
        isTransitioning = true;
        stopPolling();
        clearRamp();
        try {
          player.setVolume(0);
          player.unMute();
          player.playVideoAt(index);
        } catch (e) {
          isTransitioning = false;
        }
      },
      nextVideo: function() {
        if (!ready || !player) return;
        isTransitioning = true;
        stopPolling();
        clearRamp();
        try { player.nextVideo(); } catch (e) { isTransitioning = false; }
      },
      previousVideo: function() {
        if (!ready || !player) return;
        isTransitioning = true;
        stopPolling();
        clearRamp();
        try { player.previousVideo(); } catch (e) { isTransitioning = false; }
      },
      precacheNext: function() {},
      clearPrecache: function() {},
      play: function() {
        try { if (player) { player.unMute(); player.setVolume(100); player.playVideo(); } } catch (e) {}
      },
      pause: function() {
        clearRamp();
        try { if (player) player.pauseVideo(); } catch (e) {}
      },
      seekTo: function(sec) {
        try { if (player) player.seekTo(sec, true); } catch (e) {}
      },
      stop: function() {
        clearRamp();
        stopPolling();
        pendingPlayId = null;
        pendingStartSec = 0;
        activeVideoId = null;
        isTransitioning = false;
        try { if (player) player.stopVideo(); } catch (e) {}
      },
      setPollingEnabled: function(enabled) {
        pollingEnabled = !!enabled;
        if (!pollingEnabled) {
          stopPolling();
        } else if (player) {
          var st = -1;
          try { st = player.getPlayerState(); } catch (e) {}
          if (st === 1) {
            emit(true, false, false);
            startPolling();
          }
        }
      }
    };
  })();
</script>
<script src="https://www.youtube.com/iframe_api"></script>
</body>
</html>
"""

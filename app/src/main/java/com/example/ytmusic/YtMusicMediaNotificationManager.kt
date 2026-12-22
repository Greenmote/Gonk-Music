package com.example.ytmusic

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.SystemClock
import android.util.LruCache
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.data.local.TrackEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

/**
 * Publishes a native Android [MediaSession] and [Notification.MediaStyle] notification
 * for YouTube Music WebView playback so lockscreen and notification shade transport controls
 * (play/pause, previous, next, seekbar, artwork) work identically to native Media3 playback.
 */
class YtMusicMediaNotificationManager(
    context: Context,
    private val scope: CoroutineScope,
    private val onPlay: () -> Unit,
    private val onPause: () -> Unit,
    private val onNext: () -> Unit,
    private val onPrevious: () -> Unit,
    private val onSeekTo: (Long) -> Unit,
    private val onStop: () -> Unit
) {
    private val appContext = context.applicationContext
    private val notificationManager =
        appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    private var mediaSession: MediaSession? = null
    private var receiverRegistered = false
    private var currentArtUrl: String? = null
    private var currentArtBitmap: Bitmap? = null
    private var artLoadJob: Job? = null
    private var lastTrackId: String? = null
    private var lastIsPlaying: Boolean? = null
    private var lastIsBuffering: Boolean? = null
    private var lastDurationMs: Long = -1L
    private var lastReportedStateCode: Int = -1
    private var lastReportedPositionMs: Long = -1L
    private var lastReportedAtElapsedMs: Long = 0L
    private val artworkCache = object : LruCache<String, Bitmap>(12) {}

    private val actionReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            when (intent?.action) {
                ACTION_PREVIOUS -> onPrevious()
                ACTION_PLAY_PAUSE -> if (lastIsPlaying == true) onPause() else onPlay()
                ACTION_NEXT -> onNext()
                ACTION_STOP -> onStop()
            }
        }
    }

    init {
        ensureChannel()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "YouTube Music Playback",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Lockscreen and notification controls for YouTube Music playback"
                setShowBadge(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            notificationManager.createNotificationChannel(channel)
        }
    }

    private fun ensureSession(): MediaSession {
        mediaSession?.let { return it }
        val session = MediaSession(appContext, "GonkYtMusic").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() = this@YtMusicMediaNotificationManager.onPlay()
                override fun onPause() = this@YtMusicMediaNotificationManager.onPause()
                override fun onSkipToNext() = this@YtMusicMediaNotificationManager.onNext()
                override fun onSkipToPrevious() = this@YtMusicMediaNotificationManager.onPrevious()
                override fun onSeekTo(pos: Long) = this@YtMusicMediaNotificationManager.onSeekTo(pos)
                override fun onStop() = this@YtMusicMediaNotificationManager.onStop()
            })
            val launchIntent = Intent(appContext, MainActivity::class.java).apply {
                action = Intent.ACTION_MAIN
                addCategory(Intent.CATEGORY_LAUNCHER)
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            setSessionActivity(
                PendingIntent.getActivity(
                    appContext,
                    1001,
                    launchIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )
            isActive = true
        }
        if (!receiverRegistered) {
            val filter = IntentFilter().apply {
                addAction(ACTION_PREVIOUS)
                addAction(ACTION_PLAY_PAUSE)
                addAction(ACTION_NEXT)
                addAction(ACTION_STOP)
            }
            ContextCompat.registerReceiver(
                appContext,
                actionReceiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            receiverRegistered = true
        }
        mediaSession = session
        return session
    }

    fun update(
        track: TrackEntity?,
        isPlaying: Boolean,
        isBuffering: Boolean,
        positionMs: Long,
        durationMs: Long
    ) {
        if (track == null) {
            dismiss()
            return
        }
        val session = ensureSession()
        if (!session.isActive) session.isActive = true

        val stateCode = when {
            isBuffering -> PlaybackState.STATE_BUFFERING
            isPlaying -> PlaybackState.STATE_PLAYING
            else -> PlaybackState.STATE_PAUSED
        }
        val actions = PlaybackState.ACTION_PLAY or
            PlaybackState.ACTION_PAUSE or
            PlaybackState.ACTION_PLAY_PAUSE or
            PlaybackState.ACTION_SKIP_TO_NEXT or
            PlaybackState.ACTION_SKIP_TO_PREVIOUS or
            PlaybackState.ACTION_SEEK_TO or
            PlaybackState.ACTION_STOP

        val nowElapsed = SystemClock.elapsedRealtime()
        val expectedPos = if (lastReportedStateCode == PlaybackState.STATE_PLAYING && lastReportedAtElapsedMs > 0L) {
            lastReportedPositionMs + (nowElapsed - lastReportedAtElapsedMs)
        } else {
            lastReportedPositionMs
        }
        val positionJumped = lastReportedPositionMs < 0L || kotlin.math.abs(positionMs - expectedPos) > 2_000L
        val stateChanged = lastReportedStateCode != stateCode || positionJumped

        if (stateChanged) {
            lastReportedStateCode = stateCode
            lastReportedPositionMs = positionMs.coerceAtLeast(0L)
            lastReportedAtElapsedMs = nowElapsed
            session.setPlaybackState(
                PlaybackState.Builder()
                    .setActions(actions)
                    .setState(stateCode, positionMs.coerceAtLeast(0L), if (isPlaying) 1f else 0f)
                    .build()
            )
        }

        val trackChanged = lastTrackId != track.fileId || lastDurationMs != durationMs
        val artUrl = track.artworkUrl?.takeIf { it.isNotBlank() }
        if (trackChanged) {
            lastTrackId = track.fileId
            lastDurationMs = durationMs
            if (artUrl != currentArtUrl) {
                currentArtUrl = artUrl
                currentArtBitmap = artUrl?.let { artworkCache.get(it) }
                if (currentArtBitmap == null) {
                    loadArtworkAsync(track, artUrl, durationMs)
                }
            }
            pushMetadata(session, track, durationMs, currentArtBitmap)
        }

        val keepAlive = isPlaying || isBuffering
        val playbackActiveChanged = lastIsPlaying != isPlaying || lastIsBuffering != isBuffering
        if (trackChanged || playbackActiveChanged) {
            lastIsPlaying = isPlaying
            lastIsBuffering = isBuffering
            postNotification(session, track, isPlaying, isBuffering, currentArtBitmap, keepAlive)
        }
    }

    private fun pushMetadata(
        session: MediaSession,
        track: TrackEntity,
        durationMs: Long,
        artwork: Bitmap?
    ) {
        val builder = MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_MEDIA_ID, track.fileId)
            .putString(MediaMetadata.METADATA_KEY_TITLE, track.title)
            .putString(MediaMetadata.METADATA_KEY_ARTIST, track.artist)
            .putString(MediaMetadata.METADATA_KEY_ALBUM, track.album)
            .putLong(MediaMetadata.METADATA_KEY_DURATION, durationMs.coerceAtLeast(0L))
        if (artwork != null) {
            builder.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, artwork)
            builder.putBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON, artwork)
        }
        session.setMetadata(builder.build())
    }

    private fun loadArtworkAsync(track: TrackEntity, artUrl: String?, durationMs: Long) {
        artLoadJob?.cancel()
        if (artUrl == null) return
        artLoadJob = scope.launch {
            val bitmap = withContext(Dispatchers.IO) {
                runCatching {
                    val conn = (URL(artUrl).openConnection() as HttpURLConnection).apply {
                        connectTimeout = 8_000
                        readTimeout = 10_000
                        instanceFollowRedirects = true
                    }
                    try {
                        val bytes = conn.inputStream.use { it.readBytes() }
                        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                        val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
                        var sample = 1
                        while (maxDim / sample > MAX_ARTWORK_DIM_PX) {
                            sample *= 2
                        }
                        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
                    } finally {
                        conn.disconnect()
                    }
                }.getOrNull()
            } ?: return@launch
            artworkCache.put(artUrl, bitmap)
            if (currentArtUrl != artUrl || lastTrackId != track.fileId) return@launch
            currentArtBitmap = bitmap
            val session = mediaSession ?: return@launch
            pushMetadata(session, track, durationMs, bitmap)
            val playing = lastIsPlaying == true
            val buffering = lastIsBuffering == true
            postNotification(session, track, playing, buffering, bitmap, playing || buffering)
        }
    }

    private fun postNotification(
        session: MediaSession,
        track: TrackEntity,
        isPlaying: Boolean,
        isBuffering: Boolean,
        artwork: Bitmap?,
        keepAlive: Boolean
    ) {
        val launchIntent = Intent(appContext, MainActivity::class.java).apply {
            action = Intent.ACTION_MAIN
            addCategory(Intent.CATEGORY_LAUNCHER)
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentIntent = PendingIntent.getActivity(
            appContext,
            1002,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val prevAction = Notification.Action.Builder(
            android.R.drawable.ic_media_previous,
            "Previous",
            broadcastIntent(ACTION_PREVIOUS, 2001)
        ).build()

        val playPauseAction = Notification.Action.Builder(
            if (isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
            if (isPlaying) "Pause" else "Play",
            broadcastIntent(ACTION_PLAY_PAUSE, 2002)
        ).build()

        val nextAction = Notification.Action.Builder(
            android.R.drawable.ic_media_next,
            "Next",
            broadcastIntent(ACTION_NEXT, 2003)
        ).build()

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(appContext, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(appContext)
        }

        val notification = builder
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(track.title)
            .setContentText(track.artist)
            .setSubText(track.album.takeIf { it.isNotBlank() })
            .setLargeIcon(artwork)
            .setContentIntent(contentIntent)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOngoing(isPlaying || isBuffering)
            .setOnlyAlertOnce(true)
            .addAction(prevAction)
            .addAction(playPauseAction)
            .addAction(nextAction)
            .setStyle(
                Notification.MediaStyle()
                    .setMediaSession(session.sessionToken)
                    .setShowActionsInCompactView(0, 1, 2)
            )
            .build()

        if (keepAlive) {
            WebPlaybackKeepAliveService.startOrUpdate(appContext, notification)
        } else {
            WebPlaybackKeepAliveService.stop(appContext)
            runCatching {
                notificationManager.notify(NOTIFICATION_ID, notification)
            }
        }
    }

    private fun broadcastIntent(action: String, requestCode: Int): PendingIntent {
        val intent = Intent(action).setPackage(appContext.packageName)
        return PendingIntent.getBroadcast(
            appContext,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun dismiss() {
        artLoadJob?.cancel()
        lastTrackId = null
        lastIsPlaying = null
        lastIsBuffering = null
        lastDurationMs = -1L
        lastReportedStateCode = -1
        lastReportedPositionMs = -1L
        lastReportedAtElapsedMs = 0L
        mediaSession?.isActive = false
        WebPlaybackKeepAliveService.stop(appContext)
        runCatching { notificationManager.cancel(NOTIFICATION_ID) }
    }

    fun release() {
        dismiss()
        if (receiverRegistered) {
            runCatching { appContext.unregisterReceiver(actionReceiver) }
            receiverRegistered = false
        }
        mediaSession?.let {
            runCatching { it.release() }
            mediaSession = null
        }
    }

    companion object {
        private const val CHANNEL_ID = "gonk_ytmusic_playback"
        private const val NOTIFICATION_ID = WebPlaybackKeepAliveService.NOTIFICATION_ID
        private const val MAX_ARTWORK_DIM_PX = 512
        private const val ACTION_PREVIOUS = "com.example.ytmusic.ACTION_PREVIOUS"
        private const val ACTION_PLAY_PAUSE = "com.example.ytmusic.ACTION_PLAY_PAUSE"
        private const val ACTION_NEXT = "com.example.ytmusic.ACTION_NEXT"
        private const val ACTION_STOP = "com.example.ytmusic.ACTION_STOP"
    }
}

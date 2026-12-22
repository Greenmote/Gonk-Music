package com.example.ytmusic

import android.app.Notification
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.content.ContextCompat

/**
 * Foreground `mediaPlayback` service that keeps the process, CPU, and Wi-Fi alive while
 * WebView-based YouTube Music audio is playing or buffering with the screen locked.
 *
 * Without a running foreground service, Android's background process freezer (cgroup freezer)
 * suspends the app UID and WebView renderer roughly 30-60 seconds after the screen turns off.
 */
class WebPlaybackKeepAliveService : Service() {

    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private var isInForeground = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START_OR_UPDATE -> {
                val notification = activeNotification
                if (notification != null) {
                    promoteToForeground(notification)
                }
                acquireLocks()
            }
            ACTION_STOP -> {
                releaseLocks()
                if (isInForeground) {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    isInForeground = false
                }
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    private fun promoteToForeground(notification: Notification) {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            isInForeground = true
        }.onFailure { err ->
            android.util.Log.w(TAG, "Could not promote WebPlaybackKeepAliveService to foreground: ${err.message}")
        }
    }

    private fun acquireLocks() {
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
        if (pm != null) {
            val lock = wakeLock ?: pm.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                WAKE_LOCK_TAG
            ).apply {
                setReferenceCounted(false)
                wakeLock = this
            }
            if (!lock.isHeld) {
                runCatching { lock.acquire(WAKE_LOCK_TIMEOUT_MS) }
            }
        }

        val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        if (wm != null) {
            val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                WifiManager.WIFI_MODE_FULL_LOW_LATENCY
            } else {
                @Suppress("DEPRECATION")
                WifiManager.WIFI_MODE_FULL_HIGH_PERF
            }
            val lock = wifiLock ?: wm.createWifiLock(mode, WIFI_LOCK_TAG).apply {
                setReferenceCounted(false)
                wifiLock = this
            }
            if (!lock.isHeld) {
                runCatching { lock.acquire() }
            }
        }
    }

    private fun releaseLocks() {
        wakeLock?.let { lock ->
            if (lock.isHeld) runCatching { lock.release() }
        }
        wifiLock?.let { lock ->
            if (lock.isHeld) runCatching { lock.release() }
        }
    }

    override fun onDestroy() {
        releaseLocks()
        isInForeground = false
        super.onDestroy()
    }

    companion object {
        private const val TAG = "WebPlaybackKeepAlive"
        private const val WAKE_LOCK_TAG = "GonkMusic:WebPlaybackWakeLock"
        private const val WIFI_LOCK_TAG = "GonkMusic:WebPlaybackWifiLock"
        private const val WAKE_LOCK_TIMEOUT_MS = 2L * 60L * 60L * 1000L // 2h safety cap

        const val NOTIFICATION_ID = 4107
        private const val ACTION_START_OR_UPDATE = "com.example.ytmusic.KEEP_ALIVE_START"
        private const val ACTION_STOP = "com.example.ytmusic.KEEP_ALIVE_STOP"

        @Volatile
        private var activeNotification: Notification? = null

        @Volatile
        private var isRunning: Boolean = false

        fun startOrUpdate(context: Context, notification: Notification) {
            activeNotification = notification
            val intent = Intent(context, WebPlaybackKeepAliveService::class.java).apply {
                action = ACTION_START_OR_UPDATE
            }
            runCatching {
                if (isRunning) {
                    context.startService(intent)
                } else {
                    ContextCompat.startForegroundService(context, intent)
                }
                isRunning = true
            }.onFailure { err ->
                android.util.Log.w(TAG, "Failed to start keep-alive service: ${err.message}")
            }
        }

        fun stop(context: Context) {
            activeNotification = null
            if (!isRunning) return
            isRunning = false
            val intent = Intent(context, WebPlaybackKeepAliveService::class.java).apply {
                action = ACTION_STOP
            }
            runCatching { context.startService(intent) }
        }
    }
}

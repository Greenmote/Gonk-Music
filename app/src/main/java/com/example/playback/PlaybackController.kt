package com.example.playback

import android.content.ComponentName
import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.example.data.local.TrackEntity
import com.example.data.repository.RepeatMode
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class PlaybackUiState(
    val currentTrack: TrackEntity? = null,
    val queue: List<TrackEntity> = emptyList(),
    val currentIndex: Int = -1,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val shuffleEnabled: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val outputDeviceName: String = "Phone Speaker",
    val playbackError: String? = null
) {
    val progressFraction: Float
        get() = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
}

class PlaybackController(
    private val appContext: Context,
    private val scope: CoroutineScope
) {
    private val _state = MutableStateFlow(
        PlaybackUiState(outputDeviceName = detectActiveAudioOutput(appContext))
    )
    val state: StateFlow<PlaybackUiState> = _state.asStateFlow()

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private var positionJob: Job? = null
    private var interTrackGapJob: Job? = null

    @Volatile
    private var gaplessPlaybackEnabled: Boolean = true

    private var pendingPlayAction: (() -> Unit)? = null
    private val queueTracks = mutableListOf<TrackEntity>()

    fun setGaplessPlaybackEnabled(enabled: Boolean) {
        gaplessPlaybackEnabled = enabled
        if (enabled) {
            interTrackGapJob?.cancel()
            interTrackGapJob = null
        }
    }

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _state.update { it.copy(isPlaying = isPlaying, outputDeviceName = detectActiveAudioOutput(appContext)) }
            if (isPlaying) startPositionPolling() else stopPositionPolling()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            val player = controller ?: return
            val buffering = playbackState == Player.STATE_BUFFERING
            val resolvedDuration = player.duration.takeIf { it > 0L }
                ?: _state.value.currentTrack?.durationMs ?: 0L
            _state.update {
                it.copy(
                    isBuffering = buffering,
                    durationMs = resolvedDuration,
                    positionMs = player.currentPosition.coerceAtLeast(0L)
                )
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            syncCurrentIndexFromPlayer()
            val player = controller ?: return
            if (!gaplessPlaybackEnabled &&
                reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO &&
                player.playWhenReady
            ) {
                interTrackGapJob?.cancel()
                interTrackGapJob = scope.launch {
                    player.pause()
                    delay(INTER_TRACK_GAP_MS)
                    controller?.play()
                }
            }
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            _state.update { it.copy(shuffleEnabled = shuffleModeEnabled) }
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            val mapped = when (repeatMode) {
                Player.REPEAT_MODE_ALL -> RepeatMode.ALL
                Player.REPEAT_MODE_ONE -> RepeatMode.ONE
                else -> RepeatMode.OFF
            }
            _state.update { it.copy(repeatMode = mapped) }
        }

        override fun onPlayerError(error: PlaybackException) {
            _state.update {
                it.copy(
                    isPlaying = false,
                    isBuffering = false,
                    playbackError = "Playback error: ${error.localizedMessage ?: "Unable to play this audio file."}"
                )
            }
        }
    }

    fun connect() {
        if (controllerFuture != null) return
        val sessionToken = SessionToken(appContext, ComponentName(appContext, CadencePlaybackService::class.java))
        val future = MediaController.Builder(appContext, sessionToken).buildAsync()
        controllerFuture = future
        future.addListener(
            {
                runCatching {
                    val mc = future.get()
                    controller = mc
                    mc.addListener(playerListener)
                    val action = pendingPlayAction
                    pendingPlayAction = null
                    if (action != null) {
                        action()
                    } else {
                        syncCurrentIndexFromPlayer()
                    }
                }
            },
            ContextCompat.getMainExecutor(appContext)
        )
    }

    fun release() {
        interTrackGapJob?.cancel()
        interTrackGapJob = null
        stopPositionPolling()
        controller?.removeListener(playerListener)
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
        controller = null
    }

    fun playTracks(tracks: List<TrackEntity>, startIndex: Int = 0, shuffle: Boolean = false) {
        interTrackGapJob?.cancel()
        interTrackGapJob = null
        if (tracks.isEmpty()) return
        val action = {
            val player = controller
            val ordered = if (shuffle) {
                val chosen = tracks.getOrNull(startIndex)
                val rest = tracks.filterIndexed { idx, _ -> idx != startIndex }.shuffled()
                if (chosen != null && startIndex in tracks.indices) listOf(chosen) + rest else tracks.shuffled()
            } else {
                tracks
            }
            val actualStart = if (shuffle) 0 else startIndex.coerceIn(0, ordered.lastIndex)

            queueTracks.clear()
            queueTracks.addAll(ordered)

            val mediaItems = ordered.map { it.toMediaItem() }
            if (player != null) {
                player.shuffleModeEnabled = shuffle
                player.setMediaItems(mediaItems, actualStart, 0L)
                player.prepare()
                player.play()
            }
            val current = ordered[actualStart]
            _state.update {
                it.copy(
                    currentTrack = current,
                    queue = ordered,
                    currentIndex = actualStart,
                    durationMs = current.durationMs,
                    positionMs = 0L,
                    shuffleEnabled = shuffle,
                    isBuffering = true,
                    playbackError = null,
                    outputDeviceName = detectActiveAudioOutput(appContext)
                )
            }
        }
        if (controller != null) {
            action()
        } else {
            pendingPlayAction = action
            connect()
        }
    }

    /**
     * Restores the last played track and position in a paused, prepared state when reopening the app.
     * If the playback service is already holding an active session, syncs to that live session instead
     * of overwriting it.
     */
    fun restorePreparedTrack(
        tracks: List<TrackEntity>,
        startIndex: Int,
        positionMs: Long,
        shuffle: Boolean,
        repeatMode: RepeatMode,
        libraryTracksById: Map<String, TrackEntity>
    ) {
        if (tracks.isEmpty()) return
        val safeIndex = startIndex.coerceIn(0, tracks.lastIndex)
        val targetTrack = tracks[safeIndex]
        val clampedPos = if (targetTrack.durationMs > 0L) {
            positionMs.coerceIn(0L, targetTrack.durationMs)
        } else {
            positionMs.coerceAtLeast(0L)
        }

        // Immediately reflect restored track in UI if nothing is loaded yet
        if (_state.value.currentTrack == null) {
            queueTracks.clear()
            queueTracks.addAll(tracks)
            _state.update {
                it.copy(
                    currentTrack = targetTrack,
                    queue = tracks,
                    currentIndex = safeIndex,
                    durationMs = targetTrack.durationMs,
                    positionMs = clampedPos,
                    isPlaying = false,
                    shuffleEnabled = shuffle,
                    repeatMode = repeatMode,
                    playbackError = null,
                    outputDeviceName = detectActiveAudioOutput(appContext)
                )
            }
        }

        val applyToPlayer: () -> Unit = {
            val player = controller
            if (player != null) {
                if (player.mediaItemCount > 0) {
                    // Service already has an active session — adopt it rather than resetting it
                    adoptLivePlayerSession(player, libraryTracksById)
                } else {
                    queueTracks.clear()
                    queueTracks.addAll(tracks)
                    player.shuffleModeEnabled = shuffle
                    player.repeatMode = when (repeatMode) {
                        RepeatMode.ALL -> Player.REPEAT_MODE_ALL
                        RepeatMode.ONE -> Player.REPEAT_MODE_ONE
                        RepeatMode.OFF -> Player.REPEAT_MODE_OFF
                    }
                    player.setMediaItems(tracks.map { it.toMediaItem() }, safeIndex, clampedPos)
                    player.prepare()
                    _state.update {
                        it.copy(
                            currentTrack = targetTrack,
                            queue = tracks,
                            currentIndex = safeIndex,
                            durationMs = targetTrack.durationMs,
                            positionMs = clampedPos,
                            isPlaying = false,
                            shuffleEnabled = shuffle,
                            repeatMode = repeatMode,
                            isBuffering = false,
                            playbackError = null
                        )
                    }
                }
            }
        }

        if (controller != null) {
            applyToPlayer()
        } else if (pendingPlayAction == null) {
            pendingPlayAction = applyToPlayer
            connect()
        }
    }

    /**
     * If the background service was already playing/paused when the UI reconnected,
     * sync the UI queue and state from the live MediaController.
     */
    fun syncLiveSessionIfPresent(libraryTracksById: Map<String, TrackEntity>) {
        val player = controller ?: return
        if (player.mediaItemCount > 0 && queueTracks.isEmpty()) {
            adoptLivePlayerSession(player, libraryTracksById)
        }
    }

    fun captureLivePositionMs(): Long {
        return controller?.currentPosition?.coerceAtLeast(0L) ?: _state.value.positionMs
    }

    private fun adoptLivePlayerSession(
        player: MediaController,
        libraryTracksById: Map<String, TrackEntity>
    ) {
        val liveTracks = buildList {
            for (i in 0 until player.mediaItemCount) {
                val id = player.getMediaItemAt(i).mediaId
                libraryTracksById[id]?.let { add(it) }
            }
        }
        if (liveTracks.isNotEmpty()) {
            queueTracks.clear()
            queueTracks.addAll(liveTracks)
        }
        val mappedRepeat = when (player.repeatMode) {
            Player.REPEAT_MODE_ALL -> RepeatMode.ALL
            Player.REPEAT_MODE_ONE -> RepeatMode.ONE
            else -> RepeatMode.OFF
        }
        _state.update {
            it.copy(
                shuffleEnabled = player.shuffleModeEnabled,
                repeatMode = mappedRepeat
            )
        }
        syncCurrentIndexFromPlayer()
        if (player.isPlaying) {
            startPositionPolling()
        }
    }

    fun togglePlayPause() {
        interTrackGapJob?.cancel()
        interTrackGapJob = null
        val player = controller ?: return
        if (player.isPlaying) {
            player.pause()
        } else {
            if (player.playbackState == Player.STATE_IDLE && queueTracks.isNotEmpty()) {
                player.prepare()
            }
            player.play()
        }
    }

    fun skipNext() {
        interTrackGapJob?.cancel()
        interTrackGapJob = null
        val player = controller ?: return
        if (player.hasNextMediaItem()) {
            player.seekToNextMediaItem()
        } else if (queueTracks.isNotEmpty()) {
            player.seekTo(0, 0L)
        }
    }

    fun skipPrevious() {
        interTrackGapJob?.cancel()
        interTrackGapJob = null
        val player = controller ?: return
        if (player.currentPosition > 3_500L) {
            player.seekTo(0L)
        } else if (player.hasPreviousMediaItem()) {
            player.seekToPreviousMediaItem()
        } else {
            player.seekTo(0L)
        }
    }

    fun seekTo(positionMs: Long) {
        interTrackGapJob?.cancel()
        interTrackGapJob = null
        val player = controller ?: return
        val clamped = positionMs.coerceAtLeast(0L)
        player.seekTo(clamped)
        _state.update { it.copy(positionMs = clamped) }
    }

    fun toggleShuffle() {
        val player = controller ?: return
        val next = !player.shuffleModeEnabled
        player.shuffleModeEnabled = next
        _state.update { it.copy(shuffleEnabled = next) }
    }

    fun cycleRepeatMode() {
        val player = controller ?: return
        val next = when (player.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
        player.repeatMode = next
    }

    fun playNextInQueue(track: TrackEntity) {
        val player = controller
        if (queueTracks.isEmpty() || player == null) {
            playTracks(listOf(track), 0, false)
            return
        }
        val insertIndex = (_state.value.currentIndex + 1).coerceIn(0, queueTracks.size)
        queueTracks.add(insertIndex, track)
        player.addMediaItem(insertIndex, track.toMediaItem())
        _state.update { it.copy(queue = queueTracks.toList()) }
    }

    fun appendToQueue(track: TrackEntity) {
        val player = controller
        if (queueTracks.isEmpty() || player == null) {
            playTracks(listOf(track), 0, false)
            return
        }
        queueTracks.add(track)
        player.addMediaItem(track.toMediaItem())
        _state.update { it.copy(queue = queueTracks.toList()) }
    }

    fun jumpToQueueIndex(index: Int) {
        val player = controller ?: return
        if (index in queueTracks.indices) {
            player.seekTo(index, 0L)
            player.play()
            syncCurrentIndexFromPlayer()
        }
    }

    fun removeFromQueue(index: Int) {
        val player = controller ?: return
        if (index in queueTracks.indices && queueTracks.size > 1) {
            queueTracks.removeAt(index)
            player.removeMediaItem(index)
            syncCurrentIndexFromPlayer()
        }
    }

    fun updateTrackMetadata(updatedTrack: TrackEntity) {
        val idx = queueTracks.indexOfFirst { it.fileId == updatedTrack.fileId }
        if (idx >= 0) {
            queueTracks[idx] = updatedTrack
            _state.update { current ->
                val isCurrent = current.currentTrack?.fileId == updatedTrack.fileId
                current.copy(
                    queue = queueTracks.toList(),
                    currentTrack = if (isCurrent) updatedTrack else current.currentTrack,
                    durationMs = if (isCurrent && current.durationMs <= 0L && updatedTrack.durationMs > 0L) {
                        updatedTrack.durationMs
                    } else {
                        current.durationMs
                    }
                )
            }
        }
    }

    fun clearError() {
        _state.update { it.copy(playbackError = null) }
    }

    fun refreshOutputDevice() {
        _state.update { it.copy(outputDeviceName = detectActiveAudioOutput(appContext)) }
    }

    private fun syncCurrentIndexFromPlayer() {
        val player = controller ?: return
        val idx = player.currentMediaItemIndex
        val track = queueTracks.getOrNull(idx)
        val duration = player.duration.takeIf { it > 0L } ?: track?.durationMs ?: 0L
        _state.update {
            it.copy(
                currentTrack = track ?: it.currentTrack,
                queue = queueTracks.toList(),
                currentIndex = idx,
                durationMs = duration,
                positionMs = player.currentPosition.coerceAtLeast(0L),
                isPlaying = player.isPlaying
            )
        }
    }

    private fun startPositionPolling() {
        if (positionJob?.isActive == true) return
        positionJob = scope.launch {
            while (isActive) {
                val player = controller
                if (player != null) {
                    val dur = player.duration.takeIf { it > 0L }
                        ?: _state.value.currentTrack?.durationMs ?: 0L
                    _state.update {
                        it.copy(
                            positionMs = player.currentPosition.coerceAtLeast(0L),
                            durationMs = dur
                        )
                    }
                }
                delay(500L)
            }
        }
    }

    private fun stopPositionPolling() {
        positionJob?.cancel()
        positionJob = null
    }

    private fun TrackEntity.toMediaItem(): MediaItem {
        val resolvedUri = mediaUri
        val metadata = MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artist)
            .setAlbumTitle(album)
            .apply {
                if (!artworkUrl.isNullOrBlank()) {
                    setArtworkUri(Uri.parse(artworkUrl))
                }
            }
            .build()
        return MediaItem.Builder()
            .setMediaId(fileId)
            .setUri(resolvedUri)
            .setMediaMetadata(metadata)
            .build()
    }

    companion object {
        private const val INTER_TRACK_GAP_MS = 650L

        fun detectActiveAudioOutput(context: Context): String {
            return try {
                val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                    ?: return "Phone Speaker"
                val outputs = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
                val preferred = outputs.firstOrNull { device ->
                    device.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                        device.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                        device.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                        device.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                        device.type == AudioDeviceInfo.TYPE_USB_HEADSET
                }
                when {
                    preferred != null -> {
                        preferred.productName?.toString()?.takeIf { it.isNotBlank() }
                            ?: when (preferred.type) {
                                AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLE_HEADSET -> "Bluetooth Audio"
                                AudioDeviceInfo.TYPE_USB_HEADSET -> "USB Audio"
                                else -> "Headphones"
                            }
                    }
                    else -> "Phone Speaker"
                }
            } catch (_: Exception) {
                "Phone Speaker"
            }
        }
    }
}

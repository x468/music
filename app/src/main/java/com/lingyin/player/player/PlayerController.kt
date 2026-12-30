package com.lingyin.player.player

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.lingyin.player.data.db.SongEntity
import com.lingyin.player.data.model.PlaybackMode
import com.lingyin.player.data.model.SleepTimerPreset
import com.lingyin.player.data.prefs.AppPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

data class PlaybackUiState(
    val currentSongId: Long? = null,
    val queueSongIds: List<Long> = emptyList(),
    val currentQueueIndex: Int = -1,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val playbackMode: PlaybackMode = PlaybackMode.REPEAT_ALL,
    val sleepTimerRemainingMs: Long? = null,
    val sleepAtEndOfTrack: Boolean = false,
    val isConnected: Boolean = false
)

class PlayerController(
    private val context: Context,
    private val preferences: AppPreferences
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _uiState = MutableStateFlow(PlaybackUiState())
    val uiState: StateFlow<PlaybackUiState> = _uiState.asStateFlow()

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var mediaController: MediaController? = null
    private var positionJob: Job? = null
    private var sleepTimerJob: Job? = null
    private var lastSavedTick = 0L
    private var pendingAction: ((MediaController) -> Unit)? = null

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            refreshStateFromPlayer()
            if (isPlaying) {
                startPositionLoop()
            } else {
                stopPositionLoop()
                persistCurrentSnapshot()
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            refreshStateFromPlayer()
            if (playbackState == Player.STATE_ENDED && _uiState.value.sleepAtEndOfTrack) {
                clearSleepTimer()
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            val shouldSleepNow = _uiState.value.sleepAtEndOfTrack &&
                reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO
            refreshStateFromPlayer()
            if (shouldSleepNow) {
                mediaController?.pause()
                clearSleepTimer()
            }
            persistCurrentSnapshot()
        }

        override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
            refreshStateFromPlayer()
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            refreshStateFromPlayer()
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            refreshStateFromPlayer()
        }
    }

    fun connect() {
        if (controllerFuture != null) return
        val sessionToken = SessionToken(
            context,
            ComponentName(context, PlaybackService::class.java)
        )
        val future = MediaController.Builder(context, sessionToken).buildAsync()
        controllerFuture = future
        future.addListener(
            {
                try {
                    val controller = future.get()
                    mediaController = controller
                    controller.addListener(playerListener)
                    _uiState.update { it.copy(isConnected = true) }
                    applyModeToPlayer(controller, _uiState.value.playbackMode)
                    refreshStateFromPlayer()
                    if (controller.isPlaying) {
                        startPositionLoop()
                    }
                    pendingAction?.invoke(controller)
                    pendingAction = null
                } catch (_: Exception) {
                }
            },
            ContextCompat.getMainExecutor(context)
        )
    }

    fun playQueue(
        songs: List<SongEntity>,
        startIndex: Int,
        autoPlay: Boolean = true,
        startPositionMs: Long = 0L
    ) {
        if (songs.isEmpty()) return
        val safeIndex = startIndex.coerceIn(0, songs.lastIndex)
        withController { controller ->
            val items = songs.map { it.toMediaItem() }
            controller.setMediaItems(items, safeIndex, startPositionMs.coerceAtLeast(0L))
            applyModeToPlayer(controller, _uiState.value.playbackMode)
            controller.prepare()
            if (autoPlay) {
                controller.play()
            } else {
                controller.pause()
            }
            refreshStateFromPlayer()
            persistCurrentSnapshot()
        }
    }

    fun playNext(song: SongEntity) {
        withController { controller ->
            if (controller.mediaItemCount == 0) {
                playQueue(listOf(song), 0, autoPlay = true)
            } else {
                val insertIndex = (controller.currentMediaItemIndex + 1)
                    .coerceIn(0, controller.mediaItemCount)
                controller.addMediaItem(insertIndex, song.toMediaItem())
                refreshStateFromPlayer()
            }
        }
    }

    fun togglePlayPause() {
        withController { controller ->
            if (controller.mediaItemCount == 0) return@withController
            if (controller.isPlaying) {
                controller.pause()
            } else {
                if (controller.playbackState == Player.STATE_ENDED) {
                    controller.seekTo(0, 0L)
                }
                controller.play()
            }
        }
    }

    fun skipToNext() {
        withController { controller ->
            if (controller.mediaItemCount == 0) return@withController
            if (controller.hasNextMediaItem()) {
                controller.seekToNextMediaItem()
            } else {
                controller.seekTo(0, 0L)
            }
            controller.play()
        }
    }

    fun skipToPrevious() {
        withController { controller ->
            if (controller.mediaItemCount == 0) return@withController
            if (controller.currentPosition > 3_500L) {
                controller.seekTo(0L)
            } else if (controller.hasPreviousMediaItem()) {
                controller.seekToPreviousMediaItem()
            } else {
                controller.seekTo(controller.mediaItemCount - 1, 0L)
            }
            controller.play()
        }
    }

    fun seekTo(positionMs: Long) {
        withController { controller ->
            val clamped = positionMs.coerceIn(0L, controller.duration.coerceAtLeast(0L))
            controller.seekTo(clamped)
            _uiState.update { it.copy(positionMs = clamped) }
            persistCurrentSnapshot()
        }
    }

    fun jumpToQueueIndex(index: Int) {
        withController { controller ->
            if (index !in 0 until controller.mediaItemCount) return@withController
            controller.seekTo(index, 0L)
            controller.play()
        }
    }

    fun removeFromQueue(index: Int) {
        withController { controller ->
            if (index !in 0 until controller.mediaItemCount) return@withController
            controller.removeMediaItem(index)
            refreshStateFromPlayer()
        }
    }

    fun removeSongByIdIfQueued(songId: Long) {
        withController { controller ->
            val idStr = songId.toString()
            for (i in controller.mediaItemCount - 1 downTo 0) {
                if (controller.getMediaItemAt(i).mediaId == idStr) {
                    controller.removeMediaItem(i)
                }
            }
            refreshStateFromPlayer()
        }
    }

    fun setPlaybackMode(mode: PlaybackMode) {
        _uiState.update { it.copy(playbackMode = mode) }
        mediaController?.let { applyModeToPlayer(it, mode) }
    }

    fun setSleepTimer(preset: SleepTimerPreset) {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        when (preset) {
            SleepTimerPreset.OFF -> {
                _uiState.update {
                    it.copy(sleepTimerRemainingMs = null, sleepAtEndOfTrack = false)
                }
            }
            SleepTimerPreset.END_OF_TRACK -> {
                _uiState.update {
                    it.copy(sleepTimerRemainingMs = null, sleepAtEndOfTrack = true)
                }
            }
            else -> {
                val totalMs = (preset.minutes ?: 0) * 60_000L
                if (totalMs <= 0L) return
                _uiState.update {
                    it.copy(sleepTimerRemainingMs = totalMs, sleepAtEndOfTrack = false)
                }
                sleepTimerJob = scope.launch {
                    var remaining = totalMs
                    while (isActive && remaining > 0L) {
                        delay(1_000L)
                        remaining = (remaining - 1_000L).coerceAtLeast(0L)
                        _uiState.update { it.copy(sleepTimerRemainingMs = remaining) }
                    }
                    if (isActive) {
                        mediaController?.pause()
                        _uiState.update { it.copy(sleepTimerRemainingMs = null) }
                    }
                }
            }
        }
    }

    private fun clearSleepTimer() {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        _uiState.update {
            it.copy(sleepTimerRemainingMs = null, sleepAtEndOfTrack = false)
        }
    }

    private fun applyModeToPlayer(controller: MediaController, mode: PlaybackMode) {
        when (mode) {
            PlaybackMode.SEQUENTIAL -> {
                controller.shuffleModeEnabled = false
                controller.repeatMode = Player.REPEAT_MODE_OFF
            }
            PlaybackMode.REPEAT_ALL -> {
                controller.shuffleModeEnabled = false
                controller.repeatMode = Player.REPEAT_MODE_ALL
            }
            PlaybackMode.REPEAT_ONE -> {
                controller.shuffleModeEnabled = false
                controller.repeatMode = Player.REPEAT_MODE_ONE
            }
            PlaybackMode.SHUFFLE -> {
                controller.shuffleModeEnabled = true
                controller.repeatMode = Player.REPEAT_MODE_ALL
            }
        }
    }

    private fun refreshStateFromPlayer() {
        val controller = mediaController ?: return
        val count = controller.mediaItemCount
        val queueIds = List(count) { idx ->
            controller.getMediaItemAt(idx).mediaId.toLongOrNull() ?: -1L
        }.filter { it >= 0L }

        val currentIndex = if (count > 0) controller.currentMediaItemIndex else -1
        val currentId = controller.currentMediaItem?.mediaId?.toLongOrNull()
        val duration = controller.duration.takeIf { it > 0L } ?: 0L
        val position = controller.currentPosition.coerceAtLeast(0L)

        _uiState.update {
            it.copy(
                currentSongId = currentId,
                queueSongIds = queueIds,
                currentQueueIndex = currentIndex,
                isPlaying = controller.isPlaying,
                positionMs = position,
                durationMs = duration
            )
        }
    }

    private fun startPositionLoop() {
        if (positionJob?.isActive == true) return
        positionJob = scope.launch {
            while (isActive) {
                val controller = mediaController
                if (controller != null && controller.isPlaying) {
                    val pos = controller.currentPosition.coerceAtLeast(0L)
                    val dur = controller.duration.takeIf { it > 0L } ?: _uiState.value.durationMs
                    _uiState.update { it.copy(positionMs = pos, durationMs = dur) }

                    val now = System.currentTimeMillis()
                    if (now - lastSavedTick >= 3_000L) {
                        lastSavedTick = now
                        persistCurrentSnapshot()
                    }
                }
                delay(250L)
            }
        }
    }

    private fun stopPositionLoop() {
        positionJob?.cancel()
        positionJob = null
    }

    private fun persistCurrentSnapshot() {
        val songId = _uiState.value.currentSongId ?: return
        val position = mediaController?.currentPosition?.coerceAtLeast(0L) ?: _uiState.value.positionMs
        scope.launch {
            preferences.saveLastPlayback(songId, position)
        }
    }

    private fun withController(block: (MediaController) -> Unit) {
        val controller = mediaController
        if (controller != null) {
            block(controller)
        } else {
            pendingAction = block
            connect()
        }
    }

    private fun SongEntity.toMediaItem(): MediaItem {
        val metadataBuilder = MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artist)
            .setAlbumTitle(album)

        artworkPath?.let { path ->
            val file = File(path)
            if (file.exists()) {
                metadataBuilder.setArtworkUri(Uri.fromFile(file))
            }
        }

        return MediaItem.Builder()
            .setMediaId(id.toString())
            .setUri(Uri.parse(uri))
            .setMediaMetadata(metadataBuilder.build())
            .build()
    }
}

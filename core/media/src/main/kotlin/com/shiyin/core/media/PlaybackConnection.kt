package com.shiyin.core.media

import android.content.ComponentName
import android.content.Context
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.shiyin.core.common.AppDispatchers
import com.shiyin.core.data.history.HistoryRepository
import com.shiyin.core.data.settings.SettingsRepository
import com.shiyin.core.data.usecase.PlayQueue
import com.shiyin.core.model.RepeatMode
import com.shiyin.core.model.Song
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 连接层：UI ↔ MediaSessionService 的唯一通道。
 *
 * 它把 Media3 的「回调 + getter」模型翻译成 Compose 友好的 StateFlow 快照，
 * 同时负责两类副作用：播放进度轮询、播放历史落库。
 */
@Singleton
class PlaybackConnection @Inject constructor(
    @ApplicationContext private val context: Context,
    private val sessionToken: SessionToken,
    private val historyRepository: HistoryRepository,
    private val settingsRepository: SettingsRepository,
    private val dispatchers: AppDispatchers,
) {

    private val scope = CoroutineScope(SupervisorJob() + dispatchers.main)

    private val _snapshot = MutableStateFlow(PlaybackSnapshot())
    val snapshot: StateFlow<PlaybackSnapshot> = _snapshot.asStateFlow()

    private var controller: MediaController? = null
    private var ticker: Job? = null

    private val playerListener = object : Player.Listener {

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) startTicker() else stopTicker()
            publish()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            publish()
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK) return
            val songId = mediaItem?.mediaId?.toLongOrNull() ?: return
            // 切歌即记一次播放：副作用放在连接层，UI 与 Service 都不需要知道「历史」这件事。
            scope.launch {
                historyRepository.recordPlayed(songId)
                settingsRepository.setLastPlayedSongId(songId)
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            publish()
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            publish()
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            publish()
        }

        override fun onPlayerError(error: PlaybackException) {
            _snapshot.update { it.copy(errorMessage = error.errorCodeName) }
        }
    }

    fun connect() {
        if (controller != null) return

        val future = MediaController.Builder(context, sessionToken).buildAsync()
        future.addListener(
            {
                val connected = runCatching { future.get() }.getOrNull()
                controller = connected
                connected?.addListener(playerListener)
                publish()
            },
            // MediaController 必须在主线程创建与访问。
            ContextCompat.getMainExecutor(context),
        )
    }

    fun playQueue(queue: PlayQueue) {
        val controller = controller ?: return
        if (queue.isEmpty) return

        controller.setMediaItems(queue.songs.map { it.toMediaItem() }, queue.startIndex, 0L)
        controller.prepare()
        controller.play()
    }

    fun togglePlayPause() {
        val controller = controller ?: return
        if (controller.isPlaying) {
            controller.pause()
        } else {
            if (controller.playbackState == Player.STATE_IDLE) controller.prepare()
            controller.play()
        }
    }

    fun playNext() = controller?.seekToNextMediaItem()

    fun playPrevious() {
        val controller = controller ?: return
        // 播放超过 3 秒时，「上一首」先回到本曲开头，符合主流播放器的手感。
        if (controller.currentPosition > RESTART_THRESHOLD_MS) {
            controller.seekTo(0)
        } else {
            controller.seekToPreviousMediaItem()
        }
    }

    fun seekTo(positionMs: Long) = controller?.seekTo(positionMs)

    fun cycleRepeatMode() {
        val controller = controller ?: return
        controller.repeatMode = when (controller.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    fun setRepeatMode(mode: RepeatMode) {
        controller?.repeatMode = when (mode) {
            RepeatMode.OFF -> Player.REPEAT_MODE_OFF
            RepeatMode.ALL -> Player.REPEAT_MODE_ALL
            RepeatMode.ONE -> Player.REPEAT_MODE_ONE
        }
    }

    fun toggleShuffle() {
        val controller = controller ?: return
        controller.shuffleModeEnabled = !controller.shuffleModeEnabled
    }

    fun stopAndClear() {
        val controller = controller ?: return
        controller.stop()
        controller.clearMediaItems()
        publish()
    }

    private fun startTicker() {
        if (ticker?.isActive == true) return
        ticker = scope.launch {
            while (isActive) {
                publishPosition()
                delay(POSITION_POLL_INTERVAL_MS)
            }
        }
    }

    private fun stopTicker() {
        ticker?.cancel()
        ticker = null
        publishPosition()
    }

    private fun publishPosition() {
        val controller = controller ?: return
        _snapshot.update {
            it.copy(
                positionMs = controller.currentPosition.coerceAtLeast(0),
                durationMs = controller.duration.coerceAtLeast(0),
            )
        }
    }

    private fun publish() {
        val controller = controller ?: return
        val metadata = controller.currentMediaItem?.mediaMetadata
        _snapshot.update {
            it.copy(
                connected = true,
                songId = controller.currentMediaItem?.mediaId?.toLongOrNull() ?: -1,
                title = metadata?.title?.toString().orEmpty(),
                artist = metadata?.artist?.toString().orEmpty(),
                album = metadata?.albumTitle?.toString().orEmpty(),
                isPlaying = controller.isPlaying,
                positionMs = controller.currentPosition.coerceAtLeast(0),
                durationMs = controller.duration.coerceAtLeast(0),
                hasQueue = controller.mediaItemCount > 0,
                repeatMode = PlaybackSnapshot.repeatModeOf(controller.repeatMode),
                shuffleEnabled = controller.shuffleModeEnabled,
                errorMessage = null,
            )
        }
    }

    private fun Song.toMediaItem(): MediaItem =
        MediaItem.Builder()
            .setMediaId(id.toString())
            .setUri(uri)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title)
                    .setArtist(artist)
                    .setAlbumTitle(album)
                    .build(),
            )
            .build()

    private companion object {
        const val POSITION_POLL_INTERVAL_MS = 500L
        const val RESTART_THRESHOLD_MS = 3_000L
    }
}

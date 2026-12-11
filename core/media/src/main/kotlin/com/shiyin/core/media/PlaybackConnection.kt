package com.shiyin.core.media

import android.content.ComponentName
import android.content.Context
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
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

    private val _queue = MutableStateFlow<List<QueueEntry>>(emptyList())
    val queue: StateFlow<List<QueueEntry>> = _queue.asStateFlow()

    private var controller: MediaController? = null
    private var connecting = false
    private var ticker: Job? = null

    /** 冷启动时 controller 可能还没连上，先把恢复请求挂起，连上后再执行。 */
    private var pendingRestore: Song? = null

    /** 恢复上次播放不是「用户播放」，必须跳过这一次历史记录，否则每次冷启动都会加一次播放次数。 */
    private var suppressNextHistoryRecord = false

    /**
     * 服务被回收（例如划掉最近任务且未在播放）时 controller 会断开。
     * 必须清掉引用，否则下一次 connect() 看到 controller != null 就直接返回，
     * 播放控制会一直作用在一个已断开的会话上。
     */
    private val controllerListener = object : MediaController.Listener {
        override fun onDisconnected(controller: MediaController) {
            if (this@PlaybackConnection.controller !== controller) return
            this@PlaybackConnection.controller = null
            stopTicker()
            _snapshot.update { it.copy(connected = false, isPlaying = false) }
        }
    }

    private val playerListener = object : Player.Listener {

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) {
                // 同一首歌重试成功后不会触发切歌回调，这里补一次错误清除。
                _snapshot.update { it.copy(errorMessage = null) }
                startTicker()
            } else {
                stopTicker()
            }
            publish()
        }

        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            // 队列结构变化（setMediaItems / 增删）只在这里发生，与进度刷新解耦。
            publishQueue()
            publish()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_SEEK) {
                // 真正的切歌意味着上一个错误已经过去，这里才是清空错误的时机。
                _snapshot.update { it.copy(errorMessage = null) }
            }
            publish()
            publishQueue()
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK) return
            if (suppressNextHistoryRecord) {
                suppressNextHistoryRecord = false
                return
            }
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
        if (controller != null || connecting) return
        connecting = true

        val future = MediaController.Builder(context, sessionToken)
            .setListener(controllerListener)
            .buildAsync()
        future.addListener(
            {
                connecting = false
                val connected = runCatching { future.get() }.getOrNull()
                controller = connected
                connected?.addListener(playerListener)
                publishQueue()
                publish()
                connected?.let { ready ->
                    pendingRestore?.let { song ->
                        pendingRestore = null
                        applyRestore(ready, song)
                    }
                }
            },
            // MediaController 必须在主线程创建与访问。
            ContextCompat.getMainExecutor(context),
        )
    }

    fun playQueue(queue: PlayQueue) {
        val controller = controller ?: return
        if (queue.isEmpty) return

        suppressNextHistoryRecord = false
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

    /**
     * 从队列指定位置开始播放。
     * seekToDefaultPosition 会把进度归零，避免「点第 5 首却从上一首的 2:30 开始」。
     */
    fun playItemAt(index: Int) {
        val controller = controller ?: return
        if (index !in 0 until controller.mediaItemCount) return
        suppressNextHistoryRecord = false
        controller.seekToDefaultPosition(index)
        controller.play()
    }

    /**
     * 恢复上次播放的歌曲：只 prepare 不 play。
     *
     * 两个约束：
     * 1) 已有会话（例如 Service 还活着）时不覆盖，否则会把用户正在听的队列冲掉；
     * 2) 冷启动不自动出声，恢复的是「上次听到哪」，不是「开机就放」。
     */
    fun restoreLastSong(song: Song) {
        val controller = controller
        if (controller == null) {
            // MediaController 是异步连接的，冷启动时这里通常还没就绪。
            pendingRestore = song
            return
        }
        applyRestore(controller, song)
    }

    private fun applyRestore(controller: MediaController, song: Song) {
        if (controller.mediaItemCount > 0) return
        suppressNextHistoryRecord = true
        controller.setMediaItem(song.toMediaItem())
        controller.prepare()
    }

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
        publishQueue()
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
                queueIndex = controller.currentMediaItemIndex.takeIf { it >= 0 } ?: -1,
                repeatMode = PlaybackSnapshot.repeatModeOf(controller.repeatMode),
                shuffleEnabled = controller.shuffleModeEnabled,
            )
        }
    }

    private fun publishQueue() {
        val controller = controller ?: return
        val entries = buildList {
            for (index in 0 until controller.mediaItemCount) {
                val item = controller.getMediaItemAt(index)
                add(
                    QueueEntry(
                        index = index,
                        songId = item.mediaId.toLongOrNull() ?: -1,
                        title = item.mediaMetadata.title?.toString().orEmpty(),
                        artist = item.mediaMetadata.artist?.toString().orEmpty(),
                    ),
                )
            }
        }
        _queue.value = entries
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

package com.shiyin.core.media

import androidx.media3.common.Player
import com.shiyin.core.model.RepeatMode

/**
 * UI 只读这一个快照。
 *
 * 刻意不做成「一堆分散的 StateFlow」：播放器状态天然是一个整体，
 * 拆开会让 Compose 在 500ms 的进度刷新里产生多次重组。
 */
data class PlaybackSnapshot(
    val connected: Boolean = false,
    val songId: Long = -1,
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val isPlaying: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val hasQueue: Boolean = false,
    val queueIndex: Int = -1,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val shuffleEnabled: Boolean = false,
    val errorMessage: String? = null,
) {
    val hasSong: Boolean get() = songId >= 0

    companion object {
        fun repeatModeOf(playerRepeatMode: Int): RepeatMode = when (playerRepeatMode) {
            Player.REPEAT_MODE_ONE -> RepeatMode.ONE
            Player.REPEAT_MODE_ALL -> RepeatMode.ALL
            else -> RepeatMode.OFF
        }
    }
}

/**
 * 队列项。
 *
 * 与 PlaybackSnapshot 分开成两条流：快照每 500ms 变一次，队列只在增删/切歌时变。
 * 合成一条会让队列列表在进度刷新时被反复重建。
 */
data class QueueEntry(
    val index: Int,
    val songId: Long,
    val title: String,
    val artist: String,
)

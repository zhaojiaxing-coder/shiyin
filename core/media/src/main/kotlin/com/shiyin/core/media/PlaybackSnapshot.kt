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

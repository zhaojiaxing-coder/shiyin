package com.shiyin.core.data.usecase

import com.shiyin.core.model.Song
import javax.inject.Inject

/**
 * 播放队列的构建规则（领域逻辑，不属于任何 UI）。
 *
 * 规则：以用户点击的那首歌为起点，队列沿用当前列表顺序。
 * 不做「点击项置顶」之类的隐式重排——用户看到的顺序就是他听到的顺序。
 */
data class PlayQueue(
    val songs: List<Song>,
    val startIndex: Int,
) {
    val isEmpty: Boolean get() = songs.isEmpty()
}

class BuildQueueUseCase @Inject constructor() {

    operator fun invoke(orderedSongs: List<Song>, clickedSongId: Long): PlayQueue {
        if (orderedSongs.isEmpty()) return PlayQueue(emptyList(), 0)

        val index = orderedSongs.indexOfFirst { it.id == clickedSongId }
        // 列表可能在点击与构建之间被刷新，找不到就从头播，而不是崩掉。
        return PlayQueue(orderedSongs, if (index >= 0) index else 0)
    }
}

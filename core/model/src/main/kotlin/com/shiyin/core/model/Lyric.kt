package com.shiyin.core.model

/** 一行歌词。timeMs 为相对歌曲开头的毫秒偏移。 */
data class LyricLine(
    val timeMs: Long,
    val text: String,
)

/**
 * 歌词整体。synced 为空表示只有纯文本（无时间轴），UI 需要退化为可滚动文本。
 */
data class Lyric(
    val synced: List<LyricLine> = emptyList(),
    val plain: String = "",
    val fromCache: Boolean = false,
) {
    val isSynced: Boolean get() = synced.isNotEmpty()
    val isEmpty: Boolean get() = synced.isEmpty() && plain.isBlank()

    companion object {
        val EMPTY = Lyric()
    }
}

/** 播放循环模式。ONE 与 ALL 互斥，OFF 播完队列即停。 */
enum class RepeatMode {
    OFF,
    ALL,
    ONE,
}

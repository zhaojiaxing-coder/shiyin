package com.shiyin.core.model

/**
 * 一首可播放曲目的领域模型。
 *
 * 注意：这里刻意不出现任何 Android 类型（Uri、Cursor、MediaItem）。
 * 平台细节在 data 层映射进来，UI/领域层只认这个纯 Kotlin 数据结构——
 * 这也是 core:model 能做成 JVM 模块、单测跑得最快的原因。
 */
data class Song(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val albumId: Long,
    val durationMs: Long,
    val uri: String,
    val trackNumber: Int = 0,
    val year: Int = 0,
    val dateAddedSec: Long = 0,
) {
    /**
     * 用于跨数据源匹配的稳定键（在线歌词/封面接口按「艺术家 + 标题 + 时长」检索）。
     * 时长取整到秒：不同接口对时长的精度不一致，用毫秒会导致缓存永远命中不了。
     */
    val matchKey: String
        get() = "${artist.trim().lowercase()}|${title.trim().lowercase()}|${durationMs / 1000}"
}

/** 用户自建歌单。songCount 由 SQL 聚合出来，避免 UI 再做一次 N+1 查询。 */
data class Playlist(
    val id: Long,
    val name: String,
    val songCount: Int,
    val createdAtSec: Long,
)

enum class SongSort {
    TITLE,
    ARTIST,
    RECENT,
    ;

    fun label(): String = when (this) {
        TITLE -> "按标题"
        ARTIST -> "按歌手"
        RECENT -> "最近添加"
    }
}

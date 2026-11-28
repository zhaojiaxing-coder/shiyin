package com.shiyin.core.data.usecase

import com.shiyin.core.model.Song
import javax.inject.Inject

/**
 * 本地搜索。
 *
 * 纯函数、无 IO，所以可以穷举边界：空查询、多关键词、大小写、中文、命中优先级。
 * 排序分值体现了产品判断：标题前缀命中 > 标题包含 > 歌手 > 专辑。
 */
class SearchSongsUseCase @Inject constructor() {

    operator fun invoke(songs: List<Song>, rawQuery: String): List<Song> {
        val tokens = rawQuery.trim().lowercase().split(WHITESPACE).filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return emptyList()

        return songs.asSequence()
            .mapNotNull { song -> score(song, tokens)?.let { scored -> Scored(song, scored) } }
            .sortedWith(
                compareByDescending<Scored> { it.score }
                    .thenBy { it.song.title.lowercase() },
            )
            .map { it.song }
            .toList()
    }

    private fun score(song: Song, tokens: List<String>): Int? {
        val title = song.title.lowercase()
        val artist = song.artist.lowercase()
        val album = song.album.lowercase()

        var total = 0
        for (token in tokens) {
            total += when {
                title.startsWith(token) -> SCORE_TITLE_PREFIX
                title.contains(token) -> SCORE_TITLE_CONTAINS
                artist.contains(token) -> SCORE_ARTIST
                album.contains(token) -> SCORE_ALBUM
                // 任一关键词不命中即整首排除，保证多词查询是「与」语义。
                else -> return null
            }
        }
        return total
    }

    private data class Scored(val song: Song, val score: Int)

    private companion object {
        val WHITESPACE = Regex("\\s+")
        const val SCORE_TITLE_PREFIX = 100
        const val SCORE_TITLE_CONTAINS = 60
        const val SCORE_ARTIST = 40
        const val SCORE_ALBUM = 20
    }
}

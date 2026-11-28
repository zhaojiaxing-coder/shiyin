package com.shiyin.core.data.artwork

import android.util.LruCache
import com.shiyin.core.common.AppDispatchers
import com.shiyin.core.data.settings.SettingsRepository
import com.shiyin.core.model.Song
import com.shiyin.core.network.ItunesApi
import com.shiyin.core.network.ItunesTrackDto
import com.shiyin.core.network.apiCall
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

interface ArtworkRepository {
    /** 返回可直接交给 Coil 的封面地址；找不到或用户关闭在线补全时返回 null。 */
    suspend fun artworkUrl(song: Song): String?
}

@Singleton
class DefaultArtworkRepository @Inject constructor(
    private val api: ItunesApi,
    private val settings: SettingsRepository,
    private val dispatchers: AppDispatchers,
) : ArtworkRepository {

    // 内存级缓存：同一首歌在列表里可能被组合多次，没必要每次重组都发一次请求。
    private val memoryCache = LruCache<String, String>(CACHE_SIZE)

    override suspend fun artworkUrl(song: Song): String? = withContext(dispatchers.io) {
        memoryCache.get(song.matchKey)?.let { return@withContext it.ifBlank { null } }

        if (!settings.settings.first().networkEnrichment) return@withContext null

        val term = "${song.artist} ${song.title}"
        val url = apiCall { api.searchSongs(term = term) }
            .getOrNull()
            ?.results
            ?.firstOrNull { matches(it, song) }
            ?.artworkUrl100
            ?.replace("100x100", "600x600")

        // 空字符串也写缓存，避免「查不到」的歌每次都重新请求。
        memoryCache.put(song.matchKey, url.orEmpty())
        url
    }

    /** 接口按关键词检索，可能返回翻唱；标题必须一致才认。 */
    private fun matches(dto: ItunesTrackDto, song: Song): Boolean =
        dto.trackName?.trim()?.equals(song.title.trim(), ignoreCase = true) == true

    private companion object {
        const val CACHE_SIZE = 64
    }
}

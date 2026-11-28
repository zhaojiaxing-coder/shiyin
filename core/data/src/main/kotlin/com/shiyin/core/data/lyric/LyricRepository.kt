package com.shiyin.core.data.lyric

import com.shiyin.core.common.AppDispatchers
import com.shiyin.core.common.LrcParser
import com.shiyin.core.common.TimeSource
import com.shiyin.core.data.settings.SettingsRepository
import com.shiyin.core.database.dao.LyricDao
import com.shiyin.core.database.entity.LyricEntity
import com.shiyin.core.model.Lyric
import com.shiyin.core.model.Song
import com.shiyin.core.network.LrclibApi
import com.shiyin.core.network.LrclibTrackDto
import com.shiyin.core.network.apiCall
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

interface LyricRepository {
    /** 命中缓存不发请求；未命中且用户关闭了在线补全时返回失败，UI 退化为「无歌词」。 */
    suspend fun lyricFor(song: Song): Result<Lyric>
}

@Singleton
class DefaultLyricRepository @Inject constructor(
    private val api: LrclibApi,
    private val lyricDao: LyricDao,
    private val settings: SettingsRepository,
    private val dispatchers: AppDispatchers,
    private val timeSource: TimeSource,
) : LyricRepository {

    override suspend fun lyricFor(song: Song): Result<Lyric> = withContext(dispatchers.io) {
        lyricDao.find(song.matchKey)?.let { cached ->
            return@withContext Result.success(decode(cached.raw, fromCache = true))
        }

        if (!settings.settings.first().networkEnrichment) {
            return@withContext Result.failure(IllegalStateException("已关闭在线歌词补全"))
        }

        apiCall { api.search(song.title, song.artist, song.album) }
            .mapCatching { candidates -> pickBest(candidates, song) }
            .onSuccess { best ->
                val raw = best.syncedLyrics ?: best.plainLyrics.orEmpty()
                lyricDao.upsert(
                    LyricEntity(
                        matchKey = song.matchKey,
                        raw = raw,
                        hasSync = !best.syncedLyrics.isNullOrBlank(),
                        fetchedAtSec = timeSource.nowMillis() / 1000,
                    ),
                )
            }
            .map { best -> decode(best.syncedLyrics ?: best.plainLyrics.orEmpty(), fromCache = false) }
    }

    /**
     * 选词规则（与 specs/050-enrichment.md 的 SPEC-ENRICH-02 一致）：
     * 1. 先找「有同步时间轴 且 时长差 ≤ 4s」的候选，取时长最接近的一条；
     * 2. 若没有满足容差的同步歌词，退化为「全量候选里时长最接近的一条」。
     *
     * 不允许「同步但明显是另一首歌」——错歌的同步歌词比没有歌词更糟。
     */
    private fun pickBest(candidates: List<LrclibTrackDto>, song: Song): LrclibTrackDto {
        val usable = candidates.filter {
            !it.syncedLyrics.isNullOrBlank() || !it.plainLyrics.isNullOrBlank()
        }
        if (usable.isEmpty()) throw NoSuchElementException("没有可用歌词")

        val targetSec = song.durationMs / 1000.0
        val withinTolerance = usable.filter {
            !it.syncedLyrics.isNullOrBlank() && abs(it.duration - targetSec) <= TOLERANCE_SEC
        }
        if (withinTolerance.isNotEmpty()) {
            return withinTolerance.minByOrNull { abs(it.duration - targetSec) }
                ?: throw NoSuchElementException("没有可用歌词")
        }

        return usable.minByOrNull { abs(it.duration - targetSec) }
            ?: throw NoSuchElementException("没有可用歌词")
    }

    private fun decode(raw: String, fromCache: Boolean): Lyric {
        if (raw.isBlank()) return Lyric.EMPTY
        val lines = LrcParser.parse(raw)
        return Lyric(synced = lines, plain = raw, fromCache = fromCache)
    }

    private companion object {
        /** 4 秒容差：吸收不同来源的编码误差与前后奏差异，又不至于把现场版认成录音室版。 */
        const val TOLERANCE_SEC = 4.0
    }
}

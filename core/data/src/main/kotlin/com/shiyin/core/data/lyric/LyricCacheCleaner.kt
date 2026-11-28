package com.shiyin.core.data.lyric

import com.shiyin.core.common.AppDispatchers
import com.shiyin.core.common.TimeSource
import com.shiyin.core.database.dao.LyricDao
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 歌词缓存清理。
 *
 * 缓存是「只增不减」的：每播一首没缓存过的歌就多一行。若不做淘汰，
 * 长期使用后数据库会缓慢膨胀。策略很简单——超过保留期的行直接删，
 * 下次播放时按需重新拉取，代价只有一次网络请求。
 */
@Singleton
class LyricCacheCleaner @Inject constructor(
    private val lyricDao: LyricDao,
    private val timeSource: TimeSource,
    private val dispatchers: AppDispatchers,
) {

    suspend fun runOnce(): Int = withContext(dispatchers.io) {
        val cutoffSec = timeSource.nowMillis() / 1000 - RETENTION_SECONDS
        val before = lyricDao.count()
        lyricDao.deleteOlderThan(cutoffSec)
        // 返回删除条数，便于日志观察；DAO 的 delete 不返回行数，这里用差值近似。
        (before - lyricDao.count()).coerceAtLeast(0)
    }

    companion object {
        /** 60 天：热门歌会在此期间被重播并自然刷新，冷门歌被删掉也不心疼。 */
        const val RETENTION_SECONDS: Long = 60L * 24 * 60 * 60
    }
}

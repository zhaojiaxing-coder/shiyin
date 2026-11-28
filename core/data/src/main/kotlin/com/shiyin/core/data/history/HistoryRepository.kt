package com.shiyin.core.data.history

import com.shiyin.core.common.AppDispatchers
import com.shiyin.core.common.TimeSource
import com.shiyin.core.database.dao.HistoryDao
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

interface HistoryRepository {
    fun observeRecentSongIds(limit: Int = DEFAULT_LIMIT): Flow<List<Long>>
    suspend fun recordPlayed(songId: Long)
    suspend fun clear()

    companion object {
        const val DEFAULT_LIMIT = 20
    }
}

@Singleton
class DefaultHistoryRepository @Inject constructor(
    private val historyDao: HistoryDao,
    private val dispatchers: AppDispatchers,
    private val timeSource: TimeSource,
) : HistoryRepository {

    override fun observeRecentSongIds(limit: Int): Flow<List<Long>> =
        historyDao.observeRecent(limit)
            .map { rows -> rows.map { it.songId } }
            .flowOn(dispatchers.io)

    override suspend fun recordPlayed(songId: Long) = withContext(dispatchers.io) {
        historyDao.record(songId = songId, playedAtSec = timeSource.nowMillis() / 1000)
    }

    override suspend fun clear() = withContext(dispatchers.io) {
        historyDao.clear()
    }
}

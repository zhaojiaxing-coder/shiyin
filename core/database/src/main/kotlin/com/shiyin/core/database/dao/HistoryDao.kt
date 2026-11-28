package com.shiyin.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.shiyin.core.database.entity.PlayHistoryEntity
import kotlinx.coroutines.flow.Flow

@Dao
abstract class HistoryDao {

    @Query("SELECT * FROM play_history ORDER BY lastPlayedAtSec DESC LIMIT :limit")
    abstract fun observeRecent(limit: Int): Flow<List<PlayHistoryEntity>>

    @Query("SELECT playCount FROM play_history WHERE songId = :songId")
    abstract suspend fun playCount(songId: Long): Int?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun upsert(entity: PlayHistoryEntity)

    /**
     * 记录一次播放：读-改-写放进事务。
     * 用 @Query 写 UPSERT 在 Room 的 SQL 校验里不稳定，这里改用显式事务，行为更可预测。
     */
    @Transaction
    open suspend fun record(songId: Long, playedAtSec: Long) {
        val current = playCount(songId) ?: 0
        upsert(
            PlayHistoryEntity(
                songId = songId,
                lastPlayedAtSec = playedAtSec,
                playCount = current + 1,
            ),
        )
    }

    @Query("DELETE FROM play_history")
    abstract suspend fun clear()
}

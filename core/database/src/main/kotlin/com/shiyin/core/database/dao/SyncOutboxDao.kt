package com.shiyin.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.shiyin.core.database.entity.SyncOutboxEntity

@Dao
interface SyncOutboxDao {

    @Query("SELECT * FROM sync_outbox WHERE syncedAtSec IS NULL ORDER BY logicalTs ASC, opId ASC")
    suspend fun pending(): List<SyncOutboxEntity>

    @Query("SELECT MAX(logicalTs) FROM sync_outbox WHERE deviceId = :deviceId")
    suspend fun lastLogicalTs(deviceId: String): Long?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(changes: List<SyncOutboxEntity>)

    @Query("UPDATE sync_outbox SET syncedAtSec = :syncedAt WHERE opId IN (:opIds)")
    suspend fun markSynced(opIds: List<String>, syncedAt: Long)

    @Query("DELETE FROM sync_outbox WHERE syncedAtSec IS NOT NULL AND syncedAtSec < :beforeSec")
    suspend fun pruneSynced(beforeSec: Long)
}

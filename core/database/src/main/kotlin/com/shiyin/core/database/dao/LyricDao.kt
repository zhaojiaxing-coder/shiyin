package com.shiyin.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.shiyin.core.database.entity.LyricEntity

@Dao
interface LyricDao {

    @Query("SELECT * FROM lyrics WHERE matchKey = :matchKey LIMIT 1")
    suspend fun find(matchKey: String): LyricEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: LyricEntity)

    @Query("DELETE FROM lyrics WHERE fetchedAtSec < :beforeSec")
    suspend fun deleteOlderThan(beforeSec: Long)

    @Query("SELECT COUNT(*) FROM lyrics")
    suspend fun count(): Int
}

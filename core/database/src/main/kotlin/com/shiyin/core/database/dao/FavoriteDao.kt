package com.shiyin.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.shiyin.core.database.entity.FavoriteEntity
import kotlinx.coroutines.flow.Flow

/**
 * 用 abstract class 而不是 interface：Room 对「带默认实现的接口方法」支持依赖 Kotlin 的
 * jvm-default 编译选项，一旦编译参数变化就会在生成实现类时报错。
 * 抽象类的 open 方法没有这个隐患。
 */
@Dao
abstract class FavoriteDao {

    @Query("SELECT songId FROM favorites ORDER BY addedAtSec DESC")
    abstract fun observeIds(): Flow<List<Long>>

    @Query("SELECT EXISTS(SELECT 1 FROM favorites WHERE songId = :songId)")
    abstract fun observeIsFavorite(songId: Long): Flow<Boolean>

    @Query("SELECT EXISTS(SELECT 1 FROM favorites WHERE songId = :songId)")
    abstract suspend fun isFavorite(songId: Long): Boolean

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun add(entity: FavoriteEntity)

    @Query("DELETE FROM favorites WHERE songId = :songId")
    abstract suspend fun remove(songId: Long)

    /**
     * 读-改-写放进一个事务。
     * 若在仓库层先查再写，两次点击之间会有窗口期，导致「点两下反而收藏了」。
     */
    @Transaction
    open suspend fun toggle(songId: Long, addedAtSec: Long) {
        if (isFavorite(songId)) remove(songId) else add(FavoriteEntity(songId, addedAtSec))
    }
}

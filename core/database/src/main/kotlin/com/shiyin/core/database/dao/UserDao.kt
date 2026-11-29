package com.shiyin.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.shiyin.core.database.entity.UserEntity

@Dao
interface UserDao {

    @Query("SELECT * FROM users WHERE username = :username LIMIT 1")
    suspend fun findByUsername(username: String): UserEntity?

    @Query("SELECT * FROM users WHERE id = :id LIMIT 1")
    suspend fun findById(id: Long): UserEntity?

    @Query("SELECT COUNT(*) FROM users")
    suspend fun count(): Int

    /**
     * 用户名唯一索引 + ABORT：重复注册会抛约束异常，
     * 由仓储翻译成「用户名已被占用」，而不是先查后插（那有竞态）。
     */
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: UserEntity): Long
}

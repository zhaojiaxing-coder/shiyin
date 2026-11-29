package com.shiyin.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * 设备内账号。
 *
 * 只存「用户名 + 盐 + 口令散列」，不存明文、不存邮箱/手机号：
 * 本地账号的用途是区分同一台设备上的多个使用者，不是做身份认证服务。
 */
@Entity(
    tableName = "users",
    indices = [Index(value = ["username"], unique = true)],
)
data class UserEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val username: String,
    @ColumnInfo(name = "password_hash") val passwordHash: String,
    val salt: String,
    @ColumnInfo(name = "created_at") val createdAtSec: Long,
)

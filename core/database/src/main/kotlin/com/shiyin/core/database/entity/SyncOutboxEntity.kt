package com.shiyin.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * 待提交到服务端的同步操作（outbox）。
 *
 * 只新增这一张表，现有 6 张 Room 表的列与语义不动：
 * - opId 幂等键，与服务端 `sync_changes(user_id,op_id)` 唯一约束对应；
 * - logicalTs 在本地单调递增，服务端会重新打戳，客户端时钟不被信任；
 * - payload 存 JSON 文本，解析规则升级不需要迁移；
 * - syncedAtSec 非空表示已确认提交，保留一段时间后由清理任务删除。
 */
@Entity(
    tableName = "sync_outbox",
    indices = [Index(value = ["syncedAtSec"])],
)
data class SyncOutboxEntity(
    @PrimaryKey
    @ColumnInfo(name = "opId")
    val opId: String,

    @ColumnInfo(name = "deviceId")
    val deviceId: String,

    @ColumnInfo(name = "entity")
    val entity: String,

    @ColumnInfo(name = "entityKey")
    val entityKey: String,

    @ColumnInfo(name = "op")
    val op: String,

    @ColumnInfo(name = "payload")
    val payload: String,

    @ColumnInfo(name = "logicalTs")
    val logicalTs: Long,

    @ColumnInfo(name = "updatedAtSec")
    val updatedAtSec: Long,

    @ColumnInfo(name = "syncedAtSec")
    val syncedAtSec: Long? = null,
)

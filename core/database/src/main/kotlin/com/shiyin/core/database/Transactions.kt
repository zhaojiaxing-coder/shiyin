package com.shiyin.core.database

import androidx.room.withTransaction

/**
 * 事务边界的单点入口。
 *
 * room-ktx 只在 core:database 内部声明，这里包一层后，上层不必直接依赖
 * Room 的协程扩展；同时提醒调用方：事务块里不要做网络或文件 IO。
 */
suspend fun <T> ShiyinDatabase.inTransaction(block: suspend () -> T): T = withTransaction(block)

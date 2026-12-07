package com.shiyin.core.data.sync

import com.shiyin.core.common.AppDispatchers
import com.shiyin.core.common.TimeSource
import com.shiyin.core.database.dao.SyncOutboxDao
import com.shiyin.core.database.entity.SyncOutboxEntity
import com.shiyin.core.datastore.BackendStore
import com.shiyin.core.datastore.SessionStore
import com.shiyin.core.network.server.ServerApiProvider
import com.shiyin.core.network.server.ServerDeviceRequest
import com.shiyin.core.network.server.ServerSyncChangeRequest
import com.shiyin.core.network.server.ServerSyncChangeDto
import com.shiyin.core.network.server.ServerSyncPullResponse
import com.shiyin.core.network.server.ServerSyncPushResponse
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import javax.inject.Inject
import javax.inject.Singleton

/** 一次拉取的返回；调用方把变更应用到本地库后再调用 `ackPull(nextSeq)`。 */
data class RemoteSyncBatch(
    val changes: List<ServerSyncChangeDto>,
    val nextSeq: Long,
    val hasMore: Boolean,
)

/**
 * 同步编排：只负责「入队 → 推送 → 拉取」，不改写现有 Room 6 张表。
 *
 * 合并在服务端完成；端侧拿到变更后的应用逻辑由后续 UI 层接入，避免这轮把
 * 未确认的本地字段语义写死。所有方法仅在 REMOTE 账号有 token 时工作。
 */
@Singleton
class RemoteSyncRepository @Inject constructor(
    private val apiProvider: ServerApiProvider,
    private val backendStore: BackendStore,
    private val sessionStore: SessionStore,
    private val outboxDao: SyncOutboxDao,
    private val dispatchers: AppDispatchers,
    private val json: Json,
    private val timeSource: TimeSource,
) {

    suspend fun ensureDevice(): String = withContext(dispatchers.io) {
        val token = requireToken()
        val deviceId = sessionStore.ensureDeviceId()
        apiProvider.api(backendStore.baseUrl.first())
            .registerDevice(bearer(token), ServerDeviceRequest(deviceId = deviceId, platform = "ANDROID"))
        deviceId
    }

    /** 本地逻辑时钟取「已确认游标」与 outbox 最大值中较大者，保证离线期间单调递增。 */
    suspend fun enqueue(
        entity: String,
        entityKey: String,
        op: String,
        payload: JsonObject,
    ): String = withContext(dispatchers.io) {
        val deviceId = sessionStore.ensureDeviceId()
        val opId = java.util.UUID.randomUUID().toString()
        val logicalTs = maxOf(
            sessionStore.syncCursor.first(),
            outboxDao.lastLogicalTs(deviceId) ?: 0L,
        ) + 1
        outboxDao.insertAll(
            listOf(
                SyncOutboxEntity(
                    opId = opId,
                    deviceId = deviceId,
                    entity = entity,
                    entityKey = entityKey,
                    op = op,
                    payload = payload.toString(),
                    logicalTs = logicalTs,
                    updatedAtSec = timeSource.nowMillis() / 1000,
                ),
            ),
        )
        opId
    }

    suspend fun pushPending(): ServerSyncPushResponse? = withContext(dispatchers.io) {
        val token = requireToken()
        val deviceId = sessionStore.ensureDeviceId()
        val pending = outboxDao.pending()
        if (pending.isEmpty()) return@withContext null
        val request = com.shiyin.core.network.server.ServerSyncPushRequest(
            deviceId = deviceId,
            changes = pending.map { row ->
                ServerSyncChangeRequest(
                    opId = row.opId,
                    logicalTs = row.logicalTs,
                    entity = row.entity,
                    entityKey = row.entityKey,
                    op = row.op,
                    payload = json.parseToJsonElement(row.payload) as? JsonObject ?: JsonObject(emptyMap()),
                )
            },
        )
        val response = apiProvider.api(backendStore.baseUrl.first()).pushSync(bearer(token), request)
        outboxDao.markSynced(pending.map { it.opId }, timeSource.nowMillis() / 1000)
        response
    }

    suspend fun pull(limit: Int = 200): RemoteSyncBatch = withContext(dispatchers.io) {
        val token = requireToken()
        val deviceId = sessionStore.ensureDeviceId()
        val since = sessionStore.syncCursor.first()
        val response: ServerSyncPullResponse = apiProvider.api(backendStore.baseUrl.first())
            .pullSync(bearer(token), deviceId, since, limit)
        RemoteSyncBatch(response.changes, response.nextSeq, response.hasMore)
    }

    /** 仅在本地成功应用整批变更后调用；部分应用会永久跳过未应用的变更。 */
    suspend fun ackPull(nextSeq: Long) = withContext(dispatchers.io) {
        sessionStore.setSyncCursor(nextSeq)
    }

    suspend fun pruneSynced(retentionSec: Long = 7 * 24 * 3600L) = withContext(dispatchers.io) {
        outboxDao.pruneSynced(timeSource.nowMillis() / 1000 - retentionSec)
    }

    private suspend fun requireToken(): String =
        sessionStore.token.first() ?: error("请先登录服务器账号")

    private fun bearer(token: String): String = "Bearer $token"
}

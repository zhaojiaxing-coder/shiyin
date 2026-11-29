package com.shiyin.server.service

import com.fasterxml.jackson.core.type.TypeReference
import com.fasterxml.jackson.databind.ObjectMapper
import com.shiyin.server.domain.DeviceEntity
import com.shiyin.server.domain.DeviceRepository
import com.shiyin.server.domain.SyncChangeEntity
import com.shiyin.server.domain.SyncChangeRepository
import com.shiyin.server.domain.SyncCursorEntity
import com.shiyin.server.domain.SyncCursorRepository
import com.shiyin.server.domain.SyncFavoriteEntity
import com.shiyin.server.domain.SyncFavoriteRepository
import com.shiyin.server.domain.SyncPlayHistoryEntity
import com.shiyin.server.domain.SyncPlayHistoryRepository
import com.shiyin.server.domain.SyncPlaylistEntity
import com.shiyin.server.domain.SyncPlaylistRepository
import com.shiyin.server.domain.SyncPlaylistSongEntity
import com.shiyin.server.domain.SyncPlaylistSongRepository
import com.shiyin.server.web.ApiException
import com.shiyin.server.web.SyncChangeDto
import com.shiyin.server.web.SyncChangeRequest
import com.shiyin.server.web.SyncCursorDto
import com.shiyin.server.web.SyncPushResponse
import com.shiyin.server.web.SyncPushResult
import com.shiyin.server.web.SyncPullResponse
import com.shiyin.server.web.SyncStatusResponse
import org.springframework.data.domain.PageRequest
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/**
 * 同步合并规则（与 docs/data-layer-design-2026-11-29.md §7 对齐）：
 * 收藏/歌单歌曲 OR-Set add-wins；歌单名字段级 LWW；播放次数累加；最近播放取 max；删除 tombstone。
 * 设备时钟不被信任：服务端用 max(client_ts, server_seq)+1 重新打戳。
 */
@Service
class SyncService(
    private val devices: DeviceRepository,
    private val changes: SyncChangeRepository,
    private val cursors: SyncCursorRepository,
    private val favorites: SyncFavoriteRepository,
    private val playlists: SyncPlaylistRepository,
    private val playlistSongs: SyncPlaylistSongRepository,
    private val history: SyncPlayHistoryRepository,
    private val objectMapper: ObjectMapper,
) {

    @Transactional
    fun registerDevice(userId: Long, deviceId: String, platform: String?) {
        requireDeviceId(deviceId)
        val now = nowSec()
        val device = devices.findByUserIdAndDeviceId(userId, deviceId)
        if (device == null) {
            devices.save(DeviceEntity(userId = userId, deviceId = deviceId, platform = platform, lastSeenAt = now))
        } else {
            device.platform = platform ?: device.platform
            device.lastSeenAt = now
            devices.save(device)
        }
        ensureCursor(userId, deviceId, now)
    }

    @Transactional
    fun push(userId: Long, deviceId: String, incoming: List<SyncChangeRequest>): SyncPushResponse {
        requireDeviceId(deviceId)
        if (incoming.isEmpty()) {
            throw ApiException(HttpStatus.BAD_REQUEST, "invalid_request", "changes 不能为空")
        }
        val results = incoming.map { change -> apply(userId, deviceId, change) }
        return SyncPushResponse(results = results, serverSeq = currentSeq(userId))
    }

    @Transactional
    fun pull(userId: Long, deviceId: String?, since: Long, limit: Int): SyncPullResponse {
        if (since < 0) throw ApiException(HttpStatus.BAD_REQUEST, "invalid_request", "since 不能为负数")
        if (limit !in 1..MAX_LIMIT) {
            throw ApiException(HttpStatus.BAD_REQUEST, "invalid_request", "limit 需在 1..$MAX_LIMIT 之间")
        }
        val batch = changes.findByUserIdAndSeqGreaterThanOrderBySeqAsc(
            userId,
            since,
            PageRequest.of(0, limit),
        )
        val nextSeq = batch.lastOrNull()?.seq ?: since
        val hasMore = batch.size == limit
        if (!deviceId.isNullOrBlank()) {
            requireDeviceId(deviceId)
            val now = nowSec()
            val cursor = cursors.findByUserIdAndDeviceId(userId, deviceId)
                ?: SyncCursorEntity(userId = userId, deviceId = deviceId, updatedAt = now)
            if (cursor.lastSeq < nextSeq) {
                cursor.lastSeq = nextSeq
                cursor.updatedAt = now
                cursors.save(cursor)
            }
        }
        return SyncPullResponse(
            changes = batch.map { it.toDto() },
            nextSeq = nextSeq,
            hasMore = hasMore,
        )
    }

    @Transactional(readOnly = true)
    fun status(userId: Long): SyncStatusResponse = SyncStatusResponse(
        serverSeq = currentSeq(userId),
        cursors = cursors.findAllByUserId(userId)
            .map { SyncCursorDto(it.deviceId, it.lastSeq) }
            .sortedBy { it.deviceId },
    )

    private fun apply(userId: Long, deviceId: String, change: SyncChangeRequest): SyncPushResult {
        if (change.opId.isBlank() || change.opId.length > MAX_ID_LENGTH ||
            change.entity !in ENTITIES || change.op !in OPS
        ) {
            throw ApiException(HttpStatus.BAD_REQUEST, "invalid_request", "变更记录字段不合法")
        }
        changes.findByUserIdAndOpId(userId, change.opId)?.let { existing ->
            return SyncPushResult(change.opId, existing.seq!!, duplicate = true)
        }

        if (change.entityKey.length > MAX_KEY_LENGTH) {
            throw ApiException(HttpStatus.BAD_REQUEST, "invalid_request", "entityKey 过长")
        }
        val provisionalSeq = maxOf(change.logicalTs, currentSeq(userId)) + 1
        val now = nowSec()
        val saved = changes.saveAndFlush(
            SyncChangeEntity(
                userId = userId,
                deviceId = deviceId,
                entity = change.entity,
                entityKey = change.entityKey,
                op = change.op,
                payload = objectMapper.writeValueAsString(change.payload),
                opId = change.opId,
                updatedAt = provisionalSeq,
                createdAt = now,
            ),
        )
        // seq 是全局 IDENTITY；并发用户插入会让它大于预估值，合并时序以落库后的真实 seq 为准。
        val seq = saved.seq!!
        if (seq != provisionalSeq) {
            saved.updatedAt = seq
            changes.save(saved)
        }
        merge(userId, deviceId, change, seq)
        return SyncPushResult(change.opId, seq, duplicate = false)
    }

    /** 合并结果表的更新与事件写入在同一事务内；任一失败整批回滚。 */
    private fun merge(userId: Long, deviceId: String, change: SyncChangeRequest, seq: Long) {
        val payload = change.payload
        when (change.entity) {
            ENTITY_FAVORITE -> {
                val songKey = text(payload, "songKey")
                if (change.op == OP_DELETE) {
                    // 只删删除方已观察到的 tag：并发新增的 tag 保留（add-wins）。
                    val observed = number(payload, "observedSeq") ?: change.logicalTs
                    favorites.findAllByUserIdAndSongKey(userId, songKey).forEach { row ->
                        if (row.removedAt == null && row.updatedAt <= minOf(observed, seq - 1)) {
                            row.removedAt = seq
                            row.updatedAt = seq
                            favorites.save(row)
                        }
                    }
                } else {
                    val row = favorites.findByUserIdAndSongKeyAndTag(userId, songKey, change.opId)
                    if (row == null) {
                        favorites.save(
                            SyncFavoriteEntity(
                                userId = userId,
                                songKey = songKey,
                                tag = change.opId,
                                updatedAt = seq,
                            ),
                        )
                    } else if (row.removedAt != null) {
                        row.removedAt = null
                        row.updatedAt = seq
                        favorites.save(row)
                    }
                }
            }

            ENTITY_PLAYLIST -> {
                val playlistId = text(payload, "playlistId", MAX_PLAYLIST_ID_LENGTH)
                val row = playlists.findByUserIdAndPlaylistId(userId, playlistId)
                if (change.op == OP_DELETE) {
                    if (row != null && row.deletedAt == null && seq > row.updatedAt) {
                        row.deletedAt = seq
                        row.updatedAt = seq
                        playlists.save(row)
                    }
                    return
                }
                val name = textOrNull(payload, "name")
                val position = number(payload, "position")
                val nameTs = number(payload, "nameTs") ?: seq
                val positionTs = number(payload, "positionTs") ?: seq
                val target = row ?: SyncPlaylistEntity(
                    userId = userId,
                    playlistId = playlistId,
                    name = name ?: playlistId,
                    position = position ?: seq,
                    nameUpdatedAt = nameTs,
                    positionUpdatedAt = positionTs,
                    updatedAt = seq,
                )
                if (name != null && nameTs >= target.nameUpdatedAt) {
                    target.name = name.take(MAX_NAME_LENGTH)
                    target.nameUpdatedAt = nameTs
                }
                if (position != null && positionTs >= target.positionUpdatedAt) {
                    target.position = position
                    target.positionUpdatedAt = positionTs
                }
                target.deletedAt = null // 新的 upsert 让 tombstone 复活
                target.updatedAt = maxOf(seq, target.updatedAt)
                playlists.save(target)
            }

            ENTITY_PLAYLIST_SONG -> {
                val playlistId = text(payload, "playlistId", MAX_PLAYLIST_ID_LENGTH)
                val songKey = text(payload, "songKey")
                if (change.op == OP_DELETE) {
                    val observed = number(payload, "observedSeq") ?: change.logicalTs
                    playlistSongs.findAllByUserIdAndPlaylistIdAndSongKey(userId, playlistId, songKey)
                        .forEach { row ->
                            if (row.removedAt == null && row.updatedAt <= minOf(observed, seq - 1)) {
                                row.removedAt = seq
                                row.updatedAt = seq
                                playlistSongs.save(row)
                            }
                        }
                } else {
                    val rank = (textOrNull(payload, "rank")?.takeIf { it.isNotBlank() }
                        ?: "%020d-%s".format(seq, deviceId)).take(MAX_RANK_LENGTH)
                    val row = playlistSongs.findAllByUserIdAndPlaylistIdAndSongKey(userId, playlistId, songKey)
                        .firstOrNull { it.tag == change.opId }
                    if (row == null) {
                        playlistSongs.save(
                            SyncPlaylistSongEntity(
                                userId = userId,
                                playlistId = playlistId,
                                songKey = songKey,
                                tag = change.opId,
                                rank = rank,
                                updatedAt = seq,
                            ),
                        )
                    } else if (row.removedAt != null) {
                        row.removedAt = null
                        row.rank = rank
                        row.updatedAt = seq
                        playlistSongs.save(row)
                    }
                }
            }

            ENTITY_PLAY_HISTORY -> {
                if (change.op == OP_DELETE) {
                    throw ApiException(HttpStatus.BAD_REQUEST, "invalid_request", "播放历史不支持删除操作")
                }
                val songKey = text(payload, "songKey")
                val delta = number(payload, "playCountDelta") ?: 1
                if (delta !in 1..MAX_DELTA) {
                    throw ApiException(HttpStatus.BAD_REQUEST, "invalid_request", "播放次数增量超出范围")
                }
                val lastPlayedAt = number(payload, "lastPlayedAt") ?: seq
                val row = history.findByUserIdAndSongKey(userId, songKey)
                if (row == null) {
                    history.save(
                        SyncPlayHistoryEntity(
                            userId = userId,
                            songKey = songKey,
                            playCount = delta,
                            lastPlayedAt = lastPlayedAt,
                            updatedAt = seq,
                        ),
                    )
                } else {
                    row.playCount += delta
                    row.lastPlayedAt = maxOf(row.lastPlayedAt, lastPlayedAt)
                    row.updatedAt = seq
                    history.save(row)
                }
            }

            // TRACK 只记录事件，不参与合并结果表；曲库元数据走 /api/tracks/{id}/metadata。
            ENTITY_TRACK -> Unit
        }
    }

    private fun ensureCursor(userId: Long, deviceId: String, now: Long) {
        if (cursors.findByUserIdAndDeviceId(userId, deviceId) == null) {
            cursors.save(SyncCursorEntity(userId = userId, deviceId = deviceId, updatedAt = now))
        }
    }

    private fun currentSeq(userId: Long): Long = changes.findTopByUserIdOrderBySeqDesc(userId)?.seq ?: 0

    private fun SyncChangeEntity.toDto() = SyncChangeDto(
        seq = seq!!,
        opId = opId,
        deviceId = deviceId,
        entity = entity,
        entityKey = entityKey,
        op = op,
        payload = runCatching { objectMapper.readValue(payload, MAP_TYPE) }.getOrElse { emptyMap() },
        updatedAt = updatedAt,
    )

    @Suppress("UNCHECKED_CAST")
    private fun text(payload: Map<String, Any?>, key: String, max: Int = MAX_SONG_KEY_LENGTH): String {
        val value = payload[key] as? String
        if (value.isNullOrBlank() || value.length > max) {
            throw ApiException(HttpStatus.BAD_REQUEST, "invalid_request", "payload.$key 不合法")
        }
        return value
    }

    private fun textOrNull(payload: Map<String, Any?>, key: String): String? = payload[key] as? String

    private fun number(payload: Map<String, Any?>, key: String): Long? = (payload[key] as? Number)?.toLong()

    private fun requireDeviceId(deviceId: String) {
        if (deviceId.isBlank() || deviceId.length > MAX_ID_LENGTH) {
            throw ApiException(HttpStatus.BAD_REQUEST, "invalid_request", "deviceId 不合法")
        }
    }

    private fun nowSec(): Long = System.currentTimeMillis() / 1000

    companion object {
        private const val ENTITY_FAVORITE = "FAVORITE"
        private const val ENTITY_PLAYLIST = "PLAYLIST"
        private const val ENTITY_PLAYLIST_SONG = "PLAYLIST_SONG"
        private const val ENTITY_PLAY_HISTORY = "PLAY_HISTORY"
        private const val ENTITY_TRACK = "TRACK"
        private const val OP_UPSERT = "UPSERT"
        private const val OP_DELETE = "DELETE"

        private const val MAX_ID_LENGTH = 64
        private const val MAX_KEY_LENGTH = 128
        private const val MAX_SONG_KEY_LENGTH = 200
        private const val MAX_PLAYLIST_ID_LENGTH = 64
        private const val MAX_NAME_LENGTH = 40
        private const val MAX_RANK_LENGTH = 64
        private const val MAX_DELTA = 1000
        private const val MAX_LIMIT = 500

        private val ENTITIES = setOf(ENTITY_FAVORITE, ENTITY_PLAYLIST, ENTITY_PLAYLIST_SONG, ENTITY_PLAY_HISTORY, ENTITY_TRACK)
        private val OPS = setOf(OP_UPSERT, OP_DELETE)
        private val MAP_TYPE = object : TypeReference<Map<String, Any?>>() {}
    }
}

package com.shiyin.core.data.backup

import com.shiyin.core.data.collection.MAX_PLAYLIST_NAME_LENGTH
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * 备份文件的编解码。
 *
 * 全部是纯函数：边界（空文件、版本过高、结构损坏、空歌单名）可以在 JVM 上穷举，
 * 不需要 Robolectric，也不需要碰文件系统。
 */
object BackupCodec {

    /** 当前支持的格式版本；升级格式时 +1，并在 decode 里保留旧版本分支。 */
    const val CURRENT_SCHEMA_VERSION = 1

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encode(payload: BackupPayload): String = json.encodeToString(payload)

    fun decode(raw: String): Result<BackupPayload> {
        if (raw.isBlank()) {
            return Result.failure(BackupFormatException("备份文件为空"))
        }

        val payload = runCatching { json.decodeFromString<BackupPayload>(raw) }
            .getOrElse { return Result.failure(BackupFormatException("备份文件格式不正确")) }

        if (payload.schemaVersion !in 1..CURRENT_SCHEMA_VERSION) {
            return Result.failure(
                BackupFormatException(
                    "备份版本 ${payload.schemaVersion} 不受支持（当前支持 1–$CURRENT_SCHEMA_VERSION）",
                ),
            )
        }

        if (payload.playlists.any { it.name.isBlank() }) {
            return Result.failure(BackupFormatException("备份中存在空歌单名"))
        }

        // 长度必须在写库前校验：否则导入到第 N 个歌单时才被仓储 require 拦下，
        // 前面已写入的收藏与歌单就成了「半套数据」。
        val tooLong = payload.playlists.firstOrNull { it.name.length > MAX_PLAYLIST_NAME_LENGTH }
        if (tooLong != null) {
            return Result.failure(
                BackupFormatException("备份中的歌单名超过 $MAX_PLAYLIST_NAME_LENGTH 个字符"),
            )
        }

        return Result.success(payload)
    }
}

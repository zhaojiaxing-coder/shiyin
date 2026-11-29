package com.shiyin.core.data.backup

import kotlinx.serialization.Serializable

/**
 * 备份文件格式。
 *
 * 只存「用户组织数据」——收藏与歌单，不存曲目元数据，也不存播放历史：
 * - 元数据以 MediaStore 为准，复制一份会引入错位；
 * - 历史是时效性数据，恢复旧历史没有产品价值。
 */
@Serializable
data class BackupPayload(
    val schemaVersion: Int = BackupCodec.CURRENT_SCHEMA_VERSION,
    val exportedAtSec: Long = 0L,
    val favorites: List<Long> = emptyList(),
    val playlists: List<BackupPlaylist> = emptyList(),
)

@Serializable
data class BackupPlaylist(
    val name: String,
    val songIds: List<Long> = emptyList(),
)

/** 导出结果，用于给用户一个可核对的数字。 */
data class BackupSummary(
    val favorites: Int,
    val playlists: Int,
    val songs: Int,
)

/** 恢复结果；[renamedPlaylists] 表示因重名被改名的歌单数。 */
data class RestoreSummary(
    val favorites: Int,
    val playlists: Int,
    val songs: Int,
    val renamedPlaylists: Int = 0,
)

/**
 * 备份内容本身的问题（格式错、版本不支持、超限）。
 * 与 IO 错误区分开：前者是用户可理解的"文件不对"，后者是"位置不可用"。
 */
class BackupFormatException(message: String) : Exception(message)

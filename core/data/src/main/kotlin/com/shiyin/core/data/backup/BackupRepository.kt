package com.shiyin.core.data.backup

import android.content.Context
import android.net.Uri
import com.shiyin.core.common.AppDispatchers
import com.shiyin.core.common.TimeSource
import com.shiyin.core.data.collection.CollectionRepository
import com.shiyin.core.database.ShiyinDatabase
import com.shiyin.core.database.dao.FavoriteDao
import com.shiyin.core.database.dao.PlaylistDao
import com.shiyin.core.database.entity.FavoriteEntity
import com.shiyin.core.database.entity.PlaylistEntity
import com.shiyin.core.database.entity.PlaylistSongEntity
import com.shiyin.core.database.inTransaction
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import javax.inject.Inject
import javax.inject.Singleton

interface BackupRepository {
    /** 把收藏与歌单写到用户选定的位置（SAF uri）。 */
    suspend fun export(uri: Uri): Result<BackupSummary>

    /** 从用户选定的文件恢复；先完整校验，再落库。 */
    suspend fun import(uri: Uri): Result<RestoreSummary>
}

@Singleton
class DefaultBackupRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: ShiyinDatabase,
    private val favoriteDao: FavoriteDao,
    private val playlistDao: PlaylistDao,
    private val collectionRepository: CollectionRepository,
    private val dispatchers: AppDispatchers,
    private val timeSource: TimeSource,
) : BackupRepository {

    override suspend fun export(uri: Uri): Result<BackupSummary> = withContext(dispatchers.io) {
        runCatching {
            val favorites = collectionRepository.observeFavoriteSongIds().first()
            val playlists = collectionRepository.observePlaylists().first().map { playlist ->
                BackupPlaylist(
                    name = playlist.name,
                    songIds = collectionRepository.observePlaylistSongIds(playlist.id).first(),
                )
            }

            val payload = BackupPayload(
                schemaVersion = BackupCodec.CURRENT_SCHEMA_VERSION,
                exportedAtSec = timeSource.nowMillis() / 1000,
                favorites = favorites,
                playlists = playlists,
            )
            val text = BackupCodec.encode(payload)

            // "wt" = 写入并截断：部分 document provider 不截断会残留旧内容。
            val stream = context.contentResolver.openOutputStream(uri, WRITE_MODE)
                ?: throw IllegalStateException("所选位置不可写")
            stream.bufferedWriter().use { writer -> writer.write(text) }

            BackupSummary(
                favorites = favorites.size,
                playlists = playlists.size,
                songs = playlists.sumOf { it.songIds.size },
            )
        }.fold(
            onSuccess = { Result.success(it) },
            onFailure = { Result.failure(it.toBackupFailure("导出失败", "请确认所选位置可写")) },
        )
    }

    override suspend fun import(uri: Uri): Result<RestoreSummary> = withContext(dispatchers.io) {
        runCatching {
            // 文件读取与格式校验在事务外完成，数据库事务里只做写入。
            val payload = BackupCodec.decode(readLimited(uri)).getOrThrow()

            // 现状快照也在事务外读；写入统一放进一个事务，中途失败会整体回滚，
            // 不会再出现"收藏恢复了一半、歌单只建了几个"的状态。
            val currentFavorites = collectionRepository.observeFavoriteIds().first()
            val favoriteIds = payload.favorites.distinct().filterNot { it in currentFavorites }

            val existingNames = collectionRepository.observePlaylists().first()
                .mapTo(mutableSetOf()) { it.name }
            var renamed = 0
            val playlistPlans = payload.playlists.map { backup ->
                val name = BackupNaming.uniqueName(backup.name, existingNames)
                if (name != backup.name) renamed++
                existingNames += name
                PlaylistPlan(name = name, songIds = backup.songIds.distinct())
            }

            val nowSec = timeSource.nowMillis() / 1000
            database.inTransaction {
                favoriteIds.forEach { songId ->
                    favoriteDao.add(FavoriteEntity(songId = songId, addedAtSec = nowSec))
                }
                playlistPlans.forEach { plan ->
                    val playlistId = playlistDao.insertPlaylist(
                        PlaylistEntity(name = plan.name, createdAtSec = nowSec),
                    )
                    val startPosition = playlistDao.nextPosition(playlistId)
                    plan.songIds.forEachIndexed { index, songId ->
                        playlistDao.insertSong(
                            PlaylistSongEntity(
                                playlistId = playlistId,
                                songId = songId,
                                position = startPosition + index,
                            ),
                        )
                    }
                }
            }

            RestoreSummary(
                favorites = favoriteIds.size,
                playlists = playlistPlans.size,
                songs = playlistPlans.sumOf { it.songIds.size },
                renamedPlaylists = renamed,
            )
        }.fold(
            onSuccess = { Result.success(it) },
            onFailure = { Result.failure(it.toBackupFailure("导入失败", "文件可能已损坏或无法读取")) },
        )
    }

    private data class PlaylistPlan(val name: String, val songIds: List<Long>)

    /**
     * 分块读取并限制总量：备份文件正常只有几 KB，
     * 一旦超过上限说明选错了文件，直接失败比 OOM 更可接受。
     */
    private fun readLimited(uri: Uri): String {
        val input = context.contentResolver.openInputStream(uri)
            ?: throw BackupFormatException("无法读取所选文件")

        return input.use { stream ->
            val buffer = ByteArrayOutputStream()
            val chunk = ByteArray(READ_CHUNK_BYTES)
            var total = 0
            while (true) {
                val read = stream.read(chunk)
                if (read < 0) break
                total += read
                if (total > MAX_BYTES) {
                    throw BackupFormatException("备份文件超过 ${MAX_BYTES / 1024 / 1024}MB，已中止")
                }
                buffer.write(chunk, 0, read)
            }
            buffer.toString(Charsets.UTF_8.name())
        }
    }

    private fun Throwable.toBackupFailure(action: String, fallback: String): Throwable =
        if (this is BackupFormatException) {
            this
        } else {
            IllegalStateException("$action：${message ?: fallback}", this)
        }

    private companion object {
        const val WRITE_MODE = "wt"
        const val MAX_BYTES = 1 * 1024 * 1024
        const val READ_CHUNK_BYTES = 8 * 1024
    }
}

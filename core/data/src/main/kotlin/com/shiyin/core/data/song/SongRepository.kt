package com.shiyin.core.data.song

import android.content.ContentUris
import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import com.shiyin.core.common.AppDispatchers
import com.shiyin.core.model.Song
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

interface SongRepository {
    /**
     * 观察本机曲库。
     *
     * 注意：未授予媒体权限时会抛 SecurityException，调用方必须显式处理，
     * 不要在这里静默返回空列表——否则「没授权」和「手机里没歌」在 UI 上无法区分。
     */
    fun observeSongs(): Flow<List<Song>>

    suspend fun getSong(songId: Long): Song?
}

@Singleton
class MediaStoreSongRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dispatchers: AppDispatchers,
) : SongRepository {

    override fun observeSongs(): Flow<List<Song>> = callbackFlow {
        val resolver = context.contentResolver

        // 系统媒体库变化（新增/删除/改名）时重新查询，而不是让用户手动刷新。
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                trySend(Unit)
            }
        }
        resolver.registerContentObserver(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, true, observer)

        trySend(Unit)

        awaitClose { resolver.unregisterContentObserver(observer) }
    }
        // 批量导入时 MediaStore 会连续发出大量变更；每一条都触发一次全量查询没有意义，
        // 只保留最新一次，合并成一次重新扫描。
        .conflate()
        .map { loadSongs() }
        .flowOn(dispatchers.io)

    override suspend fun getSong(songId: Long): Song? = withContext(dispatchers.io) {
        loadSongs(selection = "${MediaStore.Audio.Media._ID} = ?", selectionArgs = arrayOf(songId.toString()))
            .firstOrNull()
    }

    private fun loadSongs(
        selection: String? = null,
        selectionArgs: Array<String>? = null,
    ): List<Song> {
        val baseSelection = "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.DURATION} >= $MIN_DURATION_MS"
        val finalSelection = if (selection.isNullOrBlank()) baseSelection else "($baseSelection) AND ($selection)"
        val finalArgs = buildList {
            selectionArgs?.let { addAll(it) }
        }.toTypedArray().takeIf { it.isNotEmpty() }

        val songs = mutableListOf<Song>()
        context.contentResolver.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            PROJECTION,
            finalSelection,
            finalArgs,
            "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC",
        )?.use { cursor ->
            val idIndex = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val titleIndex = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val artistIndex = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val albumIndex = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
            val albumIdIndex = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
            val durationIndex = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            val trackIndex = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TRACK)
            val dateAddedIndex = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)

            while (cursor.moveToNext()) {
                val id = cursor.getLong(idIndex)
                val albumId = cursor.getLong(albumIdIndex)
                songs += Song(
                    id = id,
                    title = cursor.getString(titleIndex)?.trim().orEmpty().ifBlank { "未知曲目" },
                    artist = cursor.getString(artistIndex)
                        ?.trim()
                        .orEmpty()
                        .ifBlank { UNKNOWN_ARTIST },
                    album = cursor.getString(albumIndex)?.trim().orEmpty().ifBlank { UNKNOWN_ALBUM },
                    albumId = albumId,
                    durationMs = cursor.getLong(durationIndex),
                    uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id).toString(),
                    trackNumber = cursor.getInt(trackIndex) % 1000,
                    dateAddedSec = cursor.getLong(dateAddedIndex),
                )
            }
        }
        return songs
    }

    private companion object {
        /** 过滤掉通知音、录音碎片：低于 30 秒的一律不进曲库。 */
        const val MIN_DURATION_MS = 30_000L
        const val UNKNOWN_ARTIST = "未知艺术家"
        const val UNKNOWN_ALBUM = "未知专辑"

        val PROJECTION = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.TRACK,
            MediaStore.Audio.Media.DATE_ADDED,
        )
    }
}

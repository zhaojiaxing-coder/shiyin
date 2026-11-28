package com.shiyin.core.database

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.shiyin.core.database.dao.PlaylistDao
import com.shiyin.core.database.entity.PlaylistEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * DAO 测试跑在 Robolectric 上：不需要真机/模拟器，但走的是真实 SQLite 与真实生成的 SQL。
 * 这类测试覆盖的是「SQL 写错了」这种编译器发现不了的问题。
 */
@RunWith(RobolectricTestRunner::class)
class PlaylistDaoTest {

    private lateinit var database: ShiyinDatabase
    private lateinit var dao: PlaylistDao

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, ShiyinDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = database.playlistDao()
    }

    @After
    fun tearDown() {
        database.close()
    }

    // Spec: SPEC-COLLECT-02
    @Test
    fun `append assigns increasing positions in insertion order`() = runTest {
        val playlistId = dao.insertPlaylist(PlaylistEntity(name = "深夜", createdAtSec = 1_000))

        dao.appendSong(playlistId, songId = 11)
        dao.appendSong(playlistId, songId = 22)
        dao.appendSong(playlistId, songId = 33)

        assertEquals(listOf(11L, 22L, 33L), dao.observeSongIds(playlistId).first())
    }

    // Spec: SPEC-COLLECT-02
    @Test
    fun `appending same song twice does not duplicate the row`() = runTest {
        val playlistId = dao.insertPlaylist(PlaylistEntity(name = "通勤", createdAtSec = 1_000))

        dao.appendSong(playlistId, songId = 11)
        dao.appendSong(playlistId, songId = 11)

        assertEquals(listOf(11L), dao.observeSongIds(playlistId).first())
        assertEquals(1, dao.countSongs(playlistId))
    }

    // Spec: SPEC-COLLECT-03
    @Test
    fun `song count is aggregated per playlist`() = runTest {
        val first = dao.insertPlaylist(PlaylistEntity(name = "A", createdAtSec = 1_000))
        val second = dao.insertPlaylist(PlaylistEntity(name = "B", createdAtSec = 2_000))
        dao.appendSong(first, 1)
        dao.appendSong(first, 2)
        dao.appendSong(second, 3)

        val rows = dao.observeAll().first().associateBy { it.name }

        assertEquals(2, rows.getValue("A").songCount)
        assertEquals(1, rows.getValue("B").songCount)
    }

    // Spec: SPEC-COLLECT-03
    @Test
    fun `deleting playlist cascades to its songs`() = runTest {
        val playlistId = dao.insertPlaylist(PlaylistEntity(name = "临时", createdAtSec = 1_000))
        dao.appendSong(playlistId, 1)
        dao.appendSong(playlistId, 2)

        dao.delete(playlistId)

        assertEquals(0, dao.countSongs(playlistId))
        assertEquals(0, dao.observeAll().first().size)
    }
}

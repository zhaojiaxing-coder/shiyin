package com.shiyin.core.database

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.shiyin.core.database.dao.HistoryDao
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class HistoryDaoTest {

    private lateinit var database: ShiyinDatabase
    private lateinit var dao: HistoryDao

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, ShiyinDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = database.historyDao()
    }

    @After
    fun tearDown() {
        database.close()
    }

    // Spec: SPEC-COLLECT-04
    @Test
    fun `recording same song twice keeps one row and increments count`() = runTest {
        dao.record(songId = 7, playedAtSec = 100)
        dao.record(songId = 7, playedAtSec = 200)

        assertEquals(2, dao.playCount(7))
        assertEquals(listOf(7L), dao.observeRecent(limit = 10).first().map { it.songId })
        assertEquals(200L, dao.observeRecent(limit = 10).first().single().lastPlayedAtSec)
    }

    // Spec: SPEC-COLLECT-04
    @Test
    fun `recent list is ordered by last played desc`() = runTest {
        dao.record(1, 100)
        dao.record(2, 300)
        dao.record(3, 200)

        val ids = dao.observeRecent(limit = 10).first().map { it.songId }

        assertEquals(listOf(2L, 3L, 1L), ids)
    }

    // Spec: SPEC-COLLECT-04
    @Test
    fun `clear removes every row`() = runTest {
        dao.record(1, 100)
        dao.record(2, 200)

        dao.clear()

        assertEquals(emptyList<Long>(), dao.observeRecent(10).first().map { it.songId })
    }
}

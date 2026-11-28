package com.shiyin.core.database

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.shiyin.core.database.dao.FavoriteDao
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class FavoriteDaoTest {

    private lateinit var database: ShiyinDatabase
    private lateinit var dao: FavoriteDao

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, ShiyinDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = database.favoriteDao()
    }

    @After
    fun tearDown() {
        database.close()
    }

    // Spec: SPEC-COLLECT-01
    @Test
    fun `toggle adds then removes in one transaction`() = runTest {
        dao.toggle(songId = 11, addedAtSec = 100)
        assertTrue(dao.isFavorite(11))
        assertEquals(listOf(11L), dao.observeIds().first())

        dao.toggle(songId = 11, addedAtSec = 200)

        assertFalse(dao.isFavorite(11))
        assertEquals(emptyList<Long>(), dao.observeIds().first())
    }

    // Spec: SPEC-COLLECT-01
    @Test
    fun `repeated toggles stay consistent with parity`() = runTest {
        repeat(4) { index -> dao.toggle(songId = 7, addedAtSec = index.toLong()) }

        assertFalse(dao.isFavorite(7))

        dao.toggle(songId = 7, addedAtSec = 5)

        assertTrue(dao.isFavorite(7))
        assertEquals(1, dao.observeIds().first().size)
    }

    // Spec: SPEC-COLLECT-01
    @Test
    fun `favorites are ordered by added time desc`() = runTest {
        dao.toggle(songId = 1, addedAtSec = 100)
        dao.toggle(songId = 2, addedAtSec = 300)
        dao.toggle(songId = 3, addedAtSec = 200)

        assertEquals(listOf(2L, 3L, 1L), dao.observeIds().first())
    }
}

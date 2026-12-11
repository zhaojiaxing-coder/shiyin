package com.shiyin.core.datastore

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.shiyin.core.common.AppDispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 搜索历史的契约：去空白、置顶、大小写去重、最多 6 条、可清空。
 * 每个用例前先清空，避免共享同一 DataStore 文件造成相互污染。
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SearchHistoryStoreTest {

    private val testDispatchers = object : AppDispatchers {
        override val io = UnconfinedTestDispatcher()
        override val default = UnconfinedTestDispatcher()
        override val main = UnconfinedTestDispatcher()
    }

    private fun store(): SearchHistoryStore =
        SearchHistoryStore(ApplicationProvider.getApplicationContext<Context>(), testDispatchers)

    @Before
    fun resetHistory() {
        runBlocking { store().clear() }
    }

    // Spec: SPEC-SEARCH-04
    @Test
    fun `add trims and puts the newest query first`() = runTest {
        val store = store()

        store.add(" 晴天 ")
        store.add("Lemon")

        assertThat(store.recentQueries.first()).containsExactly("Lemon", "晴天").inOrder()
    }

    // Spec: SPEC-SEARCH-04
    @Test
    fun `repeating a query moves it to the top without duplicating`() = runTest {
        val store = store()

        store.add("晴天")
        store.add("Lemon")
        store.add("晴天")

        assertThat(store.recentQueries.first()).containsExactly("晴天", "Lemon").inOrder()
    }

    // Spec: SPEC-SEARCH-04
    @Test
    fun `keeps at most six entries`() = runTest {
        val store = store()

        repeat(8) { index -> store.add("q$index") }

        val history = store.recentQueries.first()
        assertThat(history).hasSize(6)
        assertThat(history.first()).isEqualTo("q7")
        assertThat(history).doesNotContain("q0")
    }

    // Spec: SPEC-SEARCH-04
    @Test
    fun `blank query is ignored`() = runTest {
        val store = store()

        store.add("   ")

        assertThat(store.recentQueries.first()).isEmpty()
    }

    // Spec: SPEC-SEARCH-04
    @Test
    fun `clear removes every entry`() = runTest {
        val store = store()
        store.add("晴天")

        store.clear()

        assertThat(store.recentQueries.first()).isEmpty()
    }
}

package com.shiyin.core.datastore

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.shiyin.core.common.AppDispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * DataStore 的往返测试。
 *
 * 用 Robolectric 而不是纯 JVM：DataStore 依赖真实文件系统与 Context。
 * 这里只验证「写入后能读回」这一条契约，不重复测试库本身。
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SettingsDataStoreTest {

    private val testDispatchers = object : AppDispatchers {
        override val io = UnconfinedTestDispatcher()
        override val default = UnconfinedTestDispatcher()
        override val main = UnconfinedTestDispatcher()
    }

    private fun dataStore(): SettingsDataStore {
        val context = ApplicationProvider.getApplicationContext<Context>()
        return SettingsDataStore(context, testDispatchers)
    }

    // Spec: SPEC-SETTINGS-01
    @Test
    fun `theme mode survives a write read round trip`() = runTest {
        val store = dataStore()

        store.setThemeMode(ThemeMode.DARK)

        assertThat(store.settings.first().themeMode).isEqualTo(ThemeMode.DARK)
    }

    // Spec: SPEC-SETTINGS-03
    @Test
    fun `turning enrichment off is persisted`() = runTest {
        val store = dataStore()

        store.setNetworkEnrichment(false)

        assertThat(store.settings.first().networkEnrichment).isFalse()
    }

    // Spec: SPEC-SETTINGS-02
    @Test
    fun `dynamic color defaults to true and can be disabled`() = runTest {
        val store = dataStore()
        assertThat(store.settings.first().dynamicColor).isTrue()

        store.setDynamicColor(false)

        assertThat(store.settings.first().dynamicColor).isFalse()
    }
}

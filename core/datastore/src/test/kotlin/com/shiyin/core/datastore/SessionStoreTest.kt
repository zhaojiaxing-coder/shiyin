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

/** 远端身份快照要能跨页面/进程保留，并在令牌失效时随之清除。 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SessionStoreTest {

    private val dispatchers = object : AppDispatchers {
        override val io = UnconfinedTestDispatcher()
        override val default = UnconfinedTestDispatcher()
        override val main = UnconfinedTestDispatcher()
    }

    private val store = SessionStore(
        ApplicationProvider.getApplicationContext<Context>(),
        dispatchers,
    )

    // Spec: SPEC-SERVER-04
    @Test
    fun `remote user snapshot is persisted and cleared with the token`() = runTest {
        assertThat(store.remoteUser.first()).isNull()

        store.setRemoteUser(StoredRemoteUser(id = 7, username = "alice"))
        assertThat(store.remoteUser.first()).isEqualTo(StoredRemoteUser(7, "alice"))

        store.clearToken()
        assertThat(store.remoteUser.first()).isNull()
    }

    // Spec: SPEC-DATA-04
    // Spec: SPEC-DATA-11
    @Test
    fun `device id persists while sync cursor resets when token is cleared`() = runTest {
        val deviceId = store.ensureDeviceId()
        assertThat(deviceId).isNotEmpty()
        assertThat(store.ensureDeviceId()).isEqualTo(deviceId)
        assertThat(store.deviceId.first()).isEqualTo(deviceId)

        store.setSyncCursor(42)
        assertThat(store.syncCursor.first()).isEqualTo(42)

        store.clearToken()
        assertThat(store.syncCursor.first()).isEqualTo(0)
        assertThat(store.deviceId.first()).isEqualTo(deviceId)
    }
}

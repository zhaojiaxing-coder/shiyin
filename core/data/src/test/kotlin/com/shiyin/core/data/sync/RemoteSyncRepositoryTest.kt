package com.shiyin.core.data.sync

import com.google.common.truth.Truth.assertThat
import com.shiyin.core.common.AppDispatchers
import com.shiyin.core.common.TimeSource
import com.shiyin.core.database.dao.SyncOutboxDao
import com.shiyin.core.database.entity.SyncOutboxEntity
import com.shiyin.core.datastore.BackendStore
import com.shiyin.core.datastore.SessionStore
import com.shiyin.core.network.server.ServerApiProvider
import com.shiyin.core.network.server.ServerSyncPushResponse
import com.shiyin.core.network.server.ShiyinServerApi
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RemoteSyncRepositoryTest {
    private val apiProvider = mockk<ServerApiProvider>()
    private val backendStore = mockk<BackendStore>()
    private val sessionStore = mockk<SessionStore>()
    private val outboxDao = mockk<SyncOutboxDao>(relaxed = true)
    private val api = mockk<ShiyinServerApi>()
    private var nowMillis = 1_700_000_000_999L

    private val dispatchers = object : AppDispatchers {
        override val io = UnconfinedTestDispatcher()
        override val default = UnconfinedTestDispatcher()
        override val main = UnconfinedTestDispatcher()
    }

    private val repository = RemoteSyncRepository(
        apiProvider = apiProvider,
        backendStore = backendStore,
        sessionStore = sessionStore,
        outboxDao = outboxDao,
        dispatchers = dispatchers,
        json = Json,
        timeSource = TimeSource { nowMillis },
    )

    // Spec: SPEC-DATA-11
    @Test
    fun `enqueue stores seconds from the injected clock without changing logical time`() = runTest {
        coEvery { sessionStore.ensureDeviceId() } returns "device-1"
        every { sessionStore.syncCursor } returns flowOf(20L)
        coEvery { outboxDao.lastLogicalTs("device-1") } returns 30L
        val inserted = slot<List<SyncOutboxEntity>>()

        val opId = repository.enqueue("favorite", "song-1", "ADD", JsonObject(emptyMap()))

        coVerify(exactly = 1) { outboxDao.insertAll(capture(inserted)) }
        val row = inserted.captured.single()
        assertThat(row.updatedAtSec).isEqualTo(1_700_000_000L)
        assertThat(row.logicalTs).isEqualTo(31L)
        assertThat(row.opId).isEqualTo(opId)
    }

    // Spec: SPEC-DATA-11
    @Test
    fun `push timestamps acknowledgement after the response using the injected clock`() = runTest {
        every { sessionStore.token } returns flowOf("test-token")
        coEvery { sessionStore.ensureDeviceId() } returns "device-1"
        every { backendStore.baseUrl } returns flowOf("http://localhost/")
        every { apiProvider.api("http://localhost/") } returns api
        coEvery { outboxDao.pending() } returns listOf(
            SyncOutboxEntity(
                opId = "op-1",
                deviceId = "device-1",
                entity = "favorite",
                entityKey = "song-1",
                op = "ADD",
                payload = "{}",
                logicalTs = 31L,
                updatedAtSec = 1_700_000_000L,
            ),
        )
        val response = ServerSyncPushResponse(results = emptyList(), serverSeq = 32L)
        coEvery { api.pushSync(any(), any()) } coAnswers {
            nowMillis = 1_700_000_123_999L
            response
        }

        assertThat(repository.pushPending()).isEqualTo(response)

        coVerify(exactly = 1) { outboxDao.markSynced(listOf("op-1"), 1_700_000_123L) }
    }

    // Spec: SPEC-DATA-11
    @Test
    fun `prune calculates the retention cutoff in seconds from the current injected clock`() = runTest {
        nowMillis = 1_700_000_123_999L

        repository.pruneSynced(retentionSec = 60L)

        coVerify(exactly = 1) { outboxDao.pruneSynced(1_700_000_063L) }
    }
}

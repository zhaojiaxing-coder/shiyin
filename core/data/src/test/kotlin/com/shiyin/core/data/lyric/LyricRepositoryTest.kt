package com.shiyin.core.data.lyric

import com.google.common.truth.Truth.assertThat
import com.shiyin.core.common.AppDispatchers
import com.shiyin.core.common.TimeSource
import com.shiyin.core.data.settings.SettingsRepository
import com.shiyin.core.datastore.ThemeMode
import com.shiyin.core.datastore.UserSettings
import com.shiyin.core.database.dao.LyricDao
import com.shiyin.core.database.entity.LyricEntity
import com.shiyin.core.model.Song
import com.shiyin.core.network.LrclibApi
import com.shiyin.core.network.LrclibTrackDto
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Test

/**
 * 歌词选优是纯逻辑，用假 API + 假 DAO 就能把规则钉死：
 * 容差内优先同步、容差外退化为「最接近」，以及缓存命中后不再发请求。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LyricRepositoryTest {

    private val song = Song(
        id = 1,
        title = "晴天",
        artist = "周杰伦",
        album = "叶惠美",
        albumId = 1,
        durationMs = 269_000,
        uri = "content://media/1",
    )

    private val dispatchers = object : AppDispatchers {
        override val io = UnconfinedTestDispatcher()
        override val default = UnconfinedTestDispatcher()
        override val main = UnconfinedTestDispatcher()
    }

    private fun repository(
        candidates: List<LrclibTrackDto>,
        dao: FakeLyricDao = FakeLyricDao(),
        api: CountingLrclibApi = CountingLrclibApi(candidates),
        settings: FakeSettingsRepository = FakeSettingsRepository(),
    ) = DefaultLyricRepository(
        api = api,
        lyricDao = dao,
        settings = settings,
        dispatchers = dispatchers,
        timeSource = TimeSource { 1_700_000_000_000 },
    ) to api

    // Spec: SPEC-ENRICH-02
    @Test
    fun `prefers synced lyric within tolerance over closer plain lyric`() = runTest {
        val (repository, _) = repository(
            listOf(
                dto(durationSec = 289.0, synced = "[00:01.00]错歌"),
                dto(durationSec = 270.0, synced = "[00:01.00]正确的同步歌词"),
                dto(durationSec = 269.0, synced = null, plain = "纯文本"),
            ),
        )

        val lyric = repository.lyricFor(song).getOrThrow()

        assertThat(lyric.isSynced).isTrue()
        assertThat(lyric.synced.single().text).isEqualTo("正确的同步歌词")
    }

    // Spec: SPEC-ENRICH-02
    @Test
    fun `falls back to globally closest candidate when none is synced within tolerance`() = runTest {
        val (repository, _) = repository(
            listOf(
                dto(durationSec = 300.0, synced = "[00:01.00]同步但差 31 秒"),
                dto(durationSec = 268.5, synced = null, plain = "最接近的纯文本"),
            ),
        )

        val lyric = repository.lyricFor(song).getOrThrow()

        assertThat(lyric.isSynced).isFalse()
        assertThat(lyric.plain).isEqualTo("最接近的纯文本")
    }

    // Spec: SPEC-ENRICH-02
    @Test
    fun `second lookup hits the cache and skips the network`() = runTest {
        val dao = FakeLyricDao()
        val (repository, api) = repository(
            candidates = listOf(dto(durationSec = 269.0, synced = "[00:05.00]一句")),
            dao = dao,
        )

        repository.lyricFor(song).getOrThrow()
        val cached = repository.lyricFor(song).getOrThrow()

        assertThat(api.calls).isEqualTo(1)
        assertThat(cached.fromCache).isTrue()
        assertThat(dao.count()).isEqualTo(1)
    }

    // Spec: SPEC-ENRICH-02
    @Test
    fun `returns failure when every candidate is empty`() = runTest {
        val (repository, _) = repository(listOf(dto(durationSec = 269.0, synced = null, plain = null)))

        assertThat(repository.lyricFor(song).isFailure).isTrue()
    }

    private fun dto(durationSec: Double, synced: String?, plain: String? = null) = LrclibTrackDto(
        id = 1,
        trackName = "晴天",
        artistName = "周杰伦",
        albumName = "叶惠美",
        duration = durationSec,
        syncedLyrics = synced,
        plainLyrics = plain,
    )

    private class CountingLrclibApi(private val response: List<LrclibTrackDto>) : LrclibApi {
        var calls = 0
            private set

        override suspend fun search(
            trackName: String,
            artistName: String,
            albumName: String?,
        ): List<LrclibTrackDto> {
            calls += 1
            return response
        }
    }

    private class FakeLyricDao : LyricDao() {
        private val rows = mutableMapOf<String, LyricEntity>()

        override suspend fun find(matchKey: String): LyricEntity? = rows[matchKey]

        override suspend fun upsert(entity: LyricEntity) {
            rows[entity.matchKey] = entity
        }

        override suspend fun deleteOlderThan(beforeSec: Long) {
            rows.values.removeAll { it.fetchedAtSec < beforeSec }
        }

        override suspend fun count(): Int = rows.size
    }

    private class FakeSettingsRepository : SettingsRepository {
        override val settings: Flow<UserSettings> = MutableStateFlow(UserSettings(networkEnrichment = true))

        override suspend fun setThemeMode(mode: ThemeMode) = Unit
        override suspend fun setDynamicColor(enabled: Boolean) = Unit
        override suspend fun setNetworkEnrichment(enabled: Boolean) = Unit
        override suspend fun setLastPlayedSongId(songId: Long) = Unit
    }
}

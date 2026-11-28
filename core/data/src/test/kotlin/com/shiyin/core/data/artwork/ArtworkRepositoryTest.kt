package com.shiyin.core.data.artwork

import com.google.common.truth.Truth.assertThat
import com.shiyin.core.common.AppDispatchers
import com.shiyin.core.data.settings.SettingsRepository
import com.shiyin.core.datastore.ThemeMode
import com.shiyin.core.datastore.UserSettings
import com.shiyin.core.model.Song
import com.shiyin.core.network.ItunesApi
import com.shiyin.core.network.ItunesResponse
import com.shiyin.core.network.ItunesTrackDto
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 封面补全的三条契约：标题必须一致、URL 升级到 600x600、同一首歌只请求一次。
 * 用 Robolectric 是因为缓存依赖 android.util.LruCache 的真实实现（非 stub）。
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ArtworkRepositoryTest {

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
        results: List<ItunesTrackDto>,
        enrichmentEnabled: Boolean = true,
    ): Pair<DefaultArtworkRepository, CountingItunesApi> {
        val api = CountingItunesApi(results)
        val repository = DefaultArtworkRepository(
            api = api,
            settings = FakeSettingsRepository(enrichmentEnabled),
            dispatchers = dispatchers,
        )
        return repository to api
    }

    // Spec: SPEC-ENRICH-03
    @Test
    fun `matching title upgrades artwork url to 600x600`() = runTest {
        val (repository, api) = repository(
            listOf(dto(trackName = "晴天", artworkUrl100 = "https://img/100x100bb.jpg")),
        )

        val url = repository.artworkUrl(song)

        assertThat(url).isEqualTo("https://img/600x600bb.jpg")
        assertThat(api.calls).isEqualTo(1)
    }

    // Spec: SPEC-ENRICH-03
    @Test
    fun `different title is rejected to avoid cover versions`() = runTest {
        val (repository, _) = repository(
            listOf(dto(trackName = "晴天 (Live)", artworkUrl100 = "https://img/100x100bb.jpg")),
        )

        assertThat(repository.artworkUrl(song)).isNull()
    }

    // Spec: SPEC-ENRICH-03
    @Test
    fun `second lookup hits memory cache`() = runTest {
        val (repository, api) = repository(
            listOf(dto(trackName = "晴天", artworkUrl100 = "https://img/100x100bb.jpg")),
        )

        repository.artworkUrl(song)
        repository.artworkUrl(song)

        assertThat(api.calls).isEqualTo(1)
    }

    // Spec: SPEC-ENRICH-03
    @Test
    fun `disabled enrichment performs no request`() = runTest {
        val (repository, api) = repository(
            results = listOf(dto(trackName = "晴天", artworkUrl100 = "https://img/100x100bb.jpg")),
            enrichmentEnabled = false,
        )

        assertThat(repository.artworkUrl(song)).isNull()
        assertThat(api.calls).isEqualTo(0)
    }

    private fun dto(trackName: String, artworkUrl100: String) = ItunesTrackDto(
        trackName = trackName,
        artistName = "周杰伦",
        collectionName = "叶惠美",
        artworkUrl100 = artworkUrl100,
    )

    private class CountingItunesApi(private val results: List<ItunesTrackDto>) : ItunesApi {
        var calls = 0
            private set

        override suspend fun searchSongs(term: String, entity: String, limit: Int): ItunesResponse {
            calls += 1
            return ItunesResponse(resultCount = results.size, results = results)
        }
    }

    private class FakeSettingsRepository(private val enrichmentEnabled: Boolean) : SettingsRepository {
        override val settings: Flow<UserSettings> =
            MutableStateFlow(UserSettings(networkEnrichment = enrichmentEnabled))

        override suspend fun setThemeMode(mode: ThemeMode) = Unit
        override suspend fun setDynamicColor(enabled: Boolean) = Unit
        override suspend fun setNetworkEnrichment(enabled: Boolean) = Unit
        override suspend fun setLastPlayedSongId(songId: Long) = Unit
    }
}

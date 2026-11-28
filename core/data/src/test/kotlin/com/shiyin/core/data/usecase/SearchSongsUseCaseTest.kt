package com.shiyin.core.data.usecase

import com.google.common.truth.Truth.assertThat
import com.shiyin.core.model.Song
import org.junit.Test

class SearchSongsUseCaseTest {

    private val useCase = SearchSongsUseCase()

    private fun song(id: Long, title: String, artist: String, album: String = "专辑") = Song(
        id = id,
        title = title,
        artist = artist,
        album = album,
        albumId = id,
        durationMs = 200_000,
        uri = "content://media/$id",
    )

    private val library = listOf(
        song(1, "晴天", "周杰伦", "叶惠美"),
        song(2, "小情歌", "苏打绿", "小宇宙"),
        song(3, "晴天雨天", "张三", "杂集"),
        song(4, "Lemon", "米津玄師", "STRAY SHEEP"),
    )

    // Spec: SPEC-SEARCH-02
    @Test
    fun `blank query returns empty result`() {
        assertThat(useCase(library, "")).isEmpty()
        assertThat(useCase(library, "   ")).isEmpty()
    }

    // Spec: SPEC-SEARCH-02
    @Test
    fun `title prefix ranks above title contains`() {
        val result = useCase(library, "晴天")

        assertThat(result.map { it.id }).containsExactly(1L, 3L).inOrder()
    }

    // Spec: SPEC-SEARCH-02
    @Test
    fun `artist match is included with lower priority than title`() {
        val result = useCase(library, "周杰伦")

        assertThat(result.map { it.id }).containsExactly(1L)
    }

    // Spec: SPEC-SEARCH-03
    @Test
    fun `multiple tokens are combined with and semantics`() {
        val result = useCase(library, "晴天 张三")

        assertThat(result.map { it.id }).containsExactly(3L)
    }

    // Spec: SPEC-SEARCH-03
    @Test
    fun `search is case insensitive for latin text`() {
        val result = useCase(library, "lemon")

        assertThat(result.map { it.id }).containsExactly(4L)
    }

    // Spec: SPEC-SEARCH-03
    @Test
    fun `unknown token yields nothing`() {
        assertThat(useCase(library, "不存在的歌")).isEmpty()
    }
}

package com.shiyin.core.data.usecase

import com.google.common.truth.Truth.assertThat
import com.shiyin.core.model.Song
import org.junit.Test

class BuildQueueUseCaseTest {

    private val useCase = BuildQueueUseCase()

    private fun song(id: Long, title: String) = Song(
        id = id,
        title = title,
        artist = "歌手",
        album = "专辑",
        albumId = id,
        durationMs = 180_000,
        uri = "content://media/$id",
    )

    private val ordered = listOf(song(10, "A"), song(20, "B"), song(30, "C"))

    // Spec: SPEC-PLAYER-01
    @Test
    fun `queue keeps list order and starts at clicked index`() {
        val queue = useCase(ordered, clickedSongId = 20)

        assertThat(queue.songs.map { it.id }).containsExactly(10L, 20L, 30L).inOrder()
        assertThat(queue.startIndex).isEqualTo(1)
    }

    // Spec: SPEC-PLAYER-01
    @Test
    fun `unknown clicked id falls back to first item instead of failing`() {
        val queue = useCase(ordered, clickedSongId = 999)

        assertThat(queue.startIndex).isEqualTo(0)
        assertThat(queue.songs).hasSize(3)
    }

    // Spec: SPEC-PLAYER-01
    @Test
    fun `empty library produces empty queue`() {
        val queue = useCase(emptyList(), clickedSongId = 1)

        assertThat(queue.isEmpty).isTrue()
        assertThat(queue.startIndex).isEqualTo(0)
    }
}

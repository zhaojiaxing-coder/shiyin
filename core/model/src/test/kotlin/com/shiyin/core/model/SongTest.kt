package com.shiyin.core.model

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SongTest {

    // Spec: SPEC-ENRICH-01
    @Test
    fun `matchKey normalizes case and trims and rounds duration to seconds`() {
        val song = Song(
            id = 1,
            title = "  Bohemian Rhapsody ",
            artist = "QUEEN",
            album = "A Night at the Opera",
            albumId = 2,
            durationMs = 354_000,
            uri = "content://media/1",
        )

        assertThat(song.matchKey).isEqualTo("queen|bohemian rhapsody|354")
    }

    // Spec: SPEC-ENRICH-01
    @Test
    fun `same song from different providers shares matchKey`() {
        val local = Song(1, "晴天", "周杰伦", "叶惠美", 1, 269_000, "content://1")
        val remote = Song(2, "晴天 ", " 周杰伦", "叶惠美", 2, 269_800, "content://2")

        assertThat(local.matchKey).isEqualTo(remote.matchKey)
    }
}

package com.shiyin.core.media

import androidx.media3.common.Player
import com.google.common.truth.Truth.assertThat
import com.shiyin.core.model.RepeatMode
import org.junit.Test

class PlaybackSnapshotTest {

    // Spec: SPEC-PLAYER-05
    @Test
    fun `player repeat modes map to domain repeat modes`() {
        assertThat(PlaybackSnapshot.repeatModeOf(Player.REPEAT_MODE_OFF)).isEqualTo(RepeatMode.OFF)
        assertThat(PlaybackSnapshot.repeatModeOf(Player.REPEAT_MODE_ALL)).isEqualTo(RepeatMode.ALL)
        assertThat(PlaybackSnapshot.repeatModeOf(Player.REPEAT_MODE_ONE)).isEqualTo(RepeatMode.ONE)
    }

    // Spec: SPEC-PLAYER-05
    @Test
    fun `unknown repeat mode falls back to off`() {
        assertThat(PlaybackSnapshot.repeatModeOf(Int.MIN_VALUE)).isEqualTo(RepeatMode.OFF)
    }

    // Spec: SPEC-PLAYER-06
    @Test
    fun `hasSong is false until a track is bound`() {
        assertThat(PlaybackSnapshot().hasSong).isFalse()
        assertThat(PlaybackSnapshot(songId = 42).hasSong).isTrue()
    }
}

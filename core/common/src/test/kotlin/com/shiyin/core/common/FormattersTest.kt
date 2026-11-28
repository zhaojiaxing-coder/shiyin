package com.shiyin.core.common

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class FormattersTest {

    // Spec: SPEC-PLAYER-02
    @Test
    fun `formats under one hour as m ss`() {
        assertThat(formatDuration(0)).isEqualTo("0:00")
        assertThat(formatDuration(7_000)).isEqualTo("0:07")
        assertThat(formatDuration(187_000)).isEqualTo("3:07")
        assertThat(formatDuration(3_599_000)).isEqualTo("59:59")
    }

    // Spec: SPEC-PLAYER-02
    @Test
    fun `formats one hour and above as h mm ss`() {
        assertThat(formatDuration(3_600_000)).isEqualTo("1:00:00")
        assertThat(formatDuration(3_723_000)).isEqualTo("1:02:03")
    }

    // Spec: SPEC-PLAYER-02
    @Test
    fun `negative duration degrades to zero`() {
        assertThat(formatDuration(-1)).isEqualTo("0:00")
    }

    // Spec: SPEC-LIB-03
    @Test
    fun `library summary reports count and minutes`() {
        assertThat(formatLibrarySummary(12, 2_580_000)).isEqualTo("12 首 · 43 分钟")
        assertThat(formatLibrarySummary(0, 0)).isEqualTo("0 首 · 0 分钟")
    }
}

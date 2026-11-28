package com.shiyin.core.common

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class LrcParserTest {

    // Spec: SPEC-ENRICH-04
    @Test
    fun `parses tag and text`() {
        val lines = LrcParser.parse("[00:12.34]第一句\n[01:05.00]第二句")

        assertThat(lines).hasSize(2)
        assertThat(lines[0].timeMs).isEqualTo(12_340L)
        assertThat(lines[0].text).isEqualTo("第一句")
        assertThat(lines[1].timeMs).isEqualTo(65_000L)
    }

    // Spec: SPEC-ENRICH-04
    @Test
    fun `one line with multiple timestamps expands to multiple lines`() {
        val lines = LrcParser.parse("[00:10.00][00:40.00]副歌")

        assertThat(lines.map { it.timeMs }).containsExactly(10_000L, 40_000L).inOrder()
        assertThat(lines.map { it.text }).containsExactly("副歌", "副歌").inOrder()
    }

    // Spec: SPEC-ENRICH-04
    @Test
    fun `ignores metadata tags and blank lines`() {
        val lines = LrcParser.parse("[ti:歌名]\n[ar:歌手]\n\n[00:01.00]正文")

        assertThat(lines).hasSize(1)
        assertThat(lines.single().text).isEqualTo("正文")
    }

    // Spec: SPEC-ENRICH-04
    @Test
    fun `sorts out of order input and removes duplicates`() {
        val lines = LrcParser.parse("[00:30.00]后\n[00:10.00]前\n[00:10.00]前")

        assertThat(lines.map { it.text }).containsExactly("前", "后").inOrder()
    }

    // Spec: SPEC-ENRICH-04
    @Test
    fun `supports one to three fraction digits`() {
        assertThat(LrcParser.parse("[00:01.5]a").single().timeMs).isEqualTo(1_500L)
        assertThat(LrcParser.parse("[00:01.50]b").single().timeMs).isEqualTo(1_500L)
        assertThat(LrcParser.parse("[00:01.500]c").single().timeMs).isEqualTo(1_500L)
    }

    // Spec: SPEC-ENRICH-04
    @Test
    fun `blank input yields empty list`() {
        assertThat(LrcParser.parse("")).isEmpty()
        assertThat(LrcParser.parse("   \n\n ")).isEmpty()
    }

    // Spec: SPEC-PLAYER-07
    @Test
    fun `indexAt returns the latest line not after position`() {
        val lines = LrcParser.parse("[00:10.00]a\n[00:20.00]b\n[00:30.00]c")

        assertThat(LrcParser.indexAt(lines, 5_000)).isEqualTo(-1)
        assertThat(LrcParser.indexAt(lines, 10_000)).isEqualTo(0)
        assertThat(LrcParser.indexAt(lines, 29_999)).isEqualTo(1)
        assertThat(LrcParser.indexAt(lines, 99_000)).isEqualTo(2)
        assertThat(LrcParser.indexAt(emptyList(), 1_000)).isEqualTo(-1)
    }
}

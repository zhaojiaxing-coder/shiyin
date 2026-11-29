package com.shiyin.core.data.backup

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class BackupNamingTest {

    // Spec: SPEC-BACKUP-03
    @Test
    fun `no conflict keeps the original name`() {
        assertThat(BackupNaming.uniqueName("深夜", emptySet())).isEqualTo("深夜")
        assertThat(BackupNaming.uniqueName("深夜", setOf("通勤"))).isEqualTo("深夜")
    }

    // Spec: SPEC-BACKUP-03
    @Test
    fun `conflict appends the import marker instead of overwriting`() {
        assertThat(BackupNaming.uniqueName("深夜", setOf("深夜"))).isEqualTo("深夜（导入）")
    }

    // Spec: SPEC-BACKUP-03
    @Test
    fun `second conflict appends an index`() {
        val existing = setOf("深夜", "深夜（导入）")

        assertThat(BackupNaming.uniqueName("深夜", existing)).isEqualTo("深夜（导入 2）")
    }

    // Spec: SPEC-BACKUP-03
    @Test
    fun `index keeps increasing until a free slot is found`() {
        val existing = setOf("深夜", "深夜（导入）", "深夜（导入 2）", "深夜（导入 3）")

        assertThat(BackupNaming.uniqueName("深夜", existing)).isEqualTo("深夜（导入 4）")
    }

    // Spec: SPEC-BACKUP-03
    @Test
    fun `long name is truncated so that suffix keeps the length limit`() {
        val base = "名".repeat(40)

        val renamed = BackupNaming.uniqueName(base, setOf(base))

        assertThat(renamed.length).isAtMost(40)
        assertThat(renamed).endsWith("（导入）")
    }

    // Spec: SPEC-BACKUP-03
    @Test
    fun `indexed suffix also respects the length limit`() {
        val base = "名".repeat(40)
        val first = BackupNaming.uniqueName(base, setOf(base))

        val second = BackupNaming.uniqueName(base, setOf(base, first))

        assertThat(second.length).isAtMost(40)
        assertThat(second).endsWith("（导入 2）")
    }
}

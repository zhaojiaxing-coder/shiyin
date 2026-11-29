package com.shiyin.core.data.backup

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * 备份格式的边界都在这里：空内容、结构损坏、版本过高、空歌单名、未知字段。
 * 这些分支若不守住，导入会把错误数据写进用户歌单。
 */
class BackupCodecTest {

    private val payload = BackupPayload(
        exportedAtSec = 1_796_000_000,
        favorites = listOf(12, 34),
        playlists = listOf(
            BackupPlaylist(name = "深夜", songIds = listOf(12, 56)),
            BackupPlaylist(name = "通勤", songIds = emptyList()),
        ),
    )

    // Spec: SPEC-BACKUP-01
    @Test
    fun `encode then decode keeps favorites and playlists`() {
        val decoded = BackupCodec.decode(BackupCodec.encode(payload)).getOrThrow()

        assertThat(decoded).isEqualTo(payload)
        assertThat(decoded.schemaVersion).isEqualTo(BackupCodec.CURRENT_SCHEMA_VERSION)
    }

    // Spec: SPEC-BACKUP-02
    @Test
    fun `blank content is rejected`() {
        assertThat(BackupCodec.decode("   ").exceptionOrNull())
            .isInstanceOf(BackupFormatException::class.java)
    }

    // Spec: SPEC-BACKUP-02
    @Test
    fun `malformed json is rejected without partial parse`() {
        assertThat(BackupCodec.decode("{ not json").exceptionOrNull())
            .isInstanceOf(BackupFormatException::class.java)
    }

    // Spec: SPEC-BACKUP-02
    @Test
    fun `future schema version is rejected`() {
        val raw = """{"schemaVersion":99,"exportedAtSec":0,"favorites":[],"playlists":[]}"""

        assertThat(BackupCodec.decode(raw).exceptionOrNull())
            .isInstanceOf(BackupFormatException::class.java)
    }

    // Spec: SPEC-BACKUP-02
    @Test
    fun `zero schema version is rejected`() {
        val raw = """{"schemaVersion":0,"exportedAtSec":0,"favorites":[],"playlists":[]}"""

        assertThat(BackupCodec.decode(raw).exceptionOrNull())
            .isInstanceOf(BackupFormatException::class.java)
    }

    // Spec: SPEC-BACKUP-02
    @Test
    fun `blank playlist name is rejected`() {
        val raw = """{"schemaVersion":1,"exportedAtSec":0,"favorites":[],"playlists":[{"name":"  ","songIds":[]}]}"""

        assertThat(BackupCodec.decode(raw).exceptionOrNull())
            .isInstanceOf(BackupFormatException::class.java)
    }

    // Spec: SPEC-BACKUP-02
    @Test
    fun `playlist name longer than the storage limit is rejected`() {
        val payload = BackupPayload(
            playlists = listOf(BackupPlaylist(name = "名".repeat(41))),
        )

        assertThat(BackupCodec.decode(BackupCodec.encode(payload)).exceptionOrNull())
            .isInstanceOf(BackupFormatException::class.java)
    }

    // Spec: SPEC-BACKUP-02
    @Test
    fun `unknown fields are tolerated for forward compatibility`() {
        val raw = """{"schemaVersion":1,"exportedAtSec":1,"favorites":[7],"playlists":[],"futureField":"x"}"""

        val decoded = BackupCodec.decode(raw).getOrThrow()

        assertThat(decoded.favorites).containsExactly(7L)
    }
}

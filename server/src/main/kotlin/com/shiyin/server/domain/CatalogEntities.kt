package com.shiyin.server.domain

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table
import jakarta.persistence.UniqueConstraint
import org.springframework.data.jpa.repository.JpaRepository
import java.time.LocalDate

/** 曲目元数据：与端侧 Song.matchKey 对齐，音频本身不进库。 */
@Entity
@Table(name = "track_metadata")
class TrackMetadataEntity(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,

    @Column(name = "track_id", nullable = false, unique = true)
    var trackId: Long = 0,

    @Column(name = "match_key", nullable = false, length = 200)
    var matchKey: String = "",

    @Column(nullable = false, length = 200)
    var artist: String = "",

    @Column(length = 200)
    var album: String? = null,

    @Column(name = "duration_ms")
    var durationMs: Int? = null,

    @Column(name = "release_date")
    var releaseDate: LocalDate? = null,

    @Column(length = 36)
    var mbid: String? = null,

    @Column(nullable = false, length = 16)
    var source: String = "UPLOAD",

    @Column(name = "updated_at", nullable = false)
    var updatedAt: Long = 0,

    @Column(name = "deleted_at")
    var deletedAt: Long? = null,
)

/** 歌词原文：解析规则放客户端，服务端只存原文与来源。 */
@Entity
@Table(name = "track_lyrics", uniqueConstraints = [UniqueConstraint(columnNames = ["track_id", "lang", "has_sync"])])
class TrackLyricsEntity(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,

    @Column(name = "track_id", nullable = false)
    var trackId: Long = 0,

    @Column(nullable = false, length = 16)
    var lang: String = "zh",

    @Column(name = "raw_lrc", nullable = false, columnDefinition = "TEXT")
    var rawLrc: String = "",

    @Column(name = "has_sync", nullable = false)
    var hasSync: Boolean = false,

    @Column(name = "source_url", length = 512)
    var sourceUrl: String? = null,

    @Column(name = "fetched_at", nullable = false)
    var fetchedAt: Long = 0,
)

/** 封面二进制落盘，DB 只存相对路径与摘要。 */
@Entity
@Table(name = "track_covers")
class TrackCoverEntity(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,

    @Column(name = "track_id", nullable = false, unique = true)
    var trackId: Long = 0,

    @Column(name = "rel_path", nullable = false, length = 512)
    var relPath: String = "",

    @Column(name = "mime_type", nullable = false, length = 32)
    var mimeType: String = "",

    var width: Int? = null,
    var height: Int? = null,

    @Column(nullable = false, length = 64)
    var sha256: String = "",

    @Column(name = "fetched_at", nullable = false)
    var fetchedAt: Long = 0,
)

interface TrackMetadataRepository : JpaRepository<TrackMetadataEntity, Long> {
    fun findByTrackId(trackId: Long): TrackMetadataEntity?
    fun findAllByMatchKey(matchKey: String): List<TrackMetadataEntity>
}

interface TrackLyricsRepository : JpaRepository<TrackLyricsEntity, Long> {
    fun findByTrackIdAndLangAndHasSync(trackId: Long, lang: String, hasSync: Boolean): TrackLyricsEntity?
    fun findAllByTrackId(trackId: Long): List<TrackLyricsEntity>
}

interface TrackCoverRepository : JpaRepository<TrackCoverEntity, Long> {
    fun findByTrackId(trackId: Long): TrackCoverEntity?
}

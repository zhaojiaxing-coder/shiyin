package com.shiyin.server.web

import com.shiyin.server.config.ShiyinProperties
import com.shiyin.server.domain.TrackCoverEntity
import com.shiyin.server.domain.TrackCoverRepository
import com.shiyin.server.domain.TrackEntity
import com.shiyin.server.domain.TrackLyricsEntity
import com.shiyin.server.domain.TrackLyricsRepository
import com.shiyin.server.domain.TrackMetadataEntity
import com.shiyin.server.domain.TrackMetadataRepository
import com.shiyin.server.domain.TrackRepository
import jakarta.validation.Valid
import org.springframework.core.io.FileSystemResource
import org.springframework.core.io.Resource
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.multipart.MultipartFile
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import java.time.LocalDate
import java.util.UUID

/** 曲库扩展：元数据、歌词原文、封面；所有读写都先做 userId 归属校验。 */
@RestController
@RequestMapping("/api/tracks/{trackId}")
class CatalogController(
    private val tracks: TrackRepository,
    private val metadata: TrackMetadataRepository,
    private val lyrics: TrackLyricsRepository,
    private val covers: TrackCoverRepository,
    private val properties: ShiyinProperties,
) {

    @GetMapping("/metadata")
    fun getMetadata(
        @PathVariable trackId: Long,
        @AuthenticationPrincipal principal: String,
    ): TrackMetadataDto {
        val track = owned(trackId, principal.requireUserId())
        return (metadata.findByTrackId(track.id!!) ?: throw ApiException(
            HttpStatus.NOT_FOUND,
            "metadata_not_found",
            "该曲目尚无元数据",
        )).toDto()
    }

    @PutMapping("/metadata")
    fun putMetadata(
        @PathVariable trackId: Long,
        @Valid @RequestBody request: TrackMetadataWriteRequest,
        @AuthenticationPrincipal principal: String,
    ): TrackMetadataDto {
        val track = owned(trackId, principal.requireUserId())
        if (request.source !in SOURCES || request.matchKey.length > MAX_MATCH_KEY ||
            request.artist.length > MAX_TEXT || request.mbid?.length?.let { it > 36 } == true
        ) {
            throw ApiException(HttpStatus.BAD_REQUEST, "invalid_request", "元数据字段不合法")
        }
        val date = request.releaseDate?.takeIf { it.isNotBlank() }?.let {
            runCatching { LocalDate.parse(it) }.getOrElse {
                throw ApiException(HttpStatus.BAD_REQUEST, "invalid_request", "releaseDate 需为 yyyy-MM-dd")
            }
        }
        val now = nowSec()
        val entity = metadata.findByTrackId(track.id!!) ?: TrackMetadataEntity(trackId = track.id, updatedAt = now)
        entity.matchKey = request.matchKey
        entity.artist = request.artist
        entity.album = request.album
        entity.durationMs = request.durationMs
        entity.releaseDate = date
        entity.mbid = request.mbid
        entity.source = request.source
        entity.updatedAt = now
        entity.deletedAt = null
        return metadata.save(entity).toDto()
    }

    @GetMapping("/lyrics")
    fun getLyrics(
        @PathVariable trackId: Long,
        @RequestParam(name = "lang", defaultValue = "zh") lang: String,
        @RequestParam(name = "hasSync", defaultValue = "false") hasSync: Boolean,
        @AuthenticationPrincipal principal: String,
    ): TrackLyricsDto {
        val track = owned(trackId, principal.requireUserId())
        return (lyrics.findByTrackIdAndLangAndHasSync(track.id!!, lang, hasSync) ?: throw ApiException(
            HttpStatus.NOT_FOUND,
            "lyrics_not_found",
            "该曲目尚无对应歌词",
        )).toDto()
    }

    @PutMapping("/lyrics")
    fun putLyrics(
        @PathVariable trackId: Long,
        @Valid @RequestBody request: TrackLyricsWriteRequest,
        @AuthenticationPrincipal principal: String,
    ): TrackLyricsDto {
        val track = owned(trackId, principal.requireUserId())
        if (request.lang.isBlank() || request.lang.length > MAX_LANG ||
            request.sourceUrl?.length?.let { it > MAX_URL } == true
        ) {
            throw ApiException(HttpStatus.BAD_REQUEST, "invalid_request", "歌词字段不合法")
        }
        val now = nowSec()
        val entity = lyrics.findByTrackIdAndLangAndHasSync(track.id!!, request.lang, request.hasSync)
            ?: TrackLyricsEntity(
                trackId = track.id,
                lang = request.lang,
                hasSync = request.hasSync,
                fetchedAt = now,
            )
        entity.rawLrc = request.rawLrc
        entity.sourceUrl = request.sourceUrl
        entity.fetchedAt = now
        return lyrics.save(entity).toDto()
    }

    @PostMapping("/cover")
    fun putCover(
        @PathVariable trackId: Long,
        @RequestParam("file") file: MultipartFile,
        @AuthenticationPrincipal principal: String,
    ): TrackCoverDto {
        val userId = principal.requireUserId()
        val track = owned(trackId, userId)
        if (file.isEmpty) {
            throw ApiException(HttpStatus.BAD_REQUEST, "empty_file", "封面为空")
        }
        if (file.size > properties.maxCoverBytes) {
            throw ApiException(HttpStatus.PAYLOAD_TOO_LARGE, "payload_too_large", "封面超过 5MB")
        }
        val extension = detectImageExtension(file)
        val bytes = file.bytes
        val sha = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

        val root = try {
            Files.createDirectories(File(properties.uploadDir).absoluteFile.toPath()).toFile()
        } catch (error: Exception) {
            throw ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "storage_unavailable", "无法创建存储目录")
        }
        val relative = "covers/${userId}-${track.id}-${UUID.randomUUID()}.$extension"
        val target = File(root, relative)
        Files.createDirectories(target.parentFile.toPath())
        try {
            target.writeBytes(bytes)
            val now = nowSec()
            val existing = covers.findByTrackId(track.id!!)
            val oldRelative = existing?.relPath
            val entity = existing ?: TrackCoverEntity(
                trackId = track.id,
                relPath = relative,
                mimeType = mimeOf(extension),
                sha256 = sha,
                fetchedAt = now,
            )
            entity.relPath = relative
            entity.mimeType = mimeOf(extension)
            entity.sha256 = sha
            entity.fetchedAt = now
            val saved = covers.save(entity)
            oldRelative?.let { File(root, it).takeIf { old -> old.isFile && old.canonicalPath != target.canonicalPath }?.delete() }
            return saved.toDto()
        } catch (error: Exception) {
            target.delete()
            throw error
        }
    }

    @GetMapping("/cover")
    fun getCover(
        @PathVariable trackId: Long,
        @AuthenticationPrincipal principal: String,
    ): ResponseEntity<Resource> {
        val track = owned(trackId, principal.requireUserId())
        val cover = covers.findByTrackId(track.id!!)
            ?: throw ApiException(HttpStatus.NOT_FOUND, "cover_not_found", "该曲目尚无封面")
        val root = File(properties.uploadDir).absoluteFile
        val file = File(root, cover.relPath).canonicalFile
        if (!file.path.startsWith(root.canonicalFile.path + File.separator)) {
            throw ApiException(HttpStatus.NOT_FOUND, "cover_not_found", "封面文件不存在")
        }
        if (!file.isFile) {
            throw ApiException(HttpStatus.NOT_FOUND, "cover_not_found", "封面文件已被清理")
        }
        return ResponseEntity.ok()
            .contentType(MediaType.parseMediaType(cover.mimeType))
            .contentLength(file.length())
            .body(FileSystemResource(file))
    }

    private fun owned(trackId: Long, userId: Long): TrackEntity {
        val track = tracks.findById(trackId).orElse(null)
            ?: throw ApiException(HttpStatus.NOT_FOUND, "track_not_found", "曲目不存在")
        if (track.userId != userId) {
            throw ApiException(HttpStatus.FORBIDDEN, "forbidden", "无权访问该曲目")
        }
        return track
    }

    private fun detectImageExtension(file: MultipartFile): String {
        val header = file.inputStream.use { it.readNBytes(HEADER_BYTES) }
        return when {
            header.hasPrefixAt(0, PNG_MAGIC) -> "png"
            header.hasPrefixAt(0, byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte())) -> "jpg"
            header.hasPrefixAt(0, "RIFF") && header.hasPrefixAt(8, "WEBP") -> "webp"
            else -> throw ApiException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "unsupported_media", "只支持 PNG/JPEG/WEBP 封面")
        }
    }

    private fun ByteArray.hasPrefixAt(offset: Int, value: String): Boolean = hasPrefixAt(offset, value.toByteArray(Charsets.US_ASCII))

    private fun ByteArray.hasPrefixAt(offset: Int, value: ByteArray): Boolean =
        size >= offset + value.size && copyOfRange(offset, offset + value.size).contentEquals(value)

    private fun mimeOf(extension: String): String = when (extension) {
        "png" -> "image/png"
        "jpg" -> "image/jpeg"
        else -> "image/webp"
    }

    private fun TrackMetadataEntity.toDto() = TrackMetadataDto(
        matchKey = matchKey,
        artist = artist,
        album = album,
        durationMs = durationMs,
        releaseDate = releaseDate?.toString(),
        mbid = mbid,
        source = source,
        updatedAt = updatedAt,
    )

    private fun TrackLyricsEntity.toDto() = TrackLyricsDto(lang, rawLrc, hasSync, sourceUrl, fetchedAt)

    private fun TrackCoverEntity.toDto() = TrackCoverDto(mimeType, width, height, sha256, fetchedAt)

    private fun String.requireUserId(): Long =
        toLongOrNull() ?: throw ApiException(HttpStatus.UNAUTHORIZED, "unauthorized", "登录状态无效")

    private fun nowSec(): Long = System.currentTimeMillis() / 1000

    private companion object {
        const val MAX_MATCH_KEY = 200
        const val MAX_TEXT = 200
        const val MAX_LANG = 16
        const val MAX_URL = 512
        const val HEADER_BYTES = 12
        val SOURCES = setOf("UPLOAD", "CATALOG", "MUSICBRAINZ")
        val PNG_MAGIC = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
    }
}

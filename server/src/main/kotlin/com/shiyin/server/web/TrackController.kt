package com.shiyin.server.web

import com.shiyin.server.config.ShiyinProperties
import com.shiyin.server.domain.TrackEntity
import com.shiyin.server.domain.TrackRepository
import com.shiyin.server.domain.UserRepository
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.core.io.FileSystemResource
import org.springframework.core.io.Resource
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.multipart.MultipartFile
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import java.util.UUID

@RestController
@RequestMapping("/api/tracks")
class TrackController(
    private val tracks: TrackRepository,
    private val properties: ShiyinProperties,
) {

    @GetMapping
    fun list(@AuthenticationPrincipal principal: String): List<TrackDto> {
        val userId = principal.requireUserId()
        return tracks.findAllByUserIdOrderByIdDesc(userId).map { it.toDto() }
    }

    @PostMapping
    fun upload(
        @RequestParam("file") file: MultipartFile,
        @RequestParam("title", required = false) title: String?,
        @AuthenticationPrincipal principal: String,
    ): ResponseEntity<TrackDto> {
        val userId = principal.requireUserId()

        if (file.isEmpty) {
            throw ApiException(HttpStatus.BAD_REQUEST, "empty_file", "文件为空")
        }

        val contentType = file.contentType.orEmpty()
        if (!contentType.startsWith("audio/")) {
            throw ApiException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "unsupported_media", "只支持音频文件")
        }
        if (file.size > properties.maxUploadBytes) {
            throw ApiException(
                HttpStatus.PAYLOAD_TOO_LARGE,
                "payload_too_large",
                "文件超过 ${properties.maxUploadBytes / 1024 / 1024}MB",
            )
        }

        // 落盘名不含用户原始路径：脱敏 + uuid，防止 ../ 穿越与同名覆盖。
        val displayName = title?.trim()?.takeIf { it.isNotEmpty() }
            ?: file.originalFilename?.takeIf { it.isNotBlank() }
            ?: "未命名"
        if (displayName.length > MAX_TITLE_LENGTH) {
            throw ApiException(HttpStatus.BAD_REQUEST, "invalid_request", "标题不能超过 $MAX_TITLE_LENGTH 个字符")
        }

        // 不信任客户端声明的 Content-Type：按文件头判定真实格式，并据此决定落盘扩展名。
        val extension = detectAudioExtension(file)
        val contentHash = sha256Hex(file)
        // 同一用户重复上传同内容直接返回既有登记（秒传），不产生第二份文件/记录。
        tracks.findByUserIdAndContentHash(userId, contentHash)?.let { existing ->
            return ResponseEntity.ok(existing.toDto())
        }
        val safeName = "${userId}-${UUID.randomUUID()}-${sanitize(displayName)}.$extension"

        val directory = try {
            Files.createDirectories(File(properties.uploadDir).absoluteFile.toPath()).toFile()
        } catch (error: Exception) {
            throw ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "storage_unavailable", "无法创建上传目录")
        }

        // 必须是绝对路径：MultipartFile.transferTo 对相对路径的解析依赖工作目录。
        val target = File(directory, safeName)
        try {
            file.transferTo(target.absoluteFile)
            val saved = tracks.save(
                TrackEntity(
                    userId = userId,
                    title = displayName,
                    fileName = safeName,
                    sizeBytes = target.length(),
                    contentHash = contentHash,
                    mimeType = audioMime(extension),
                ),
            )
            return ResponseEntity.status(HttpStatus.CREATED).body(saved.toDto())
        } catch (error: DataIntegrityViolationException) {
            target.delete()
            // 并发上传同一内容时唯一索引会挡住第二个请求；返回既有登记即可。
            tracks.findByUserIdAndContentHash(userId, contentHash)?.let { existing ->
                return ResponseEntity.ok(existing.toDto())
            }
            throw ApiException(HttpStatus.CONFLICT, "duplicate_track", "重复上传冲突")
        } catch (error: Exception) {
            // 落盘或写库失败都要删掉半成品，避免产生无人引用的孤儿文件。
            target.delete()
            throw error
        }
    }

    /** 只允许下载自己的文件：先按 (id,userId) 查库，再读磁盘，杜绝越权与路径拼接。 */
    @GetMapping("/{id}/file")
    fun download(
        @PathVariable id: Long,
        @AuthenticationPrincipal principal: String,
    ): ResponseEntity<Resource> {
        val userId = principal.requireUserId()
        val track = tracks.findById(id).orElse(null)
            ?: throw ApiException(HttpStatus.NOT_FOUND, "track_not_found", "文件不存在")
        if (track.userId != userId) {
            throw ApiException(HttpStatus.FORBIDDEN, "forbidden", "无权访问该文件")
        }

        val file = File(File(properties.uploadDir).absoluteFile, track.fileName)
        if (!file.exists()) {
            throw ApiException(HttpStatus.NOT_FOUND, "file_missing", "文件已被清理")
        }

        return ResponseEntity.ok()
            .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"${track.fileName}\"")
            .contentType(MediaType.APPLICATION_OCTET_STREAM)
            .contentLength(file.length())
            .body(FileSystemResource(file))
    }

    private fun String.requireUserId(): Long =
        toLongOrNull() ?: throw ApiException(HttpStatus.UNAUTHORIZED, "unauthorized", "登录状态无效")

    private fun sanitize(name: String): String {
        val cleaned = name.replace(Regex("[^A-Za-z0-9._\\-\\u4e00-\\u9fa5]"), "_").trim('_', '.')
        return cleaned.ifBlank { "upload" }.take(MAX_SAFE_NAME_LENGTH)
    }

    /** 按文件头识别支持的音频格式，扩展名由识别结果决定，忽略用户声明的类型与文件名后缀。 */
    private fun detectAudioExtension(file: MultipartFile): String {
        val header = file.inputStream.use { it.readNBytes(HEADER_BYTES) }
        return when {
            header.hasPrefix("ID3") || header.isMpegAudioFrame() -> "mp3"
            header.hasPrefixAt(4, "ftyp") -> "m4a"
            header.hasPrefix("RIFF") && header.hasPrefixAt(8, "WAVE") -> "wav"
            header.hasPrefix("OggS") -> "ogg"
            header.hasPrefix("fLaC") -> "flac"
            else -> throw ApiException(
                HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                "unsupported_media",
                "文件内容不是支持的音频格式",
            )
        }
    }

    private fun ByteArray.hasPrefix(value: String): Boolean = hasPrefixAt(0, value)

    private fun ByteArray.hasPrefixAt(offset: Int, value: String): Boolean {
        val expected = value.toByteArray(Charsets.US_ASCII)
        return size >= offset + expected.size &&
            copyOfRange(offset, offset + expected.size).contentEquals(expected)
    }

    private fun ByteArray.isMpegAudioFrame(): Boolean =
        size >= 2 && this[0] == 0xFF.toByte() && (this[1].toInt() and 0xE0) == 0xE0

    /** 边读边算摘要，不把整首歌留在内存里。 */
    private fun sha256Hex(file: MultipartFile): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream.use { input ->
            val buffer = ByteArray(8192)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun audioMime(extension: String): String = when (extension) {
        "mp3" -> "audio/mpeg"
        "m4a" -> "audio/mp4"
        "wav" -> "audio/wav"
        "ogg" -> "audio/ogg"
        else -> "audio/flac"
    }

    private companion object {
        const val MAX_TITLE_LENGTH = 200
        const val MAX_SAFE_NAME_LENGTH = 80
        const val HEADER_BYTES = 12
    }

    private fun TrackEntity.toDto() = TrackDto(
        id = id ?: -1,
        title = title,
        sizeBytes = sizeBytes,
        createdAt = createdAt,
        contentHash = contentHash,
        mimeType = mimeType,
    )
}

@RestController
class HealthController(
    private val users: UserRepository,
    private val tracks: TrackRepository,
) {
    @GetMapping("/health")
    fun health(): HealthResponse =
        HealthResponse(status = "ok", users = users.count(), tracks = tracks.count())
}

package com.shiyin.server.web

import com.shiyin.server.config.ShiyinProperties
import com.shiyin.server.domain.TrackEntity
import com.shiyin.server.domain.TrackRepository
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
        val safeName = "${userId}-${UUID.randomUUID()}-${sanitize(displayName)}"

        val directory = File(properties.uploadDir)
        if (!directory.exists() && !directory.mkdirs()) {
            throw ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "storage_unavailable", "无法创建上传目录")
        }

        // 必须是绝对路径：MultipartFile.transferTo 对相对路径的解析依赖工作目录。
        val target = File(directory.absoluteFile, safeName)
        file.transferTo(target.absoluteFile)

        val saved = try {
            tracks.save(
                TrackEntity(
                    userId = userId,
                    title = displayName,
                    fileName = safeName,
                    sizeBytes = target.length(),
                ),
            )
        } catch (error: Exception) {
            // 落盘成功但写库失败：删掉文件，避免产生无人引用的孤儿文件。
            target.delete()
            throw error
        }

        return ResponseEntity.status(HttpStatus.CREATED).body(saved.toDto())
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
        val base = cleaned.ifBlank { "upload.bin" }
        return if (base.contains('.')) base.take(80) else "${base.take(76)}.bin"
    }

    private fun TrackEntity.toDto() = TrackDto(
        id = id ?: -1,
        title = title,
        sizeBytes = sizeBytes,
        createdAt = createdAt,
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

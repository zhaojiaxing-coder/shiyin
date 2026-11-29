package com.shiyin.server.web

import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Pattern
import jakarta.validation.constraints.Size
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.http.converter.HttpMessageNotReadableException
import org.springframework.web.bind.MethodArgumentNotValidException
import org.springframework.web.bind.MissingServletRequestParameterException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException
import org.springframework.web.multipart.MaxUploadSizeExceededException
import org.springframework.web.multipart.support.MissingServletRequestPartException

data class RegisterRequest(
    @field:NotBlank(message = "用户名不能为空")
    @field:Size(min = 3, max = 20, message = "用户名需为 3–20 个字符")
    @field:Pattern(
        regexp = "^[a-zA-Z0-9_\\u4e00-\\u9fa5]+$",
        message = "用户名只能包含中文、字母、数字和下划线",
    )
    val username: String,

    @field:NotBlank(message = "密码不能为空")
    @field:Pattern(
        regexp = "^(?=.*[A-Za-z])(?=.*\\d).{8,64}$",
        message = "密码需为 8–64 位，且同时包含字母与数字",
    )
    val password: String,

    /** 可选：注册后为未验证标识，需通过验证码确认才能用于登录。 */
    val email: String? = null,
    val phone: String? = null,
)

/**
 * 兼容旧客户端的 `username`，同时支持 `identifier`（用户名/邮箱/手机号）。
 * 两者都不传时由服务层返回 invalid_identifier，而不是 bean validation 的泛化错误。
 */
data class LoginRequest(
    val username: String? = null,
    val identifier: String? = null,
    @field:NotBlank(message = "密码不能为空") val password: String,
)

data class VerifyCodeSendRequest(
    @field:NotBlank(message = "目标不能为空") val target: String,
    @field:NotBlank(message = "用途不能为空") val purpose: String,
)

data class VerifyCodeConfirmRequest(
    @field:NotBlank val target: String,
    @field:NotBlank val purpose: String,
    @field:NotBlank val code: String,
)

data class PasswordResetRequest(@field:NotBlank(message = "目标不能为空") val target: String)

data class PasswordResetConfirmRequest(
    @field:NotBlank(message = "token 不能为空") val token: String,
    @field:NotBlank(message = "新密码不能为空") val newPassword: String,
)

/** 把设备内 PBKDF2 散列导入服务器；需提供当前服务器口令，避免仅凭 token 改凭据。 */
data class LocalImportRequest(
    @field:NotBlank val password: String,
    @field:NotBlank val salt: String,
    @field:NotBlank val passwordHash: String,
    val iterations: Int,
    val algorithm: String,
)

data class UserDto(val id: Long, val username: String)

data class AuthResponse(val token: String, val user: UserDto)

data class TrackDto(
    val id: Long,
    val title: String,
    val sizeBytes: Long,
    val createdAt: Long,
    val contentHash: String? = null,
    val mimeType: String? = null,
)

data class DeviceRegisterRequest(
    @field:NotBlank(message = "deviceId 不能为空")
    @field:Size(max = 64, message = "deviceId 过长")
    val deviceId: String,
    val platform: String? = null,
)

data class SyncChangeRequest(
    @field:NotBlank val opId: String,
    val logicalTs: Long,
    @field:NotBlank val entity: String,
    @field:NotBlank val entityKey: String,
    @field:NotBlank val op: String,
    val payload: Map<String, Any?> = emptyMap(),
)

data class SyncPushRequest(
    @field:NotBlank val deviceId: String,
    val changes: List<SyncChangeRequest> = emptyList(),
)

data class SyncPushResult(val opId: String, val seq: Long, val duplicate: Boolean)

data class SyncPushResponse(val results: List<SyncPushResult>, val serverSeq: Long)

data class SyncChangeDto(
    val seq: Long,
    val opId: String,
    val deviceId: String,
    val entity: String,
    val entityKey: String,
    val op: String,
    val payload: Map<String, Any?>,
    val updatedAt: Long,
)

data class SyncPullResponse(
    val changes: List<SyncChangeDto>,
    val nextSeq: Long,
    val hasMore: Boolean,
)

data class SyncCursorDto(val deviceId: String, val lastSeq: Long)

data class SyncStatusResponse(val serverSeq: Long, val cursors: List<SyncCursorDto>)

data class TrackMetadataDto(
    val matchKey: String,
    val artist: String,
    val album: String?,
    val durationMs: Int?,
    val releaseDate: String?,
    val mbid: String?,
    val source: String,
    val updatedAt: Long,
)

/** PUT 用；releaseDate 用 ISO `yyyy-MM-dd` 字符串，避免客户端猜序列化格式。 */
data class TrackMetadataWriteRequest(
    @field:NotBlank val matchKey: String,
    @field:NotBlank val artist: String,
    val album: String? = null,
    val durationMs: Int? = null,
    val releaseDate: String? = null,
    val mbid: String? = null,
    val source: String = "UPLOAD",
)

data class TrackLyricsDto(
    val lang: String,
    val rawLrc: String,
    val hasSync: Boolean,
    val sourceUrl: String?,
    val fetchedAt: Long,
)

data class TrackLyricsWriteRequest(
    @field:NotBlank
    @field:Size(max = 200_000, message = "歌词过长")
    val rawLrc: String,
    val lang: String = "zh",
    val hasSync: Boolean = false,
    val sourceUrl: String? = null,
)

data class TrackCoverDto(
    val mimeType: String,
    val width: Int?,
    val height: Int?,
    val sha256: String,
    val fetchedAt: Long,
)

data class AcceptedResponse(val message: String)

data class ApiError(val code: String, val message: String)

data class HealthResponse(val status: String, val users: Long, val tracks: Long)

/** 业务错误：带 HTTP 状态与稳定错误码，客户端据此分支，不靠文案匹配。 */
class ApiException(
    val status: HttpStatus,
    val code: String,
    override val message: String,
) : RuntimeException(message)

@RestControllerAdvice
class GlobalExceptionHandler {

    private val log = org.slf4j.LoggerFactory.getLogger(GlobalExceptionHandler::class.java)

    @ExceptionHandler(ApiException::class)
    fun handleApi(error: ApiException): ResponseEntity<ApiError> =
        ResponseEntity.status(error.status).body(ApiError(error.code, error.message))

    /** 参数校验失败：取第一条字段错误，并按字段给稳定错误码，客户端才能映射到正确提示。 */
    @ExceptionHandler(MethodArgumentNotValidException::class)
    fun handleValidation(error: MethodArgumentNotValidException): ResponseEntity<ApiError> {
        val fieldError = error.bindingResult.fieldErrors.firstOrNull()
        val message = fieldError?.defaultMessage ?: "请求参数不合法"
        val code = if (fieldError?.field == "password") "invalid_password" else "invalid_request"
        return ResponseEntity.badRequest().body(ApiError(code, message))
    }

    /** Spring MVC 的「请求本身不合法」也应返回 400，不能落进 500 兜底。 */
    @ExceptionHandler(
        MissingServletRequestPartException::class,
        MissingServletRequestParameterException::class,
        HttpMessageNotReadableException::class,
        MethodArgumentTypeMismatchException::class,
    )
    fun handleBadRequest(error: Exception): ResponseEntity<ApiError> =
        ResponseEntity.badRequest().body(ApiError("invalid_request", "请求参数不合法"))

    @ExceptionHandler(MaxUploadSizeExceededException::class)
    fun handleUploadSize(error: MaxUploadSizeExceededException): ResponseEntity<ApiError> =
        ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE)
            .body(ApiError("payload_too_large", "文件超过 20MB"))

    @ExceptionHandler(Exception::class)
    fun handleUnexpected(error: Exception): ResponseEntity<ApiError> {
        log.error("未处理异常", error)
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
            .body(ApiError("internal_error", "服务器内部错误"))
    }
}

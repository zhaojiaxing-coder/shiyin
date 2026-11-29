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
)

data class LoginRequest(
    @field:NotBlank(message = "用户名不能为空") val username: String,
    @field:NotBlank(message = "密码不能为空") val password: String,
)

data class UserDto(val id: Long, val username: String)

data class AuthResponse(val token: String, val user: UserDto)

data class TrackDto(
    val id: Long,
    val title: String,
    val sizeBytes: Long,
    val createdAt: Long,
)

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

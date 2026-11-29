package com.shiyin.server.web

import com.shiyin.server.domain.UserEntity
import com.shiyin.server.domain.UserRepository
import com.shiyin.server.service.IdentityService
import jakarta.validation.Valid
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/auth")
class AuthController(
    private val users: UserRepository,
    private val identityService: IdentityService,
) {

    @PostMapping("/register")
    @Transactional
    fun register(@Valid @RequestBody request: RegisterRequest): ResponseEntity<AuthResponse> {
        val username = request.username.trim().lowercase()
        if (users.existsByUsername(username)) {
            throw ApiException(HttpStatus.CONFLICT, "username_taken", "该用户名已被占用")
        }

        // existsByUsername 只是快路径；并发下由唯一约束兜底并回滚整个注册事务。
        val user = try {
            val saved = users.saveAndFlush(
                UserEntity(
                    username = username,
                    passwordHash = identityService.encodePassword(request.password),
                ),
            )
            identityService.attachIdentities(saved.id!!, request.email, request.phone)
            saved
        } catch (error: DataIntegrityViolationException) {
            throw ApiException(HttpStatus.CONFLICT, "username_taken", "用户名或邮箱/手机号已被占用")
        }

        return ResponseEntity.status(HttpStatus.CREATED).body(
            AuthResponse(
                token = identityService.issueToken(user),
                user = UserDto(user.id!!, user.username),
            ),
        )
    }

    @PostMapping("/login")
    fun login(@Valid @RequestBody request: LoginRequest): AuthResponse {
        val identifier = request.identifier?.takeIf { it.isNotBlank() } ?: request.username
        if (identifier.isNullOrBlank()) {
            throw ApiException(HttpStatus.BAD_REQUEST, "invalid_identifier", "请输入用户名、邮箱或手机号")
        }
        val user = identityService.authenticate(identifier, request.password)
        return AuthResponse(
            token = identityService.issueToken(user),
            user = UserDto(user.id!!, user.username),
        )
    }

    @PostMapping("/verify-code/send")
    fun sendCode(@Valid @RequestBody request: VerifyCodeSendRequest): ResponseEntity<AcceptedResponse> {
        identityService.sendCode(request.target, request.purpose)
        // 不回显是否命中账号/是否真的投递，避免枚举。
        return ResponseEntity.accepted().body(AcceptedResponse("如目标可用，验证码已发送"))
    }

    @PostMapping("/verify-code/confirm")
    fun confirmCode(
        @Valid @RequestBody request: VerifyCodeConfirmRequest,
        @AuthenticationPrincipal principal: String,
    ): AcceptedResponse {
        val userId = principal.requireUserId()
        identityService.consumeCode(request.target, request.purpose, request.code)
        identityService.markVerified(userId, request.target)
        return AcceptedResponse("标识已验证")
    }

    @PostMapping("/password-reset/request")
    fun requestReset(@Valid @RequestBody request: PasswordResetRequest): ResponseEntity<AcceptedResponse> {
        identityService.requestPasswordReset(request.target)
        return ResponseEntity.accepted().body(AcceptedResponse("如账号存在，重置链接已发送"))
    }

    @PostMapping("/password-reset/confirm")
    fun confirmReset(@Valid @RequestBody request: PasswordResetConfirmRequest): AcceptedResponse {
        identityService.confirmPasswordReset(request.token, request.newPassword)
        return AcceptedResponse("密码已重置，请用新密码登录")
    }

    @PostMapping("/local-import")
    fun importLocal(
        @Valid @RequestBody request: LocalImportRequest,
        @AuthenticationPrincipal principal: String,
    ): AcceptedResponse {
        identityService.importLocalCredentials(
            userId = principal.requireUserId(),
            currentPassword = request.password,
            salt = request.salt,
            passwordHash = request.passwordHash,
            iterations = request.iterations,
            algorithm = request.algorithm,
        )
        return AcceptedResponse("设备内口令已导入")
    }

    @GetMapping("/me")
    fun me(@AuthenticationPrincipal principal: String): UserDto {
        val userId = principal.requireUserId()
        val user = users.findById(userId).orElse(null)
            ?: throw ApiException(HttpStatus.UNAUTHORIZED, "unauthorized", "账号不存在")
        return UserDto(userId, user.username)
    }

    private fun String.requireUserId(): Long =
        toLongOrNull() ?: throw ApiException(HttpStatus.UNAUTHORIZED, "unauthorized", "登录状态无效")
}

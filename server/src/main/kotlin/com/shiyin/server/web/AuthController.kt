package com.shiyin.server.web

import com.shiyin.server.config.JwtService
import com.shiyin.server.domain.UserEntity
import com.shiyin.server.domain.UserRepository
import jakarta.validation.Valid
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/auth")
class AuthController(
    private val users: UserRepository,
    private val passwordEncoder: PasswordEncoder,
    private val jwtService: JwtService,
) {

    @PostMapping("/register")
    fun register(@Valid @RequestBody request: RegisterRequest): ResponseEntity<AuthResponse> {
        val username = request.username.trim().lowercase()
        if (users.existsByUsername(username)) {
            throw ApiException(HttpStatus.CONFLICT, "username_taken", "该用户名已被占用")
        }

        // existsByUsername 只是快路径；并发下两个请求都判断为「不存在」时，由唯一约束兜底。
        val saved = try {
            users.save(
                UserEntity(
                    username = username,
                    passwordHash = passwordEncoder.encode(request.password),
                ),
            )
        } catch (error: DataIntegrityViolationException) {
            throw ApiException(HttpStatus.CONFLICT, "username_taken", "该用户名已被占用")
        }
        val userId = saved.id ?: throw ApiException(
            HttpStatus.INTERNAL_SERVER_ERROR,
            "internal_error",
            "注册失败，请稍后重试",
        )

        return ResponseEntity.status(HttpStatus.CREATED).body(
            AuthResponse(token = jwtService.issue(userId, username), user = UserDto(userId, username)),
        )
    }

    @PostMapping("/login")
    fun login(@Valid @RequestBody request: LoginRequest): AuthResponse {
        val username = request.username.trim().lowercase()
        val user = users.findByUsername(username)
        // 用户不存在时也跑一次同参数的 PBKDF2，避免用响应时间枚举账号。
        val passwordMatches = passwordEncoder.matches(request.password, user?.passwordHash ?: DUMMY_HASH)
        if (user == null || !passwordMatches) {
            throw ApiException(HttpStatus.UNAUTHORIZED, "credentials_invalid", "用户名或密码错误")
        }

        val userId = user.id ?: throw ApiException(HttpStatus.UNAUTHORIZED, "credentials_invalid", "用户名或密码错误")
        return AuthResponse(token = jwtService.issue(userId, user.username), user = UserDto(userId, user.username))
    }

    @GetMapping("/me")
    fun me(@AuthenticationPrincipal principal: String): UserDto {
        val userId = principal.toLongOrNull()
            ?: throw ApiException(HttpStatus.UNAUTHORIZED, "unauthorized", "登录状态无效")
        val user = users.findById(userId).orElse(null)
            ?: throw ApiException(HttpStatus.UNAUTHORIZED, "unauthorized", "账号不存在")

        return UserDto(userId, user.username)
    }

    private companion object {
        // 与 Pbkdf2PasswordEncoder.defaultsForSpringSecurity_v5_8() 同参数的固定散列，仅用于对齐耗时。
        val DUMMY_HASH: String = org.springframework.security.crypto.password.Pbkdf2PasswordEncoder
            .defaultsForSpringSecurity_v5_8()
            .encode("timing-equalizer-not-a-real-password")
    }
}

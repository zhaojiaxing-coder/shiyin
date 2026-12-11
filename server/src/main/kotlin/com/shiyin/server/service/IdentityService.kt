package com.shiyin.server.service

import com.shiyin.server.config.JwtService
import com.shiyin.server.config.ShiyinProperties
import com.shiyin.server.domain.LocalCredentialEntity
import com.shiyin.server.domain.LocalCredentialRepository
import com.shiyin.server.domain.PasswordResetTokenEntity
import com.shiyin.server.domain.PasswordResetTokenRepository
import com.shiyin.server.domain.UserEntity
import com.shiyin.server.domain.UserIdentityEntity
import com.shiyin.server.domain.UserIdentityRepository
import com.shiyin.server.domain.UserPasswordHistoryEntity
import com.shiyin.server.domain.UserPasswordHistoryRepository
import com.shiyin.server.domain.UserRepository
import com.shiyin.server.domain.VerificationCodeEntity
import com.shiyin.server.domain.VerificationCodeRepository
import com.shiyin.server.web.ApiException
import org.springframework.http.HttpStatus
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

data class Identifier(val kind: String, val value: String)

/** 账号合并、验证码与找回密码的服务层：所有明文标识只在此处短暂停留。 */
@Service
class IdentityService(
    private val users: UserRepository,
    private val identities: UserIdentityRepository,
    private val codes: VerificationCodeRepository,
    private val resetTokens: PasswordResetTokenRepository,
    private val passwordHistory: UserPasswordHistoryRepository,
    private val localCredentials: LocalCredentialRepository,
    private val passwordEncoder: PasswordEncoder,
    private val properties: ShiyinProperties,
    private val jwtService: JwtService,
    private val mailService: MailService,
) {
    /** 把旧 `username` 与新 `identifier` 归一为同一种查找路径。 */
    fun authenticate(rawIdentifier: String?, password: String): UserEntity {
        val normalized = classify(rawIdentifier.orEmpty())
        val user = when (normalized.kind) {
            KIND_USERNAME -> users.findByUsername(normalized.value.lowercase())
            KIND_EMAIL, KIND_PHONE -> identities
                .findByKindAndValueHash(normalized.kind, hashValue(normalized.kind, normalized.value))
                ?.let { users.findById(it.userId).orElse(null) }
                ?.takeIf { verified(it, normalized.kind) }
            else -> null
        }

        val matched = if (user != null) {
            passwordEncoder.matches(password, user.passwordHash) ||
                localCredentials.findByUserId(user.id!!)?.let { matchesLocalHash(password, it) } == true
        } else {
            // 不存在账号时仍跑一次同参数 PBKDF2，避免用响应耗时枚举登录标识；
            // 但 dummy 的校验结果永远不能作为「登录成功」依据。
            passwordEncoder.matches(password, DUMMY_HASH)
            false
        }
        if (!matched || user == null) {
            throw ApiException(HttpStatus.UNAUTHORIZED, "credentials_invalid", "用户名或密码错误")
        }
        return user
    }

    /** 注册时绑定未验证标识；唯一约束竞态由调用方的 @Transactional 兜底回滚。 */
    fun attachIdentities(userId: Long, email: String?, phone: String?) {
        val now = nowSec()
        listOf(KIND_EMAIL to email, KIND_PHONE to phone).forEach { (kind, raw) ->
            if (raw.isNullOrBlank()) return@forEach
            val target = classify(raw)
            if (target.kind != kind || (kind == KIND_EMAIL && !EMAIL_REGEX.matches(target.value))) {
                throw ApiException(HttpStatus.BAD_REQUEST, "invalid_identifier", "邮箱或手机号格式不正确")
            }
            identities.save(
                UserIdentityEntity(
                    userId = userId,
                    kind = kind,
                    valueHash = hashValue(kind, target.value),
                    valueHint = hint(kind, target.value),
                    createdAt = now,
                ),
            )
        }
    }

    @Transactional
    fun sendCode(target: String, purpose: String) {
        val normalized = classify(target)
        if (normalized.kind == KIND_USERNAME || purpose !in setOf(PURPOSE_REGISTER, PURPOSE_BIND, PURPOSE_RESET)) {
            throw ApiException(HttpStatus.BAD_REQUEST, "invalid_identifier", "只支持邮箱/手机号验证码")
        }
        val now = nowSec()
        val recent = codes.findFirstByTargetHashAndPurposeAndConsumedAtIsNullOrderByCreatedAtDesc(
            hashValue(normalized.kind, normalized.value),
            purpose,
        )
        if (recent != null && now - recent.createdAt < RESEND_INTERVAL_SEC) {
            throw ApiException(HttpStatus.TOO_MANY_REQUESTS, "too_many_attempts", "发送过于频繁，请稍后再试")
        }

        val code = buildString(CODE_LENGTH) { repeat(CODE_LENGTH) { append(SECURE_RANDOM.nextInt(10)) } }
        codes.save(
            VerificationCodeEntity(
                targetHash = hashValue(normalized.kind, normalized.value),
                purpose = purpose,
                codeHash = sha256Hex(code),
                expiresAt = now + CODE_TTL_SEC,
                createdAt = now,
            ),
        )
        if (normalized.kind == KIND_EMAIL) mailService.sendVerificationCode(normalized.value, code)
    }

    /**
     * 绑定/注册时的验证码消费；错误次数超过 5 次即锁定，避免暴力枚举。
     * 不标注 @Transactional：错误计数必须在抛出 ApiException 后仍然落盘。
     */
    fun consumeCode(target: String, purpose: String, code: String) {
        val normalized = classify(target)
        if (normalized.kind == KIND_USERNAME) {
            throw ApiException(HttpStatus.BAD_REQUEST, "invalid_identifier", "只支持邮箱/手机号验证码")
        }
        val entity = codes.findFirstByTargetHashAndPurposeAndConsumedAtIsNullOrderByCreatedAtDesc(
            hashValue(normalized.kind, normalized.value),
            purpose,
        ) ?: throw ApiException(HttpStatus.BAD_REQUEST, "invalid_code", "验证码不存在或已使用")

        val now = nowSec()
        if (now > entity.expiresAt) {
            throw ApiException(HttpStatus.BAD_REQUEST, "code_expired", "验证码已过期")
        }
        if (entity.attempts >= MAX_CODE_ATTEMPTS) {
            throw ApiException(HttpStatus.TOO_MANY_REQUESTS, "too_many_attempts", "尝试次数过多")
        }
        if (!MessageDigest.isEqual(entity.codeHash.toByteArray(), sha256Hex(code).toByteArray())) {
            entity.attempts += 1
            codes.save(entity)
            throw ApiException(HttpStatus.BAD_REQUEST, "invalid_code", "验证码错误")
        }
        entity.consumedAt = now
        codes.save(entity)
    }

    /** 不论账号是否存在都是同一响应；token 只发到已验证邮箱。 */
    @Transactional
    fun requestPasswordReset(target: String) {
        val normalized = classify(target)
        val identity = if (normalized.kind == KIND_USERNAME) null else identities.findByKindAndValueHash(
            normalized.kind,
            hashValue(normalized.kind, normalized.value),
        )
        val user = identity?.let { users.findById(it.userId).orElse(null) }?.takeIf { verified(it, normalized.kind) }
            ?: if (normalized.kind == KIND_USERNAME) users.findByUsername(normalized.value.lowercase()) else null

        if (user == null) {
            passwordEncoder.matches("dummy-password", DUMMY_HASH)
            return
        }
        val token = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32).also(SECURE_RANDOM::nextBytes))
        val now = nowSec()
        resetTokens.save(
            PasswordResetTokenEntity(
                userId = user.id!!,
                tokenHash = sha256Hex(token),
                expiresAt = now + RESET_TTL_SEC,
                createdAt = now,
            ),
        )
        // value_hint 是脱敏展示值，不能拿来发信；只把请求里已验证过的邮箱作为收件人。
        if (normalized.kind == KIND_EMAIL) mailService.sendResetLink(normalized.value, token)
    }

    @Transactional
    fun confirmPasswordReset(token: String, newPassword: String) {
        requirePassword(newPassword)
        val record = resetTokens.findByTokenHash(sha256Hex(token))
            ?: throw ApiException(HttpStatus.BAD_REQUEST, "token_expired", "重置链接无效")
        val now = nowSec()
        if (record.usedAt != null || now > record.expiresAt) {
            throw ApiException(HttpStatus.BAD_REQUEST, "token_expired", "重置链接已过期")
        }
        val user = users.findById(record.userId).orElse(null)
            ?: throw ApiException(HttpStatus.BAD_REQUEST, "token_expired", "重置链接无效")
        if (passwordHistory.findTop3ByUserIdOrderByChangedAtDesc(user.id!!)
                .any { passwordEncoder.matches(newPassword, it.passwordHash) }
        ) {
            throw ApiException(HttpStatus.BAD_REQUEST, "invalid_password", "不能使用最近使用过的密码")
        }

        val encoded = passwordEncoder.encode(newPassword)
        user.passwordHash = encoded
        users.save(user)
        val userId = user.id ?: throw ApiException(HttpStatus.BAD_REQUEST, "invalid_request", "用户 id 缺失")
        passwordHistory.save(
            UserPasswordHistoryEntity(userId = userId, passwordHash = encoded, changedAt = now),
        )
        // 重置后导入的设备内口令必须失效，否则旧口令仍能登录。
        localCredentials.findByUserId(userId)?.let(localCredentials::delete)
        record.usedAt = now
        resetTokens.save(record)
    }

    /** 本地账号升级：保留设备内 PBKDF2 参数，且必须验证当前服务器口令。 */
    @Transactional
    fun importLocalCredentials(
        userId: Long,
        currentPassword: String,
        salt: String,
        passwordHash: String,
        iterations: Int,
        algorithm: String,
    ) {
        val user = users.findById(userId).orElse(null)
            ?: throw ApiException(HttpStatus.UNAUTHORIZED, "unauthorized", "登录状态无效")
        if (!passwordEncoder.matches(currentPassword, user.passwordHash)) {
            throw ApiException(HttpStatus.UNAUTHORIZED, "credentials_invalid", "当前服务器口令不正确")
        }
        if (algorithm != LOCAL_ALGORITHM || iterations !in MIN_ITERATIONS..MAX_ITERATIONS) {
            throw ApiException(HttpStatus.BAD_REQUEST, "invalid_request", "不支持的口令参数")
        }
        runCatching {
            require(Base64.getDecoder().decode(salt).isNotEmpty())
            require(Base64.getDecoder().decode(passwordHash).isNotEmpty())
        }.onFailure {
            throw ApiException(HttpStatus.BAD_REQUEST, "invalid_request", "口令参数不是合法 Base64")
        }

        val existing = localCredentials.findByUserId(userId)
        val entity = existing ?: LocalCredentialEntity(userId = userId)
        entity.algorithm = algorithm
        entity.iterations = iterations
        entity.salt = salt
        entity.passwordHash = passwordHash
        entity.updatedAt = nowSec()
        localCredentials.save(entity)
    }

    /** 注册后确认邮箱/手机号，确认前不能用于登录。 */
    @Transactional
    fun markVerified(userId: Long, target: String) {
        val normalized = classify(target)
        val identity = identities.findByKindAndValueHash(normalized.kind, hashValue(normalized.kind, normalized.value))
            ?: throw ApiException(HttpStatus.BAD_REQUEST, "invalid_identifier", "未绑定该标识")
        if (identity.userId != userId) {
            throw ApiException(HttpStatus.FORBIDDEN, "forbidden", "无权确认该标识")
        }
        identity.verifiedAt = nowSec()
        identities.save(identity)
    }

    fun encodePassword(password: String): String = passwordEncoder.encode(password)

    fun issueToken(user: UserEntity): String = jwtService.issue(user.id!!, user.username)

    private fun verified(user: UserEntity, kind: String): Boolean {
        if (kind == KIND_USERNAME) return true
        return identities.findAllByUserId(user.id!!).any { it.kind == kind && it.verifiedAt != null }
    }

    private fun classify(raw: String): Identifier {
        val value = raw.trim()
        return when {
            EMAIL_REGEX.matches(value) -> Identifier(KIND_EMAIL, value.lowercase())
            PHONE_REGEX.matches(value) -> Identifier(KIND_PHONE, value.filter { it.isDigit() })
            value.isNotBlank() -> Identifier(KIND_USERNAME, value.lowercase())
            else -> Identifier("", "")
        }
    }

    private fun hashValue(kind: String, value: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(properties.jwt.secret.toByteArray(Charsets.UTF_8), "HmacSHA256"))
        return mac.doFinal("$kind:$value".toByteArray(Charsets.UTF_8)).toHex()
    }

    private fun hint(kind: String, value: String): String = if (kind == KIND_EMAIL) {
        val local = value.substringBefore('@')
        "${local.take(1)}***@${value.substringAfter('@')}"
    } else {
        "${value.take(3)}****${value.takeLast(4)}"
    }

    private fun requirePassword(password: String) {
        if (!PASSWORD_REGEX.matches(password)) {
            throw ApiException(HttpStatus.BAD_REQUEST, "invalid_password", "密码需为 8–64 位，且同时包含字母与数字")
        }
    }

    private fun matchesLocalHash(password: String, credential: LocalCredentialEntity): Boolean = runCatching {
        val salt = Base64.getDecoder().decode(credential.salt)
        val expected = Base64.getDecoder().decode(credential.passwordHash)
        val actual = SecretKeyFactory.getInstance(credential.algorithm)
            .generateSecret(PBEKeySpec(password.toCharArray(), salt, credential.iterations, expected.size * 8))
            .encoded
        MessageDigest.isEqual(actual, expected)
    }.getOrDefault(false)

    private fun sha256Hex(value: String): String =
        MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8)).toHex()

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

    private fun nowSec(): Long = System.currentTimeMillis() / 1000

    companion object {
        const val KIND_USERNAME = "USERNAME"
        const val KIND_EMAIL = "EMAIL"
        const val KIND_PHONE = "PHONE"
        const val PURPOSE_REGISTER = "REGISTER"
        const val PURPOSE_BIND = "BIND"
        const val PURPOSE_RESET = "RESET"

        private const val CODE_LENGTH = 6
        private const val CODE_TTL_SEC = 300L
        private const val RESET_TTL_SEC = 900L
        private const val RESEND_INTERVAL_SEC = 60L
        private const val MAX_CODE_ATTEMPTS = 5
        private const val LOCAL_ALGORITHM = "PBKDF2WithHmacSHA256"
        private const val MIN_ITERATIONS = 100_000
        private const val MAX_ITERATIONS = 1_000_000

        private val EMAIL_REGEX = Regex("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")
        private val PHONE_REGEX = Regex("^1[0-9]{10}$")
        private val PASSWORD_REGEX = Regex("^(?=.*[A-Za-z])(?=.*\\d).{8,64}$")
        private val SECURE_RANDOM = SecureRandom()
        private val DUMMY_HASH: String = org.springframework.security.crypto.password.Pbkdf2PasswordEncoder
            .defaultsForSpringSecurity_v5_8()
            .encode("timing-equalizer-not-a-real-password")
    }
}

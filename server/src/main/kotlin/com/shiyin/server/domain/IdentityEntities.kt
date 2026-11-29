package com.shiyin.server.domain

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table
import jakarta.persistence.UniqueConstraint
import org.springframework.data.jpa.repository.JpaRepository

/** 邮箱/手机号登录标识；库里只存 HMAC-SHA256 散列，明文仅用于发信/发短信。 */
@Entity
@Table(name = "user_identities", uniqueConstraints = [UniqueConstraint(columnNames = ["kind", "value_hash"])])
class UserIdentityEntity(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,

    @Column(name = "user_id", nullable = false)
    var userId: Long = 0,

    @Column(nullable = false, length = 8)
    var kind: String = "",

    @Column(name = "value_hash", nullable = false, length = 64)
    var valueHash: String = "",

    @Column(name = "value_hint", nullable = false, length = 64)
    var valueHint: String = "",

    @Column(name = "verified_at")
    var verifiedAt: Long? = null,

    @Column(name = "created_at", nullable = false)
    var createdAt: Long = 0,
)

/** 注册/绑定/重置共用的验证码；只存散列，尝试次数与消费时间用于限流与一次性消费。 */
@Entity
@Table(name = "verification_codes")
class VerificationCodeEntity(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,

    @Column(name = "target_hash", nullable = false, length = 64)
    var targetHash: String = "",

    @Column(nullable = false, length = 16)
    var purpose: String = "",

    @Column(name = "code_hash", nullable = false, length = 64)
    var codeHash: String = "",

    @Column(name = "expires_at", nullable = false)
    var expiresAt: Long = 0,

    @Column(nullable = false)
    var attempts: Int = 0,

    @Column(name = "consumed_at")
    var consumedAt: Long? = null,

    @Column(name = "created_at", nullable = false)
    var createdAt: Long = 0,
)

/** 找回密码 token：一次性、15 分钟有效，库里只存 SHA-256。 */
@Entity
@Table(name = "password_reset_tokens")
class PasswordResetTokenEntity(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,

    @Column(name = "user_id", nullable = false)
    var userId: Long = 0,

    @Column(name = "token_hash", nullable = false, length = 64, unique = true)
    var tokenHash: String = "",

    @Column(name = "expires_at", nullable = false)
    var expiresAt: Long = 0,

    @Column(name = "used_at")
    var usedAt: Long? = null,

    @Column(name = "created_at", nullable = false)
    var createdAt: Long = 0,
)

/** 口令历史：只存散列，用于阻止重用最近 N 次口令。 */
@Entity
@Table(name = "user_password_history")
class UserPasswordHistoryEntity(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,

    @Column(name = "user_id", nullable = false)
    var userId: Long = 0,

    @Column(name = "password_hash", nullable = false, length = 256)
    var passwordHash: String = "",

    @Column(name = "changed_at", nullable = false)
    var changedAt: Long = 0,
)

/** 设备内账号升级后保留的 PBKDF2 参数：服务端口令校验失败的兜底路径，不迁明文。 */
@Entity
@Table(name = "local_credentials")
class LocalCredentialEntity(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,

    @Column(name = "user_id", nullable = false, unique = true)
    var userId: Long = 0,

    @Column(nullable = false, length = 16)
    var algorithm: String = "PBKDF2WithHmacSHA256",

    @Column(nullable = false)
    var iterations: Int = 100_000,

    @Column(nullable = false, length = 128)
    var salt: String = "",

    @Column(name = "password_hash", nullable = false, length = 256)
    var passwordHash: String = "",

    @Column(name = "updated_at", nullable = false)
    var updatedAt: Long = 0,
)

interface LocalCredentialRepository : JpaRepository<LocalCredentialEntity, Long> {
    fun findByUserId(userId: Long): LocalCredentialEntity?
}

interface UserIdentityRepository : JpaRepository<UserIdentityEntity, Long> {
    fun findByKindAndValueHash(kind: String, valueHash: String): UserIdentityEntity?
    fun existsByKindAndValueHash(kind: String, valueHash: String): Boolean
    fun findAllByUserId(userId: Long): List<UserIdentityEntity>
}

interface VerificationCodeRepository : JpaRepository<VerificationCodeEntity, Long> {
    fun findFirstByTargetHashAndPurposeAndConsumedAtIsNullOrderByCreatedAtDesc(
        targetHash: String,
        purpose: String,
    ): VerificationCodeEntity?
}

interface PasswordResetTokenRepository : JpaRepository<PasswordResetTokenEntity, Long> {
    fun findByTokenHash(tokenHash: String): PasswordResetTokenEntity?
}

interface UserPasswordHistoryRepository : JpaRepository<UserPasswordHistoryEntity, Long> {
    fun findTop3ByUserIdOrderByChangedAtDesc(userId: Long): List<UserPasswordHistoryEntity>
}

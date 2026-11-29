package com.shiyin.server.domain

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table
import org.springframework.data.jpa.repository.JpaRepository

@Entity
@Table(name = "users")
class UserEntity(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,

    @Column(nullable = false, unique = true, length = 32)
    var username: String,

    /** 由 `Pbkdf2PasswordEncoder` 生成：盐、迭代次数、散列都在这一列里。 */
    @Column(name = "password_hash", nullable = false, length = 256)
    var passwordHash: String,

    @Column(name = "created_at", nullable = false)
    var createdAt: Long = System.currentTimeMillis() / 1000,
)

@Entity
@Table(name = "tracks")
class TrackEntity(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,

    @Column(name = "user_id", nullable = false)
    var userId: Long,

    @Column(nullable = false, length = 200)
    var title: String,

    /** 落盘文件名（已脱敏 + 加 uuid），不存原始路径。 */
    @Column(name = "file_name", nullable = false, length = 200)
    var fileName: String,

    @Column(name = "size_bytes", nullable = false)
    var sizeBytes: Long,

    @Column(name = "created_at", nullable = false)
    var createdAt: Long = System.currentTimeMillis() / 1000,

    /** 整文件 SHA-256；同一用户重复内容由部分唯一索引做秒传去重。 */
    @Column(name = "content_hash", length = 64)
    var contentHash: String? = null,

    /** 由服务端按文件头识别出的真实 MIME，不取客户端声明。 */
    @Column(name = "mime_type", length = 64)
    var mimeType: String? = null,
)

interface UserRepository : JpaRepository<UserEntity, Long> {
    fun existsByUsername(username: String): Boolean
    fun findByUsername(username: String): UserEntity?
}

interface TrackRepository : JpaRepository<TrackEntity, Long> {
    fun findAllByUserIdOrderByIdDesc(userId: Long): List<TrackEntity>
    fun findByUserIdAndContentHash(userId: Long, contentHash: String): TrackEntity?
}

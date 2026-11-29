package com.shiyin.core.data.auth

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * 口令散列。
 *
 * - PBKDF2WithHmacSHA256（API 26+ 系统自带），10 万次迭代：单次约 50–150ms，
 *   对登录可接受，对离线爆破成本足够高；
 * - 每个账号独立 16 字节随机盐，散列结果不同 → 相同口令无法被批量比对；
 * - 用 `java.util.Base64`（API 26+）而不是 `android.util.Base64`，
 *   这样纯 JVM 单测不需要 Robolectric。
 *
 * 明确边界：这是「设备内多用户」的口令存储，不是服务端认证；
 * 真正的远端认证必须走 TLS + 服务端校验，盐与散列不应下发给客户端。
 */
object PasswordHasher {

    const val SALT_BYTES = 16

    private const val ALGORITHM = "PBKDF2WithHmacSHA256"
    private const val ITERATIONS = 100_000
    private const val KEY_LENGTH_BITS = 256

    fun newSalt(): String {
        val bytes = ByteArray(SALT_BYTES)
        SecureRandom().nextBytes(bytes)
        return Base64.getEncoder().encodeToString(bytes)
    }

    fun hash(password: String, saltBase64: String): String {
        val salt = Base64.getDecoder().decode(saltBase64)
        val spec = PBEKeySpec(password.toCharArray(), salt, ITERATIONS, KEY_LENGTH_BITS)
        val key = SecretKeyFactory.getInstance(ALGORITHM).generateSecret(spec).encoded
        return Base64.getEncoder().encodeToString(key)
    }

    /** 常量时间比较：避免按字节短路带来的时序侧信道。 */
    fun verify(password: String, saltBase64: String, expectedHash: String): Boolean =
        MessageDigest.isEqual(
            hash(password, saltBase64).toByteArray(Charsets.UTF_8),
            expectedHash.toByteArray(Charsets.UTF_8),
        )
}

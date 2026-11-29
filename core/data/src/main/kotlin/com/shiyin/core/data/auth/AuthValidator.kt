package com.shiyin.core.data.auth

/**
 * 注册/登录表单校验。
 *
 * 纯函数、返回给用户看的中文提示：既能被 Compose 直接展示，
 * 也能在 JVM 上把每条规则测一遍，不需要起界面。
 */
object AuthValidator {

    const val MIN_USERNAME = 3
    const val MAX_USERNAME = 20
    const val MIN_PASSWORD = 8
    const val MAX_PASSWORD = 64

    private val usernamePattern = Regex("^[a-zA-Z0-9_\\u4e00-\\u9fa5]+$")

    fun usernameError(raw: String): String? {
        val username = raw.trim()
        return when {
            username.isEmpty() -> "用户名不能为空"
            username.length < MIN_USERNAME -> "用户名至少 $MIN_USERNAME 个字符"
            username.length > MAX_USERNAME -> "用户名最多 $MAX_USERNAME 个字符"
            !usernamePattern.matches(username) -> "用户名只能包含中文、字母、数字和下划线"
            else -> null
        }
    }

    fun passwordError(raw: String): String? = when {
        raw.isEmpty() -> "密码不能为空"
        raw.length < MIN_PASSWORD -> "密码至少 $MIN_PASSWORD 位"
        raw.length > MAX_PASSWORD -> "密码最多 $MAX_PASSWORD 位"
        raw.none { it.isDigit() } -> "密码需要包含数字"
        // 与服务端正则 [A-Za-z] 对齐，避免本地允许中文密码、远端却拒绝。
        raw.none { it in 'a'..'z' || it in 'A'..'Z' } -> "密码需要包含字母"
        else -> null
    }

    fun confirmError(password: String, confirm: String): String? = when {
        confirm.isEmpty() -> "请再次输入密码"
        confirm != password -> "两次输入的密码不一致"
        else -> null
    }

    /** 归一化：去首尾空白并统一小写（中文不受影响，避免 Alice/alice 被当成两个人）。 */
    fun normalizeUsername(raw: String): String = raw.trim().lowercase()
}

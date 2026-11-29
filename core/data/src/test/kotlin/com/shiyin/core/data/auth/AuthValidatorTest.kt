package com.shiyin.core.data.auth

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class AuthValidatorTest {

    // Spec: SPEC-ACCOUNT-01
    @Test
    fun `username accepts chinese letters digits and underscore`() {
        assertThat(AuthValidator.usernameError("张三丰")).isNull()
        assertThat(AuthValidator.usernameError("user_01")).isNull()
        assertThat(AuthValidator.usernameError("  Alice  ")).isNull()
    }

    // Spec: SPEC-ACCOUNT-01
    @Test
    fun `username rejects too short too long and illegal characters`() {
        assertThat(AuthValidator.usernameError("ab")).isNotNull()
        assertThat(AuthValidator.usernameError("a".repeat(21))).isNotNull()
        assertThat(AuthValidator.usernameError("bad name!")).isNotNull()
        assertThat(AuthValidator.usernameError("   ")).isNotNull()
    }

    // Spec: SPEC-ACCOUNT-01
    @Test
    fun `password requires length letters and digits`() {
        assertThat(AuthValidator.passwordError("abcd1234")).isNull()
        assertThat(AuthValidator.passwordError("abcd123")).isNotNull()      // 太短
        assertThat(AuthValidator.passwordError("abcdefgh")).isNotNull()     // 无数字
        assertThat(AuthValidator.passwordError("12345678")).isNotNull()     // 无字母
        assertThat(AuthValidator.passwordError("密码123456")).isNotNull()   // 中文不算字母，与服务端一致
        assertThat(AuthValidator.passwordError("a".repeat(65))).isNotNull() // 超长
    }

    // Spec: SPEC-ACCOUNT-01
    @Test
    fun `confirm must match the password`() {
        assertThat(AuthValidator.confirmError("abcd1234", "abcd1234")).isNull()
        assertThat(AuthValidator.confirmError("abcd1234", "abcd1235")).isNotNull()
        assertThat(AuthValidator.confirmError("abcd1234", "")).isNotNull()
    }

    // Spec: SPEC-ACCOUNT-01
    @Test
    fun `username is normalized to lower case without surrounding spaces`() {
        assertThat(AuthValidator.normalizeUsername("  Alice ")).isEqualTo("alice")
        assertThat(AuthValidator.normalizeUsername("张三")).isEqualTo("张三")
    }
}

package com.shiyin.core.data.auth

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PasswordHasherTest {

    // Spec: SPEC-ACCOUNT-02
    @Test
    fun `same password and salt produce the same hash`() {
        val salt = PasswordHasher.newSalt()

        assertThat(PasswordHasher.hash("abcd1234", salt))
            .isEqualTo(PasswordHasher.hash("abcd1234", salt))
    }

    // Spec: SPEC-ACCOUNT-02
    @Test
    fun `different salts produce different hashes for the same password`() {
        val first = PasswordHasher.newSalt()
        val second = PasswordHasher.newSalt()

        assertThat(first).isNotEqualTo(second)
        assertThat(PasswordHasher.hash("abcd1234", first))
            .isNotEqualTo(PasswordHasher.hash("abcd1234", second))
    }

    // Spec: SPEC-ACCOUNT-02
    @Test
    fun `verify accepts the right password and rejects the wrong one`() {
        val salt = PasswordHasher.newSalt()
        val hash = PasswordHasher.hash("abcd1234", salt)

        assertThat(PasswordHasher.verify("abcd1234", salt, hash)).isTrue()
        assertThat(PasswordHasher.verify("abcd12345", salt, hash)).isFalse()
        assertThat(PasswordHasher.verify("", salt, hash)).isFalse()
    }

    // Spec: SPEC-ACCOUNT-02
    @Test
    fun `salt is base64 encoded sixteen bytes`() {
        val decoded = java.util.Base64.getDecoder().decode(PasswordHasher.newSalt())

        assertThat(decoded.size).isEqualTo(PasswordHasher.SALT_BYTES)
    }

    // Spec: SPEC-ACCOUNT-02
    @Test
    fun `hash is not the plain password`() {
        val salt = PasswordHasher.newSalt()

        assertThat(PasswordHasher.hash("abcd1234", salt)).doesNotContain("abcd1234")
    }
}

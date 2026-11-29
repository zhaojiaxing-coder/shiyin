package com.shiyin.server.web

import com.shiyin.server.config.JwtService
import com.shiyin.server.config.ShiyinProperties
import com.shiyin.server.domain.UserEntity
import com.shiyin.server.domain.UserRepository
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.any
import org.mockito.Mockito.`when`
import org.mockito.Mockito.mock
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.http.HttpStatus
import org.springframework.security.crypto.password.PasswordEncoder

/** 并发注册无法在集成测试里稳定复现，这里直接模拟「快路径通过、写库撞唯一约束」的竞态结果。 */
class AuthControllerTest {

    private val users = mock(UserRepository::class.java)
    private val encoder = mock(PasswordEncoder::class.java)
    private val jwt = JwtService(
        ShiyinProperties(ShiyinProperties.Jwt(secret = "test-secret-test-secret-test-secret-32")),
    )
    private val controller = AuthController(users, encoder, jwt)

    // Spec: SPEC-SERVER-02
    @Test
    fun `unique constraint violation is mapped to 409 username_taken`() {
        `when`(users.existsByUsername("race")).thenReturn(false)
        `when`(encoder.encode("abcd1234")).thenReturn("stored-hash")
        `when`(users.save(any(UserEntity::class.java))).thenThrow(DataIntegrityViolationException("duplicate"))

        assertThatThrownBy { controller.register(RegisterRequest("race", "abcd1234")) }
            .isInstanceOf(ApiException::class.java)
            .satisfies { thrown ->
                val error = thrown as ApiException
                assertThat(error.status).isEqualTo(HttpStatus.CONFLICT)
                assertThat(error.code).isEqualTo("username_taken")
            }
    }
}

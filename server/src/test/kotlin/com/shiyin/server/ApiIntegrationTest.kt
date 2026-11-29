package com.shiyin.server

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.client.TestRestTemplate
import org.springframework.core.io.ByteArrayResource
import org.springframework.http.HttpEntity
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpMethod
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.test.context.TestPropertySource
import org.springframework.util.LinkedMultiValueMap

/**
 * 接口级集成测试：真实启动 Web 容器 + Spring Security 过滤链 + JPA（H2 内存）。
 * 覆盖注册、重复注册、登录失败、鉴权拦截与上传类型校验。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestPropertySource(
    properties = [
        "spring.datasource.url=jdbc:h2:mem:shiyin-test;DB_CLOSE_DELAY=-1",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "shiyin.jwt.secret=test-secret-test-secret-test-secret-32",
        "shiyin.upload-dir=build/test-uploads",
    ],
)
class ApiIntegrationTest @Autowired constructor(
    private val rest: TestRestTemplate,
) {

    private fun register(username: String, password: String): Pair<HttpStatus, String?> {
        val headers = HttpHeaders().apply { contentType = MediaType.APPLICATION_JSON }
        val body = mapOf("username" to username, "password" to password)
        val response = rest.exchange(
            "/api/auth/register",
            HttpMethod.POST,
            HttpEntity(body, headers),
            Map::class.java,
        )
        val token = (response.body?.get("token") as? String)
        return response.statusCode to token
    }

    // Spec: SPEC-SERVER-01
    @Test
    fun `register returns a token and me returns the same user`() {
        val (status, token) = register("alice", "abcd1234")

        assertThat(status).isEqualTo(HttpStatus.CREATED)
        assertThat(token).isNotBlank()

        val headers = HttpHeaders().apply { setBearerAuth(token) }
        val me = rest.exchange("/api/auth/me", HttpMethod.GET, HttpEntity<Void>(headers), Map::class.java)

        assertThat(me.statusCode).isEqualTo(HttpStatus.OK)
        assertThat(me.body?.get("username")).isEqualTo("alice")
    }

    // Spec: SPEC-SERVER-02
    @Test
    fun `duplicate username is rejected with 409`() {
        register("bob", "abcd1234")
        val (status, _) = register("bob", "abcd1234")

        assertThat(status).isEqualTo(HttpStatus.CONFLICT)
    }

    // Spec: SPEC-SERVER-02
    @Test
    fun `weak password is rejected with 400`() {
        val (status, _) = register("carol", "abcdefgh")

        assertThat(status).isEqualTo(HttpStatus.BAD_REQUEST)
    }

    // Spec: SPEC-SERVER-02
    @Test
    fun `login with wrong password returns 401 and does not reveal the reason`() {
        register("dave", "abcd1234")
        val headers = HttpHeaders().apply { contentType = MediaType.APPLICATION_JSON }
        val response = rest.exchange(
            "/api/auth/login",
            HttpMethod.POST,
            HttpEntity(mapOf("username" to "dave", "password" to "wrong1234"), headers),
            Map::class.java,
        )

        assertThat(response.statusCode).isEqualTo(HttpStatus.UNAUTHORIZED)
        assertThat(response.body?.get("code")).isEqualTo("credentials_invalid")
    }

    // Spec: SPEC-SERVER-03
    @Test
    fun `protected endpoint without token returns 401`() {
        val response = rest.getForEntity("/api/tracks", Map::class.java)

        assertThat(response.statusCode).isEqualTo(HttpStatus.UNAUTHORIZED)
    }

    // Spec: SPEC-SERVER-03
    @Test
    fun `uploading a non audio file is rejected with 415`() {
        val (_, token) = register("erin", "abcd1234")

        val body = LinkedMultiValueMap<String, Any>().apply {
            add(
                "file",
                object : ByteArrayResource("not audio".toByteArray()) {
                    override fun getFilename(): String = "note.txt"
                },
            )
        }
        val headers = HttpHeaders().apply {
            contentType = MediaType.MULTIPART_FORM_DATA
            setBearerAuth(token)
        }
        val response = rest.exchange("/api/tracks", HttpMethod.POST, HttpEntity(body, headers), Map::class.java)

        assertThat(response.statusCode).isEqualTo(HttpStatus.UNSUPPORTED_MEDIA_TYPE)
    }

    // Spec: SPEC-SERVER-05
    @Test
    fun `uploading audio stores the file and the owner can download it`() {
        val (_, token) = register("frank", "abcd1234")
        val bytes = "ID3-fake-audio-content".toByteArray()

        val resource = object : ByteArrayResource(bytes) {
            override fun getFilename(): String = "song.mp3"
        }
        val partHeaders = HttpHeaders().apply { contentType = MediaType.parseMediaType("audio/mpeg") }
        val body = LinkedMultiValueMap<String, Any>().apply { add("file", HttpEntity(resource, partHeaders)) }
        val headers = HttpHeaders().apply {
            contentType = MediaType.MULTIPART_FORM_DATA
            setBearerAuth(token)
        }

        val upload = rest.exchange("/api/tracks", HttpMethod.POST, HttpEntity(body, headers), Map::class.java)
        assertThat(upload.statusCode).isEqualTo(HttpStatus.CREATED)
        val trackId = (upload.body?.get("id") as Number).toLong()

        val downloadHeaders = HttpHeaders().apply { setBearerAuth(token) }
        val download = rest.exchange(
            "/api/tracks/$trackId/file",
            HttpMethod.GET,
            HttpEntity<Void>(downloadHeaders),
            ByteArray::class.java,
        )

        assertThat(download.statusCode).isEqualTo(HttpStatus.OK)
        assertThat(download.body).isEqualTo(bytes)
    }
}

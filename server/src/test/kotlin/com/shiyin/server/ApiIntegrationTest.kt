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
import org.springframework.http.ResponseEntity
import org.springframework.test.context.TestPropertySource
import org.springframework.util.LinkedMultiValueMap

/**
 * 接口级集成测试：真实启动 Web 容器 + Spring Security 过滤链 + JPA（H2 内存）。
 * 覆盖注册、登录、鉴权拦截、上传类型/大小/标题校验与本人下载。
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

    private fun register(username: String, password: String): Pair<HttpStatus, String> {
        val headers = HttpHeaders().apply { contentType = MediaType.APPLICATION_JSON }
        val body = mapOf("username" to username, "password" to password)
        val response = rest.exchange(
            "/api/auth/register",
            HttpMethod.POST,
            HttpEntity(body, headers),
            Map::class.java,
        )
        val token = response.body?.get("token") as? String
            ?: error("register 未返回 token：${response.statusCode}")
        return HttpStatus.valueOf(response.statusCode.value()) to token
    }

    private fun multipartHeaders(token: String) = HttpHeaders().apply {
        contentType = MediaType.MULTIPART_FORM_DATA
        setBearerAuth(token)
    }

    private fun uploadAudio(
        token: String,
        bytes: ByteArray,
        filename: String = "song.mp3",
        title: String? = null,
        contentType: String = "audio/mpeg",
    ): ResponseEntity<Map<*, *>> {
        val resource = object : ByteArrayResource(bytes) {
            override fun getFilename(): String = filename
        }
        val mediaType = MediaType.parseMediaType(contentType)
        val partHeaders = HttpHeaders().apply { this.contentType = mediaType }
        val body = LinkedMultiValueMap<String, Any>().apply {
            add("file", HttpEntity(resource, partHeaders))
            title?.let { add("title", it) }
        }
        return rest.exchange("/api/tracks", HttpMethod.POST, HttpEntity(body, multipartHeaders(token)), Map::class.java)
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
        val headers = HttpHeaders().apply { contentType = MediaType.APPLICATION_JSON }
        val body = mapOf("username" to "bob", "password" to "abcd1234")
        rest.exchange("/api/auth/register", HttpMethod.POST, HttpEntity(body, headers), Map::class.java)
        val second = rest.exchange(
            "/api/auth/register", HttpMethod.POST, HttpEntity(body, headers), Map::class.java,
        )

        assertThat(second.statusCode).isEqualTo(HttpStatus.CONFLICT)
    }

    // Spec: SPEC-SERVER-02
    @Test
    fun `weak password is rejected with 400`() {
        val headers = HttpHeaders().apply { contentType = MediaType.APPLICATION_JSON }
        val body = mapOf("username" to "carol", "password" to "abcdefgh")
        val response = rest.exchange(
            "/api/auth/register", HttpMethod.POST, HttpEntity(body, headers), Map::class.java,
        )

        assertThat(response.statusCode).isEqualTo(HttpStatus.BAD_REQUEST)
    }

    // Spec: SPEC-SERVER-02
    @Test
    fun `weak password error code is invalid_password`() {
        val response = rest.exchange(
            "/api/auth/register",
            HttpMethod.POST,
            HttpEntity(
                mapOf("username" to "carol2", "password" to "abcdefgh"),
                HttpHeaders().apply { contentType = MediaType.APPLICATION_JSON },
            ),
            Map::class.java,
        )

        assertThat(response.statusCode).isEqualTo(HttpStatus.BAD_REQUEST)
        assertThat(response.body?.get("code")).isEqualTo("invalid_password")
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
        val response = uploadAudio(token, "not audio".toByteArray(), filename = "note.txt", contentType = "text/plain")

        assertThat(response.statusCode).isEqualTo(HttpStatus.UNSUPPORTED_MEDIA_TYPE)
    }

    // Spec: SPEC-SERVER-03
    @Test
    fun `declaring audio content type does not bypass content sniffing`() {
        val (_, token) = register("erin2", "abcd1234")
        val response = uploadAudio(token, "MZfake-executable".toByteArray(), filename = "payload.exe")

        assertThat(response.statusCode).isEqualTo(HttpStatus.UNSUPPORTED_MEDIA_TYPE)
    }

    // Spec: SPEC-SERVER-03
    @Test
    fun `title longer than the database column returns 400 before writing a file`() {
        val (_, token) = register("erin3", "abcd1234")
        val response = uploadAudio(token, "ID3-fake-audio-content".toByteArray(), title = "a".repeat(201))

        assertThat(response.statusCode).isEqualTo(HttpStatus.BAD_REQUEST)
        assertThat(response.body?.get("code")).isEqualTo("invalid_request")

        val headers = HttpHeaders().apply { setBearerAuth(token) }
        val tracks = rest.exchange("/api/tracks", HttpMethod.GET, HttpEntity<Void>(headers), List::class.java)
        assertThat(tracks.body).isEmpty()
    }

    // Spec: SPEC-SERVER-02
    @Test
    fun `malformed json and missing multipart part return 400 not 500`() {
        val malformed = rest.exchange(
            "/api/auth/login",
            HttpMethod.POST,
            HttpEntity("{bad", HttpHeaders().apply { contentType = MediaType.APPLICATION_JSON }),
            Map::class.java,
        )
        assertThat(malformed.statusCode).isEqualTo(HttpStatus.BAD_REQUEST)
        assertThat(malformed.body?.get("code")).isEqualTo("invalid_request")

        val (_, token) = register("erin4", "abcd1234")
        val missingPart = rest.exchange(
            "/api/tracks",
            HttpMethod.POST,
            HttpEntity(LinkedMultiValueMap<String, Any>(), multipartHeaders(token)),
            Map::class.java,
        )
        assertThat(missingPart.statusCode).isEqualTo(HttpStatus.BAD_REQUEST)
        assertThat(missingPart.body?.get("code")).isEqualTo("invalid_request")
    }

    // Spec: SPEC-SERVER-05
    @Test
    fun `uploading audio stores the file and the owner can download it`() {
        val (_, token) = register("frank", "abcd1234")
        val bytes = "ID3-fake-audio-content".toByteArray()

        val upload = uploadAudio(token, bytes)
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

    // Spec: SPEC-SERVER-05
    @Test
    fun `another user cannot download the file`() {
        val (_, ownerToken) = register("grace", "abcd1234")
        val (_, otherToken) = register("heidi", "abcd1234")
        val upload = uploadAudio(ownerToken, "ID3-private-audio".toByteArray())
        val trackId = (upload.body?.get("id") as Number).toLong()

        val response = rest.exchange(
            "/api/tracks/$trackId/file",
            HttpMethod.GET,
            HttpEntity<Void>(HttpHeaders().apply { setBearerAuth(otherToken) }),
            Map::class.java,
        )

        assertThat(response.statusCode).isEqualTo(HttpStatus.FORBIDDEN)
        assertThat(response.body?.get("code")).isEqualTo("forbidden")
    }
}

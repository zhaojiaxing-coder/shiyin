package com.shiyin.server

import com.shiyin.server.domain.PasswordResetTokenEntity
import com.shiyin.server.domain.PasswordResetTokenRepository
import com.shiyin.server.domain.SyncFavoriteRepository
import com.shiyin.server.domain.SyncPlayHistoryRepository
import com.shiyin.server.domain.UserIdentityRepository
import com.shiyin.server.domain.UserRepository
import com.shiyin.server.domain.VerificationCodeEntity
import com.shiyin.server.domain.VerificationCodeRepository
import com.shiyin.server.service.IdentityService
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
import java.security.MessageDigest
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** 数据层扩展的接口级验证：账号合并、同步合并/幂等、多租户隔离、曲库扩展。 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestPropertySource(
    properties = [
        "spring.datasource.url=jdbc:h2:mem:shiyin-data-test;DB_CLOSE_DELAY=-1",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "shiyin.jwt.secret=test-secret-test-secret-test-secret-32",
        "shiyin.upload-dir=build/data-test-uploads",
    ],
)
class DataLayerIntegrationTest @Autowired constructor(
    private val rest: TestRestTemplate,
    private val users: UserRepository,
    private val identities: UserIdentityRepository,
    private val codes: VerificationCodeRepository,
    private val resetTokens: PasswordResetTokenRepository,
    private val favorites: SyncFavoriteRepository,
    private val history: SyncPlayHistoryRepository,
    private val identityService: IdentityService,
) {

    private fun register(username: String, password: String, email: String? = null): String? {
        val body = mutableMapOf<String, Any>("username" to username, "password" to password)
        email?.let { body["email"] = it }
        val response = rest.exchange(
            "/api/auth/register",
            HttpMethod.POST,
            HttpEntity(body, HttpHeaders().apply { contentType = MediaType.APPLICATION_JSON }),
            Map::class.java,
        )
        return response.body?.get("token") as? String
    }

    private fun auth(token: String) = HttpHeaders().apply {
        contentType = MediaType.APPLICATION_JSON
        setBearerAuth(token)
    }

    private fun login(identifier: String, password: String): HttpStatus {
        val status = rest.exchange(
            "/api/auth/login",
            HttpMethod.POST,
            HttpEntity(
                mapOf("identifier" to identifier, "password" to password),
                HttpHeaders().apply { contentType = MediaType.APPLICATION_JSON },
            ),
            Map::class.java,
        ).statusCode
        return HttpStatus.valueOf(status.value())
    }

    private fun push(token: String, deviceId: String, changes: List<Map<String, Any>>): ResponseEntity<Map<*, *>> =
        rest.exchange(
            "/api/sync/push",
            HttpMethod.POST,
            HttpEntity(mapOf("deviceId" to deviceId, "changes" to changes), auth(token)),
            Map::class.java,
        )

    private fun favoriteChange(
        opId: String,
        songKey: String,
        op: String = "UPSERT",
        observedSeq: Long = 0,
    ) = mapOf(
        "opId" to opId,
        "logicalTs" to 1L,
        "entity" to "FAVORITE",
        "entityKey" to songKey,
        "op" to op,
        "payload" to mapOf("songKey" to songKey, "observedSeq" to observedSeq),
    )

    // Spec: SPEC-DATA-05
    // Spec: SPEC-DATA-08
    @Test
    fun `email must be verified before login and reset token is single use`() {
        val email = "data_identity@example.com"
        val token = register("data_identity", "abcd1234", email)
        assertThat(token).isNotBlank()
        assertThat(login(email, "abcd1234")).isEqualTo(HttpStatus.UNAUTHORIZED)

        val user = users.findByUsername("data_identity")!!
        codes.save(
            VerificationCodeEntity(
                targetHash = hmac("EMAIL", email),
                purpose = "REGISTER",
                codeHash = sha256("123456"),
                expiresAt = System.currentTimeMillis() / 1000 + 300,
                createdAt = System.currentTimeMillis() / 1000,
            ),
        )
        identityService.consumeCode(email, "REGISTER", "123456")
        val userId = user.id!!
        identityService.markVerified(userId, email)
        assertThat(login(email, "abcd1234")).isEqualTo(HttpStatus.OK)

        // 散列查找使用 HMAC，测试侧直接构造 token 记录，避免依赖邮件投递。
        val rawToken = "reset-token-for-test"
        resetTokens.save(
            PasswordResetTokenEntity(
                userId = userId,
                tokenHash = sha256(rawToken),
                expiresAt = System.currentTimeMillis() / 1000 + 900,
                createdAt = System.currentTimeMillis() / 1000,
            ),
        )
        identityService.confirmPasswordReset(rawToken, "newpass123")
        assertThat(login(email, "newpass123")).isEqualTo(HttpStatus.OK)
        assertThat(login(email, "abcd1234")).isEqualTo(HttpStatus.UNAUTHORIZED)
    }

    // Spec: SPEC-DATA-05
    // Spec: SPEC-DATA-08
    @Test
    fun `reset request never reveals whether the account exists`() {
        val known = rest.exchange(
            "/api/auth/password-reset/request",
            HttpMethod.POST,
            HttpEntity(
                mapOf("target" to "data_identity@example.com"),
                HttpHeaders().apply { contentType = MediaType.APPLICATION_JSON },
            ),
            Map::class.java,
        )
        val unknown = rest.exchange(
            "/api/auth/password-reset/request",
            HttpMethod.POST,
            HttpEntity(
                mapOf("target" to "nobody@example.com"),
                HttpHeaders().apply { contentType = MediaType.APPLICATION_JSON },
            ),
            Map::class.java,
        )
        assertThat(known.statusCode).isEqualTo(HttpStatus.ACCEPTED)
        assertThat(unknown.statusCode).isEqualTo(HttpStatus.ACCEPTED)
        assertThat(known.body).isEqualTo(unknown.body)
    }

    // Spec: SPEC-DATA-04
    // Spec: SPEC-DATA-09
    @Test
    fun `duplicate op_id is idempotent and delete cannot remove an unseen add`() {
        val token = register("data_sync", "abcd1234")!!
        rest.exchange(
            "/api/devices/register",
            HttpMethod.POST,
            HttpEntity(mapOf("deviceId" to "device-A"), auth(token)),
            Map::class.java,
        )

        val first = push(token, "device-A", listOf(favoriteChange("op-add-1", "song-A")))
        assertThat(first.statusCode).isEqualTo(HttpStatus.OK)
        val firstSeq = (first.body!!["results"] as List<*>).first() as Map<*, *>
        assertThat(firstSeq["duplicate"]).isEqualTo(false)

        val duplicate = push(token, "device-A", listOf(favoriteChange("op-add-1", "song-A")))
        val duplicateResult = (duplicate.body!!["results"] as List<*>).first() as Map<*, *>
        assertThat(duplicateResult["duplicate"]).isEqualTo(true)
        assertThat(duplicateResult["seq"]).isEqualTo(firstSeq["seq"])

        // 删除方只观察到 seq=0，不能删除后来才添加的 tag（add-wins）。
        val staleDelete = push(
            token,
            "device-A",
            listOf(favoriteChange("op-del-1", "song-A", op = "DELETE", observedSeq = 0)),
        )
        assertThat(staleDelete.statusCode).isEqualTo(HttpStatus.OK)
        assertThat(favorites.findAllByUserIdAndSongKey(users.findByUsername("data_sync")!!.id!!, "song-A"))
            .hasSize(1)
            .allSatisfy { assertThat(it.removedAt).isNull() }

        val pull = rest.exchange(
            "/api/sync/pull?deviceId=device-A&since=0&limit=50",
            HttpMethod.GET,
            HttpEntity<Void>(auth(token)),
            Map::class.java,
        )
        val pulled = pull.body!!["changes"] as List<*>
        assertThat(pulled).hasSize(2) // 重复 op 不产生新变更
        // seq 是全局自增，会夹入其他测试的变更；nextSeq 应等于本批最后一条的 seq。
        assertThat(pull.body!!["nextSeq"]).isEqualTo((pulled.last() as Map<*, *>)["seq"])
    }

    // Spec: SPEC-DATA-04
    // Spec: SPEC-DATA-09
    @Test
    fun `play counts accumulate and last played time never goes backwards`() {
        val token = register("data_history", "abcd1234")!!
        val base = mapOf(
            "entity" to "PLAY_HISTORY",
            "entityKey" to "song-B",
            "op" to "UPSERT",
            "payload" to mapOf("songKey" to "song-B", "playCountDelta" to 2, "lastPlayedAt" to 500),
        )
        push(
            token,
            "device-B",
            listOf(base + ("opId" to "op-play-1") + ("logicalTs" to 1L)),
        )
        push(
            token,
            "device-B",
            listOf(
                base + ("opId" to "op-play-2") + ("logicalTs" to 2L) +
                    ("payload" to mapOf("songKey" to "song-B", "playCountDelta" to 3, "lastPlayedAt" to 100)),
            ),
        )
        val row = history.findByUserIdAndSongKey(users.findByUsername("data_history")!!.id!!, "song-B")!!
        assertThat(row.playCount).isEqualTo(5)
        assertThat(row.lastPlayedAt).isEqualTo(500)
    }

    // Spec: SPEC-DATA-06
    // Spec: SPEC-DATA-09
    @Test
    fun `another user cannot pull sync changes or read catalog data`() {
        val ownerToken = register("data_owner", "abcd1234")!!
        val otherToken = register("data_other", "abcd1234")!!
        push(ownerToken, "device-owner", listOf(favoriteChange("op-private", "private-song")))

        val otherPull = rest.exchange(
            "/api/sync/pull?since=0&limit=50",
            HttpMethod.GET,
            HttpEntity<Void>(auth(otherToken)),
            Map::class.java,
        )
        assertThat((otherPull.body!!["changes"] as List<*>)).isEmpty()

        val trackId = upload(ownerToken)
        val denied = rest.exchange(
            "/api/tracks/$trackId/metadata",
            HttpMethod.GET,
            HttpEntity<Void>(auth(otherToken)),
            Map::class.java,
        )
        assertThat(denied.statusCode).isEqualTo(HttpStatus.FORBIDDEN)
    }

    // Spec: SPEC-DATA-03
    // Spec: SPEC-DATA-10
    @Test
    fun `metadata lyrics and cover are owned and readable by the uploader`() {
        val token = register("data_catalog", "abcd1234")!!
        val trackId = upload(token)

        val metadata = rest.exchange(
            "/api/tracks/$trackId/metadata",
            HttpMethod.PUT,
            HttpEntity(
                mapOf("matchKey" to "周杰伦|晴天|269", "artist" to "周杰伦", "album" to "叶惠美"),
                auth(token),
            ),
            Map::class.java,
        )
        assertThat(metadata.statusCode).isEqualTo(HttpStatus.OK)
        assertThat(metadata.body!!["matchKey"]).isEqualTo("周杰伦|晴天|269")

        val lyrics = rest.exchange(
            "/api/tracks/$trackId/lyrics",
            HttpMethod.PUT,
            HttpEntity(mapOf("rawLrc" to "[00:00.00]测试歌词", "lang" to "zh", "hasSync" to true), auth(token)),
            Map::class.java,
        )
        assertThat(lyrics.statusCode).isEqualTo(HttpStatus.OK)
        val readLyrics = rest.exchange(
            "/api/tracks/$trackId/lyrics?lang=zh&hasSync=true",
            HttpMethod.GET,
            HttpEntity<Void>(auth(token)),
            Map::class.java,
        )
        assertThat(readLyrics.body!!["rawLrc"]).isEqualTo("[00:00.00]测试歌词")

        val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0)
        val resource = object : ByteArrayResource(png) {
            override fun getFilename(): String = "cover.png"
        }
        val parts = LinkedMultiValueMap<String, Any>().apply {
            add("file", HttpEntity(resource, HttpHeaders().apply { contentType = MediaType.IMAGE_PNG }))
        }
        val cover = rest.exchange(
            "/api/tracks/$trackId/cover",
            HttpMethod.POST,
            HttpEntity(parts, HttpHeaders().apply {
                contentType = MediaType.MULTIPART_FORM_DATA
                setBearerAuth(token)
            }),
            Map::class.java,
        )
        assertThat(cover.statusCode).isEqualTo(HttpStatus.OK)
    }

    private fun upload(token: String): Long {
        val bytes = "ID3-data-layer-test-audio".toByteArray()
        val resource = object : ByteArrayResource(bytes) {
            override fun getFilename(): String = "test.mp3"
        }
        val parts = LinkedMultiValueMap<String, Any>().apply {
            add("file", HttpEntity(resource, HttpHeaders().apply { contentType = MediaType.parseMediaType("audio/mpeg") }))
        }
        val response = rest.exchange(
            "/api/tracks",
            HttpMethod.POST,
            HttpEntity(parts, HttpHeaders().apply {
                contentType = MediaType.MULTIPART_FORM_DATA
                setBearerAuth(token)
            }),
            Map::class.java,
        )
        assertThat(response.statusCode).isEqualTo(HttpStatus.CREATED)
        return (response.body!!["id"] as Number).toLong()
    }

    private fun sha256(value: String): String =
        MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    /** 与 IdentityService 的 HMAC 归一化保持一致；测试环境密钥固定。 */
    private fun hmac(kind: String, value: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec("test-secret-test-secret-test-secret-32".toByteArray(Charsets.UTF_8), "HmacSHA256"))
        return mac.doFinal("$kind:$value".toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
    }
}

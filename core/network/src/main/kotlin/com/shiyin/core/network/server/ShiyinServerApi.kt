package com.shiyin.core.network.server

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.RequestBody
import okhttp3.ResponseBody
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.Part
import retrofit2.http.PUT
import retrofit2.http.Query
import retrofit2.http.Path
import retrofit2.http.Streaming
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class ServerRegisterRequest(
    val username: String,
    val password: String,
    val email: String? = null,
    val phone: String? = null,
)

/** 同时填 username 与 identifier，兼容新旧服务端；旧端忽略多余字段。 */
@Serializable
data class ServerLoginRequest(
    val username: String,
    val password: String,
    val identifier: String? = null,
)

@Serializable
data class ServerUserDto(val id: Long, val username: String)

@Serializable
data class ServerAuthResponse(val token: String, val user: ServerUserDto)

@Serializable
data class ServerTrackDto(
    val id: Long,
    val title: String,
    val sizeBytes: Long,
    val createdAt: Long,
)

@Serializable
data class ServerErrorDto(val code: String = "", val message: String = "")

@Serializable
data class ServerAcceptedDto(val message: String = "")

@Serializable
data class ServerVerifyCodeRequest(val target: String, val purpose: String)

@Serializable
data class ServerVerifyCodeConfirmRequest(val target: String, val purpose: String, val code: String)

@Serializable
data class ServerPasswordResetRequest(val target: String)

@Serializable
data class ServerPasswordResetConfirmRequest(val token: String, val newPassword: String)

@Serializable
data class ServerLocalImportRequest(
    val password: String,
    val salt: String,
    val passwordHash: String,
    val iterations: Int,
    val algorithm: String,
)

@Serializable
data class ServerDeviceRequest(val deviceId: String, val platform: String? = null)

@Serializable
data class ServerSyncChangeRequest(
    val opId: String,
    val logicalTs: Long,
    val entity: String,
    val entityKey: String,
    val op: String,
    val payload: JsonObject,
)

@Serializable
data class ServerSyncPushRequest(val deviceId: String, val changes: List<ServerSyncChangeRequest>)

@Serializable
data class ServerSyncPushResult(val opId: String, val seq: Long, val duplicate: Boolean)

@Serializable
data class ServerSyncPushResponse(val results: List<ServerSyncPushResult>, val serverSeq: Long)

@Serializable
data class ServerSyncChangeDto(
    val seq: Long,
    val opId: String,
    val deviceId: String,
    val entity: String,
    val entityKey: String,
    val op: String,
    val payload: JsonObject,
    val updatedAt: Long,
)

@Serializable
data class ServerSyncPullResponse(
    val changes: List<ServerSyncChangeDto>,
    val nextSeq: Long,
    val hasMore: Boolean,
)

@Serializable
data class ServerCursorDto(val deviceId: String, val lastSeq: Long)

@Serializable
data class ServerSyncStatusResponse(val serverSeq: Long, val cursors: List<ServerCursorDto>)

@Serializable
data class ServerTrackMetadataDto(
    val matchKey: String,
    val artist: String,
    val album: String? = null,
    val durationMs: Int? = null,
    val releaseDate: String? = null,
    val mbid: String? = null,
    val source: String = "UPLOAD",
    val updatedAt: Long = 0,
)

@Serializable
data class ServerTrackMetadataWriteRequest(
    val matchKey: String,
    val artist: String,
    val album: String? = null,
    val durationMs: Int? = null,
    val releaseDate: String? = null,
    val mbid: String? = null,
    val source: String = "UPLOAD",
)

@Serializable
data class ServerTrackLyricsDto(
    val lang: String,
    val rawLrc: String,
    val hasSync: Boolean,
    val sourceUrl: String? = null,
    val fetchedAt: Long = 0,
)

@Serializable
data class ServerTrackLyricsWriteRequest(
    val rawLrc: String,
    val lang: String = "zh",
    val hasSync: Boolean = false,
    val sourceUrl: String? = null,
)

@Serializable
data class ServerTrackCoverDto(
    val mimeType: String,
    val width: Int? = null,
    val height: Int? = null,
    val sha256: String,
    val fetchedAt: Long = 0,
)

/**
 * 拾音服务端接口（`server/` 模块，Spring Boot）。
 * 认证用 Bearer token；上传走 multipart，字段名必须与服务端 `@RequestParam("file")` 对齐。
 */
interface ShiyinServerApi {

    @POST("api/auth/register")
    suspend fun register(@Body body: ServerRegisterRequest): ServerAuthResponse

    @POST("api/auth/login")
    suspend fun login(@Body body: ServerLoginRequest): ServerAuthResponse

    @GET("api/auth/me")
    suspend fun me(@Header("Authorization") authorization: String): ServerUserDto

    @Multipart
    @POST("api/tracks")
    suspend fun upload(
        @Header("Authorization") authorization: String,
        @Part file: MultipartBody.Part,
        @Part("title") title: RequestBody,
    ): ServerTrackDto

    @GET("api/tracks")
    suspend fun tracks(@Header("Authorization") authorization: String): List<ServerTrackDto>

    /** 按 id 下载自己的上传；服务端已做 userId 隔离，越权返回 403。 */
    @Streaming
    @GET("api/tracks/{id}/file")
    suspend fun download(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long,
    ): ResponseBody

    // ---------- 账号合并与找回密码 ----------

    @POST("api/auth/verify-code/send")
    suspend fun sendVerifyCode(@Body body: ServerVerifyCodeRequest): ServerAcceptedDto

    @POST("api/auth/verify-code/confirm")
    suspend fun confirmVerifyCode(
        @Header("Authorization") authorization: String,
        @Body body: ServerVerifyCodeConfirmRequest,
    ): ServerAcceptedDto

    @POST("api/auth/password-reset/request")
    suspend fun requestPasswordReset(@Body body: ServerPasswordResetRequest): ServerAcceptedDto

    @POST("api/auth/password-reset/confirm")
    suspend fun confirmPasswordReset(@Body body: ServerPasswordResetConfirmRequest): ServerAcceptedDto

    @POST("api/auth/local-import")
    suspend fun importLocalCredentials(
        @Header("Authorization") authorization: String,
        @Body body: ServerLocalImportRequest,
    ): ServerAcceptedDto

    // ---------- 跨设备同步 ----------

    @POST("api/devices/register")
    suspend fun registerDevice(
        @Header("Authorization") authorization: String,
        @Body body: ServerDeviceRequest,
    ): ServerAcceptedDto

    @POST("api/sync/push")
    suspend fun pushSync(
        @Header("Authorization") authorization: String,
        @Body body: ServerSyncPushRequest,
    ): ServerSyncPushResponse

    @GET("api/sync/pull")
    suspend fun pullSync(
        @Header("Authorization") authorization: String,
        @Query("deviceId") deviceId: String,
        @Query("since") since: Long,
        @Query("limit") limit: Int,
    ): ServerSyncPullResponse

    @GET("api/sync/status")
    suspend fun syncStatus(@Header("Authorization") authorization: String): ServerSyncStatusResponse

    // ---------- 曲库元数据 / 歌词 / 封面 ----------

    @GET("api/tracks/{id}/metadata")
    suspend fun metadata(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long,
    ): ServerTrackMetadataDto

    @PUT("api/tracks/{id}/metadata")
    suspend fun putMetadata(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long,
        @Body body: ServerTrackMetadataWriteRequest,
    ): ServerTrackMetadataDto

    @GET("api/tracks/{id}/lyrics")
    suspend fun lyrics(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long,
        @Query("lang") lang: String,
        @Query("hasSync") hasSync: Boolean,
    ): ServerTrackLyricsDto

    @PUT("api/tracks/{id}/lyrics")
    suspend fun putLyrics(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long,
        @Body body: ServerTrackLyricsWriteRequest,
    ): ServerTrackLyricsDto

    @Multipart
    @POST("api/tracks/{id}/cover")
    suspend fun putCover(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long,
        @Part file: MultipartBody.Part,
    ): ServerTrackCoverDto

    @Streaming
    @GET("api/tracks/{id}/cover")
    suspend fun cover(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long,
    ): ResponseBody
}

/**
 * 服务端地址是可配置的（模拟器访问宿主机用 10.0.2.2；真机改成局域网 IP）。
 * 这里按 baseUrl 缓存 Retrofit 实例，避免每次请求重建。
 */
@Singleton
class ServerApiProvider @Inject constructor() {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    @Volatile
    private var cached: Pair<String, ShiyinServerApi>? = null

    fun api(baseUrl: String): ShiyinServerApi {
        val normalized = if (baseUrl.endsWith("/")) baseUrl else "$baseUrl/"
        cached?.let { (url, api) -> if (url == normalized) return api }

        val retrofit = Retrofit.Builder()
            .baseUrl(normalized)
            .client(client)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()

        val api = retrofit.create(ShiyinServerApi::class.java)
        cached = normalized to api
        return api
    }
}

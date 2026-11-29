package com.shiyin.core.network.server

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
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
import retrofit2.http.Path
import retrofit2.http.Streaming
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class ServerRegisterRequest(val username: String, val password: String)

@Serializable
data class ServerLoginRequest(val username: String, val password: String)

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

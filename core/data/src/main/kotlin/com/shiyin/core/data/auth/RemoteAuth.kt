package com.shiyin.core.data.auth

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.shiyin.core.common.AppDispatchers
import com.shiyin.core.common.runCatchingCancellable
import com.shiyin.core.datastore.AuthBackend
import com.shiyin.core.datastore.BackendStore
import com.shiyin.core.datastore.SessionStore
import com.shiyin.core.datastore.StoredRemoteUser
import com.shiyin.core.network.server.ServerApiProvider
import com.shiyin.core.network.server.ServerErrorDto
import com.shiyin.core.network.server.ServerLoginRequest
import com.shiyin.core.network.server.ServerRegisterRequest
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody
import okio.BufferedSink
import java.io.InputStream
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import retrofit2.HttpException
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

interface BackendRepository {
    val backend: Flow<AuthBackend>
    val baseUrl: Flow<String>
    suspend fun setBackend(backend: AuthBackend)
    suspend fun setBaseUrl(url: String)
}

@Singleton
class DefaultBackendRepository @Inject constructor(
    private val store: BackendStore,
) : BackendRepository {
    override val backend: Flow<AuthBackend> = store.backend
    override val baseUrl: Flow<String> = store.baseUrl
    override suspend fun setBackend(backend: AuthBackend) {
        store.setBackend(backend)
    }

    override suspend fun setBaseUrl(url: String) {
        store.setBaseUrl(url)
    }
}

/**
 * 远端账号（Spring Boot 服务端 + JWT）。
 *
 * 与本地实现共用 [AuthRepository] 接口，因此登录页、注册页、表单校验一行都不用改。
 */
@Singleton
class RemoteAuthRepository @Inject constructor(
    private val json: Json,
    private val apiProvider: ServerApiProvider,
    private val backendStore: BackendStore,
    private val sessionStore: SessionStore,
    private val dispatchers: AppDispatchers,
) : AuthRepository {

    override val currentAccount: Flow<Account?> = sessionStore.token
        .map { token ->
            if (token.isNullOrBlank()) return@map null
            val cached = sessionStore.remoteUser.first()
            var unauthorized = false
            runCatchingCancellable {
                val user = apiProvider.api(backendStore.baseUrl.first()).me("Bearer $token")
                sessionStore.setRemoteUser(StoredRemoteUser(user.id, user.username))
                Account(id = user.id, username = user.username)
            }.onFailure { throwable ->
                // 令牌过期/被吊销：清掉本地令牌，避免每次重组都拿废 token 重试。
                if (throwable is HttpException && throwable.code() == 401) {
                    unauthorized = true
                    sessionStore.clearToken()
                }
            }.getOrElse {
                // 服务端不可达不代表已登出：保留上次成功校验的账号快照，本地导入不受影响。
                if (unauthorized) null else cached?.let { Account(it.id, it.username) }
            }
        }
        .flowOn(dispatchers.io)

    override suspend fun register(username: String, password: String, confirm: String): AuthResult =
        withContext(dispatchers.io) {
            if (AuthValidator.usernameError(username) != null) {
                return@withContext AuthResult.Failure(AuthError.USERNAME_INVALID)
            }
            if (AuthValidator.passwordError(password) != null) {
                return@withContext AuthResult.Failure(AuthError.PASSWORD_WEAK)
            }
            if (AuthValidator.confirmError(password, confirm) != null) {
                return@withContext AuthResult.Failure(AuthError.PASSWORD_MISMATCH)
            }

            runCatchingCancellable {
                apiProvider.api(backendStore.baseUrl.first()).register(
                    ServerRegisterRequest(AuthValidator.normalizeUsername(username), password),
                )
            }.fold(
                onSuccess = { response ->
                    sessionStore.setToken(response.token)
                    sessionStore.setRemoteUser(StoredRemoteUser(response.user.id, response.user.username))
                    AuthResult.Success(Account(response.user.id, response.user.username))
                },
                onFailure = { AuthResult.Failure(it.toAuthError()) },
            )
        }

    override suspend fun login(username: String, password: String): AuthResult =
        withContext(dispatchers.io) {
            runCatchingCancellable {
                apiProvider.api(backendStore.baseUrl.first()).login(
                    ServerLoginRequest(AuthValidator.normalizeUsername(username), password),
                )
            }.fold(
                onSuccess = { response ->
                    sessionStore.setToken(response.token)
                    sessionStore.setRemoteUser(StoredRemoteUser(response.user.id, response.user.username))
                    AuthResult.Success(Account(response.user.id, response.user.username))
                },
                onFailure = { AuthResult.Failure(it.toAuthError()) },
            )
        }

    override suspend fun logout() {
        sessionStore.clear()
    }

    /**
     * 先按状态码映射，400 再读 `code` 区分「用户名不合法」与「密码太弱」；
     * 读响应体失败时退回按状态码的默认值，避免因为解析问题把错误变成崩溃。
     */
    private fun Throwable.toAuthError(): AuthError = when (this) {
        is HttpException -> when (code()) {
            409 -> AuthError.USERNAME_TAKEN
            401 -> AuthError.CREDENTIALS_INVALID
            400 -> when (serverCode()) {
                "invalid_password" -> AuthError.PASSWORD_WEAK
                "username_taken" -> AuthError.USERNAME_TAKEN
                else -> AuthError.USERNAME_INVALID
            }
            else -> AuthError.UNKNOWN
        }

        else -> AuthError.UNKNOWN
    }

    private fun HttpException.serverCode(): String? = runCatching {
        response()?.errorBody()?.string()
            ?.let { json.decodeFromString<ServerErrorDto>(it).code }
            ?.takeIf { it.isNotBlank() }
    }.getOrNull()
}

/**
 * 按「账号来源」开关在本地/远端之间切换。
 *
 * 两个实现都保留：切回 LOCAL 时本地账号数据仍在，不会因为切过一次远端就被清掉。
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class SwitchingAuthRepository @Inject constructor(
    private val local: DefaultAuthRepository,
    private val remote: RemoteAuthRepository,
    private val backendStore: BackendStore,
) : AuthRepository {

    override val currentAccount: Flow<Account?> = backendStore.backend
        .flatMapLatest { backend ->
            if (backend == AuthBackend.REMOTE) remote.currentAccount else local.currentAccount
        }

    override suspend fun register(username: String, password: String, confirm: String): AuthResult =
        active().register(username, password, confirm)

    override suspend fun login(username: String, password: String): AuthResult =
        active().login(username, password)

    override suspend fun logout() {
        // 两边都清：用户点「退出登录」的语义是「这台设备上不再处于登录态」。
        local.logout()
        remote.logout()
    }

    private suspend fun active(): AuthRepository =
        if (backendStore.backend.first() == AuthBackend.REMOTE) remote else local
}

interface ServerUploadRepository {
    suspend fun upload(uri: Uri): Result<String>
}

/**
 * 上传音频到服务端（multipart，字段名 `file` 与 `title`）。
 *
 * 与本地导入的区别：本地导入写 MediaStore、曲库立即可见；
 * 上传只是把文件送到服务器，是否下载回本地由后续功能决定。
 */
@Singleton
class DefaultServerUploadRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val apiProvider: ServerApiProvider,
    private val backendStore: BackendStore,
    private val sessionStore: SessionStore,
    private val dispatchers: AppDispatchers,
) : ServerUploadRepository {

    override suspend fun upload(uri: Uri): Result<String> = withContext(dispatchers.io) {
        runCatchingCancellable {
            val token = sessionStore.token.first() ?: error("请先登录服务器账号")
            val meta = queryMeta(uri)
            // MediaStore 的 SIZE 可能为 0 或不准确：声明值只用于提前拒绝明显超限的文件，
            // 真实长度在 writeTo 时逐字节统计。
            require(meta.size <= MAX_BYTES) { "文件需小于 ${MAX_BYTES / 1024 / 1024}MB" }

            val mime = context.contentResolver.getType(uri) ?: "audio/mpeg"
            require(mime.startsWith("audio/")) { "只支持音频文件" }

            // 流式上传：不把 20MB 文件读进内存，写请求体时才打开输入流。
            val part = MultipartBody.Part.createFormData(
                "file",
                meta.name,
                InputStreamRequestBody(
                    mediaType = mime.toMediaType(),
                    length = if (meta.size > 0) meta.size else -1L,
                    maxBytes = MAX_BYTES,
                ) {
                    context.contentResolver.openInputStream(uri) ?: error("无法读取所选文件")
                },
            )
            val title = meta.name.substringBeforeLast('.').ifBlank { meta.name }

            apiProvider.api(backendStore.baseUrl.first()).upload(
                authorization = "Bearer $token",
                file = part,
                title = title.toRequestBody("text/plain".toMediaType()),
            )
            title
        }
    }

    private fun queryMeta(uri: Uri): Meta {
        var name = "upload.mp3"
        var size = 0L
        context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
            null,
            null,
            null,
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (nameIndex >= 0) name = cursor.getString(nameIndex) ?: name
                if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) size = cursor.getLong(sizeIndex)
            }
        }
        return Meta(name, size)
    }

    private data class Meta(val name: String, val size: Long)

    private class InputStreamRequestBody(
        private val mediaType: MediaType?,
        private val length: Long,
        private val maxBytes: Long,
        private val open: () -> InputStream,
    ) : RequestBody() {
        override fun contentType(): MediaType? = mediaType
        override fun contentLength(): Long = length

        override fun writeTo(sink: BufferedSink) {
            open().use { input ->
                val buffer = ByteArray(8 * 1024)
                var total = 0L
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    total += read
                    if (total > maxBytes) throw IOException("文件需小于 ${maxBytes / 1024 / 1024}MB")
                    sink.write(buffer, 0, read)
                }
                if (total == 0L) throw IOException("文件为空")
            }
        }
    }

    private companion object {
        const val MAX_BYTES = 20L * 1024 * 1024
    }
}

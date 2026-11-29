package com.shiyin.core.datastore

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.shiyin.core.common.AppDispatchers
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

enum class AuthBackend {
    /** 设备内账号（Room + PBKDF2） */
    LOCAL,

    /** 远端账号（Spring Boot 服务端 + JWT） */
    REMOTE,
}

/**
 * 账号来源与服务端地址。
 *
 * 默认 LOCAL：不装服务端也能用。切到 REMOTE 后所有注册/登录都走 HTTP，
 * 本地账号数据保留不动，随时可以切回来。
 */
@Singleton
class BackendStore @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dispatchers: AppDispatchers,
) {

    val backend: Flow<AuthBackend> = context.settingsDataStore.data
        .catch { throwable -> if (throwable is IOException) emit(emptyPreferences()) else throw throwable }
        .map { preferences ->
            val raw = preferences[Keys.BACKEND]
            AuthBackend.entries.firstOrNull { it.name == raw } ?: AuthBackend.LOCAL
        }

    val baseUrl: Flow<String> = context.settingsDataStore.data
        .catch { throwable -> if (throwable is IOException) emit(emptyPreferences()) else throw throwable }
        .map { preferences -> preferences[Keys.BASE_URL]?.takeIf { it.isNotBlank() } ?: DEFAULT_BASE_URL }

    suspend fun setBackend(backend: AuthBackend) = withContext(dispatchers.io) {
        context.settingsDataStore.edit { it[Keys.BACKEND] = backend.name }
    }

    suspend fun setBaseUrl(url: String) = withContext(dispatchers.io) {
        context.settingsDataStore.edit { it[Keys.BASE_URL] = url.trim() }
    }

    companion object {
        /** 模拟器访问宿主机；真机改成电脑的局域网 IP，如 http://192.168.1.10:8080/ */
        const val DEFAULT_BASE_URL = "http://10.0.2.2:8080/"
    }

    private object Keys {
        val BACKEND = stringPreferencesKey("auth_backend")
        val BASE_URL = stringPreferencesKey("server_base_url")
    }
}

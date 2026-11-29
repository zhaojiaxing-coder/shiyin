package com.shiyin.core.datastore

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.shiyin.core.common.AppDispatchers
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** 远端账号的本地快照：服务端暂时不可达时仍可展示已登录身份。 */
data class StoredRemoteUser(val id: Long, val username: String)

/**
 * 当前登录会话。
 *
 * 只存 userId 一个数字：账号数据在 Room，会话只是「指向哪一行」，
 * 换设备/清数据时不会留下半份用户信息。
 */
@Singleton
class SessionStore @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dispatchers: AppDispatchers,
) {

    private val deviceIdMutex = Mutex()

    val currentUserId: Flow<Long?> = context.settingsDataStore.data
        .catch { throwable -> if (throwable is IOException) emit(emptyPreferences()) else throw throwable }
        .map { preferences -> preferences[Keys.CURRENT_USER]?.takeIf { it > 0 } }

    suspend fun setCurrentUser(userId: Long) = withContext(dispatchers.io) {
        context.settingsDataStore.edit { preferences ->
            preferences[Keys.CURRENT_USER] = userId
        }
    }

    /** 远端账号的 JWT；本地账号模式下始终为 null。 */
    val token: Flow<String?> = context.settingsDataStore.data
        .catch { throwable -> if (throwable is IOException) emit(emptyPreferences()) else throw throwable }
        .map { preferences -> preferences[Keys.TOKEN]?.takeIf { it.isNotBlank() } }

    suspend fun setToken(token: String) = withContext(dispatchers.io) {
        context.settingsDataStore.edit { preferences -> preferences[Keys.TOKEN] = token }
    }

    /** 最近一次成功校验的远端身份；仅在有 token 时才有意义。 */
    val remoteUser: Flow<StoredRemoteUser?> = context.settingsDataStore.data
        .catch { throwable -> if (throwable is IOException) emit(emptyPreferences()) else throw throwable }
        .map { preferences ->
            val id = preferences[Keys.REMOTE_USER_ID]?.takeIf { it > 0 } ?: return@map null
            val username = preferences[Keys.REMOTE_USERNAME]?.takeIf { it.isNotBlank() } ?: return@map null
            StoredRemoteUser(id, username)
        }

    suspend fun setRemoteUser(user: StoredRemoteUser) = withContext(dispatchers.io) {
        context.settingsDataStore.edit { preferences ->
            preferences[Keys.REMOTE_USER_ID] = user.id
            preferences[Keys.REMOTE_USERNAME] = user.username
        }
    }

    /** 同步设备 id：卸载重装才变，退出登录不重置，避免服务端把它当新设备。 */
    val deviceId: Flow<String?> = context.settingsDataStore.data
        .catch { throwable -> if (throwable is IOException) emit(emptyPreferences()) else throw throwable }
        .map { preferences -> preferences[Keys.DEVICE_ID]?.takeIf { it.isNotBlank() } }

    suspend fun ensureDeviceId(): String = withContext(dispatchers.io) {
        deviceIdMutex.withLock {
            val existing = context.settingsDataStore.data.first()[Keys.DEVICE_ID]
            if (!existing.isNullOrBlank()) return@withLock existing
            val generated = UUID.randomUUID().toString()
            context.settingsDataStore.edit { preferences -> preferences[Keys.DEVICE_ID] = generated }
            generated
        }
    }

    /** 已确认应用到的服务端变更游标；换账号时必须清零，否则会跳过新账号的变更。 */
    val syncCursor: Flow<Long> = context.settingsDataStore.data
        .catch { throwable -> if (throwable is IOException) emit(emptyPreferences()) else throw throwable }
        .map { preferences -> preferences[Keys.SYNC_CURSOR] ?: 0L }

    suspend fun setSyncCursor(seq: Long) = withContext(dispatchers.io) {
        context.settingsDataStore.edit { preferences -> preferences[Keys.SYNC_CURSOR] = seq }
    }

    /** 只清远端登录态：令牌失效时连身份快照一起清，切回本机账号不碰本地 userId。 */
    suspend fun clearToken() = withContext(dispatchers.io) {
        context.settingsDataStore.edit { preferences ->
            preferences.remove(Keys.TOKEN)
            preferences.remove(Keys.REMOTE_USER_ID)
            preferences.remove(Keys.REMOTE_USERNAME)
            preferences.remove(Keys.SYNC_CURSOR)
        }
    }

    suspend fun clear() = withContext(dispatchers.io) {
        context.settingsDataStore.edit { preferences ->
            preferences.remove(Keys.CURRENT_USER)
            preferences.remove(Keys.TOKEN)
            preferences.remove(Keys.REMOTE_USER_ID)
            preferences.remove(Keys.REMOTE_USERNAME)
            preferences.remove(Keys.SYNC_CURSOR)
        }
    }

    private object Keys {
        val CURRENT_USER = longPreferencesKey("current_user_id")
        val TOKEN = stringPreferencesKey("server_token")
        val REMOTE_USER_ID = longPreferencesKey("remote_user_id")
        val REMOTE_USERNAME = stringPreferencesKey("remote_username")
        val DEVICE_ID = stringPreferencesKey("sync_device_id")
        val SYNC_CURSOR = longPreferencesKey("sync_cursor")
    }
}

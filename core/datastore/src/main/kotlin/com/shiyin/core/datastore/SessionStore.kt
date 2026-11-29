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
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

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

    /** 只清远端令牌：切回本机账号时不应把本地 userId 也一起清掉。 */
    suspend fun clearToken() = withContext(dispatchers.io) {
        context.settingsDataStore.edit { preferences -> preferences.remove(Keys.TOKEN) }
    }

    suspend fun clear() = withContext(dispatchers.io) {
        context.settingsDataStore.edit { preferences ->
            preferences.remove(Keys.CURRENT_USER)
            preferences.remove(Keys.TOKEN)
        }
    }

    private object Keys {
        val CURRENT_USER = longPreferencesKey("current_user_id")
        val TOKEN = stringPreferencesKey("server_token")
    }
}

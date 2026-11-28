package com.shiyin.core.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.shiyin.core.common.AppDispatchers
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
    ;

    companion object {
        fun fromRaw(raw: String?): ThemeMode = entries.firstOrNull { it.name == raw } ?: SYSTEM
    }
}

data class UserSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = true,
    val networkEnrichment: Boolean = true,
    val lastPlayedSongId: Long = -1,
)

/**
 * 全 App 唯一的 Preferences 实例。
 *
 * 必须是 internal 而不是 private：同一文件名不能创建两个 DataStore（会抛
 * "There are multiple DataStores active for the same file"）。搜索历史等其它
 * 偏好型数据都复用它，而不是各自再开一个文件。
 */
internal val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

/**
 * 设置存储。
 *
 * 用 DataStore 而不是 SharedPreferences 的原因：读取天然是 Flow、写入是挂起函数，
 * UI 层可以直接 collect，不需要手动注册 OnSharedPreferenceChangeListener。
 */
@Singleton
class SettingsDataStore @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dispatchers: AppDispatchers,
) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val NETWORK_ENRICHMENT = booleanPreferencesKey("network_enrichment")
        val LAST_PLAYED_SONG_ID = stringPreferencesKey("last_played_song_id")
    }

    val settings: Flow<UserSettings> = context.settingsDataStore.data
        // 首次读盘 IO 异常不应让整个 App 崩在首页，退化为默认值。
        .catch { throwable -> if (throwable is IOException) emit(emptyPreferences()) else throw throwable }
        .map { preferences ->
            UserSettings(
                themeMode = ThemeMode.fromRaw(preferences[Keys.THEME_MODE]),
                dynamicColor = preferences[Keys.DYNAMIC_COLOR] ?: true,
                networkEnrichment = preferences[Keys.NETWORK_ENRICHMENT] ?: true,
                lastPlayedSongId = preferences[Keys.LAST_PLAYED_SONG_ID]?.toLongOrNull() ?: -1,
            )
        }

    suspend fun setThemeMode(mode: ThemeMode) = write { it[Keys.THEME_MODE] = mode.name }

    suspend fun setDynamicColor(enabled: Boolean) = write { it[Keys.DYNAMIC_COLOR] = enabled }

    suspend fun setNetworkEnrichment(enabled: Boolean) = write { it[Keys.NETWORK_ENRICHMENT] = enabled }

    suspend fun setLastPlayedSongId(songId: Long) = write { it[Keys.LAST_PLAYED_SONG_ID] = songId.toString() }

    private suspend fun write(block: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        withContext(dispatchers.io) {
            // edit 要求 suspend lambda，这里显式包一层，避免把非挂起函数直接传进去。
            context.settingsDataStore.edit { preferences -> block(preferences) }
        }
    }
}

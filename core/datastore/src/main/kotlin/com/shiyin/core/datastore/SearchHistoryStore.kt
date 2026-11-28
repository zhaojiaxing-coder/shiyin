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
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 搜索历史。
 *
 * 为什么不用 Room：它只有「最多 6 条字符串」，建表 + 迁移的成本远大于收益。
 * 用 DataStore 存一个 JSON 数组，读时反序列化，写时整体覆盖。
 *
 * 与 SettingsDataStore 共用同一个 preferences 文件（同一 DataStore 实例），
 * 避免同一文件名开两个 DataStore 导致运行时异常。
 */
@Singleton
class SearchHistoryStore @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dispatchers: AppDispatchers,
) {

    private val json = Json { ignoreUnknownKeys = true }

    val recentQueries: Flow<List<String>> = context.settingsDataStore.data
        .catch { throwable -> if (throwable is IOException) emit(emptyPreferences()) else throw throwable }
        .map { preferences -> decode(preferences[Keys.HISTORY]) }

    /** 新词置顶、大小写去重、最多保留 [MAX_ENTRIES] 条。 */
    suspend fun add(rawQuery: String) = withContext(dispatchers.io) {
        val query = rawQuery.trim()
        if (query.isEmpty()) return@withContext

        context.settingsDataStore.edit { preferences ->
            val current = decode(preferences[Keys.HISTORY])
            val updated = (listOf(query) + current.filterNot { it.equals(query, ignoreCase = true) })
                .take(MAX_ENTRIES)
            preferences[Keys.HISTORY] = encode(updated)
        }
    }

    suspend fun clear() = withContext(dispatchers.io) {
        context.settingsDataStore.edit { preferences -> preferences.remove(Keys.HISTORY) }
    }

    private fun decode(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        // 存储格式损坏时退化为空列表，而不是让搜索页整页崩溃。
        return runCatching { json.decodeFromString<List<String>>(raw) }.getOrDefault(emptyList())
    }

    private fun encode(queries: List<String>): String = json.encodeToString(queries)

    private object Keys {
        val HISTORY = stringPreferencesKey("search_history")
    }

    private companion object {
        const val MAX_ENTRIES = 6
    }
}

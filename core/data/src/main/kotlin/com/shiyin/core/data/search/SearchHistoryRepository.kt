package com.shiyin.core.data.search

import com.shiyin.core.datastore.SearchHistoryStore
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 搜索历史对 UI 的接口。
 * feature 只依赖 core:data，不直接摸 DataStore——换存储方式时 UI 不需要改。
 */
interface SearchHistoryRepository {
    val recentQueries: Flow<List<String>>
    suspend fun add(query: String)
    suspend fun clear()
}

@Singleton
class DefaultSearchHistoryRepository @Inject constructor(
    private val store: SearchHistoryStore,
) : SearchHistoryRepository {

    override val recentQueries: Flow<List<String>> = store.recentQueries

    override suspend fun add(query: String) = store.add(query)

    override suspend fun clear() {
        store.clear()
    }
}

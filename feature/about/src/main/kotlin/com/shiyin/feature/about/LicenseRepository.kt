package com.shiyin.feature.about

import android.content.Context
import com.shiyin.core.common.AppDispatchers
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class License(
    val name: String,
    val url: String = "",
    val license: String = "",
)

/**
 * 许可清单来自 assets/licenses.json。
 *
 * 用 assets 而不是硬编码：清单会随依赖变化，放在资源里改一处即可；
 * 解析失败时退化为空列表，不让「关于」页因为一个数据文件崩掉。
 */
@Singleton
class LicenseRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dispatchers: AppDispatchers,
) {

    private val json = Json { ignoreUnknownKeys = true }

    suspend fun load(): List<License> = withContext(dispatchers.io) {
        runCatching {
            val raw = context.assets.open(ASSET_NAME).bufferedReader().use { it.readText() }
            json.decodeFromString<List<License>>(raw)
        }.getOrDefault(emptyList())
    }

    private companion object {
        const val ASSET_NAME = "licenses.json"
    }
}

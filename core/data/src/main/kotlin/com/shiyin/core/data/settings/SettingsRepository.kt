package com.shiyin.core.data.settings

import com.shiyin.core.datastore.SettingsDataStore
import com.shiyin.core.datastore.ThemeMode
import com.shiyin.core.datastore.UserSettings
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

interface SettingsRepository {
    val settings: Flow<UserSettings>
    suspend fun setThemeMode(mode: ThemeMode)
    suspend fun setDynamicColor(enabled: Boolean)
    suspend fun setNetworkEnrichment(enabled: Boolean)
    suspend fun setLastPlayedSongId(songId: Long)
}

@Singleton
class DefaultSettingsRepository @Inject constructor(
    private val dataStore: SettingsDataStore,
) : SettingsRepository {

    override val settings: Flow<UserSettings> = dataStore.settings

    override suspend fun setThemeMode(mode: ThemeMode) = dataStore.setThemeMode(mode)

    override suspend fun setDynamicColor(enabled: Boolean) = dataStore.setDynamicColor(enabled)

    override suspend fun setNetworkEnrichment(enabled: Boolean) = dataStore.setNetworkEnrichment(enabled)

    override suspend fun setLastPlayedSongId(songId: Long) = dataStore.setLastPlayedSongId(songId)
}

package com.shiyin.core.data

import com.shiyin.core.common.AppDispatchers
import com.shiyin.core.common.DefaultAppDispatchers
import com.shiyin.core.common.TimeSource
import com.shiyin.core.data.artwork.ArtworkRepository
import com.shiyin.core.data.auth.AuthRepository
import com.shiyin.core.data.auth.BackendRepository
import com.shiyin.core.data.auth.DefaultAuthRepository
import com.shiyin.core.data.auth.DefaultBackendRepository
import com.shiyin.core.data.auth.DefaultServerUploadRepository
import com.shiyin.core.data.auth.ServerUploadRepository
import com.shiyin.core.data.auth.SwitchingAuthRepository
import com.shiyin.core.data.importer.DefaultImportRepository
import com.shiyin.core.data.importer.ImportRepository
import com.shiyin.core.data.backup.BackupRepository
import com.shiyin.core.data.backup.DefaultBackupRepository
import com.shiyin.core.data.artwork.DefaultArtworkRepository
import com.shiyin.core.data.collection.CollectionRepository
import com.shiyin.core.data.collection.DefaultCollectionRepository
import com.shiyin.core.data.history.DefaultHistoryRepository
import com.shiyin.core.data.history.HistoryRepository
import com.shiyin.core.data.lyric.DefaultLyricRepository
import com.shiyin.core.data.lyric.LyricRepository
import com.shiyin.core.data.search.DefaultSearchHistoryRepository
import com.shiyin.core.data.search.SearchHistoryRepository
import com.shiyin.core.data.settings.DefaultSettingsRepository
import com.shiyin.core.data.settings.SettingsRepository
import com.shiyin.core.data.song.MediaStoreSongRepository
import com.shiyin.core.data.song.SongRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class DataModule {

    @Binds
    abstract fun bindSongRepository(impl: MediaStoreSongRepository): SongRepository

    @Binds
    abstract fun bindCollectionRepository(impl: DefaultCollectionRepository): CollectionRepository

    @Binds
    abstract fun bindHistoryRepository(impl: DefaultHistoryRepository): HistoryRepository

    @Binds
    abstract fun bindLyricRepository(impl: DefaultLyricRepository): LyricRepository

    @Binds
    abstract fun bindArtworkRepository(impl: DefaultArtworkRepository): ArtworkRepository

    @Binds
    abstract fun bindSettingsRepository(impl: DefaultSettingsRepository): SettingsRepository

    @Binds
    abstract fun bindSearchHistoryRepository(impl: DefaultSearchHistoryRepository): SearchHistoryRepository

    @Binds
    abstract fun bindBackupRepository(impl: DefaultBackupRepository): BackupRepository

    @Binds
    abstract fun bindAuthRepository(impl: SwitchingAuthRepository): AuthRepository

    @Binds
    abstract fun bindBackendRepository(impl: DefaultBackendRepository): BackendRepository

    @Binds
    abstract fun bindServerUploadRepository(impl: DefaultServerUploadRepository): ServerUploadRepository

    @Binds
    abstract fun bindImportRepository(impl: DefaultImportRepository): ImportRepository

    companion object {

        @Provides
        @Singleton
        fun provideAppDispatchers(): AppDispatchers = DefaultAppDispatchers()

        @Provides
        @Singleton
        fun provideTimeSource(): TimeSource = TimeSource { System.currentTimeMillis() }
    }
}

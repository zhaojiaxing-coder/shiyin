package com.shiyin.core.database

import android.content.Context
import com.shiyin.core.database.dao.FavoriteDao
import com.shiyin.core.database.dao.HistoryDao
import com.shiyin.core.database.dao.LyricDao
import com.shiyin.core.database.dao.PlaylistDao
import com.shiyin.core.database.dao.SyncOutboxDao
import com.shiyin.core.database.dao.UserDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): ShiyinDatabase =
        ShiyinDatabase.build(context)

    @Provides
    fun provideFavoriteDao(database: ShiyinDatabase): FavoriteDao = database.favoriteDao()

    @Provides
    fun providePlaylistDao(database: ShiyinDatabase): PlaylistDao = database.playlistDao()

    @Provides
    fun provideHistoryDao(database: ShiyinDatabase): HistoryDao = database.historyDao()

    @Provides
    fun provideLyricDao(database: ShiyinDatabase): LyricDao = database.lyricDao()

    @Provides
    fun provideUserDao(database: ShiyinDatabase): UserDao = database.userDao()

    @Provides
    fun provideSyncOutboxDao(database: ShiyinDatabase): SyncOutboxDao = database.syncOutboxDao()
}

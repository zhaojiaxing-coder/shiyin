package com.shiyin.player

import android.app.Application
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.shiyin.core.data.lyric.LyricCacheWorker
import dagger.hilt.android.HiltAndroidApp
import java.util.concurrent.TimeUnit

@HiltAndroidApp
class ShiyinApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        scheduleLyricCacheCleanup()
    }

    /**
     * 歌词缓存清理改为 WorkManager 定期任务：
     * 相比在 Application 里起一个协程，它能在进程被杀后仍被系统调度，
     * 也能声明「电量不低」这类约束。
     *
     * KEEP 策略保证重复冷启动不会堆叠出多个任务。
     */
    private fun scheduleLyricCacheCleanup() {
        val request = PeriodicWorkRequestBuilder<LyricCacheWorker>(1, TimeUnit.DAYS)
            .setConstraints(
                Constraints.Builder()
                    .setRequiresBatteryNotLow(true)
                    .build(),
            )
            .build()

        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            LyricCacheWorker.UNIQUE_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            request,
        )
    }
}

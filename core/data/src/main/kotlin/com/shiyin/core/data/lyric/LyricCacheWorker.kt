package com.shiyin.core.data.lyric

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent

/**
 * 歌词缓存过期的定期清理任务。
 *
 * 为什么用 `@EntryPoint` 而不是 `HiltWorkerFactory`：
 * 后者需要自定义 `Configuration.Provider`、替换 WorkManager 的默认初始化器，
 * 接入面更大。EntryPoint 只多一个接口，就能在 Worker 里拿到被 Hilt 构造的依赖。
 *
 * 约束：仅在电量不低时执行——清理是纯收益型任务，没必要和用户的紧急场景抢 IO。
 */
class LyricCacheWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val deleted = runCatching {
            EntryPointAccessors
                .fromApplication(applicationContext, LyricCacheEntryPoint::class.java)
                .cleaner()
                .runOnce()
        }

        return deleted.fold(
            onSuccess = { Result.success() },
            // 失败重试一次即可，避免长期失败的任务反复占用调度
            onFailure = { if (runAttemptCount < MAX_ATTEMPTS) Result.retry() else Result.failure() },
        )
    }

    companion object {
        const val UNIQUE_NAME = "lyric-cache-cleanup"
        private const val MAX_ATTEMPTS = 2
    }
}

/**
 * 顶层 EntryPoint：Worker 由系统实例化，无法用构造注入，
 * 通过 EntryPoint 从 SingletonComponent 取已装配好的依赖。
 */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface LyricCacheEntryPoint {
    fun cleaner(): LyricCacheCleaner
}

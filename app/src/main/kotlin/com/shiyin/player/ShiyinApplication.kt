package com.shiyin.player

import android.app.Application
import com.shiyin.core.data.lyric.LyricCacheCleaner
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class ShiyinApplication : Application() {

    @Inject
    lateinit var lyricCacheCleaner: LyricCacheCleaner

    /**
     * 应用级协程作用域：只承载「不随页面消失」的后台任务。
     * 用 SupervisorJob，避免某个任务失败连带取消其它任务。
     */
    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()

        // 启动即清理过期歌词缓存：放在后台，不阻塞首帧；失败也不影响任何功能。
        applicationScope.launch {
            runCatching { lyricCacheCleaner.runOnce() }
        }
    }
}

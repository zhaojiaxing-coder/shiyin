package com.shiyin.player

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.activity.enableEdgeToEdge
import com.shiyin.core.media.PlaybackConnection
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var playbackConnection: PlaybackConnection

    override fun onCreate(savedInstanceState: Bundle?) {
        // 必须在 setContentView 之前安装，闪屏才能被接管。
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // 尽早连上 MediaSessionService：冷启动时迷你播放条才能立刻反映上一次的播放状态。
        playbackConnection.connect()

        setContent {
            ShiyinApp()
        }
    }
}

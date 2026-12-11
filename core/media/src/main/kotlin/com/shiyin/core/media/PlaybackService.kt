package com.shiyin.core.media

import android.app.PendingIntent
import android.content.Intent
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService

/**
 * 播放内核。
 *
 * 为什么必须放在 Service 里而不是 ViewModel：
 * 1) 用户切到后台/锁屏时必须继续播；ViewModel 随 Activity 销毁而消失。
 * 2) 系统（通知、锁屏、蓝牙、Android Auto）只认 MediaSession，不认你的 Activity。
 *
 * 本类只做三件事：建播放器、建会话、把会话交给系统。
 * 所有业务状态（队列、收藏、历史）都不在这里，避免 Service 变成上帝对象。
 */
class PlaybackService : MediaSessionService() {

    private var mediaSession: MediaSession? = null

    override fun onCreate() {
        super.onCreate()

        val player = ExoPlayer.Builder(this)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .setUsage(C.USAGE_MEDIA)
                    .build(),
                /* handleAudioFocus = */ true,
            )
            // 耳机拔出自动暂停：这是用户对播放器最基本的预期，交给 ExoPlayer 而不是自己写广播。
            .setHandleAudioBecomingNoisy(true)
            .build()

        val sessionBuilder = MediaSession.Builder(this, player)
        // 没有 sessionActivity 时 Media3 生成的通知没有内容 Intent，点按不会有反应。
        launchIntent()?.let(sessionBuilder::setSessionActivity)
        mediaSession = sessionBuilder.build()
    }

    private fun launchIntent(): PendingIntent? {
        val intent = packageManager.getLaunchIntentForPackage(packageName) ?: return null
        return PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    /**
     * 用户从最近任务里划掉 App：如果没在播就彻底退出，避免留下一个空的前台服务；
     * 正在播则保留，符合「划掉 App 音乐继续」的普遍预期。
     */
    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        super.onDestroy()
    }
}

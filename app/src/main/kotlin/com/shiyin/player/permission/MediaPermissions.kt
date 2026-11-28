package com.shiyin.player.permission

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.shiyin.core.common.ErrorKind

/**
 * 权限相关的平台判断集中在这里。
 *
 * 关键点：Android 13 起 READ_EXTERNAL_STORAGE 对音频已失效，
 * 必须用 READ_MEDIA_AUDIO；用错会得到「已授权但仍读不到歌」的假象。
 */
object MediaPermissions {

    fun audioPermission(): String =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }

    fun notificationPermission(): String? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.POST_NOTIFICATIONS
        } else {
            null
        }

    /** 首次进入时一次性申请的权限集合；通知权限与媒体权限同时申请是产品上的简化。 */
    fun requestable(): Array<String> = buildList {
        add(audioPermission())
        notificationPermission()?.let { add(it) }
    }.toTypedArray()

    fun hasAudio(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, audioPermission()) == PackageManager.PERMISSION_GRANTED

    fun hasNotification(context: Context): Boolean {
        val permission = notificationPermission() ?: return true
        return ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    }

    /** 用户勾选「不再询问」后，只能引导到系统设置，再次 launch 不会有任何弹窗。 */
    fun openAppSettings(context: Context) {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", context.packageName, null),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }

    fun audioDeniedError(): ErrorKind = ErrorKind.PERMISSION
}

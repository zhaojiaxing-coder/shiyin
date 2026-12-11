package com.shiyin.player.permission

import android.Manifest
import android.app.Application
import android.content.Intent
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * 权限按 SDK 分支的选择，是「已在 Android 13 上验证过」这类口头结论的替代品：
 * 直接断言不同 API 级别下取到的权限字符串。
 */
@RunWith(RobolectricTestRunner::class)
class MediaPermissionsTest {

    // Spec: SPEC-PERM-01
    @Config(sdk = [26])
    @Test
    fun `api 26 uses read external storage`() {
        assertThat(MediaPermissions.audioPermission()).isEqualTo(Manifest.permission.READ_EXTERNAL_STORAGE)
    }

    // Spec: SPEC-PERM-01
    @Config(sdk = [34])
    @Test
    fun `api 33 and above uses read media audio`() {
        assertThat(MediaPermissions.audioPermission()).isEqualTo(Manifest.permission.READ_MEDIA_AUDIO)
    }

    // Spec: SPEC-PERM-02
    @Config(sdk = [26])
    @Test
    fun `notification permission is not requested below 33`() {
        assertThat(MediaPermissions.notificationPermission()).isNull()
        assertThat(MediaPermissions.requestable()).asList().containsExactly(Manifest.permission.READ_EXTERNAL_STORAGE)
    }

    // Spec: SPEC-PERM-02
    @Config(sdk = [34])
    @Test
    fun `notification permission is requested from 33`() {
        assertThat(MediaPermissions.notificationPermission()).isEqualTo(Manifest.permission.POST_NOTIFICATIONS)
        assertThat(MediaPermissions.requestable())
            .asList()
            .containsExactly(
                Manifest.permission.READ_MEDIA_AUDIO,
                Manifest.permission.POST_NOTIFICATIONS,
            )
    }

    // Spec: SPEC-PERM-03
    @Config(sdk = [34])
    @Test
    fun `openAppSettings points at this app's details page`() {
        val application = ApplicationProvider.getApplicationContext<Application>()

        MediaPermissions.openAppSettings(application)

        val intent = shadowOf(application).nextStartedActivity
        assertThat(intent).isNotNull()
        assertThat(intent.action).isEqualTo(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
        assertThat(intent.data.toString()).isEqualTo("package:${application.packageName}")
        // 从非 Activity 上下文启动必须带 NEW_TASK，否则会抛 AndroidRuntimeException。
        assertThat(intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK).isNotEqualTo(0)
    }
}

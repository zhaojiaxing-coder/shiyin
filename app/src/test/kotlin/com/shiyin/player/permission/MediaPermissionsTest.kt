package com.shiyin.player.permission

import android.Manifest
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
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
        assertThat(MediaPermissions.requestable()).containsExactly(Manifest.permission.READ_EXTERNAL_STORAGE)
    }

    // Spec: SPEC-PERM-02
    @Config(sdk = [34])
    @Test
    fun `notification permission is requested from 33`() {
        assertThat(MediaPermissions.notificationPermission()).isEqualTo(Manifest.permission.POST_NOTIFICATIONS)
        assertThat(MediaPermissions.requestable())
            .containsExactly(
                Manifest.permission.READ_MEDIA_AUDIO,
                Manifest.permission.POST_NOTIFICATIONS,
            )
    }
}

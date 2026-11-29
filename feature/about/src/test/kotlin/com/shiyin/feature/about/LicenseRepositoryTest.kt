package com.shiyin.feature.about

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.shiyin.core.common.AppDispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 许可清单来自 assets：解析失败必须退化为空列表，不能让「关于」页崩掉。
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LicenseRepositoryTest {

    private val dispatchers = object : AppDispatchers {
        override val io = UnconfinedTestDispatcher()
        override val default = UnconfinedTestDispatcher()
        override val main = UnconfinedTestDispatcher()
    }

    private fun repository(): LicenseRepository = LicenseRepository(
        context = ApplicationProvider.getApplicationContext<Context>(),
        dispatchers = dispatchers,
    )

    // Spec: SPEC-ABOUT-02
    @Test
    fun `licenses are parsed from assets`() = runTest {
        val licenses = repository().load()

        assertThat(licenses).isNotEmpty()
        assertThat(licenses.map { it.name }).contains("Media3")
        // 每一项都必须有名称与许可说明，避免列表出现空行
        assertThat(licenses.all { it.name.isNotBlank() && it.license.isNotBlank() }).isTrue()
    }

    // Spec: SPEC-ABOUT-02
    @Test
    fun `licenses keep a stable order for diffing`() = runTest {
        val first = repository().load()
        val second = repository().load()

        assertThat(first.map { it.name }).isEqualTo(second.map { it.name })
    }
}

package com.shiyin.feature.profile

import com.google.common.truth.Truth.assertThat
import com.shiyin.core.data.auth.AuthRepository
import com.shiyin.core.data.auth.BackendRepository
import com.shiyin.core.datastore.AuthBackend
import com.shiyin.core.testing.MainDispatcherRule
import io.mockk.Ordering
import io.mockk.coJustRun
import io.mockk.coVerify
import io.mockk.any
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

/** 账号来源切换的回归：先清会话再切来源，不能复用另一个来源的登录态。 */
@OptIn(ExperimentalCoroutinesApi::class)
class AccountViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    // Spec: SPEC-SERVER-04
    @Test
    fun `switching backend clears the session before changing backend`() =
        runTest(mainDispatcherRule.testDispatcher) {
            val auth = mockk<AuthRepository>(relaxed = true)
            every { auth.currentAccount } returns MutableStateFlow(null)
            coJustRun { auth.logout() }

            val backend = mockk<BackendRepository>(relaxed = true)
            every { backend.backend } returns MutableStateFlow(AuthBackend.LOCAL)
            every { backend.baseUrl } returns MutableStateFlow("http://localhost:8080/")
            coJustRun { backend.setBackend(any()) }

            val viewModel = AccountViewModel(
                authRepository = auth,
                importRepository = mockk(relaxed = true),
                backendRepository = backend,
                serverUploadRepository = mockk(relaxed = true),
            )

            viewModel.switchBackend(AuthBackend.REMOTE)
            runCurrent()

            coVerify(ordering = Ordering.ORDERED) {
                auth.logout()
                backend.setBackend(AuthBackend.REMOTE)
            }
            assertThat((viewModel.event.value as AccountEvent.Message).text).contains("请重新登录")
        }
}

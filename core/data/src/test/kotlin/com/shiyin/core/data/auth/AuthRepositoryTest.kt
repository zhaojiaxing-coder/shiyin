package com.shiyin.core.data.auth

import android.database.sqlite.SQLiteConstraintException
import com.google.common.truth.Truth.assertThat
import com.shiyin.core.common.AppDispatchers
import com.shiyin.core.common.TimeSource
import com.shiyin.core.database.dao.UserDao
import com.shiyin.core.database.entity.UserEntity
import com.shiyin.core.datastore.SessionStore
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * 用 Robolectric 是因为 `SQLiteConstraintException` 属 android.jar，
 * 纯 JVM 下无法构造；这里要验证的正是「唯一索引冲突 → 用户名占用」的映射。
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class AuthRepositoryTest {

    private val dao = FakeUserDao()
    private val session = mockk<SessionStore>(relaxed = true)

    private val dispatchers = object : AppDispatchers {
        override val io = UnconfinedTestDispatcher()
        override val default = UnconfinedTestDispatcher()
        override val main = UnconfinedTestDispatcher()
    }

    private val repository = DefaultAuthRepository(
        userDao = dao,
        sessionStore = session,
        dispatchers = dispatchers,
        timeSource = TimeSource { 1_700_000_000_000 },
    )

    // Spec: SPEC-ACCOUNT-02
    @Test
    fun `register hashes the password and starts a session`() = runTest {
        val result = repository.register("Alice", "abcd1234", "abcd1234")

        assertThat(result).isInstanceOf(AuthResult.Success::class.java)
        val stored = dao.rows.single()
        assertThat(stored.username).isEqualTo("alice")
        assertThat(stored.passwordHash).isNotEqualTo("abcd1234")
        assertThat(PasswordHasher.verify("abcd1234", stored.salt, stored.passwordHash)).isTrue()
        coVerify { session.setCurrentUser(stored.id) }
    }

    // Spec: SPEC-ACCOUNT-01
    @Test
    fun `register rejects invalid input before touching the database`() = runTest {
        val weak = repository.register("ab", "abcd1234", "abcd1234")
        val mismatch = repository.register("alice", "abcd1234", "abcd1235")

        assertThat((weak as AuthResult.Failure).error).isEqualTo(AuthError.USERNAME_INVALID)
        assertThat((mismatch as AuthResult.Failure).error).isEqualTo(AuthError.PASSWORD_MISMATCH)
        assertThat(dao.rows).isEmpty()
    }

    // Spec: SPEC-ACCOUNT-03
    @Test
    fun `duplicate username is reported as taken`() = runTest {
        repository.register("alice", "abcd1234", "abcd1234")
        dao.failInsert = true

        val result = repository.register("alice", "abcd1234", "abcd1234")

        assertThat((result as AuthResult.Failure).error).isEqualTo(AuthError.USERNAME_TAKEN)
    }

    // Spec: SPEC-ACCOUNT-03
    @Test
    fun `login succeeds with the right password and ignores case`() = runTest {
        repository.register("alice", "abcd1234", "abcd1234")

        val result = repository.login("  ALICE ", "abcd1234")

        assertThat(result).isInstanceOf(AuthResult.Success::class.java)
        assertThat((result as AuthResult.Success).account.username).isEqualTo("alice")
    }

    // Spec: SPEC-ACCOUNT-03
    @Test
    fun `login failure does not reveal whether the user exists`() = runTest {
        repository.register("alice", "abcd1234", "abcd1234")

        val wrongPassword = repository.login("alice", "wrong1234")
        val missingUser = repository.login("bob", "abcd1234")

        assertThat((wrongPassword as AuthResult.Failure).error).isEqualTo(AuthError.CREDENTIALS_INVALID)
        assertThat((missingUser as AuthResult.Failure).error).isEqualTo(AuthError.CREDENTIALS_INVALID)
    }

    // Spec: SPEC-ACCOUNT-04
    @Test
    fun `logout clears the session`() = runTest {
        repository.register("alice", "abcd1234", "abcd1234")

        repository.logout()

        coVerify { session.clear() }
    }

    private class FakeUserDao : UserDao {
        val rows = mutableListOf<UserEntity>()
        var failInsert = false
        private var nextId = 1L

        override suspend fun findByUsername(username: String): UserEntity? =
            rows.firstOrNull { it.username == username }

        override suspend fun findById(id: Long): UserEntity? = rows.firstOrNull { it.id == id }

        override suspend fun count(): Int = rows.size

        override suspend fun insert(entity: UserEntity): Long {
            if (failInsert) throw SQLiteConstraintException("UNIQUE constraint failed: users.username")
            val id = nextId++
            rows += entity.copy(id = id)
            return id
        }
    }
}

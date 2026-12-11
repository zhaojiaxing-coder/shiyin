package com.shiyin.core.data.auth

import android.database.sqlite.SQLiteConstraintException
import com.shiyin.core.common.AppDispatchers
import com.shiyin.core.common.TimeSource
import com.shiyin.core.database.dao.UserDao
import com.shiyin.core.database.entity.UserEntity
import com.shiyin.core.datastore.SessionStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

data class Account(val id: Long, val username: String)

enum class AuthError {
    /** 用户名不符合规则 */
    USERNAME_INVALID,

    /** 密码强度不足 */
    PASSWORD_WEAK,

    /** 两次密码不一致 */
    PASSWORD_MISMATCH,

    /** 用户名已被占用 */
    USERNAME_TAKEN,

    /** 用户名或密码错误（不区分，避免账号枚举） */
    CREDENTIALS_INVALID,

    UNKNOWN,
}

sealed interface AuthResult {
    data class Success(val account: Account) : AuthResult
    data class Failure(val error: AuthError) : AuthResult
}

interface AuthRepository {
    val currentAccount: Flow<Account?>
    suspend fun register(username: String, password: String, confirm: String): AuthResult
    suspend fun login(username: String, password: String): AuthResult
    suspend fun logout()
}

/**
 * 设备内账号仓储。
 *
 * 设计取舍：
 * 1) 注册与登录都做完整校验——UI 已经校验过一遍，但仓储不能假设调用方守规矩；
 * 2) 登录失败统一返回 CREDENTIALS_INVALID，不区分「用户不存在」与「密码错」；
 * 3) 用户名唯一性交给数据库唯一索引，避免「先查后插」的竞态。
 */
@Singleton
class DefaultAuthRepository @Inject constructor(
    private val userDao: UserDao,
    private val sessionStore: SessionStore,
    private val dispatchers: AppDispatchers,
    private val timeSource: TimeSource,
) : AuthRepository {

    override val currentAccount: Flow<Account?> = sessionStore.currentUserId
        .map { userId -> userId?.let { id -> userDao.findById(id)?.toAccount() } }
        .flowOn(dispatchers.io)

    override suspend fun register(
        username: String,
        password: String,
        confirm: String,
    ): AuthResult = withContext(dispatchers.io) {
        if (AuthValidator.usernameError(username) != null) {
            return@withContext AuthResult.Failure(AuthError.USERNAME_INVALID)
        }
        if (AuthValidator.passwordError(password) != null) {
            return@withContext AuthResult.Failure(AuthError.PASSWORD_WEAK)
        }
        if (AuthValidator.confirmError(password, confirm) != null) {
            return@withContext AuthResult.Failure(AuthError.PASSWORD_MISMATCH)
        }

        val salt = PasswordHasher.newSalt()
        val entity = UserEntity(
            username = AuthValidator.normalizeUsername(username),
            passwordHash = PasswordHasher.hash(password, salt),
            salt = salt,
            createdAtSec = timeSource.nowMillis() / 1000,
        )

        try {
            val id = userDao.insert(entity)
            sessionStore.setCurrentUser(id)
            AuthResult.Success(Account(id = id, username = entity.username))
        } catch (error: SQLiteConstraintException) {
            AuthResult.Failure(AuthError.USERNAME_TAKEN)
        } catch (error: Exception) {
            AuthResult.Failure(AuthError.UNKNOWN)
        }
    }

    override suspend fun login(username: String, password: String): AuthResult =
        withContext(dispatchers.io) {
            val normalized = AuthValidator.normalizeUsername(username)
            if (normalized.isEmpty() || password.isEmpty()) {
                return@withContext AuthResult.Failure(AuthError.CREDENTIALS_INVALID)
            }

            val user = userDao.findByUsername(normalized)
                ?: return@withContext AuthResult.Failure(AuthError.CREDENTIALS_INVALID)

            if (!PasswordHasher.verify(password, user.salt, user.passwordHash)) {
                return@withContext AuthResult.Failure(AuthError.CREDENTIALS_INVALID)
            }

            sessionStore.setCurrentUser(user.id)
            AuthResult.Success(user.toAccount())
        }

    override suspend fun logout() {
        sessionStore.clear()
    }

    private fun UserEntity.toAccount() = Account(id = id, username = username)
}

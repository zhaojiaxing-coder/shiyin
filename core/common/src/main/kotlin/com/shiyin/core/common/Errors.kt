package com.shiyin.core.common

import kotlinx.coroutines.CancellationException
import java.io.IOException

/** 面向 UI 的稳定错误分类，避免把 exception message 直接抛给用户。 */
enum class ErrorKind {
    PERMISSION,
    NETWORK,
    NOT_FOUND,
    PARSE,
    UNKNOWN,
}

fun Throwable.toErrorKind(): ErrorKind = when (this) {
    is SecurityException -> ErrorKind.PERMISSION
    is IOException -> ErrorKind.NETWORK
    is NoSuchElementException -> ErrorKind.NOT_FOUND
    is IllegalArgumentException -> ErrorKind.PARSE
    else -> ErrorKind.UNKNOWN
}

/**
 * 协程安全的 runCatching：把 CancellationException 原样抛出。
 *
 * 标准库的 runCatching 会把取消也吞成一个 failure，导致
 * 「页面退出 → 正在进行的请求被取消」被错误地渲染成错误态。
 */
inline fun <T> runCatchingCancellable(block: () -> T): Result<T> =
    try {
        Result.success(block())
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (throwable: Throwable) {
        Result.failure(throwable)
    }

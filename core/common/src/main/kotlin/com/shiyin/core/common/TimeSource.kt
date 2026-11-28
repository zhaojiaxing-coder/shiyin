package com.shiyin.core.common

/**
 * 时间源抽象。
 *
 * 直接写 System.currentTimeMillis() 会让「最近添加」「播放时间」这类逻辑无法断言，
 * 注入一个可替换的时间源是让时间相关单测稳定的最低成本做法。
 */
fun interface TimeSource {
    fun nowMillis(): Long
}

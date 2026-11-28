package com.shiyin.core.common

import java.util.Locale

/** 把毫秒格式化成播放器常见形态：3:07 / 1:02:33。 */
fun formatDuration(durationMs: Long): String {
    if (durationMs <= 0L) return "0:00"
    val totalSeconds = durationMs / 1000
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%d:%02d", minutes, seconds)
    }
}

/** 列表头部的汇总文案：12 首 · 43 分钟。 */
fun formatLibrarySummary(count: Int, totalDurationMs: Long): String {
    val minutes = totalDurationMs / 60_000
    return "$count 首 · $minutes 分钟"
}

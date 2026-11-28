package com.shiyin.core.common

import com.shiyin.core.model.LyricLine

/**
 * LRC 解析。
 *
 * 放进 core:common 而不是 UI 层，是因为它是纯函数、可被大量边界用例覆盖：
 * 多时间戳、1~3 位小数、乱序、元信息标签、空行。
 */
object LrcParser {

    private val TIME_TAG = Regex("""\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?]""")

    fun parse(raw: String): List<LyricLine> {
        if (raw.isBlank()) return emptyList()

        val result = mutableListOf<LyricLine>()
        raw.lineSequence().forEach { line ->
            val tags = TIME_TAG.findAll(line).toList()
            if (tags.isEmpty()) return@forEach

            val text = TIME_TAG.replace(line, "").trim()
            if (text.isEmpty()) return@forEach

            tags.forEach { match ->
                val minutes = match.groupValues[1].toLongOrNull() ?: return@forEach
                val seconds = match.groupValues[2].toLongOrNull() ?: return@forEach
                val fraction = match.groupValues[3]
                val fractionMs = when (fraction.length) {
                    0 -> 0L
                    1 -> fraction.toLong() * 100
                    2 -> fraction.toLong() * 10
                    else -> fraction.take(3).toLong()
                }
                result += LyricLine(
                    timeMs = minutes * 60_000 + seconds * 1_000 + fractionMs,
                    text = text,
                )
            }
        }
        return result.sortedBy { it.timeMs }.distinct()
    }

    /**
     * 二分查找当前应高亮的行下标；返回 -1 表示还没到第一句。
     * 播放进度每 200ms 刷新一次，这里必须是 O(log n) 而不是每次全表扫描。
     */
    fun indexAt(lines: List<LyricLine>, positionMs: Long): Int {
        if (lines.isEmpty()) return -1
        var low = 0
        var high = lines.lastIndex
        var answer = -1
        while (low <= high) {
            val mid = (low + high) ushr 1
            if (lines[mid].timeMs <= positionMs) {
                answer = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return answer
    }
}

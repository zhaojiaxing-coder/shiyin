package com.shiyin.core.data.backup

import com.shiyin.core.data.collection.MAX_PLAYLIST_NAME_LENGTH

/**
 * 恢复重名歌单的命名规则。
 *
 * 单独抽出来是因为它是纯函数、且是「不覆盖用户数据」这一承诺的唯一实现点：
 * 规则一旦写错，用户的原歌单会被导入内容顶掉。
 */
internal object BackupNaming {

    fun uniqueName(base: String, existing: Set<String>): String {
        if (base !in existing) return base

        val imported = withSuffix(base, suffix(index = null))
        if (imported !in existing) return imported

        var index = 2
        while (withSuffix(base, suffix(index)) in existing) index++
        return withSuffix(base, suffix(index))
    }

    /** 「（导入）」或「（导入 N）」；两种形式分开构造，避免括号错位。 */
    private fun suffix(index: Int?): String =
        if (index == null) "（导入）" else "（导入 $index）"

    /**
     * 加后缀后仍不超过上限：先按「上限 - 后缀长度」截断原名。
     * 不截断的话，恢复一个 40 字歌单会因为超出限制而让整个导入失败。
     */
    private fun withSuffix(base: String, suffix: String): String {
        val room = (MAX_PLAYLIST_NAME_LENGTH - suffix.length).coerceAtLeast(1)
        return base.take(room).trimEnd() + suffix
    }
}

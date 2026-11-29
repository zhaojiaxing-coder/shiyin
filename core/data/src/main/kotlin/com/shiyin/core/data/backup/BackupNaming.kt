package com.shiyin.core.data.backup

/**
 * 恢复重名歌单的命名规则。
 *
 * 单独抽出来是因为它是纯函数、且是「不覆盖用户数据」这一承诺的唯一实现点：
 * 规则一旦写错，用户的原歌单会被导入内容顶掉。
 */
internal object BackupNaming {

    fun uniqueName(base: String, existing: Set<String>): String {
        if (base !in existing) return base

        val imported = "$base（导入）"
        if (imported !in existing) return imported

        var index = 2
        while ("$base（导入 $index）" in existing) index++
        return "$base（导入 $index）"
    }
}

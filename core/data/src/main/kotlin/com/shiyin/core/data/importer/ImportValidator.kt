package com.shiyin.core.data.importer

/**
 * 导入前的纯校验。
 *
 * 抽出来是为了能在 JVM 上测：真实导入要碰 MediaStore 与文件系统，
 * 但「类型/大小是否合法」这条规则不该因此失去测试。
 */
object ImportValidator {

    const val MAX_BYTES = 100L * 1024 * 1024

    fun error(mime: String, sizeBytes: Long): ImportError? = when {
        !mime.startsWith("audio/") -> ImportError.NOT_AUDIO
        sizeBytes <= 0L -> ImportError.EMPTY_FILE
        sizeBytes > MAX_BYTES -> ImportError.TOO_LARGE
        else -> null
    }
}

package com.shiyin.core.data.collection

/**
 * 歌单名的长度上限。
 *
 * 单点定义：仓储校验、备份解码、导入重命名都要用同一个数字。
 * 之前这个 40 散在三处，导入时就会「前 3 个歌单成功、第 4 个抛异常」留下半套数据。
 */
const val MAX_PLAYLIST_NAME_LENGTH = 40

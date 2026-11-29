package com.shiyin.player.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Search
import androidx.compose.ui.graphics.vector.ImageVector
import kotlinx.serialization.Serializable

/**
 * 类型安全路由：每个目的地是一个 @Serializable 类型，参数是数据类字段。
 * 相比字符串路由，参数类型错误会在编译期暴露，而不是在运行时崩溃。
 */
@Serializable
data object LibraryDestination

@Serializable
data object SearchDestination

@Serializable
data object ProfileDestination

@Serializable
data object PlayerDestination

@Serializable
data object AboutDestination

@Serializable
data object AuthDestination

@Serializable
data class PlaylistDetailDestination(val playlistId: Long)

/**
 * 「查看全部」列表：source 取 SongListSource 的枚举名。
 * 用一个目的地承载收藏/最近播放，避免两条几乎相同的路由与页面。
 */
@Serializable
data class SongListDestination(val source: String)

enum class TopLevelDestination(
    val label: String,
    val icon: ImageVector,
    val destination: Any,
) {
    Library("曲库", Icons.Rounded.LibraryMusic, LibraryDestination),
    Search("搜索", Icons.Rounded.Search, SearchDestination),
    Profile("我的", Icons.Rounded.Person, ProfileDestination),
}

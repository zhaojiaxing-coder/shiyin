package com.shiyin.feature.library

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shiyin.core.common.ErrorKind
import com.shiyin.core.common.formatDuration
import com.shiyin.core.common.formatLibrarySummary
import com.shiyin.core.designsystem.component.EmptyState
import com.shiyin.core.designsystem.component.ErrorState
import com.shiyin.core.designsystem.component.LoadingState
import com.shiyin.core.designsystem.component.ShiyinDivider
import com.shiyin.core.model.Song
import com.shiyin.core.model.SongSort

@Composable
fun LibraryRoute(
    hasAudioPermission: Boolean,
    onRequestPermission: () -> Unit,
    onOpenPlayer: () -> Unit,
    onAddToPlaylist: (Song) -> Unit,
    viewModel: LibraryViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    // 授权状态由 false 变 true（含从系统设置返回）时重新订阅：失败过的 Flow 不会自己重连。
    LaunchedEffect(hasAudioPermission) {
        if (hasAudioPermission) viewModel.refresh()
    }

    LibraryScreen(
        state = state,
        onSortChange = viewModel::onSortChange,
        onSongClick = { song ->
            viewModel.onSongClick(song)
            onOpenPlayer()
        },
        onToggleFavorite = viewModel::onToggleFavorite,
        onAddToPlaylist = onAddToPlaylist,
        onRequestPermission = onRequestPermission,
    )
}

@Composable
fun LibraryScreen(
    state: LibraryUiState,
    onSortChange: (SongSort) -> Unit,
    onSongClick: (Song) -> Unit,
    onToggleFavorite: (Song) -> Unit,
    onAddToPlaylist: (Song) -> Unit,
    onRequestPermission: () -> Unit,
) {
    when (state) {
        LibraryUiState.Loading -> LoadingState()

        LibraryUiState.Empty -> EmptyState(
            title = "曲库还是空的",
            message = "把音频文件放进手机存储后会出现在这里。如果你还没授予媒体权限，也可以现在授权。",
            actionLabel = "授予媒体权限",
            onAction = onRequestPermission,
        )

        is LibraryUiState.Failed -> ErrorState(
            title = if (state.kind == ErrorKind.PERMISSION) "没有读取媒体的权限" else "读取曲库失败",
            message = if (state.kind == ErrorKind.PERMISSION) {
                "拾音需要读取本机音频才能建立曲库。权限只用于读取媒体文件，不会上传任何内容。"
            } else {
                "读取时发生错误，请稍后重试。"
            },
            actionLabel = if (state.kind == ErrorKind.PERMISSION) "去授权" else null,
            onAction = if (state.kind == ErrorKind.PERMISSION) onRequestPermission else null,
        )

        is LibraryUiState.Content -> LibraryContent(
            state = state,
            onSortChange = onSortChange,
            onSongClick = onSongClick,
            onToggleFavorite = onToggleFavorite,
            onAddToPlaylist = onAddToPlaylist,
        )
    }
}

@Composable
private fun LibraryContent(
    state: LibraryUiState.Content,
    onSortChange: (SongSort) -> Unit,
    onSongClick: (Song) -> Unit,
    onToggleFavorite: (Song) -> Unit,
    onAddToPlaylist: (Song) -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        LibraryHeader(
            sort = state.sort,
            summary = formatLibrarySummary(state.songs.size, state.totalDurationMs),
            onSortChange = onSortChange,
        )
        ShiyinDivider()

        LazyColumn(modifier = Modifier.fillMaxSize()) {
            items(items = state.songs, key = { it.id }) { song ->
                SongRow(
                    song = song,
                    isFavorite = song.id in state.favoriteIds,
                    onClick = { onSongClick(song) },
                    onToggleFavorite = { onToggleFavorite(song) },
                    onAddToPlaylist = { onAddToPlaylist(song) },
                )
                ShiyinDivider(modifier = Modifier.padding(start = 72.dp))
            }
        }
    }
}

@Composable
private fun LibraryHeader(
    sort: SongSort,
    summary: String,
    onSortChange: (SongSort) -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 8.dp, top = 16.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = "曲库", style = MaterialTheme.typography.headlineSmall)
            Text(
                text = summary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Box {
            IconButton(onClick = { menuExpanded = true }) {
                Icon(
                    imageVector = Icons.Rounded.Sort,
                    contentDescription = "排序方式：${sort.label()}",
                )
            }
            DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                SongSort.entries.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(option.label()) },
                        onClick = {
                            onSortChange(option)
                            menuExpanded = false
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun SongRow(
    song: Song,
    isFavorite: Boolean,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    onAddToPlaylist: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ArtworkPlaceholder(title = song.title)

        Spacer(modifier = Modifier.width(16.dp))

        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = song.title,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${song.artist} · ${song.album}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Text(
            text = formatDuration(song.durationMs),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        IconButton(onClick = onToggleFavorite) {
            Icon(
                imageVector = if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                contentDescription = if (isFavorite) "取消收藏" else "收藏",
                tint = if (isFavorite) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        // 更多操作收进二级菜单：列表项已有收藏按钮，再平铺一个「加入歌单」会挤掉标题。
        Box {
            IconButton(onClick = { menuExpanded = true }) {
                Icon(
                    imageVector = Icons.Rounded.MoreVert,
                    contentDescription = "更多操作",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                DropdownMenuItem(
                    text = { Text("加入歌单") },
                    leadingIcon = { Icon(Icons.Rounded.PlaylistAdd, contentDescription = null) },
                    onClick = {
                        menuExpanded = false
                        onAddToPlaylist()
                    },
                )
            }
        }
    }
}

/**
 * 列表里不做网络封面请求：滚动时逐行发请求既慢又费流量。
 * 用首字 + 主色块占位，真正的封面只在播放页按需拉取一次。
 */
@Composable
private fun ArtworkPlaceholder(title: String) {
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
        contentAlignment = Alignment.Center,
    ) {
        if (title.isBlank()) {
            Icon(
                imageVector = Icons.Rounded.GraphicEq,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
        } else {
            Text(
                text = title.take(1),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

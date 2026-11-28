package com.shiyin.feature.profile

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shiyin.core.common.formatDuration
import com.shiyin.core.designsystem.component.EmptyState
import com.shiyin.core.designsystem.component.LoadingState
import com.shiyin.core.designsystem.component.ShiyinDivider
import com.shiyin.core.model.Song

@Composable
fun SongListRoute(
    onBack: () -> Unit,
    onOpenPlayer: () -> Unit,
    viewModel: SongListViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    SongListScreen(
        state = state,
        onBack = onBack,
        onPlay = { song ->
            viewModel.play(song)
            onOpenPlayer()
        },
        onToggleFavorite = viewModel::toggleFavorite,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SongListScreen(
    state: SongListUiState,
    onBack: () -> Unit,
    onPlay: (Song) -> Unit,
    onToggleFavorite: (Song) -> Unit,
) {
    Scaffold(
        // 外层 Scaffold 已处理系统栏，这里归零避免双倍留白。
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                windowInsets = WindowInsets(0, 0, 0, 0),
                title = { Text(state.source.title) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回")
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            when {
                !state.loaded -> LoadingState()

                state.songs.isEmpty() -> EmptyState(
                    title = if (state.source == SongListSource.FAVORITES) "还没有收藏" else "还没有播放记录",
                    message = if (state.source == SongListSource.FAVORITES) {
                        "在曲库里点歌名右侧的心形即可收藏。"
                    } else {
                        "播放过的歌会按时间倒序出现在这里。"
                    },
                )

                else -> {
                    Text(
                        text = "${state.songs.size} 首",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                    ShiyinDivider()
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        items(items = state.songs, key = { it.id }) { song ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onPlay(song) }
                                    .padding(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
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
                                // 收藏列表里允许直接取消收藏；最近播放列表不提供，避免误触。
                                if (state.source == SongListSource.FAVORITES) {
                                    val isFavorite = song.id in state.favoriteIds
                                    IconButton(onClick = { onToggleFavorite(song) }) {
                                        Icon(
                                            imageVector = if (isFavorite) {
                                                Icons.Rounded.Favorite
                                            } else {
                                                Icons.Rounded.FavoriteBorder
                                            },
                                            contentDescription = if (isFavorite) "取消收藏" else "收藏",
                                            tint = if (isFavorite) {
                                                MaterialTheme.colorScheme.secondary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                        )
                                    }
                                }
                            }
                            ShiyinDivider(modifier = Modifier.padding(start = 16.dp))
                        }
                    }
                }
            }
        }
    }
}

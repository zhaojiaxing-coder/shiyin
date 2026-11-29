package com.shiyin.feature.profile

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shiyin.core.common.formatDuration
import com.shiyin.core.designsystem.component.SectionHeader
import com.shiyin.core.designsystem.component.ShiyinDivider
import com.shiyin.core.data.auth.Account
import com.shiyin.core.datastore.AuthBackend
import com.shiyin.core.datastore.ThemeMode
import com.shiyin.core.model.Playlist
import com.shiyin.core.model.Song

@Composable
fun ProfileRoute(
    onOpenPlayer: () -> Unit,
    onOpenPlaylist: (Long) -> Unit,
    onOpenFavorites: () -> Unit,
    onOpenRecent: () -> Unit,
    onOpenAbout: () -> Unit,
    onOpenAuth: () -> Unit,
    viewModel: ProfileViewModel = hiltViewModel(),
    backupViewModel: BackupViewModel = hiltViewModel(),
    accountViewModel: AccountViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    // SAF：不需要任何存储权限，用户自己选位置（含云盘）。
    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(BACKUP_MIME_TYPE),
    ) { uri -> uri?.let(backupViewModel::export) }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri -> uri?.let(backupViewModel::import) }

    val account by accountViewModel.account.collectAsStateWithLifecycle()
    val backend by accountViewModel.backend.collectAsStateWithLifecycle()

    val serverUploadLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri -> uri?.let(accountViewModel::uploadToServer) }

    // 音频导入：OpenDocument 只筛音频，Android 10+ 写媒体库不需要存储权限。
    val audioImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri -> uri?.let(accountViewModel::import) }

    val accountEvent by accountViewModel.event.collectAsStateWithLifecycle()
    LaunchedEffect(accountEvent) {
        val event = accountEvent ?: return@LaunchedEffect
        val text = when (event) {
            is AccountEvent.Imported -> "已导入：${event.displayName}"
            is AccountEvent.Uploaded -> "已上传到服务器：${event.title}"
            is AccountEvent.Message -> event.text
        }
        Toast.makeText(context, text, Toast.LENGTH_LONG).show()
        accountViewModel.consumeEvent()
    }

    val backupEvent by backupViewModel.event.collectAsStateWithLifecycle()
    LaunchedEffect(backupEvent) {
        val event = backupEvent ?: return@LaunchedEffect
        val text = when (event) {
            is BackupEvent.Done -> event.message
            is BackupEvent.Failed -> event.message
        }
        Toast.makeText(context, text, Toast.LENGTH_LONG).show()
        backupViewModel.consumeEvent()
    }

    ProfileScreen(
        state = state,
        account = account,
        backend = backend,
        onOpenAuth = onOpenAuth,
        onSwitchBackend = {
            accountViewModel.switchBackend(
                if (backend == AuthBackend.REMOTE) AuthBackend.LOCAL else AuthBackend.REMOTE,
            )
        },
        onUploadToServer = { serverUploadLauncher.launch(arrayOf(AUDIO_MIME_TYPE)) },
        onLogout = accountViewModel::logout,
        onImportAudio = { audioImportLauncher.launch(arrayOf(AUDIO_MIME_TYPE)) },
        onOpenFavorites = onOpenFavorites,
        onOpenRecent = onOpenRecent,
        onOpenAbout = onOpenAbout,
        onExportBackup = { exportLauncher.launch(defaultBackupFileName()) },
        onImportBackup = { importLauncher.launch(arrayOf(BACKUP_MIME_TYPE)) },
        onPlayFavorite = { song ->
            viewModel.playFavorite(song)
            onOpenPlayer()
        },
        onPlayRecent = { song ->
            viewModel.playRecent(song)
            onOpenPlayer()
        },
        onOpenPlaylist = onOpenPlaylist,
        onCreatePlaylist = viewModel::createPlaylist,
        onRenamePlaylist = viewModel::renamePlaylist,
        onDeletePlaylist = viewModel::deletePlaylist,
        onThemeModeChange = viewModel::setThemeMode,
        onDynamicColorChange = viewModel::setDynamicColor,
        onNetworkEnrichmentChange = viewModel::setNetworkEnrichment,
    )
}

@Composable
fun ProfileScreen(
    state: ProfileUiState,
    account: Account?,
    backend: AuthBackend,
    onOpenAuth: () -> Unit,
    onSwitchBackend: () -> Unit,
    onUploadToServer: () -> Unit,
    onLogout: () -> Unit,
    onImportAudio: () -> Unit,
    onOpenFavorites: () -> Unit,
    onOpenRecent: () -> Unit,
    onOpenAbout: () -> Unit,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
    onPlayFavorite: (Song) -> Unit,
    onPlayRecent: (Song) -> Unit,
    onOpenPlaylist: (Long) -> Unit,
    onCreatePlaylist: (String) -> Unit,
    onRenamePlaylist: (Long, String) -> Unit,
    onDeletePlaylist: (Long) -> Unit,
    onThemeModeChange: (ThemeMode) -> Unit,
    onDynamicColorChange: (Boolean) -> Unit,
    onNetworkEnrichmentChange: (Boolean) -> Unit,
) {
    var showCreateDialog by remember { mutableStateOf(false) }
    var renamingPlaylist by remember { mutableStateOf<Playlist?>(null) }

    LazyColumn(modifier = Modifier.fillMaxSize()) {
        item {
            Column(modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp)) {
                Text(text = "我的", style = MaterialTheme.typography.headlineSmall)
                Text(
                    text = "收藏、歌单与偏好都只在本地保存",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        item {
            SectionHeader(title = "我的收藏") {
                if (state.favoriteSongs.size > SECTION_PREVIEW) {
                    TextButton(onClick = onOpenFavorites) { Text("查看全部") }
                }
            }
        }
        if (state.favoriteSongs.isEmpty()) {
            item {
                Text(
                    text = "还没有收藏。在曲库里点歌名右侧的心形即可收藏。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        } else {
            items(items = state.favoriteSongs.take(SECTION_PREVIEW), key = { "fav-${it.id}" }) { song ->
                CompactSongRow(song = song, onClick = { onPlayFavorite(song) })
            }
        }

        item {
            SectionHeader(title = "最近播放") {
                if (state.recentSongs.size > SECTION_PREVIEW) {
                    TextButton(onClick = onOpenRecent) { Text("查看全部") }
                }
            }
        }
        if (state.recentSongs.isEmpty()) {
            item {
                Text(
                    text = "还没有播放记录。播放过的歌会按时间倒序出现在这里。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        } else {
            items(items = state.recentSongs.take(SECTION_PREVIEW), key = { "recent-${it.id}" }) { song ->
                RecentSongRow(song = song, onClick = { onPlayRecent(song) })
            }
        }

        item { SectionHeader(title = "我的歌单") }
        items(items = state.playlists, key = { "pl-${it.id}" }) { playlist ->
            PlaylistRow(
                playlist = playlist,
                onClick = { onOpenPlaylist(playlist.id) },
                onRename = { renamingPlaylist = playlist },
                onDelete = { onDeletePlaylist(playlist.id) },
            )
        }
        item {
            TextButton(
                onClick = { showCreateDialog = true },
                modifier = Modifier.padding(start = 8.dp),
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("新建歌单")
            }
        }

        item { ShiyinDivider(modifier = Modifier.padding(vertical = 8.dp)) }
        item { SectionHeader(title = "账号") }
        item {
            ActionRow(
                title = if (backend == AuthBackend.REMOTE) "账号来源：服务器" else "账号来源：本机",
                subtitle = "点击切换；切换后需要重新登录对应来源",
                onClick = onSwitchBackend,
            )
        }
        if (account == null) {
            item {
                ActionRow(
                    title = "登录 / 注册",
                    subtitle = "本机账号保存在设备；切到服务器后由服务端校验，登录后才能导入音频",
                    onClick = onOpenAuth,
                )
            }
        } else {
            item {
                ActionRow(
                    title = account.username,
                    // 已登录时这一行只展示身份，不跳登录页；切换身份走「退出登录」。
                    subtitle = if (backend == AuthBackend.REMOTE) "已登录 · 服务器账号" else "已登录 · 本机账号",
                    onClick = {},
                )
            }
            item {
                ActionRow(
                    title = "退出登录",
                    subtitle = "歌单与收藏仍保留在本机",
                    onClick = onLogout,
                )
            }
        }
        if (backend == AuthBackend.REMOTE) {
            item {
                ActionRow(
                    title = "上传到服务器",
                    subtitle = "把音频通过 multipart 发到已配置的服务端（需先登录服务器账号）",
                    onClick = onUploadToServer,
                )
            }
        }
        item {
            ActionRow(
                title = "导入音频",
                subtitle = if (account == null) {
                    "需要先登录；支持 mp3 / m4a / flac / ogg / wav"
                } else {
                    "把本地音频复制进系统媒体库，曲库会自动刷新"
                },
                onClick = onImportAudio,
            )
        }

        item { SectionHeader(title = "数据备份") }
        item {
            ActionRow(
                title = "导出备份",
                subtitle = "把收藏与歌单写入一个 JSON 文件，不需要存储权限",
                onClick = onExportBackup,
            )
        }
        item {
            ActionRow(
                title = "导入备份",
                subtitle = "从 JSON 文件恢复；重名歌单会追加「（导入）」，不覆盖原歌单",
                onClick = onImportBackup,
            )
        }

        item { SectionHeader(title = "外观") }
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ThemeMode.entries.forEach { mode ->
                    FilterChip(
                        selected = state.themeMode == mode,
                        onClick = { onThemeModeChange(mode) },
                        label = { Text(mode.label()) },
                    )
                }
            }
        }
        item {
            SettingSwitchRow(
                title = "跟随壁纸取色",
                subtitle = "Android 12 及以上生效，优先使用系统动态配色",
                checked = state.dynamicColor,
                onCheckedChange = onDynamicColorChange,
            )
        }

        item { SectionHeader(title = "在线补全") }
        item {
            SettingSwitchRow(
                title = "联网获取封面与歌词",
                subtitle = "仅发送歌曲名与歌手名到公开接口；关闭后完全离线运行",
                checked = state.networkEnrichment,
                onCheckedChange = onNetworkEnrichmentChange,
            )
        }

        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenAbout)
                    .padding(16.dp),
            ) {
                Text(text = "关于拾音", style = MaterialTheme.typography.titleSmall)
                Text(
                    text = "版本 0.1.0 · MIT · 开源许可、技术栈与本机数据说明",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }

    if (showCreateDialog) {
        PlaylistNameDialog(
            title = "新建歌单",
            initialName = "",
            onConfirm = { name ->
                onCreatePlaylist(name)
                showCreateDialog = false
            },
            onDismiss = { showCreateDialog = false },
        )
    }

    renamingPlaylist?.let { playlist ->
        PlaylistNameDialog(
            title = "重命名歌单",
            initialName = playlist.name,
            onConfirm = { newName ->
                onRenamePlaylist(playlist.id, newName)
                renamingPlaylist = null
            },
            onDismiss = { renamingPlaylist = null },
        )
    }
}

@Composable
private fun CompactSongRow(song: Song, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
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
                text = song.artist,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
        Text(
            text = formatDuration(song.durationMs),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** 最近播放比收藏多一个「历史」图标，用来解释这一栏为什么存在。 */
@Composable
private fun RecentSongRow(song: Song, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Rounded.History,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = song.title,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = song.artist,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
        Text(
            text = formatDuration(song.durationMs),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun PlaylistRow(
    playlist: Playlist,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Rounded.QueueMusic,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
        )
        Spacer(modifier = Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = playlist.name, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = "${playlist.songCount} 首",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = onRename) {
            Icon(
                imageVector = Icons.Rounded.Edit,
                contentDescription = "重命名歌单 ${playlist.name}",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = onDelete) {
            Icon(
                imageVector = Icons.Rounded.DeleteOutline,
                contentDescription = "删除歌单 ${playlist.name}",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ActionRow(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Text(text = title, style = MaterialTheme.typography.bodyLarge)
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
fun PlaylistNameDialog(
    title: String,
    initialName: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf(initialName) }
    val trimmed = name.trim()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                label = { Text("歌单名") },
                isError = trimmed.length > MAX_NAME_LENGTH,
                supportingText = { Text("${trimmed.length}/$MAX_NAME_LENGTH") },
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(trimmed) },
                enabled = trimmed.isNotEmpty() && trimmed.length <= MAX_NAME_LENGTH,
            ) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

private fun ThemeMode.label(): String = when (this) {
    ThemeMode.SYSTEM -> "跟随系统"
    ThemeMode.LIGHT -> "浅色"
    ThemeMode.DARK -> "深色"
}

private const val SECTION_PREVIEW = 5
private const val BACKUP_MIME_TYPE = "application/json"
private const val AUDIO_MIME_TYPE = "audio/*"

/** 默认文件名带日期，避免用户多次导出时互相覆盖（SAF 不覆盖已有文件）。 */
private fun defaultBackupFileName(): String =
    "shiyin-backup-${java.time.LocalDate.now()}.json"
private const val MAX_NAME_LENGTH = 40

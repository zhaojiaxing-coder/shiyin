package com.shiyin.player

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.shiyin.core.datastore.ThemeMode
import com.shiyin.core.designsystem.theme.ShiyinTheme
import com.shiyin.core.model.Song
import com.shiyin.feature.about.AboutRoute
import com.shiyin.feature.auth.AuthRoute
import com.shiyin.feature.library.LibraryRoute
import com.shiyin.feature.player.MiniPlayer
import com.shiyin.feature.player.PlayerRoute
import com.shiyin.feature.profile.PlaylistDetailRoute
import com.shiyin.feature.profile.ProfileRoute
import com.shiyin.feature.profile.SongListRoute
import com.shiyin.feature.profile.SongListSource
import com.shiyin.feature.search.SearchRoute
import com.shiyin.player.navigation.AboutDestination
import com.shiyin.player.navigation.AuthDestination
import com.shiyin.player.navigation.LibraryDestination
import com.shiyin.player.navigation.PlaylistDetailDestination
import com.shiyin.player.navigation.PlayerDestination
import com.shiyin.player.navigation.ProfileDestination
import com.shiyin.player.navigation.SearchDestination
import com.shiyin.player.navigation.SongListDestination
import com.shiyin.player.navigation.TopLevelDestination
import com.shiyin.player.permission.MediaPermissions
import com.shiyin.player.playlist.AddToPlaylistSheet

@Composable
fun ShiyinApp(viewModel: AppViewModel = hiltViewModel()) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val systemDark = isSystemInDarkTheme()

    // 主题偏好是「三态」而不是布尔：用户选的是跟随系统，就必须继续跟随系统变化。
    val darkTheme = when (settings.themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    ShiyinTheme(darkTheme = darkTheme, dynamicColor = settings.dynamicColor) {
        ShiyinNavHost()
    }
}

@Composable
private fun ShiyinNavHost() {
    val context = LocalContext.current
    val navController = rememberNavController()

    var hasAudioPermission by remember { mutableStateOf(MediaPermissions.hasAudio(context)) }
    var songForPlaylist by remember { mutableStateOf<Song?>(null) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        hasAudioPermission = MediaPermissions.hasAudio(context)
    }

    // 从系统设置返回时重新读一次权限：否则「已授权」会一直停留在失败态。
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        hasAudioPermission = MediaPermissions.hasAudio(context)
    }

    val requestPermission: () -> Unit = remember(permissionLauncher) {
        { permissionLauncher.launch(MediaPermissions.requestable()) }
    }

    // 只在首次进入且未授权时申请一次；被拒绝后由曲库页的引导态再触发，
    // 避免每次回到前台都弹系统对话框（那会被系统判定为骚扰并直接拒绝）。
    LaunchedEffect(Unit) {
        if (!hasAudioPermission) {
            permissionLauncher.launch(MediaPermissions.requestable())
        }
    }

    val backStackEntry by navController.currentBackStackEntryAsState()
    val destination: NavDestination? = backStackEntry?.destination

    val currentTab = destination.currentTab()
    val isPlayerOpen = destination?.hierarchyContains<PlayerDestination>() == true

    Scaffold(
        bottomBar = {
            if (!isPlayerOpen) {
                Column {
                    MiniPlayer(onOpenPlayer = { navController.navigate(PlayerDestination) })
                    NavigationBar {
                        TopLevelDestination.entries.forEach { item ->
                            NavigationBarItem(
                                selected = currentTab == item,
                                onClick = {
                                    navController.navigate(item.destination) {
                                        popUpTo(navController.graph.findStartDestination().id) {
                                            saveState = true
                                        }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = { Icon(item.icon, contentDescription = item.label) },
                                label = { Text(item.label) },
                            )
                        }
                    }
                }
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = LibraryDestination,
            modifier = Modifier.padding(innerPadding),
        ) {
            composable<LibraryDestination> {
                LibraryRoute(
                    hasAudioPermission = hasAudioPermission,
                    onRequestPermission = requestPermission,
                    onOpenPlayer = { navController.navigate(PlayerDestination) },
                    onAddToPlaylist = { song -> songForPlaylist = song },
                )
            }

            composable<SearchDestination> {
                SearchRoute(
                    onOpenPlayer = { navController.navigate(PlayerDestination) },
                    onAddToPlaylist = { song -> songForPlaylist = song },
                )
            }

            composable<ProfileDestination> {
                ProfileRoute(
                    onOpenPlayer = { navController.navigate(PlayerDestination) },
                    onOpenPlaylist = { playlistId ->
                        navController.navigate(PlaylistDetailDestination(playlistId))
                    },
                    onOpenFavorites = {
                        navController.navigate(SongListDestination(SongListSource.FAVORITES.name))
                    },
                    onOpenRecent = {
                        navController.navigate(SongListDestination(SongListSource.RECENT.name))
                    },
                    onOpenAbout = { navController.navigate(AboutDestination) },
                    onOpenAuth = { navController.navigate(AuthDestination) },
                )
            }

            composable<SongListDestination> {
                SongListRoute(
                    onBack = { navController.popBackStack() },
                    onOpenPlayer = { navController.navigate(PlayerDestination) },
                )
            }

            composable<PlaylistDetailDestination> {
                // playlistId 由类型安全路由写入 NavBackStackEntry 的 arguments，
                // Hilt 注入的 SavedStateHandle 会直接拿到它，无需手工透传。
                PlaylistDetailRoute(
                    onBack = { navController.popBackStack() },
                    onOpenPlayer = { navController.navigate(PlayerDestination) },
                )
            }

            composable<AboutDestination> {
                AboutRoute(onBack = { navController.popBackStack() })
            }

            composable<AuthDestination> {
                AuthRoute(
                    onBack = { navController.popBackStack() },
                    onSignedIn = { navController.popBackStack() },
                )
            }

            composable<PlayerDestination> {
                PlayerRoute(onBack = { navController.popBackStack() })
            }
        }
    }

    // 「加入歌单」是跨页面能力：入口在曲库/搜索，装配在 app 层，弹层也只在这里出现一次。
    songForPlaylist?.let { song ->
        AddToPlaylistSheet(
            song = song,
            onDismiss = { songForPlaylist = null },
        )
    }
}

private inline fun <reified T : Any> NavDestination.hierarchyContains(): Boolean =
    hierarchy.any { it.hasRoute<T>() }

private fun NavDestination?.currentTab(): TopLevelDestination? {
    val destination = this ?: return null
    return when {
        destination.hierarchyContains<LibraryDestination>() -> TopLevelDestination.Library
        destination.hierarchyContains<SearchDestination>() -> TopLevelDestination.Search
        destination.hierarchyContains<ProfileDestination>() -> TopLevelDestination.Profile
        else -> null
    }
}

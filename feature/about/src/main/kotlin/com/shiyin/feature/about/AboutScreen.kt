package com.shiyin.feature.about

import android.content.Intent
import android.view.LayoutInflater
import android.widget.TextView
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shiyin.core.designsystem.component.ShiyinDivider

@Composable
fun AboutRoute(
    onBack: () -> Unit,
    viewModel: AboutViewModel = hiltViewModel(),
) {
    val stats by viewModel.stats.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val version = remember(context) {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull().orEmpty().ifBlank { "0.1.0" }
    }

    AboutScreen(
        stats = stats,
        version = version,
        onBack = onBack,
        onOpenLicenses = {
            context.startActivity(Intent(context, LicensesActivity::class.java))
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutScreen(
    stats: AboutStats,
    version: String,
    onBack: () -> Unit,
    onOpenLicenses: () -> Unit,
) {
    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                windowInsets = WindowInsets(0, 0, 0, 0),
                title = { Text("关于拾音") },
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
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            Text(text = "拾音", style = MaterialTheme.typography.headlineMedium)
            Text(
                text = "版本 $version · MIT",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(modifier = Modifier.height(12.dp))

            // Compose -> View：把 XML 布局 inflate 成普通 View，再交给 AndroidView 托管。
            AndroidView(
                factory = { context ->
                    LayoutInflater.from(context).inflate(R.layout.view_stats_card, null)
                },
                update = { view ->
                    view.findViewById<TextView>(R.id.stat_songs_value).text = stats.songs.toString()
                    view.findViewById<TextView>(R.id.stat_favorites_value).text = stats.favorites.toString()
                    view.findViewById<TextView>(R.id.stat_playlists_value).text = stats.playlists.toString()
                },
                modifier = Modifier.fillMaxWidth(),
            )

            Text(
                text = "上面这张统计卡是 XML 布局（view_stats_card.xml），通过 AndroidView 挂载在 Compose 页面里。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(modifier = Modifier.height(8.dp))
            ShiyinDivider()
            Spacer(modifier = Modifier.height(8.dp))

            InfoRow(
                title = "开源许可",
                summary = "RecyclerView + ViewBinding 的独立 Activity",
                onClick = onOpenLicenses,
            )
            InfoRow(
                title = "数据与隐私",
                summary = "曲库、收藏、歌单、历史全部留在本机；联网只发歌曲名与歌手名",
                onClick = null,
            )
            InfoRow(
                title = "技术栈",
                summary = "Kotlin · Compose · XML/View · MVVM · 多模块 · Hilt · Media3 · Room",
                onClick = null,
            )
            InfoRow(
                title = "界面体系",
                summary = "主流程 Compose；关于页统计卡为 XML 嵌入；许可页为 XML 承载 ComposeView",
                onClick = null,
            )

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun InfoRow(
    title: String,
    summary: String,
    onClick: (() -> Unit)?,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = summary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    ShiyinDivider()
}

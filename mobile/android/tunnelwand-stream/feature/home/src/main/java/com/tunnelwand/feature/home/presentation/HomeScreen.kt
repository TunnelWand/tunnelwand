package com.tunnelwand.feature.home.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tunnelwand.feature.home.R
import com.tunnelwand.core.common.formatDuration
import com.tunnelwand.core.common.formatFileSize
import com.tunnelwand.core.model.WatchHistoryItem
import com.tunnelwand.core.designsystem.icon.TwIcons
import com.tunnelwand.core.designsystem.theme.TunnelWandTheme
import com.tunnelwand.core.designsystem.theme.TwBrandColors
import com.tunnelwand.core.designsystem.theme.TwSpacing
import com.tunnelwand.core.model.Server
import com.tunnelwand.core.model.Video
import com.tunnelwand.core.ui.ThumbnailImage
import com.tunnelwand.feature.home.HomeViewModel
import com.tunnelwand.feature.home.ServerStatus

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onNavigateToVideos: () -> Unit,
    onNavigateToMusic: () -> Unit,
    onNavigateToFolders: () -> Unit,
    onNavigateToSearch: () -> Unit,
    onNavigateToRecentlyPlayed: () -> Unit,
    onNavigateToFavorites: () -> Unit,
    onNavigateToPlayer: (String, Long) -> Unit,
    // Connect Hub, to pair again when the desktop stays unreachable.
    onNavigateToConnect: () -> Unit = {},
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val server by viewModel.activeServer.collectAsStateWithLifecycle()
    val status by viewModel.serverStatus.collectAsStateWithLifecycle()
    val continueWatching by viewModel.continueWatching.collectAsStateWithLifecycle()
    val favorites by viewModel.favorites.collectAsStateWithLifecycle()
    val isLoading by viewModel.isLoading.collectAsStateWithLifecycle()
    val thumbnailHeaders by viewModel.thumbnailHeaders.collectAsStateWithLifecycle()

    PullToRefreshBox(
        isRefreshing = isLoading,
        onRefresh = { viewModel.refresh() },
        state = rememberPullToRefreshState(),
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            HomeHeader(
                server = server,
                status = status,
                onRetry = { viewModel.retryServer() },
                onPairAgain = onNavigateToConnect,
            )
            SearchField(onClick = onNavigateToSearch)

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                HomeTile(R.string.tile_videos, TwIcons.Play, "home_tile_videos", onNavigateToVideos)
                HomeTile(R.string.tile_music, TwIcons.VolumeUp, "home_tile_music", onNavigateToMusic)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                HomeTile(
                    label = R.string.section_favorites,
                    icon = TwIcons.FavoriteBorder,
                    tag = "home_tile_favorites",
                    onClick = onNavigateToFavorites,
                    count = favorites.size.takeIf { it > 0 },
                )
                HomeTile(R.string.tile_folders, TwIcons.FolderOutlined, "home_tile_folders", onNavigateToFolders)
            }

            continueWatching.firstOrNull()?.let { item ->
                ContinueCard(
                    item = item,
                    thumbnailHeaders = thumbnailHeaders,
                    onClick = { onNavigateToPlayer(item.videoPath, item.position) },
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(CardShape)
                    .background(MaterialTheme.colorScheme.surface)
                    .clickable(onClick = onNavigateToRecentlyPlayed)
                    .padding(horizontal = 16.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.section_recently_played),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    imageVector = TwIcons.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private val CardShape = RoundedCornerShape(22.dp)

@Composable
private fun HomeHeader(
    server: Server?,
    status: ServerStatus,
    onRetry: () -> Unit,
    onPairAgain: () -> Unit,
) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = server?.name ?: stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Spacer(Modifier.width(12.dp))
            Box(
                Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(
                        if (status == ServerStatus.Online) {
                            TwBrandColors.Copper
                        } else {
                            MaterialTheme.colorScheme.outline
                        },
                    ),
            )
        }
        Text(
            text = stringResource(
                when (status) {
                    ServerStatus.Online -> R.string.status_connected
                    ServerStatus.Checking -> R.string.status_checking
                    ServerStatus.Offline -> R.string.status_offline
                },
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (status == ServerStatus.Offline) {
            Text(
                text = stringResource(R.string.msg_server_offline),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row {
                TextButton(onClick = onRetry) { Text(stringResource(R.string.action_retry)) }
                TextButton(onClick = onPairAgain) { Text(stringResource(R.string.action_pair_again)) }
            }
        }
    }
}

@Composable
private fun SearchField(onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surface)
            .clickable(onClick = onClick)
            .testTag("home_search")
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = TwIcons.Search,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = stringResource(R.string.home_search_hint),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun RowScope.HomeTile(
    label: Int,
    icon: ImageVector,
    tag: String,
    onClick: () -> Unit,
    count: Int? = null,
) {
    Column(
        modifier = Modifier
            .weight(1f)
            .heightIn(min = 104.dp)
            .clip(CardShape)
            .background(MaterialTheme.colorScheme.surface)
            .clickable(onClick = onClick)
            .testTag(tag)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(24.dp),
        )
        Column {
            Text(
                text = stringResource(label),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (count != null) {
                Text(
                    text = count.toString(),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ContinueCard(
    item: WatchHistoryItem,
    thumbnailHeaders: Map<String, String>,
    onClick: () -> Unit,
) {
    val minutesLeft = ((item.duration - item.position).coerceAtLeast(0L) / 60_000L).toInt()
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(7f / 3f)
            .clip(CardShape)
            .clickable(onClick = onClick)
            .testTag("home_continue"),
    ) {
        ThumbnailImage(
            url = item.thumbnailUrl,
            contentDescription = null,
            headers = thumbnailHeaders,
            modifier = Modifier.fillMaxSize(),
        )
        // Keeps the white text readable over any frame.
        Box(
            Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.7f)))),
        )
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.videoName,
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = if (minutesLeft < 1) {
                            stringResource(R.string.continue_almost_done)
                        } else {
                            pluralStringResource(R.plurals.continue_minutes_left, minutesLeft, minutesLeft)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White,
                    )
                }
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(Color.White),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = TwIcons.Play,
                        contentDescription = stringResource(R.string.cd_resume, item.videoName),
                        tint = Color.Black,
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { item.progress.coerceIn(0f, 1f) },
                color = TwBrandColors.Copper,
                trackColor = Color.White.copy(alpha = 0.3f),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecentlyPlayedScreen(
    onBack: () -> Unit,
    onItemClick: (String, Long) -> Unit,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val items by viewModel.recentlyPlayed.collectAsStateWithLifecycle()
    val isLoading by viewModel.isLoading.collectAsStateWithLifecycle()
    val thumbnailHeaders by viewModel.thumbnailHeaders.collectAsStateWithLifecycle()
    val pullToRefreshState = rememberPullToRefreshState()

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0),
        topBar = {
            MediaListTopAppBar(
                title = stringResource(R.string.section_recently_played),
                onBack = onBack,
            )
        },
    ) { innerPadding ->
        PullToRefreshBox(
            isRefreshing = isLoading,
            onRefresh = { viewModel.refresh() },
            state = pullToRefreshState,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            if (items.isEmpty()) {
                EmptyMediaList(text = stringResource(R.string.empty_no_recent_videos))
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(TwSpacing.md),
                    verticalArrangement = Arrangement.spacedBy(TwSpacing.sm),
                ) {
                    items(items, key = { it.videoPath }) { item ->
                        HistoryListItem(
                            item = item,
                            thumbnailHeaders = thumbnailHeaders,
                            onClick = { onItemClick(item.videoPath, item.position) },
                            onRemove = { viewModel.removeRecentlyPlayed(item) },
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FavoritesScreen(
    onBack: () -> Unit,
    onItemClick: (String) -> Unit,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val items by viewModel.favorites.collectAsStateWithLifecycle()
    val isLoading by viewModel.isLoading.collectAsStateWithLifecycle()
    val thumbnailHeaders by viewModel.thumbnailHeaders.collectAsStateWithLifecycle()
    val pullToRefreshState = rememberPullToRefreshState()

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0),
        topBar = {
            MediaListTopAppBar(
                title = stringResource(R.string.section_favorites),
                onBack = onBack,
            )
        },
    ) { innerPadding ->
        PullToRefreshBox(
            isRefreshing = isLoading,
            onRefresh = { viewModel.refresh() },
            state = pullToRefreshState,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            if (items.isEmpty()) {
                EmptyMediaList(text = stringResource(R.string.empty_no_favorites))
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(TwSpacing.md),
                    verticalArrangement = Arrangement.spacedBy(TwSpacing.sm),
                ) {
                    items(items, key = { it.path }) { video ->
                        VideoListItem(
                            video = video,
                            thumbnailHeaders = thumbnailHeaders,
                            onClick = { onItemClick(video.path) },
                            onRemove = { viewModel.removeFavorite(video) },
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MediaListTopAppBar(
    title: String,
    onBack: () -> Unit,
) {
    TopAppBar(
        title = {
            Text(
                text = title,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
        },
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = TwIcons.Back,
                    contentDescription = stringResource(R.string.cd_back),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.background,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            navigationIconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ),
    )
}

@Composable
private fun EmptyMediaList(
    text: String,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = TunnelWandTheme.extendedColors.textMedium,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HistoryListItem(
    item: WatchHistoryItem,
    thumbnailHeaders: Map<String, String>,
    onClick: () -> Unit,
    onRemove: () -> Unit,
) {
    val ext = TunnelWandTheme.extendedColors
    var showMenu by remember { mutableStateOf(false) }

    Box {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surface)
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = { showMenu = true },
                )
                .padding(TwSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ThumbnailImage(
                url = item.thumbnailUrl,
                contentDescription = item.videoName,
                headers = thumbnailHeaders,
                modifier = Modifier
                    .width(104.dp)
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(6.dp)),
            )
            Spacer(Modifier.width(TwSpacing.sm))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.videoName,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(TwSpacing.xxxs))
                Text(
                    text = "${item.position.formatDuration()} / ${item.duration.formatDuration()}",
                    style = MaterialTheme.typography.labelSmall,
                    color = ext.textMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = { showMenu = true }) {
                Icon(
                    imageVector = TwIcons.MoreVert,
                    contentDescription = stringResource(R.string.cd_more_options_for, item.videoName),
                    tint = ext.textMedium,
                )
            }
        }
        RecentItemMenu(
            expanded = showMenu,
            onDismiss = { showMenu = false },
            onRemove = {
                showMenu = false
                onRemove()
            },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun VideoListItem(
    video: Video,
    thumbnailHeaders: Map<String, String>,
    onClick: () -> Unit,
    onRemove: (() -> Unit)? = null,
) {
    val ext = TunnelWandTheme.extendedColors
    var showMenu by remember { mutableStateOf(false) }

    Box {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surface)
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = onRemove?.let { { showMenu = true } },
                )
                .padding(TwSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ThumbnailImage(
                url = video.thumbnailUrl,
                contentDescription = video.name,
                headers = thumbnailHeaders,
                modifier = Modifier
                    .width(104.dp)
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(6.dp)),
            )
            Spacer(Modifier.width(TwSpacing.sm))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = video.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(TwSpacing.xxxs))
                Text(
                    text = listOf(
                        video.duration.takeIf { it > 0L }?.formatDuration(),
                        video.size.takeIf { it > 0L }?.formatFileSize(),
                    ).filterNotNull().joinToString(" · ").ifBlank { stringResource(R.string.label_favorite_fallback) },
                    style = MaterialTheme.typography.labelSmall,
                    color = ext.textMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (onRemove != null) {
                IconButton(onClick = { showMenu = true }) {
                    Icon(
                        imageVector = TwIcons.MoreVert,
                        contentDescription = stringResource(R.string.cd_more_options_for, video.name),
                        tint = ext.textMedium,
                    )
                }
            }
        }
        if (onRemove != null) {
            RecentItemMenu(
                expanded = showMenu,
                onDismiss = { showMenu = false },
                onRemove = {
                    showMenu = false
                    onRemove()
                },
                label = stringResource(R.string.menu_remove_from_favorites),
            )
        }
    }
}


// ── Row menu ────────────────────────────────────────────────────────────────

@Composable
private fun RecentItemMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    onRemove: () -> Unit,
    label: String = stringResource(R.string.menu_remove_from_recently_played),
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
    ) {
        DropdownMenuItem(
            text = { Text(label) },
            onClick = onRemove,
            leadingIcon = {
                Icon(
                    imageVector = TwIcons.Delete,
                    contentDescription = null,
                )
            },
        )
    }
}

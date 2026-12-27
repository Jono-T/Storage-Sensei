package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.AppControlSort
import com.example.data.DataSourceBadge
import com.example.data.FileEntry
import com.example.data.FolderNode
import com.example.data.FormatUtils
import com.example.data.InstalledAppInfo
import com.example.data.PrimaryStorageBreakdown
import com.example.data.SenseiToolsAnalyzer
import com.example.data.StorageScanResult
import com.example.ui.components.AppIconThumbnail
import com.example.ui.components.BreadcrumbBar
import com.example.ui.components.EmptyFilterState
import com.example.ui.components.FileRowItem
import com.example.ui.screens.tools.AppDetailBottomSheet
import com.example.ui.screens.tools.AppUninstallConfirmDialog
import com.example.ui.theme.LocalSenseiPalette
import com.example.ui.theme.MonoDataLarge
import com.example.ui.theme.MonoDataMedium
import com.example.ui.theme.MonoDataSmall
import com.example.ui.components.SenseiIcons

sealed class StorageContentRoute {
    data object Root : StorageContentRoute()
    data object Apps : StorageContentRoute()
    data class UserFiles(val folderId: String) : StorageContentRoute()
}

enum class StorageContentSort {
    SIZE_DESC,
    NAME_ASC,
    MODIFIED_DESC,
    ITEMS_DESC,
}

private sealed class MixedStorageEntry {
    abstract val key: String
    abstract val name: String
    abstract val sizeBytes: Long
    abstract val lastModified: Long
    abstract val itemCount: Int

    data class FolderEntry(val node: FolderNode) : MixedStorageEntry() {
        override val key: String get() = "d:${node.id}"
        override val name: String get() = node.name
        override val sizeBytes: Long get() = node.totalBytes
        override val lastModified: Long get() = 0L
        override val itemCount: Int get() = node.childFolderIds.size + node.childFileIds.size
    }

    data class SingleFile(val file: FileEntry) : MixedStorageEntry() {
        override val key: String get() = "f:${file.id}"
        override val name: String get() = file.name
        override val sizeBytes: Long get() = file.sizeBytes
        override val lastModified: Long get() = file.lastModified
        override val itemCount: Int get() = 1
    }
}

@Composable
fun StorageContentScreen(
    route: StorageContentRoute,
    breakdown: PrimaryStorageBreakdown?,
    activeResult: StorageScanResult?,
    folderStack: List<String>,
    sortOption: StorageContentSort,
    showHidden: Boolean,
    installedApps: List<InstalledAppInfo>,
    isLoadingApps: Boolean,
    isRefreshing: Boolean,
    shizukuReady: Boolean,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onOpenApps: () -> Unit,
    onOpenUserFiles: () -> Unit,
    onOpenSystemStorage: () -> Unit,
    onScanWholePhone: () -> Unit,
    onNavigateFolder: (String) -> Unit,
    onJumpBreadcrumb: (Int) -> Unit,
    onSelectSort: (StorageContentSort) -> Unit,
    onToggleShowHidden: () -> Unit,
    onInspectFile: (FileEntry) -> Unit,
    onLaunchApp: (String) -> Unit,
    onOpenAppInfo: (String) -> Unit,
    onForceStopApp: (String) -> Unit,
    onClearAppCache: (String) -> Unit,
    onUninstallApp: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler { onBack() }
    val palette = LocalSenseiPalette.current

    val titleText = when (route) {
        StorageContentRoute.Root -> stringResource(R.string.storage_content_header)
        StorageContentRoute.Apps -> stringResource(R.string.content_apps)
        is StorageContentRoute.UserFiles -> stringResource(R.string.content_user_files)
    }
    val subtitleText = when (route) {
        StorageContentRoute.Root -> stringResource(R.string.primary_storage_label)
        StorageContentRoute.Apps -> stringResource(
            R.string.app_control_subtitle_fmt,
            installedApps.size,
            FormatUtils.formatBytes(installedApps.sumOf { it.totalBytes }),
        )
        is StorageContentRoute.UserFiles -> {
            val currentNode = activeResult?.folders?.get(route.folderId)
            if (currentNode != null) {
                val count = currentNode.childFolderIds.size + currentNode.childFileIds.size
                stringResource(
                    R.string.storage_content_items_fmt,
                    FormatUtils.formatBytes(currentNode.totalBytes),
                    count,
                )
            } else {
                stringResource(R.string.primary_storage_label)
            }
        }
    }

    val isBusy = when (route) {
        StorageContentRoute.Root -> isRefreshing
        StorageContentRoute.Apps -> isLoadingApps
        is StorageContentRoute.UserFiles -> isRefreshing
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Shared compact top bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag("storage_content_back_button"),
            ) {
                Icon(
                    Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.cd_back),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = titleText,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitleText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(
                onClick = onRefresh,
                enabled = !isBusy,
                modifier = Modifier.testTag("storage_content_refresh_button"),
            ) {
                if (isBusy) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Icon(
                        Icons.Rounded.Refresh,
                        contentDescription = stringResource(R.string.action_rescan),
                    )
                }
            }
        }

        if (isBusy) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        HorizontalDivider(color = palette.hairline.copy(alpha = 0.6f))

        when (route) {
            StorageContentRoute.Root -> StorageContentRootView(
                breakdown = breakdown,
                activeResult = activeResult,
                onOpenApps = onOpenApps,
                onOpenUserFiles = onOpenUserFiles,
                onOpenSystemStorage = onOpenSystemStorage,
                onNavigateFolder = onNavigateFolder,
            )

            StorageContentRoute.Apps -> StorageContentAppsView(
                apps = installedApps,
                shizukuReady = shizukuReady,
                onLaunchApp = onLaunchApp,
                onOpenAppInfo = onOpenAppInfo,
                onForceStop = onForceStopApp,
                onClearCache = onClearAppCache,
                onUninstallApp = onUninstallApp,
            )

            is StorageContentRoute.UserFiles -> StorageContentUserFilesView(
                folderId = route.folderId,
                activeResult = activeResult,
                folderStack = folderStack,
                sortOption = sortOption,
                showHidden = showHidden,
                onScanWholePhone = onScanWholePhone,
                onNavigateFolder = onNavigateFolder,
                onJumpBreadcrumb = onJumpBreadcrumb,
                onSelectSort = onSelectSort,
                onToggleShowHidden = onToggleShowHidden,
                onInspectFile = onInspectFile,
            )
        }
    }
}

@Composable
private fun StorageContentRootView(
    breakdown: PrimaryStorageBreakdown?,
    activeResult: StorageScanResult?,
    onOpenApps: () -> Unit,
    onOpenUserFiles: () -> Unit,
    onOpenSystemStorage: () -> Unit,
    onNavigateFolder: (String) -> Unit,
) {
    val palette = LocalSenseiPalette.current
    val appsColor = palette.apps
    val userColor = palette.images
    val sysColor = palette.other
    val spotlight = remember(activeResult) {
        activeResult?.let { SenseiToolsAnalyzer.computeMediaSpotlight(it) }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (breakdown != null && breakdown.totalBytes > 0L) {
            item(key = "__summary__") {
                Surface(
                    shape = MaterialTheme.shapes.extraLarge,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, palette.hairline),
                ) {
                    Column(modifier = Modifier.padding(18.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.bytes_used_fmt, FormatUtils.formatBytes(breakdown.usedBytes)),
                                style = MonoDataLarge.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            val badgeLabel = when (breakdown.source) {
                                DataSourceBadge.EXACT_SHIZUKU -> stringResource(R.string.badge_shizuku)
                                DataSourceBadge.USAGE_STATS -> stringResource(R.string.badge_usage_stats)
                                DataSourceBadge.ESTIMATED_LOCAL -> stringResource(R.string.badge_estimate)
                            }
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.primaryContainer,
                            ) {
                                Text(
                                    text = badgeLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = stringResource(
                                R.string.free_space_fmt,
                                FormatUtils.formatBytes(breakdown.freeBytes),
                                FormatUtils.formatBytes(breakdown.totalBytes),
                            ),
                            style = MonoDataSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(10.dp)
                                .clip(CircleShape)
                                .background(palette.subtleFill),
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            val total = breakdown.totalBytes.toFloat().coerceAtLeast(1f)
                            val wApps = (breakdown.appsBytes / total).coerceAtLeast(0f)
                            val wUser = (breakdown.userFilesBytes / total).coerceAtLeast(0f)
                            val wSys = (breakdown.systemDataBytes / total).coerceAtLeast(0f)
                            val wFree = (breakdown.freeBytes / total).coerceAtLeast(0f)
                            if (wApps > 0f) Box(Modifier.weight(wApps).fillMaxHeight().background(appsColor))
                            if (wUser > 0f) Box(Modifier.weight(wUser).fillMaxHeight().background(userColor))
                            if (wSys > 0f) Box(Modifier.weight(wSys).fillMaxHeight().background(sysColor))
                            if (wFree > 0f) Box(Modifier.weight(wFree).fillMaxHeight().background(Color.Transparent))
                        }
                    }
                }
            }
        }

        item(key = "__bucket_apps__") {
            StorageContentBucketRow(
                icon = SenseiIcons.Apps,
                color = appsColor,
                title = stringResource(R.string.content_apps),
                description = stringResource(R.string.content_apps_desc),
                sizeText = breakdown?.let {
                    stringResource(R.string.bytes_used_fmt, FormatUtils.formatBytes(it.appsBytes))
                } ?: "—",
                testTag = "storage_bucket_apps",
                onClick = onOpenApps,
            )
        }
        item(key = "__bucket_user__") {
            StorageContentBucketRow(
                icon = SenseiIcons.FolderOpen,
                color = userColor,
                title = stringResource(R.string.content_user_files),
                description = stringResource(R.string.content_user_files_desc),
                sizeText = breakdown?.let {
                    stringResource(R.string.bytes_used_fmt, FormatUtils.formatBytes(it.userFilesBytes))
                } ?: "—",
                testTag = "storage_bucket_user_files",
                onClick = onOpenUserFiles,
            )
        }
        item(key = "__bucket_system__") {
            StorageContentBucketRow(
                icon = SenseiIcons.Memory,
                color = sysColor,
                title = stringResource(R.string.content_system_data),
                description = stringResource(R.string.content_system_data_desc),
                footnote = stringResource(R.string.storage_content_system_note),
                sizeText = breakdown?.let { FormatUtils.formatBytes(it.systemDataBytes) } ?: "—",
                testTag = "storage_bucket_system_data",
                onClick = onOpenSystemStorage,
            )
        }

        if (spotlight != null && spotlight.items.isNotEmpty()) {
            item(key = "__spotlight_card__") {
                Surface(
                    shape = MaterialTheme.shapes.extraLarge,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, palette.hairline),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp)
                        .testTag("storage_spotlight_card"),
                ) {
                    Column(modifier = Modifier.padding(vertical = 14.dp)) {
                        Text(
                            text = stringResource(R.string.spotlight_header),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        spotlight.items.forEachIndexed { index, stat ->
                            val (icon, tint) = when {
                                stat.folderPath.equals("Download", ignoreCase = true) ->
                                    SenseiIcons.FileDownload to palette.archives
                                stat.folderPath.equals("DCIM", ignoreCase = true) ->
                                    SenseiIcons.Image to palette.images
                                stat.folderPath.startsWith("Android/media/", ignoreCase = true) ->
                                    SenseiIcons.VideoFile to palette.videos
                                else -> SenseiIcons.Folder to palette.folder
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 56.dp)
                                    .clickable {
                                        val targetId = stat.folderId
                                        if (targetId != null) onNavigateFolder(targetId)
                                        else onOpenUserFiles()
                                    }
                                    .padding(horizontal = 16.dp, vertical = 10.dp)
                                    .testTag("storage_spotlight_row_${stat.folderPath}"),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(tint.copy(alpha = 0.14f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = icon,
                                        contentDescription = null,
                                        tint = tint,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stat.label,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val countLabel = stringResource(R.string.spotlight_files_fmt, stat.fileCount)
                                    val subLine = if (!stat.detailText.isNullOrBlank()) {
                                        "$countLabel · ${stat.detailText}"
                                    } else {
                                        countLabel
                                    }
                                    Text(
                                        text = subLine,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = FormatUtils.formatBytes(stat.totalBytes),
                                    style = MonoDataMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = tint,
                                )
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            if (index < spotlight.items.lastIndex) {
                                HorizontalDivider(
                                    color = palette.hairline.copy(alpha = 0.45f),
                                    modifier = Modifier.padding(start = 66.dp, end = 16.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun StorageContentBucketRow(
    icon: ImageVector,
    color: Color,
    title: String,
    description: String,
    sizeText: String,
    testTag: String,
    onClick: () -> Unit,
    footnote: String? = null,
) {
    val palette = LocalSenseiPalette.current
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, palette.hairline),
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(color.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = color,
                    modifier = Modifier.size(22.dp),
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = sizeText,
                        style = MonoDataMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = color,
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                if (footnote != null) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = footnote,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                    )
                }
            }
        }
    }
}

@Composable
private fun StorageContentAppsView(
    apps: List<InstalledAppInfo>,
    shizukuReady: Boolean,
    onLaunchApp: (String) -> Unit,
    onOpenAppInfo: (String) -> Unit,
    onForceStop: (String) -> Unit,
    onClearCache: (String) -> Unit,
    onUninstallApp: (String) -> Unit,
) {
    val palette = LocalSenseiPalette.current
    var search by remember { mutableStateOf("") }
    var showSystem by remember { mutableStateOf(false) }
    var sortOption by remember { mutableStateOf(AppControlSort.SIZE_DESC) }
    var sortMenu by remember { mutableStateOf(false) }
    var selectedApp by remember { mutableStateOf<InstalledAppInfo?>(null) }
    var pendingUninstall by remember { mutableStateOf<InstalledAppInfo?>(null) }

    val filtered = remember(apps, search, showSystem, sortOption) {
        val q = search.trim().lowercase()
        val base = apps.filter { app ->
            (showSystem || !app.isSystemApp) &&
                (q.isEmpty() || app.appLabel.lowercase().contains(q) || app.packageName.lowercase().contains(q))
        }
        when (sortOption) {
            AppControlSort.SIZE_DESC -> base.sortedByDescending { it.totalBytes }
            AppControlSort.CACHE_DESC -> base.sortedByDescending { it.cacheBytes }
            AppControlSort.NAME_ASC -> base.sortedBy { it.appLabel.lowercase() }
            AppControlSort.UPDATED_DESC -> base.sortedByDescending { it.lastUpdatedMillis }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                modifier = Modifier
                    .weight(1f)
                    .testTag("storage_apps_search"),
                placeholder = { Text(stringResource(R.string.search_apps_hint)) },
                leadingIcon = {
                    Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                },
                trailingIcon = {
                    if (search.isNotEmpty()) {
                        IconButton(onClick = { search = "" }) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.action_clear_search),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedBorderColor = palette.hairline,
                ),
            )
            Box {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, palette.hairline),
                    onClick = { sortMenu = true },
                    modifier = Modifier.heightIn(min = 52.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            SenseiIcons.Sort,
                            contentDescription = stringResource(R.string.action_sort),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                    AppControlSort.entries.forEach { opt ->
                        DropdownMenuItem(
                            text = { Text(opt.label) },
                            leadingIcon = {
                                if (opt == sortOption) {
                                    Icon(
                                        Icons.Rounded.Check,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            },
                            onClick = {
                                sortOption = opt
                                sortMenu = false
                            },
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = !showSystem,
                onClick = { showSystem = false },
                label = {
                    Text(stringResource(R.string.app_control_user_apps_fmt, apps.count { !it.isSystemApp }))
                },
            )
            FilterChip(
                selected = showSystem,
                onClick = { showSystem = true },
                label = {
                    Text(stringResource(R.string.app_control_include_system_fmt, apps.size))
                },
            )
        }

        if (!shizukuReady) {
            Text(
                text = stringResource(R.string.app_control_visibility_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }

        HorizontalDivider(color = palette.hairline.copy(alpha = 0.6f))

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 24.dp),
        ) {
            items(filtered, key = { it.packageName }) { app ->
                val total = app.totalBytes.toFloat().coerceAtLeast(1f)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { selectedApp = app }
                        .padding(horizontal = 16.dp, vertical = 11.dp)
                        .testTag("storage_app_row_${app.packageName}"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AppIconThumbnail(packageName = app.packageName, size = 40.dp)
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = app.appLabel,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = app.packageName,
                            style = MonoDataSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = FormatUtils.formatBytes(app.totalBytes),
                            style = MonoDataMedium.copy(fontWeight = FontWeight.SemiBold),
                        )
                        if (app.totalBytes > 0L) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Row(
                                modifier = Modifier
                                    .width(72.dp)
                                    .height(4.dp)
                                    .clip(CircleShape)
                                    .background(palette.subtleFill),
                                horizontalArrangement = Arrangement.spacedBy(1.dp),
                            ) {
                                val codeW = (app.codeBytes / total).coerceAtLeast(0f)
                                val dataW = (app.dataBytes / total).coerceAtLeast(0f)
                                val cacheW = (app.cacheBytes / total).coerceAtLeast(0f)
                                if (codeW > 0f) Box(Modifier.weight(codeW).fillMaxHeight().background(palette.apps))
                                if (dataW > 0f) Box(Modifier.weight(dataW).fillMaxHeight().background(palette.images))
                                if (cacheW > 0f) Box(Modifier.weight(cacheW).fillMaxHeight().background(palette.videos))
                            }
                        }
                    }
                }
                HorizontalDivider(
                    color = palette.hairline.copy(alpha = 0.4f),
                    modifier = Modifier.padding(start = 68.dp),
                )
            }
        }
    }

    selectedApp?.let { app ->
        AppDetailBottomSheet(
            app = app,
            shizukuReady = shizukuReady,
            onDismiss = { selectedApp = null },
            onLaunchApp = onLaunchApp,
            onOpenAppInfo = onOpenAppInfo,
            onForceStop = onForceStop,
            onClearCache = onClearCache,
            onUninstallClick = { target ->
                if (shizukuReady) {
                    pendingUninstall = target
                } else {
                    onUninstallApp(target.packageName)
                }
                selectedApp = null
            },
        )
    }

    pendingUninstall?.let { app ->
        AppUninstallConfirmDialog(
            app = app,
            onConfirm = {
                onUninstallApp(app.packageName)
                pendingUninstall = null
            },
            onDismiss = { pendingUninstall = null },
        )
    }
}

@Composable
private fun StorageContentUserFilesView(
    folderId: String,
    activeResult: StorageScanResult?,
    folderStack: List<String>,
    sortOption: StorageContentSort,
    showHidden: Boolean,
    onScanWholePhone: () -> Unit,
    onNavigateFolder: (String) -> Unit,
    onJumpBreadcrumb: (Int) -> Unit,
    onSelectSort: (StorageContentSort) -> Unit,
    onToggleShowHidden: () -> Unit,
    onInspectFile: (FileEntry) -> Unit,
) {
    val palette = LocalSenseiPalette.current
    if (activeResult == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(24.dp),
            ) {
                EmptyFilterState(
                    icon = SenseiIcons.FolderOpen,
                    title = stringResource(R.string.storage_content_no_scan_title),
                    subtitle = stringResource(R.string.storage_content_no_scan_subtitle),
                )
                Spacer(modifier = Modifier.height(12.dp))
                Button(
                    onClick = onScanWholePhone,
                    modifier = Modifier.heightIn(min = 48.dp),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text(stringResource(R.string.action_scan_folder))
                }
            }
        }
        return
    }

    val currentFolder = activeResult.folders[folderId] ?: activeResult.folders[activeResult.rootFolderId]
    var sortMenu by remember { mutableStateOf(false) }

    val entries = remember(currentFolder, activeResult, sortOption, showHidden) {
        if (currentFolder == null) return@remember emptyList()
        val combined = mutableListOf<MixedStorageEntry>()
        for (subId in currentFolder.childFolderIds) {
            val sub = activeResult.folders[subId] ?: continue
            if (!showHidden && sub.name.startsWith('.')) continue
            combined.add(MixedStorageEntry.FolderEntry(sub))
        }
        for (fileId in currentFolder.childFileIds) {
            val file = activeResult.filesById[fileId] ?: continue
            if (!showHidden && file.name.startsWith('.')) continue
            combined.add(MixedStorageEntry.SingleFile(file))
        }
        when (sortOption) {
            StorageContentSort.SIZE_DESC -> combined.sortedWith(
                compareByDescending<MixedStorageEntry> { it.sizeBytes }.thenBy { it.name.lowercase() }
            )
            StorageContentSort.NAME_ASC -> combined.sortedBy { it.name.lowercase() }
            StorageContentSort.MODIFIED_DESC -> combined.sortedWith(
                compareByDescending<MixedStorageEntry> { it.lastModified }.thenByDescending { it.sizeBytes }
            )
            StorageContentSort.ITEMS_DESC -> combined.sortedWith(
                compareByDescending<MixedStorageEntry> { it.itemCount }.thenByDescending { it.sizeBytes }
            )
        }
    }
    val maxRef = remember(entries) { entries.maxOfOrNull { it.sizeBytes } ?: 0L }

    Column(modifier = Modifier.fillMaxSize()) {
        if (folderStack.isNotEmpty()) {
            BreadcrumbBar(
                stack = folderStack,
                folders = activeResult.folders,
                onJump = onJumpBreadcrumb,
                modifier = Modifier.padding(vertical = 4.dp),
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilterChip(
                selected = showHidden,
                onClick = onToggleShowHidden,
                leadingIcon = {
                    Icon(
                        imageVector = if (showHidden) SenseiIcons.Visibility else SenseiIcons.VisibilityOff,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                },
                label = { Text(stringResource(R.string.storage_content_show_hidden)) },
                modifier = Modifier.testTag("storage_content_hidden_chip"),
            )

            Box {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, palette.hairline),
                    onClick = { sortMenu = true },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            SenseiIcons.Sort,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = when (sortOption) {
                                StorageContentSort.SIZE_DESC -> stringResource(R.string.label_largest_first)
                                StorageContentSort.NAME_ASC -> stringResource(R.string.label_name_asc)
                                StorageContentSort.MODIFIED_DESC -> stringResource(R.string.label_newest_first)
                                StorageContentSort.ITEMS_DESC -> stringResource(R.string.storage_content_sort_items)
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
                DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                    val options = listOf(
                        StorageContentSort.SIZE_DESC to R.string.label_largest_first,
                        StorageContentSort.NAME_ASC to R.string.label_name_asc,
                        StorageContentSort.MODIFIED_DESC to R.string.label_newest_first,
                        StorageContentSort.ITEMS_DESC to R.string.storage_content_sort_items,
                    )
                    options.forEach { (opt, labelRes) ->
                        DropdownMenuItem(
                            text = { Text(stringResource(labelRes)) },
                            leadingIcon = {
                                if (opt == sortOption) {
                                    Icon(
                                        Icons.Rounded.Check,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            },
                            onClick = {
                                onSelectSort(opt)
                                sortMenu = false
                            },
                        )
                    }
                }
            }
        }

        HorizontalDivider(color = palette.hairline.copy(alpha = 0.6f))

        if (entries.isEmpty()) {
            EmptyFilterState(
                icon = SenseiIcons.FolderOpen,
                title = stringResource(R.string.storage_content_empty_folder_title),
                subtitle = stringResource(R.string.storage_content_empty_folder_subtitle),
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                items(entries, key = { it.key }) { entry ->
                    when (entry) {
                        is MixedStorageEntry.FolderEntry -> {
                            val node = entry.node
                            val dominantColor = palette.colorFor(FormatUtils.dominantCategory(node.categoryBytes))
                            val countText = if (entry.itemCount == 1) {
                                stringResource(R.string.storage_content_one_item)
                            } else {
                                stringResource(R.string.storage_content_item_count_fmt, entry.itemCount)
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onNavigateFolder(node.id) }
                                    .padding(horizontal = 16.dp, vertical = 12.dp)
                                    .testTag("storage_dir_row_${node.id}"),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(42.dp)
                                        .clip(RoundedCornerShape(11.dp))
                                        .background(dominantColor.copy(alpha = 0.14f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = SenseiIcons.Folder,
                                        contentDescription = stringResource(R.string.cd_folder_icon),
                                        tint = dominantColor,
                                        modifier = Modifier.size(22.dp),
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = node.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Spacer(modifier = Modifier.height(3.dp))
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = palette.subtleFill,
                                    ) {
                                        Text(
                                            text = stringResource(R.string.storage_content_directory),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = FormatUtils.formatBytes(node.totalBytes),
                                        style = MonoDataMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Text(
                                        text = countText,
                                        style = MonoDataSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }

                        is MixedStorageEntry.SingleFile -> {
                            FileRowItem(
                                file = entry.file,
                                maxReferenceBytes = maxRef,
                                showPath = false,
                                onClick = { onInspectFile(entry.file) },
                            )
                        }
                    }
                    HorizontalDivider(
                        color = palette.hairline.copy(alpha = 0.4f),
                        modifier = Modifier.padding(start = 70.dp),
                    )
                }
            }
        }
    }
}

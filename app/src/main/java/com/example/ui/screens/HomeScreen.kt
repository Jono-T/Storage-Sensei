package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.AutoDelete
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.TrendingDown
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.DataSourceBadge
import com.example.data.FormatUtils
import com.example.data.GrowthSummary
import com.example.data.PrimaryStorageBreakdown
import com.example.data.ScanDelta
import com.example.data.StorageHistoryEntry
import com.example.data.StorageVolumeInfo
import com.example.shizuku.ShizukuConnectionState
import com.example.shizuku.ShizukuStatus
import com.example.ui.SenseiTool
import com.example.ui.components.ShimmerBox
import com.example.ui.components.StorageVolumeCard
import com.example.ui.theme.LocalSenseiPalette
import com.example.ui.theme.MonoDataLarge
import com.example.ui.theme.MonoDataMedium
import com.example.ui.theme.MonoDataSmall

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    primaryStorage: PrimaryStorageBreakdown?,
    isRefreshing: Boolean,
    volumes: List<StorageVolumeInfo>,
    shizukuStatus: ShizukuStatus,
    shizukuBannerDismissed: Boolean,
    hasUsageAccess: Boolean,
    hasAllFilesAccess: Boolean,
    corpseCount: Int,
    junkBytes: Long,
    cacheBytes: Long,
    duplicateWastedBytes: Long,
    installedAppCount: Int,
    scanDelta: ScanDelta? = null,
    storageHistory: List<StorageHistoryEntry> = emptyList(),
    growthSummary7d: GrowthSummary? = null,
    growthSummary30d: GrowthSummary? = null,
    isQuickScanning: Boolean = false,
    quickScanCompletedOnce: Boolean = false,
    isScanningCorpses: Boolean = false,
    isScanningJunk: Boolean = false,
    isScanningCaches: Boolean = false,
    isScanningDuplicates: Boolean = false,
    onQuickScan: () -> Unit = {},
    onShizukuAction: () -> Unit,
    onDismissShizukuBanner: () -> Unit,
    onShowShizukuBanner: () -> Unit,
    onOpenUsageAccess: () -> Unit,
    onScanWholePhone: () -> Unit,
    onRefreshPrimary: () -> Unit,
    onOpenTool: (SenseiTool) -> Unit,
    onOpenStorageContentRoot: () -> Unit,
    onOpenApps: () -> Unit,
    onOpenUserFiles: () -> Unit,
    onOpenSystemStorage: () -> Unit,
    onAnalyzeVolume: (StorageVolumeInfo) -> Unit,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
) {
    val palette = LocalSenseiPalette.current

    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = onRefreshPrimary,
        modifier = modifier.fillMaxSize(),
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 1. Collapsible / dismissible Shizuku status banner
            item(key = "__shizuku_banner__") {
                AnimatedContent(
                    targetState = shizukuBannerDismissed,
                    label = "shizuku_banner_collapse",
                ) { dismissed ->
                    if (dismissed) {
                        ShizukuCollapsedChip(
                            status = shizukuStatus,
                            onExpand = onShowShizukuBanner,
                        )
                    } else {
                        ShizukuStatusCard(
                            status = shizukuStatus,
                            hasUsageAccess = hasUsageAccess,
                            onConnectClick = onShizukuAction,
                            onDismissClick = onDismissShizukuBanner,
                            onUsageAccessClick = onOpenUsageAccess,
                        )
                    }
                }
            }

            // 2. Primary Storage Content card (Apps / User files / System data)
            item(key = "__primary_storage__") {
                PrimaryStorageCard(
                    breakdown = primaryStorage,
                    scanDelta = scanDelta,
                    hasFullAccess = hasAllFilesAccess || shizukuStatus.isReady,
                    onScanWholePhone = onScanWholePhone,
                    onRefresh = onRefreshPrimary,
                    onClickHeader = onOpenStorageContentRoot,
                    onClickApps = onOpenApps,
                    onClickUserFiles = onOpenUserFiles,
                    onClickSystemData = onOpenSystemStorage,
                )
            }

            // 3. Storage Growth History card
            item(key = "__growth_history__") {
                GrowthHistoryCard(
                    history = storageHistory,
                    summary7d = growthSummary7d,
                    summary30d = growthSummary30d,
                )
            }

            // 4. Sensei Tools section header + one-tap Quick Scan button
            item(key = "__tools_hdr__") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp, start = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text(
                            text = stringResource(R.string.tools_header),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (quickScanCompletedOnce && !isQuickScanning) {
                            Text(
                                text = stringResource(R.string.quick_scan_done_hint),
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.audio,
                            )
                        }
                    }
                    FilledTonalButton(
                        onClick = onQuickScan,
                        enabled = !isQuickScanning,
                        modifier = Modifier
                            .heightIn(min = 40.dp)
                            .testTag("home_quick_scan_button"),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    ) {
                        if (isQuickScanning) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(15.dp),
                                strokeWidth = 2.dp,
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.quick_scan_running))
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Speed,
                                contentDescription = null,
                                modifier = Modifier.size(17.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.quick_scan_action))
                        }
                    }
                }
            }

            // 5. All 5 requested Sensei tools (with inline progress during Quick Scan)
            item(key = "__tool_corpse__") {
                ToolRowCard(
                    icon = Icons.Rounded.AutoDelete,
                    accent = palette.videos,
                    title = stringResource(R.string.tool_corpse_finder),
                    subtitle = stringResource(R.string.tool_corpse_finder_desc),
                    badgeText = if (corpseCount > 0) stringResource(R.string.tool_badge_found_fmt, corpseCount) else null,
                    isScanning = isScanningCorpses,
                    testTag = "tool_corpse_finder",
                    onClick = { onOpenTool(SenseiTool.CORPSE_FINDER) },
                )
            }
            item(key = "__tool_system__") {
                ToolRowCard(
                    icon = Icons.Rounded.CleaningServices,
                    accent = palette.documents,
                    title = stringResource(R.string.tool_system_cleaner),
                    subtitle = stringResource(R.string.tool_system_cleaner_desc),
                    badgeText = if (junkBytes > 0L) FormatUtils.formatBytes(junkBytes) else null,
                    isScanning = isScanningJunk,
                    testTag = "tool_system_cleaner",
                    onClick = { onOpenTool(SenseiTool.SYSTEM_CLEANER) },
                )
            }
            item(key = "__tool_app_cleaner__") {
                ToolRowCard(
                    icon = Icons.Rounded.DeleteSweep,
                    accent = palette.apps,
                    title = stringResource(R.string.tool_app_cleaner),
                    subtitle = stringResource(R.string.tool_app_cleaner_desc),
                    badgeText = if (cacheBytes > 0L) FormatUtils.formatBytes(cacheBytes) else null,
                    isScanning = isScanningCaches,
                    testTag = "tool_app_cleaner",
                    onClick = { onOpenTool(SenseiTool.APP_CLEANER) },
                )
            }
            item(key = "__tool_dedup__") {
                ToolRowCard(
                    icon = Icons.Rounded.ContentCopy,
                    accent = palette.archives,
                    title = stringResource(R.string.tool_deduplicator),
                    subtitle = stringResource(R.string.tool_deduplicator_desc),
                    badgeText = if (duplicateWastedBytes > 0L) {
                        stringResource(R.string.tool_badge_dup_fmt, FormatUtils.formatBytes(duplicateWastedBytes))
                    } else null,
                    isScanning = isScanningDuplicates,
                    testTag = "tool_deduplicator",
                    onClick = { onOpenTool(SenseiTool.DEDUPLICATOR) },
                )
            }
            item(key = "__tool_app_control__") {
                ToolRowCard(
                    icon = Icons.Rounded.Apps,
                    accent = palette.audio,
                    title = stringResource(R.string.tool_app_control),
                    subtitle = stringResource(R.string.tool_app_control_desc),
                    badgeText = if (installedAppCount > 0) stringResource(R.string.tool_badge_apps_fmt, installedAppCount) else null,
                    isScanning = false,
                    testTag = "tool_app_control",
                    onClick = { onOpenTool(SenseiTool.APP_CONTROL) },
                )
            }

            // 6. Device volumes strip
            if (volumes.isNotEmpty()) {
                item(key = "__volumes_hdr__") {
                    Text(
                        text = stringResource(R.string.volumes_header),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp, start = 2.dp),
                    )
                }
                item(key = "__volumes_row__") {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        contentPadding = PaddingValues(end = 8.dp),
                    ) {
                        items(volumes, key = { it.id }) { vol ->
                            StorageVolumeCard(
                                volume = vol,
                                onAnalyzeVolume = { onAnalyzeVolume(vol) },
                            )
                        }
                    }
                }
            }

            item(key = "__spacer__") {
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun ShizukuCollapsedChip(
    status: ShizukuStatus,
    onExpand: () -> Unit,
) {
    val palette = LocalSenseiPalette.current
    val accent = when (status.state) {
        ShizukuConnectionState.CONNECTED -> palette.audio
        ShizukuConnectionState.STOPPED -> palette.documents
        ShizukuConnectionState.NOT_INSTALLED -> MaterialTheme.colorScheme.onSurfaceVariant
        else -> MaterialTheme.colorScheme.primary
    }
    val label = when (status.state) {
        ShizukuConnectionState.CONNECTED -> stringResource(R.string.shizuku_connected)
        ShizukuConnectionState.PERMISSION_REQUIRED -> stringResource(R.string.shizuku_permission_needed)
        ShizukuConnectionState.CONNECTING -> stringResource(R.string.shizuku_connecting)
        ShizukuConnectionState.STOPPED -> stringResource(R.string.shizuku_stopped)
        ShizukuConnectionState.NOT_INSTALLED -> stringResource(R.string.shizuku_not_installed)
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onExpand)
            .testTag("shizuku_collapsed_chip"),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, palette.hairline),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(accent),
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = stringResource(R.string.shizuku_show_status),
                tint = palette.textTertiary,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun ShizukuStatusCard(
    status: ShizukuStatus,
    hasUsageAccess: Boolean,
    onConnectClick: () -> Unit,
    onDismissClick: () -> Unit,
    onUsageAccessClick: () -> Unit,
) {
    val palette = LocalSenseiPalette.current
    val isReady = status.isReady
    val accent = when (status.state) {
        ShizukuConnectionState.CONNECTED -> palette.audio
        ShizukuConnectionState.PERMISSION_REQUIRED -> MaterialTheme.colorScheme.primary
        ShizukuConnectionState.CONNECTING -> MaterialTheme.colorScheme.primary
        ShizukuConnectionState.STOPPED -> palette.documents
        ShizukuConnectionState.NOT_INSTALLED -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    val title = when (status.state) {
        ShizukuConnectionState.CONNECTED -> stringResource(R.string.shizuku_connected)
        ShizukuConnectionState.PERMISSION_REQUIRED -> stringResource(R.string.shizuku_permission_needed)
        ShizukuConnectionState.CONNECTING -> stringResource(R.string.shizuku_connecting)
        ShizukuConnectionState.STOPPED -> stringResource(R.string.shizuku_stopped)
        ShizukuConnectionState.NOT_INSTALLED -> stringResource(R.string.shizuku_not_installed)
    }

    val subtitle = when (status.state) {
        ShizukuConnectionState.CONNECTED -> stringResource(R.string.shizuku_connected_desc, status.privilegeLabel)
        ShizukuConnectionState.PERMISSION_REQUIRED -> stringResource(R.string.shizuku_permission_desc)
        ShizukuConnectionState.CONNECTING -> stringResource(R.string.shizuku_connecting_desc)
        ShizukuConnectionState.STOPPED -> stringResource(R.string.shizuku_stopped_desc)
        ShizukuConnectionState.NOT_INSTALLED -> stringResource(R.string.shizuku_not_installed_desc)
    }

    val actionLabel = when (status.state) {
        ShizukuConnectionState.CONNECTED -> null
        ShizukuConnectionState.PERMISSION_REQUIRED -> stringResource(R.string.shizuku_action_authorize)
        ShizukuConnectionState.CONNECTING -> null
        ShizukuConnectionState.STOPPED -> stringResource(R.string.shizuku_action_start)
        ShizukuConnectionState.NOT_INSTALLED -> stringResource(R.string.shizuku_action_get)
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("shizuku_status_card"),
        shape = MaterialTheme.shapes.large,
        color = if (isReady) accent.copy(alpha = if (palette.isDark) 0.12f else 0.08f) else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = 1.dp,
            color = if (isReady) accent.copy(alpha = 0.45f) else palette.hairline,
        ),
    ) {
        Column(modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(accent.copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = when (status.state) {
                            ShizukuConnectionState.CONNECTED -> Icons.Rounded.CheckCircle
                            ShizukuConnectionState.STOPPED -> Icons.Rounded.Warning
                            else -> Icons.Rounded.Terminal
                        },
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (actionLabel != null) {
                    TextButton(
                        onClick = onConnectClick,
                        modifier = Modifier.testTag("shizuku_action_button"),
                    ) {
                        Text(actionLabel)
                    }
                }
                IconButton(
                    onClick = onDismissClick,
                    modifier = Modifier.testTag("shizuku_dismiss_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.shizuku_dismiss),
                        tint = palette.textTertiary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            if (!isReady && !hasUsageAccess) {
                Spacer(modifier = Modifier.height(6.dp))
                HorizontalDivider(
                    color = palette.hairline.copy(alpha = 0.6f),
                    modifier = Modifier.padding(end = 10.dp),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onUsageAccessClick)
                        .padding(top = 8.dp, end = 10.dp)
                        .testTag("usage_access_row"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Shield,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(15.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.usage_access_hint),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun PrimaryStorageCard(
    breakdown: PrimaryStorageBreakdown?,
    scanDelta: ScanDelta?,
    hasFullAccess: Boolean,
    onScanWholePhone: () -> Unit,
    onRefresh: () -> Unit,
    onClickHeader: () -> Unit,
    onClickApps: () -> Unit,
    onClickUserFiles: () -> Unit,
    onClickSystemData: () -> Unit,
) {
    val palette = LocalSenseiPalette.current
    val appsColor = palette.apps
    val userColor = palette.images
    val sysColor = palette.other

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("primary_storage_card"),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, palette.hairline),
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onClickHeader)
                        .testTag("primary_storage_header"),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.storage_content_header),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        if (breakdown != null) {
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
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                    Text(
                        text = stringResource(R.string.primary_storage_label),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(
                    onClick = onRefresh,
                    modifier = Modifier.testTag("refresh_primary_storage"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = stringResource(R.string.action_rescan),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            if (breakdown == null) {
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ShimmerBox(modifier = Modifier.width(120.dp).height(26.dp), cornerRadius = 8.dp)
                    ShimmerBox(modifier = Modifier.width(96.dp).height(14.dp), cornerRadius = 6.dp)
                }
                Spacer(modifier = Modifier.height(12.dp))
                ShimmerBox(modifier = Modifier.fillMaxWidth().height(10.dp), cornerRadius = 5.dp)
                Spacer(modifier = Modifier.height(16.dp))
                repeat(3) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ShimmerBox(modifier = Modifier.size(34.dp), cornerRadius = 9.dp)
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            ShimmerBox(modifier = Modifier.width(92.dp).height(14.dp), cornerRadius = 5.dp)
                            Spacer(modifier = Modifier.height(6.dp))
                            ShimmerBox(modifier = Modifier.fillMaxWidth(0.85f).height(10.dp), cornerRadius = 4.dp)
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        ShimmerBox(modifier = Modifier.width(56.dp).height(14.dp), cornerRadius = 5.dp)
                    }
                }
            } else if (breakdown.totalBytes > 0L) {
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom,
                ) {
                    Text(
                        text = stringResource(R.string.bytes_used_fmt, FormatUtils.formatBytes(breakdown.usedBytes)),
                        style = MonoDataLarge.copy(
                            fontSize = MaterialTheme.typography.headlineSmall.fontSize,
                            fontWeight = FontWeight.Bold,
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(
                            R.string.free_space_fmt,
                            FormatUtils.formatBytes(breakdown.freeBytes),
                            FormatUtils.formatBytes(breakdown.totalBytes),
                        ),
                        style = MonoDataSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Animated 3-segment Storage Content Bar
                val total = breakdown.totalBytes.toFloat().coerceAtLeast(1f)
                val wApps by animateFloatAsState(
                    targetValue = (breakdown.appsBytes / total).coerceAtLeast(0.001f),
                    animationSpec = spring(stiffness = Spring.StiffnessLow),
                    label = "primary_bar_apps",
                )
                val wUser by animateFloatAsState(
                    targetValue = (breakdown.userFilesBytes / total).coerceAtLeast(0.001f),
                    animationSpec = spring(stiffness = Spring.StiffnessLow),
                    label = "primary_bar_user",
                )
                val wSys by animateFloatAsState(
                    targetValue = (breakdown.systemDataBytes / total).coerceAtLeast(0.001f),
                    animationSpec = spring(stiffness = Spring.StiffnessLow),
                    label = "primary_bar_sys",
                )
                val wFree by animateFloatAsState(
                    targetValue = (breakdown.freeBytes / total).coerceAtLeast(0.001f),
                    animationSpec = spring(stiffness = Spring.StiffnessLow),
                    label = "primary_bar_free",
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(10.dp)
                        .clip(CircleShape)
                        .background(palette.subtleFill),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    if (breakdown.appsBytes > 0L) Box(Modifier.weight(wApps).fillMaxHeight().background(appsColor))
                    if (breakdown.userFilesBytes > 0L) Box(Modifier.weight(wUser).fillMaxHeight().background(userColor))
                    if (breakdown.systemDataBytes > 0L) Box(Modifier.weight(wSys).fillMaxHeight().background(sysColor))
                    if (breakdown.freeBytes > 0L) Box(Modifier.weight(wFree).fillMaxHeight().background(Color.Transparent))
                }

                if (scanDelta != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    val isGrowth = scanDelta.bytesDelta > 0L
                    val deltaLabel = if (scanDelta.bytesDelta == 0L) {
                        stringResource(R.string.scan_delta_unchanged)
                    } else {
                        val sign = if (isGrowth) "+" else "-"
                        stringResource(
                            R.string.scan_delta_fmt,
                            "$sign${FormatUtils.formatBytes(kotlin.math.abs(scanDelta.bytesDelta))}",
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (isGrowth) palette.videos.copy(alpha = 0.12f) else palette.audio.copy(alpha = 0.12f),
                    ) {
                        Text(
                            text = deltaLabel,
                            style = MonoDataSmall,
                            color = if (isGrowth) palette.videos else palette.audio,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                HorizontalDivider(color = palette.hairline.copy(alpha = 0.6f))

                StorageContentRow(
                    icon = Icons.Rounded.Apps,
                    color = appsColor,
                    title = stringResource(R.string.content_apps),
                    description = stringResource(R.string.content_apps_desc),
                    sizeText = stringResource(R.string.bytes_used_fmt, FormatUtils.formatBytes(breakdown.appsBytes)),
                    onClick = onClickApps,
                )
                HorizontalDivider(color = palette.hairline.copy(alpha = 0.45f), modifier = Modifier.padding(start = 48.dp))
                StorageContentRow(
                    icon = Icons.Rounded.FolderOpen,
                    color = userColor,
                    title = stringResource(R.string.content_user_files),
                    description = stringResource(R.string.content_user_files_desc),
                    sizeText = stringResource(R.string.bytes_used_fmt, FormatUtils.formatBytes(breakdown.userFilesBytes)),
                    onClick = onClickUserFiles,
                )
                HorizontalDivider(color = palette.hairline.copy(alpha = 0.45f), modifier = Modifier.padding(start = 48.dp))
                StorageContentRow(
                    icon = Icons.Rounded.Memory,
                    color = sysColor,
                    title = stringResource(R.string.content_system_data),
                    description = stringResource(R.string.content_system_data_desc),
                    sizeText = FormatUtils.formatBytes(breakdown.systemDataBytes),
                    onClick = onClickSystemData,
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
            Button(
                onClick = onScanWholePhone,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("home_scan_whole_phone_button"),
                shape = RoundedCornerShape(12.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.FolderOpen,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (hasFullAccess) {
                        stringResource(R.string.action_scan_folder)
                    } else {
                        stringResource(R.string.action_grant_and_scan_phone)
                    },
                )
            }
        }
    }
}

@Composable
private fun StorageContentRow(
    icon: ImageVector,
    color: Color,
    title: String,
    description: String,
    sizeText: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(color.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(18.dp),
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
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = sizeText,
                    style = MonoDataMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = color,
                )
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun GrowthHistoryCard(
    history: List<StorageHistoryEntry>,
    summary7d: GrowthSummary?,
    summary30d: GrowthSummary?,
) {
    val palette = LocalSenseiPalette.current
    var selectedPeriodDays by remember { mutableIntStateOf(7) }
    val activeSummary = if (selectedPeriodDays == 7) summary7d else summary30d
    val chartCd = stringResource(R.string.growth_chart_a11y)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("growth_history_card"),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, palette.hairline),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.growth_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = selectedPeriodDays == 7,
                        onClick = { selectedPeriodDays = 7 },
                        label = { Text(stringResource(R.string.growth_7d)) },
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.testTag("growth_period_7d"),
                    )
                    FilterChip(
                        selected = selectedPeriodDays == 30,
                        onClick = { selectedPeriodDays = 30 },
                        label = { Text(stringResource(R.string.growth_30d)) },
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.testTag("growth_period_30d"),
                    )
                }
            }

            if (activeSummary == null || history.size < 2) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.growth_empty_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                val delta = activeSummary.totalUsedDeltaBytes
                val isGrowth = delta > 0L
                val isShrink = delta < 0L
                val accent = when {
                    isGrowth -> palette.videos
                    isShrink -> palette.audio
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = if (isShrink) Icons.Rounded.TrendingDown else Icons.Rounded.TrendingUp,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (delta == 0L) {
                                stringResource(R.string.growth_no_change)
                            } else {
                                val sign = if (isGrowth) "+" else "-"
                                "$sign${FormatUtils.formatBytes(kotlin.math.abs(delta))}"
                            },
                            style = MonoDataMedium.copy(fontWeight = FontWeight.Bold),
                            color = accent,
                        )
                    }
                    Text(
                        text = stringResource(
                            R.string.growth_baseline_fmt,
                            FormatUtils.formatDate(activeSummary.baselineTimestampMillis),
                        ),
                        style = MonoDataSmall,
                        color = palette.textTertiary,
                    )
                }

                // Sparkline trend chart
                val points = remember(history, selectedPeriodDays) {
                    val cutoff = System.currentTimeMillis() - selectedPeriodDays * 24L * 60L * 60L * 1000L
                    val filtered = history.filter { it.timestampMillis >= cutoff }
                    if (filtered.size >= 2) filtered else history.takeLast(12)
                }
                if (points.size >= 2) {
                    val lineColor = MaterialTheme.colorScheme.primary
                    Spacer(modifier = Modifier.height(10.dp))
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp)
                            .semantics { contentDescription = chartCd },
                    ) {
                        val minUsed = points.minOf { it.usedBytes }.toFloat()
                        val maxUsed = points.maxOf { it.usedBytes }.toFloat()
                        val range = (maxUsed - minUsed).coerceAtLeast(1f)
                        val padY = 6.dp.toPx()
                        val usableH = (size.height - padY * 2f).coerceAtLeast(1f)
                        val stepX = size.width / (points.size - 1).coerceAtLeast(1)

                        val linePath = Path()
                        val fillPath = Path()
                        points.forEachIndexed { idx, entry ->
                            val x = idx * stepX
                            val norm = (entry.usedBytes.toFloat() - minUsed) / range
                            val y = padY + (1f - norm) * usableH
                            if (idx == 0) {
                                linePath.moveTo(x, y)
                                fillPath.moveTo(x, size.height)
                                fillPath.lineTo(x, y)
                            } else {
                                linePath.lineTo(x, y)
                                fillPath.lineTo(x, y)
                            }
                            if (idx == points.lastIndex) {
                                fillPath.lineTo(x, size.height)
                                fillPath.close()
                            }
                        }
                        drawPath(
                            path = fillPath,
                            brush = Brush.verticalGradient(
                                colors = listOf(lineColor.copy(alpha = 0.24f), Color.Transparent),
                            ),
                        )
                        drawPath(
                            path = linePath,
                            color = lineColor,
                            style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                        )
                        val lastNorm = (points.last().usedBytes.toFloat() - minUsed) / range
                        val lastY = padY + (1f - lastNorm) * usableH
                        drawCircle(
                            color = lineColor,
                            radius = 3.5.dp.toPx(),
                            center = Offset(size.width, lastY),
                        )
                    }
                }

                // Top changed categories/apps
                val topCatDeltas = activeSummary.categoryDeltas.entries
                    .filter { it.value != 0L }
                    .sortedByDescending { kotlin.math.abs(it.value) }
                    .take(3)
                val topAppDeltas = activeSummary.topAppDeltas
                    .filter { it.second != 0L }
                    .take(3)
                if (topCatDeltas.isNotEmpty() || topAppDeltas.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    HorizontalDivider(color = palette.hairline.copy(alpha = 0.5f))
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.growth_top_changes),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    topCatDeltas.forEach { (cat, catDelta) ->
                        val sign = if (catDelta > 0L) "+" else "-"
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = stringResource(cat.labelRes),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "$sign${FormatUtils.formatBytes(kotlin.math.abs(catDelta))}",
                                style = MonoDataSmall,
                                color = if (catDelta > 0L) palette.videos else palette.audio,
                            )
                        }
                    }
                    topAppDeltas.forEach { (app, appDelta) ->
                        val sign = if (appDelta > 0L) "+" else "-"
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = app.label,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "$sign${FormatUtils.formatBytes(kotlin.math.abs(appDelta))}",
                                style = MonoDataSmall,
                                color = if (appDelta > 0L) palette.videos else palette.audio,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ToolRowCard(
    icon: ImageVector,
    accent: Color,
    title: String,
    subtitle: String,
    badgeText: String?,
    isScanning: Boolean,
    testTag: String,
    onClick: () -> Unit,
) {
    val palette = LocalSenseiPalette.current
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .clickable(onClick = onClick)
            .testTag(testTag),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, palette.hairline),
    ) {
        Column {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(accent.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = title,
                        tint = accent,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = if (isScanning) stringResource(R.string.quick_scan_status_running) else subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isScanning) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (badgeText != null && !isScanning) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = accent.copy(alpha = 0.14f),
                    ) {
                        Text(
                            text = badgeText,
                            style = MonoDataSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = accent,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
                Spacer(modifier = Modifier.width(4.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = palette.textTertiary,
                    modifier = Modifier.size(18.dp),
                )
            }
            if (isScanning) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth().height(3.dp),
                    color = accent,
                    trackColor = accent.copy(alpha = 0.15f),
                )
            }
        }
    }
}

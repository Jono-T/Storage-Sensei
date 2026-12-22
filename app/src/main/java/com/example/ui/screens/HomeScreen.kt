package com.example.ui.screens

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.AutoDelete
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import com.example.data.DataSourceBadge
import com.example.data.FormatUtils
import com.example.data.PrimaryStorageBreakdown
import com.example.data.StorageVolumeInfo
import com.example.shizuku.ShizukuConnectionState
import com.example.shizuku.ShizukuStatus
import com.example.ui.SenseiTool
import com.example.ui.components.StorageVolumeCard
import com.example.ui.theme.LocalSenseiPalette
import com.example.ui.theme.MonoDataLarge
import com.example.ui.theme.MonoDataMedium
import com.example.ui.theme.MonoDataSmall

@Composable
fun HomeScreen(
    primaryStorage: PrimaryStorageBreakdown?,
    volumes: List<StorageVolumeInfo>,
    shizukuStatus: ShizukuStatus,
    hasUsageAccess: Boolean,
    hasAllFilesAccess: Boolean,
    corpseCount: Int,
    junkBytes: Long,
    cacheBytes: Long,
    duplicateWastedBytes: Long,
    installedAppCount: Int,
    onShizukuAction: () -> Unit,
    onOpenUsageAccess: () -> Unit,
    onScanWholePhone: () -> Unit,
    onRefreshPrimary: () -> Unit,
    onOpenTool: (SenseiTool) -> Unit,
    onOpenUserFiles: () -> Unit,
    onOpenSystemStorage: () -> Unit,
    onAnalyzeVolume: (StorageVolumeInfo) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalSenseiPalette.current

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // 1. Shizuku compact status pill card
        item(key = "__shizuku_banner__") {
            ShizukuStatusCard(
                status = shizukuStatus,
                hasUsageAccess = hasUsageAccess,
                onConnectClick = onShizukuAction,
                onUsageAccessClick = onOpenUsageAccess,
            )
        }

        // 2. Primary Storage Content card (Apps / User files / System data)
        item(key = "__primary_storage__") {
            PrimaryStorageCard(
                breakdown = primaryStorage,
                hasFullAccess = hasAllFilesAccess || shizukuStatus.isReady,
                onScanWholePhone = onScanWholePhone,
                onRefresh = onRefreshPrimary,
                onClickApps = { onOpenTool(SenseiTool.APP_CONTROL) },
                onClickUserFiles = onOpenUserFiles,
                onClickSystemData = onOpenSystemStorage,
            )
        }

        // 3. Sensei Tools section header
        item(key = "__tools_hdr__") {
            Text(
                text = stringResource(R.string.tools_header),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp, start = 2.dp),
            )
        }

        // 4. All 5 requested Sensei tools
        item(key = "__tool_corpse__") {
            ToolRowCard(
                icon = Icons.Rounded.AutoDelete,
                accent = palette.videos,
                title = stringResource(R.string.tool_corpse_finder),
                subtitle = stringResource(R.string.tool_corpse_finder_desc),
                badgeText = if (corpseCount > 0) "$corpseCount found" else null,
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
                badgeText = if (duplicateWastedBytes > 0L) "${FormatUtils.formatBytes(duplicateWastedBytes)} dup" else null,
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
                badgeText = if (installedAppCount > 0) "$installedAppCount apps" else null,
                testTag = "tool_app_control",
                onClick = { onOpenTool(SenseiTool.APP_CONTROL) },
            )
        }

        // 5. Device volumes strip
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

@Composable
private fun ShizukuStatusCard(
    status: ShizukuStatus,
    hasUsageAccess: Boolean,
    onConnectClick: () -> Unit,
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
        ShizukuConnectionState.CONNECTED -> "Shizuku Connected"
        ShizukuConnectionState.PERMISSION_REQUIRED -> "Shizuku Permission Needed"
        ShizukuConnectionState.CONNECTING -> "Connecting to Shizuku…"
        ShizukuConnectionState.STOPPED -> "Shizuku Stopped"
        ShizukuConnectionState.NOT_INSTALLED -> "Shizuku Not Installed"
    }

    val subtitle = when (status.state) {
        ShizukuConnectionState.CONNECTED -> "${status.privilegeLabel} · Full deep scan enabled"
        ShizukuConnectionState.PERMISSION_REQUIRED -> "Grant access for CorpseFinder, AppCleaner & exact stats"
        ShizukuConnectionState.CONNECTING -> "Binding privileged UserService…"
        ShizukuConnectionState.STOPPED -> "Start Shizuku to unlock full app & orphan folder scans"
        ShizukuConnectionState.NOT_INSTALLED -> "Optional: unlocks Android/data, caches & app controls"
    }

    val actionLabel = when (status.state) {
        ShizukuConnectionState.CONNECTED -> null
        ShizukuConnectionState.PERMISSION_REQUIRED -> "Authorize"
        ShizukuConnectionState.CONNECTING -> null
        ShizukuConnectionState.STOPPED -> "Start"
        ShizukuConnectionState.NOT_INSTALLED -> "Get"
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
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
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
            }
            if (!isReady && !hasUsageAccess) {
                Spacer(modifier = Modifier.height(6.dp))
                HorizontalDivider(color = palette.hairline.copy(alpha = 0.6f))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onUsageAccessClick)
                        .padding(top = 8.dp)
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
                            text = "Or grant Usage Access for exact app sizes",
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
    hasFullAccess: Boolean,
    onScanWholePhone: () -> Unit,
    onRefresh: () -> Unit,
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
                Column(modifier = Modifier.weight(1f)) {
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
                                DataSourceBadge.EXACT_SHIZUKU -> "Shizuku"
                                DataSourceBadge.USAGE_STATS -> "UsageStats"
                                DataSourceBadge.ESTIMATED_LOCAL -> "Estimate"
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

            if (breakdown != null && breakdown.totalBytes > 0L) {
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom,
                ) {
                    Text(
                        text = "${FormatUtils.formatBytes(breakdown.usedBytes)} used",
                        style = MonoDataLarge.copy(
                            fontSize = MaterialTheme.typography.headlineSmall.fontSize,
                            fontWeight = FontWeight.Bold,
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "${FormatUtils.formatBytes(breakdown.freeBytes)} free of ${FormatUtils.formatBytes(breakdown.totalBytes)}",
                        style = MonoDataSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                // 3-segment Storage Content Bar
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

                Spacer(modifier = Modifier.height(14.dp))
                HorizontalDivider(color = palette.hairline.copy(alpha = 0.6f))

                StorageContentRow(
                    icon = Icons.Rounded.Apps,
                    color = appsColor,
                    title = stringResource(R.string.content_apps),
                    description = stringResource(R.string.content_apps_desc),
                    sizeText = "${FormatUtils.formatBytes(breakdown.appsBytes)} used",
                    onClick = onClickApps,
                )
                HorizontalDivider(color = palette.hairline.copy(alpha = 0.45f), modifier = Modifier.padding(start = 48.dp))
                StorageContentRow(
                    icon = Icons.Rounded.FolderOpen,
                    color = userColor,
                    title = stringResource(R.string.content_user_files),
                    description = stringResource(R.string.content_user_files_desc),
                    sizeText = "${FormatUtils.formatBytes(breakdown.userFilesBytes)} used",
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
            androidx.compose.material3.Button(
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
                    text = if (hasFullAccess) "Scan Whole Phone" else "Grant Access & Scan Whole Phone",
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
private fun ToolRowCard(
    icon: ImageVector,
    accent: Color,
    title: String,
    subtitle: String,
    badgeText: String?,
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
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (badgeText != null) {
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
    }
}

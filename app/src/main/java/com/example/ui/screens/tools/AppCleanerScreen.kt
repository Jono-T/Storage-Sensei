package com.example.ui.screens.tools

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.AppCacheItem
import com.example.data.FormatUtils
import com.example.ui.components.AppIconThumbnail
import com.example.ui.components.EmptyFilterState
import com.example.ui.theme.LocalSenseiPalette
import com.example.ui.theme.MonoDataMedium
import com.example.ui.theme.MonoDataSmall

@Composable
fun AppCleanerScreen(
    items: List<AppCacheItem>,
    isScanning: Boolean,
    shizukuReady: Boolean,
    hasUsageAccess: Boolean,
    onBack: () -> Unit,
    onScan: () -> Unit,
    onConnectShizuku: () -> Unit,
    onOpenUsageAccess: () -> Unit,
    onTrimAllCaches: () -> Unit,
    onClearAppCache: (AppCacheItem) -> Unit,
    onOpenAppInfo: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler { onBack() }
    val palette = LocalSenseiPalette.current
    val totalCache = remember(items) { items.sumOf { it.cacheBytes } }

    Column(modifier = modifier.fillMaxSize()) {
        ToolTopBar(
            title = stringResource(R.string.tool_app_cleaner),
            subtitle = stringResource(
                R.string.app_cleaner_subtitle_fmt,
                items.size,
                FormatUtils.formatBytes(totalCache),
            ),
            isBusy = isScanning,
            onBack = onBack,
            onScan = onScan,
        )
        if (isScanning) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())

        if (!shizukuReady && !hasUsageAccess) {
            PermissionHintBanner(
                text = stringResource(R.string.app_cleaner_banner),
                primaryLabel = stringResource(R.string.action_connect_shizuku),
                onPrimary = onConnectShizuku,
                secondaryLabel = stringResource(R.string.action_usage_access),
                onSecondary = onOpenUsageAccess,
            )
        }

        if (items.isNotEmpty()) {
            ActionSummaryBar(
                summary = stringResource(
                    R.string.app_cleaner_summary_fmt,
                    FormatUtils.formatBytes(totalCache),
                ),
                actionLabel = if (shizukuReady) stringResource(R.string.app_cleaner_trim_all) else null,
                onAction = onTrimAllCaches,
                actionTestTag = "app_cleaner_trim_all_button",
            )
        }

        HorizontalDivider(color = palette.hairline.copy(alpha = 0.6f))

        if (items.isEmpty() && !isScanning) {
            EmptyFilterState(
                icon = Icons.Rounded.DeleteSweep,
                title = stringResource(R.string.app_cleaner_empty_title),
                subtitle = if (shizukuReady || hasUsageAccess) {
                    stringResource(R.string.app_cleaner_empty_tidy)
                } else {
                    stringResource(R.string.app_cleaner_empty_perm)
                },
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                items(items, key = { it.packageName }) { item ->
                    val detailLine = if (item.externalCacheBytes > 0L) {
                        stringResource(
                            R.string.app_cleaner_ext_fmt,
                            item.packageName,
                            FormatUtils.formatBytes(item.externalCacheBytes),
                        )
                    } else {
                        stringResource(R.string.app_cleaner_internal_only_fmt, item.packageName)
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenAppInfo(item.packageName) }
                            .padding(horizontal = 16.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AppIconThumbnail(packageName = item.packageName, size = 40.dp)
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                item.appLabel,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                detailLine,
                                style = MonoDataSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = FormatUtils.formatBytes(item.cacheBytes),
                            style = MonoDataMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = palette.apps,
                        )
                        if (shizukuReady && item.externalCacheBytes > 0L) {
                            IconButton(onClick = { onClearAppCache(item) }) {
                                Icon(
                                    Icons.Rounded.DeleteOutline,
                                    contentDescription = stringResource(R.string.cd_clear_external_cache),
                                    tint = palette.apps,
                                )
                            }
                        } else {
                            IconButton(onClick = { onOpenAppInfo(item.packageName) }) {
                                Icon(
                                    Icons.Rounded.Info,
                                    contentDescription = stringResource(R.string.cd_app_info),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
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
    }
}

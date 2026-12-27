package com.example.ui.screens.tools

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.CorpseEntry
import com.example.data.FormatUtils
import com.example.ui.components.EmptyFilterState
import com.example.ui.theme.LocalSenseiPalette
import com.example.ui.theme.MonoDataMedium
import com.example.ui.theme.MonoDataSmall
import com.example.ui.components.SenseiIcons

@Composable
fun CorpseFinderScreen(
    items: List<CorpseEntry>,
    statusMessage: String?,
    isScanning: Boolean,
    shizukuReady: Boolean,
    onBack: () -> Unit,
    onScan: () -> Unit,
    onConnectShizuku: () -> Unit,
    onDeleteItem: (CorpseEntry) -> Unit,
    onDeleteAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler { onBack() }
    val palette = LocalSenseiPalette.current
    val totalBytes = remember(items) { items.sumOf { it.sizeBytes } }
    var pendingDelete by remember { mutableStateOf<CorpseEntry?>(null) }
    var confirmCleanAll by remember { mutableStateOf(false) }

    Column(modifier = modifier.fillMaxSize()) {
        ToolTopBar(
            title = stringResource(R.string.tool_corpse_finder),
            subtitle = if (shizukuReady) {
                stringResource(
                    R.string.corpse_subtitle_fmt,
                    items.size,
                    FormatUtils.formatBytes(totalBytes),
                )
            } else {
                stringResource(R.string.corpse_requires_shizuku_subtitle)
            },
            isBusy = isScanning,
            onBack = onBack,
            onScan = { if (shizukuReady) onScan() else onConnectShizuku() },
        )
        if (isScanning) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())

        if (!shizukuReady) {
            PermissionHintBanner(
                text = stringResource(R.string.corpse_shizuku_banner),
                primaryLabel = stringResource(R.string.action_connect_shizuku),
                onPrimary = onConnectShizuku,
                secondaryLabel = null,
                onSecondary = null,
            )
        } else if (statusMessage != null) {
            PermissionHintBanner(
                text = statusMessage,
                primaryLabel = stringResource(R.string.action_retry_scan),
                onPrimary = onScan,
                secondaryLabel = null,
                onSecondary = null,
            )
        }

        if (shizukuReady && items.isNotEmpty()) {
            ActionSummaryBar(
                summary = stringResource(
                    R.string.corpse_summary_fmt,
                    items.size,
                    FormatUtils.formatBytes(totalBytes),
                ),
                actionLabel = stringResource(R.string.action_clean_all),
                onAction = { confirmCleanAll = true },
                actionTestTag = "corpse_clean_all_button",
            )
        }

        HorizontalDivider(color = palette.hairline.copy(alpha = 0.6f))

        if (items.isEmpty() && !isScanning) {
            EmptyFilterState(
                icon = SenseiIcons.AutoDelete,
                title = if (shizukuReady) {
                    stringResource(R.string.corpse_empty_title)
                } else {
                    stringResource(R.string.corpse_empty_shizuku_title)
                },
                subtitle = if (shizukuReady) {
                    statusMessage ?: stringResource(R.string.corpse_empty_clean)
                } else {
                    stringResource(R.string.corpse_empty_connect)
                },
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                items(items, key = { it.id }) { corpse ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(11.dp))
                                .background(palette.videos.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                SenseiIcons.Folder,
                                contentDescription = null,
                                tint = palette.videos,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                corpse.packageName,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                "${corpse.locationType} · ${corpse.path}",
                                style = MonoDataSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (corpse.lastModifiedMillis > 0L) {
                                Text(
                                    stringResource(
                                        R.string.corpse_last_modified_fmt,
                                        FormatUtils.formatRelativeTime(corpse.lastModifiedMillis),
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = palette.textTertiary,
                                    maxLines = 1,
                                )
                            }
                            if (corpse.largestChildren.isNotEmpty()) {
                                corpse.largestChildren.take(3).forEach { (childName, childBytes) ->
                                    Text(
                                        "• $childName (${FormatUtils.formatBytes(childBytes)})",
                                        style = MonoDataSmall,
                                        color = palette.textTertiary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            FormatUtils.formatBytes(corpse.sizeBytes),
                            style = MonoDataMedium.copy(fontWeight = FontWeight.SemiBold),
                        )
                        IconButton(onClick = { pendingDelete = corpse }) {
                            Icon(
                                SenseiIcons.DeleteOutline,
                                contentDescription = stringResource(R.string.action_delete_file),
                                tint = MaterialTheme.colorScheme.error,
                            )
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

    pendingDelete?.let { corpse ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(stringResource(R.string.corpse_delete_title)) },
            text = {
                Column {
                    Text(
                        stringResource(
                            R.string.corpse_delete_body,
                            corpse.packageName,
                            FormatUtils.formatBytes(corpse.sizeBytes),
                            corpse.locationType,
                        ),
                    )
                    if (corpse.lastModifiedMillis > 0L) {
                        Text(
                            stringResource(
                                R.string.corpse_last_modified_fmt,
                                FormatUtils.formatRelativeTime(corpse.lastModifiedMillis),
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.textTertiary,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                    if (corpse.largestChildren.isNotEmpty()) {
                        Text(
                            stringResource(R.string.corpse_largest_items_label),
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                        corpse.largestChildren.take(3).forEach { (childName, childBytes) ->
                            Text(
                                "• $childName (${FormatUtils.formatBytes(childBytes)})",
                                style = MonoDataSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteItem(corpse)
                        pendingDelete = null
                    },
                ) {
                    Text(
                        stringResource(R.string.action_delete),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    if (confirmCleanAll) {
        AlertDialog(
            onDismissRequest = { confirmCleanAll = false },
            title = { Text(stringResource(R.string.corpse_clean_all_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.corpse_clean_all_body,
                        items.size,
                        FormatUtils.formatBytes(totalBytes),
                    ),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmCleanAll = false
                        onDeleteAll()
                    },
                ) {
                    Text(
                        stringResource(R.string.action_clean_all),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmCleanAll = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

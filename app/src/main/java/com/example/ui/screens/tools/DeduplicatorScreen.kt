package com.example.ui.screens.tools

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Compare
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImagePainter
import coil.compose.rememberAsyncImagePainter
import coil.request.ImageRequest
import com.example.R
import com.example.data.DuplicateGroup
import com.example.data.FileCategory
import com.example.data.FileEntry
import com.example.data.FormatUtils
import com.example.ui.components.EmptyFilterState
import com.example.ui.components.FileThumbnail
import com.example.ui.components.SenseiImageLoader
import com.example.ui.theme.LocalSenseiPalette
import com.example.ui.theme.MonoDataSmall

private enum class DedupSelectionRule {
    KEEP_NEWEST,
    KEEP_OLDEST,
    PREFER_DCIM,
}

private fun pickKeptFileForRule(files: List<FileEntry>, rule: DedupSelectionRule): FileEntry? {
    if (files.isEmpty()) return null
    return when (rule) {
        DedupSelectionRule.KEEP_NEWEST -> files.maxByOrNull { it.lastModified }
        DedupSelectionRule.KEEP_OLDEST -> files.minWithOrNull(
            compareBy<FileEntry> { if (it.lastModified > 0L) it.lastModified else Long.MAX_VALUE }
                .thenBy { it.relativePath.lowercase() }
        )
        DedupSelectionRule.PREFER_DCIM -> files.maxWithOrNull(
            compareBy<FileEntry> {
                val p = it.relativePath.lowercase()
                when {
                    p.startsWith("dcim/") || p.contains("/dcim/") -> 3
                    p.startsWith("pictures/") || p.contains("/pictures/") -> 2
                    p.startsWith("movies/") || p.contains("/movies/") -> 2
                    p.startsWith("download/") || p.contains("/download/") -> 0
                    else -> 1
                }
            }.thenBy { it.lastModified }
        )
    }
}

@Composable
fun DeduplicatorScreen(
    groups: List<DuplicateGroup>,
    skippedCount: Int,
    skippedShizukuCount: Int,
    isScanning: Boolean,
    progressProcessed: Int,
    progressTotal: Int,
    hasSafScan: Boolean,
    onBack: () -> Unit,
    onScan: () -> Unit,
    onCancelScan: () -> Unit,
    onPickFolder: () -> Unit,
    onInspectFile: (FileEntry) -> Unit,
    onDeleteDuplicate: (FileEntry) -> Unit,
    onDeleteDuplicatesBatch: (List<FileEntry>) -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler { onBack() }
    val palette = LocalSenseiPalette.current
    val totalWasted = remember(groups) { groups.sumOf { it.wastedBytes } }
    var activeRule by remember { mutableStateOf<DedupSelectionRule?>(null) }
    var keptIdByGroup by remember(groups) {
        mutableStateOf(groups.associate { it.hashKey to it.files.firstOrNull()?.id })
    }
    var pendingDelete by remember { mutableStateOf<FileEntry?>(null) }
    var confirmDeleteAll by remember { mutableStateOf(false) }
    var compareGroup by remember { mutableStateOf<DuplicateGroup?>(null) }

    val applyRule: (DedupSelectionRule) -> Unit = { rule ->
        activeRule = rule
        keptIdByGroup = groups.associate { group ->
            group.hashKey to pickKeptFileForRule(group.files, rule)?.id
        }
    }

    val nonKeptDeletable = remember(groups, keptIdByGroup) {
        groups.flatMap { group ->
            val keptId = keptIdByGroup[group.hashKey] ?: group.files.firstOrNull()?.id
            group.files.filter { it.id != keptId && it.canDelete }
        }
    }
    val nonKeptBytes = remember(nonKeptDeletable) {
        nonKeptDeletable.sumOf { it.sizeBytes }
    }

    Column(modifier = modifier.fillMaxSize()) {
        ToolTopBar(
            title = stringResource(R.string.tool_deduplicator),
            subtitle = stringResource(
                R.string.dedup_subtitle_fmt,
                groups.size,
                FormatUtils.formatBytes(totalWasted),
            ),
            isBusy = isScanning,
            onBack = onBack,
            onScan = onScan,
        )
        if (isScanning) {
            if (progressTotal > 0) {
                LinearProgressIndicator(
                    progress = { (progressProcessed.toFloat() / progressTotal.toFloat()).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = if (progressTotal > 0) {
                        stringResource(R.string.dedup_hashing_fmt, progressProcessed, progressTotal)
                    } else {
                        stringResource(R.string.dedup_grouping)
                    },
                    style = MonoDataSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(onClick = onCancelScan) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        }

        if (!hasSafScan) {
            PermissionHintBanner(
                text = stringResource(R.string.dedup_banner),
                primaryLabel = stringResource(R.string.action_pick_folder),
                onPrimary = onPickFolder,
                secondaryLabel = null,
                onSecondary = null,
            )
        }

        if (!isScanning && skippedCount > 0) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.secondaryContainer,
            ) {
                Text(
                    text = if (skippedShizukuCount > 0) {
                        stringResource(R.string.dedup_skipped_shizuku_banner, skippedCount, skippedShizukuCount)
                    } else {
                        stringResource(R.string.dedup_skipped_banner, skippedCount)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                )
            }
        }

        // Smart selection preset rules
        if (!isScanning && groups.isNotEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                item(key = "rule_icon") {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp),
                    )
                }
                item(key = "rule_newest") {
                    FilterChip(
                        selected = activeRule == DedupSelectionRule.KEEP_NEWEST,
                        onClick = { applyRule(DedupSelectionRule.KEEP_NEWEST) },
                        label = { Text(stringResource(R.string.dedup_rule_keep_newest)) },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.testTag("dedup_rule_newest"),
                    )
                }
                item(key = "rule_oldest") {
                    FilterChip(
                        selected = activeRule == DedupSelectionRule.KEEP_OLDEST,
                        onClick = { applyRule(DedupSelectionRule.KEEP_OLDEST) },
                        label = { Text(stringResource(R.string.dedup_rule_keep_oldest)) },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.testTag("dedup_rule_oldest"),
                    )
                }
                item(key = "rule_dcim") {
                    FilterChip(
                        selected = activeRule == DedupSelectionRule.PREFER_DCIM,
                        onClick = { applyRule(DedupSelectionRule.PREFER_DCIM) },
                        label = { Text(stringResource(R.string.dedup_rule_prefer_dcim)) },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.testTag("dedup_rule_dcim"),
                    )
                }
            }
        }

        if (!isScanning && nonKeptDeletable.isNotEmpty()) {
            ActionSummaryBar(
                summary = stringResource(
                    R.string.dedup_summary_fmt,
                    nonKeptDeletable.size,
                    FormatUtils.formatBytes(nonKeptBytes),
                ),
                actionLabel = stringResource(R.string.dedup_delete_all_label),
                onAction = { confirmDeleteAll = true },
                actionTestTag = "dedup_delete_all_button",
            )
        }

        HorizontalDivider(color = palette.hairline.copy(alpha = 0.6f))

        if (groups.isEmpty() && !isScanning) {
            EmptyFilterState(
                icon = Icons.Rounded.ContentCopy,
                title = stringResource(R.string.dedup_empty_title),
                subtitle = if (hasSafScan) {
                    stringResource(R.string.dedup_empty_clean)
                } else {
                    stringResource(R.string.dedup_empty_pick)
                },
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(groups, key = { it.hashKey }) { group ->
                    val keptFileId = keptIdByGroup[group.hashKey] ?: group.files.firstOrNull()?.id
                    val isImageGroup = group.files.size >= 2 && group.files.firstOrNull()?.category == FileCategory.IMAGES
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, palette.hairline),
                    ) {
                        Column(modifier = Modifier.padding(vertical = 10.dp)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 14.dp, end = 6.dp, top = 2.dp, bottom = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(
                                            R.string.dedup_group_copies_fmt,
                                            group.files.size,
                                            FormatUtils.formatBytes(group.sizeBytes),
                                        ),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = palette.archives,
                                    )
                                    Text(
                                        text = stringResource(
                                            R.string.dedup_group_save_fmt,
                                            FormatUtils.formatBytes(group.wastedBytes),
                                        ),
                                        style = MonoDataSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                                if (isImageGroup) {
                                    TextButton(
                                        onClick = { compareGroup = group },
                                        modifier = Modifier.testTag("dedup_compare_${group.hashKey.take(8)}"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Compare,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(stringResource(R.string.dedup_compare))
                                    }
                                }
                            }
                            group.files.forEach { file ->
                                val isKept = file.id == keptFileId
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onInspectFile(file) }
                                        .padding(horizontal = 14.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    FileThumbnail(file = file, size = 40.dp)
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            file.name,
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            "${file.relativePath} · ${FormatUtils.formatDate(file.lastModified)}",
                                            style = MonoDataSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    if (isKept) {
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = MaterialTheme.colorScheme.primaryContainer,
                                        ) {
                                            Text(
                                                text = stringResource(R.string.action_keep),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                            )
                                        }
                                    } else {
                                        TextButton(
                                            onClick = {
                                                activeRule = null
                                                keptIdByGroup = keptIdByGroup + (group.hashKey to file.id)
                                            },
                                        ) {
                                            Text(stringResource(R.string.action_keep))
                                        }
                                        if (file.canDelete) {
                                            IconButton(onClick = { pendingDelete = file }) {
                                                Icon(
                                                    Icons.Rounded.DeleteOutline,
                                                    contentDescription = stringResource(R.string.cd_delete_duplicate),
                                                    tint = MaterialTheme.colorScheme.error,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    compareGroup?.let { group ->
        val keptId = keptIdByGroup[group.hashKey] ?: group.files.firstOrNull()?.id
        SideBySideCompareDialog(
            group = group,
            keptFileId = keptId,
            onSelectKeep = { file ->
                activeRule = null
                keptIdByGroup = keptIdByGroup + (group.hashKey to file.id)
            },
            onDismiss = { compareGroup = null },
        )
    }

    pendingDelete?.let { file ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(stringResource(R.string.dedup_delete_single_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.dedup_delete_single_body,
                        file.name,
                        FormatUtils.formatBytes(file.sizeBytes),
                    ),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteDuplicate(file)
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

    if (confirmDeleteAll) {
        AlertDialog(
            onDismissRequest = { confirmDeleteAll = false },
            title = { Text(stringResource(R.string.dedup_delete_all_title, nonKeptDeletable.size)) },
            text = {
                Text(
                    stringResource(
                        R.string.dedup_delete_all_body,
                        nonKeptDeletable.size,
                        FormatUtils.formatBytes(nonKeptBytes),
                    ),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDeleteAll = false
                        onDeleteDuplicatesBatch(nonKeptDeletable)
                    },
                ) {
                    Text(
                        stringResource(R.string.dedup_delete_all_label),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteAll = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

@Composable
private fun SideBySideCompareDialog(
    group: DuplicateGroup,
    keptFileId: String?,
    onSelectKeep: (FileEntry) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalSenseiPalette.current
    val context = LocalContext.current
    val imageLoader = remember(context) { SenseiImageLoader.get(context) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.dedup_compare_title)) },
        text = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                group.files.forEachIndexed { index, file ->
                    val isKept = file.id == keptFileId
                    Surface(
                        modifier = Modifier.width(148.dp),
                        shape = RoundedCornerShape(12.dp),
                        color = palette.cardElevated,
                        border = BorderStroke(
                            width = if (isKept) 2.dp else 1.dp,
                            color = if (isKept) MaterialTheme.colorScheme.primary else palette.hairline,
                        ),
                    ) {
                        Column(modifier = Modifier.padding(8.dp)) {
                            val painter = rememberAsyncImagePainter(
                                model = remember(file.uriString) {
                                    ImageRequest.Builder(context)
                                        .data(Uri.parse(file.uriString))
                                        .size(320, 320)
                                        .crossfade(false)
                                        .build()
                                },
                                imageLoader = imageLoader,
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(1f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(palette.subtleFill),
                                contentAlignment = Alignment.Center,
                            ) {
                                Image(
                                    painter = painter,
                                    contentDescription = file.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                                if (painter.state !is AsyncImagePainter.State.Success) {
                                    Icon(
                                        imageVector = Icons.Rounded.Image,
                                        contentDescription = null,
                                        tint = palette.textTertiary,
                                        modifier = Modifier.size(28.dp),
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = stringResource(R.string.dedup_copy_label_fmt, index + 1),
                                style = MaterialTheme.typography.labelMedium,
                                color = if (isKept) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = file.relativePath,
                                style = MonoDataSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = FormatUtils.formatDate(file.lastModified),
                                style = MonoDataSmall,
                                color = palette.textTertiary,
                                maxLines = 1,
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            if (isKept) {
                                Button(
                                    onClick = {},
                                    enabled = false,
                                    modifier = Modifier.fillMaxWidth(),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        disabledContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                        disabledContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    ),
                                ) {
                                    Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(stringResource(R.string.dedup_kept_badge), style = MaterialTheme.typography.labelSmall)
                                }
                            } else {
                                OutlinedButton(
                                    onClick = { onSelectKeep(file) },
                                    modifier = Modifier.fillMaxWidth(),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                ) {
                                    Text(stringResource(R.string.dedup_keep_this), style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cd_close))
            }
        },
    )
}

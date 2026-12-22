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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.AutoDelete
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.AppCacheItem
import com.example.data.AppControlSort
import com.example.data.CorpseEntry
import com.example.data.DuplicateGroup
import com.example.data.FileEntry
import com.example.data.FormatUtils
import com.example.data.InstalledAppInfo
import com.example.data.JunkItem
import com.example.data.JunkType
import com.example.ui.components.AppIconThumbnail
import com.example.ui.components.EmptyFilterState
import com.example.ui.components.FileThumbnail
import com.example.ui.theme.LocalSenseiPalette
import com.example.ui.theme.MonoDataMedium
import com.example.ui.theme.MonoDataSmall

@Composable
private fun ToolTopBar(
    title: String,
    subtitle: String,
    isBusy: Boolean,
    onBack: () -> Unit,
    onScan: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack, modifier = Modifier.testTag("tool_back_button")) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.cd_back))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleLarge)
            Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        IconButton(onClick = onScan, enabled = !isBusy, modifier = Modifier.testTag("tool_rescan_button")) {
            if (isBusy) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
            } else {
                Icon(Icons.Rounded.Refresh, contentDescription = stringResource(R.string.action_rescan))
            }
        }
    }
}

// =========================================================================
// 1. CorpseFinder
// =========================================================================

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
                "${items.size} leftover folders · ${FormatUtils.formatBytes(totalBytes)}"
            } else {
                "Requires Shizuku for safe detection"
            },
            isBusy = isScanning,
            onBack = onBack,
            onScan = { if (shizukuReady) onScan() else onConnectShizuku() },
        )
        if (isScanning) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())

        if (!shizukuReady) {
            PermissionHintBanner(
                text = "CorpseFinder requires Shizuku so every installed app (including keyboards, plugins, and background services) is checked before flagging leftovers. Scanning is disabled without Shizuku to prevent data loss.",
                primaryLabel = "Connect Shizuku",
                onPrimary = onConnectShizuku,
                secondaryLabel = null,
                onSecondary = null,
            )
        } else if (statusMessage != null) {
            PermissionHintBanner(
                text = statusMessage,
                primaryLabel = "Retry Scan",
                onPrimary = onScan,
                secondaryLabel = null,
                onSecondary = null,
            )
        }

        if (shizukuReady && items.isNotEmpty()) {
            ActionSummaryBar(
                summary = "${items.size} orphan folders · ${FormatUtils.formatBytes(totalBytes)}",
                actionLabel = "Clean All",
                onAction = { confirmCleanAll = true },
            )
        }

        HorizontalDivider(color = palette.hairline.copy(alpha = 0.6f))

        if (items.isEmpty() && !isScanning) {
            EmptyFilterState(
                icon = Icons.Rounded.AutoDelete,
                title = if (shizukuReady) "No orphaned app data found" else "Shizuku required",
                subtitle = if (shizukuReady) {
                    statusMessage ?: "Your Android app folders look clean."
                } else {
                    "Connect Shizuku to safely detect data belonging to uninstalled apps."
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
                            Icon(Icons.Rounded.Folder, contentDescription = null, tint = palette.videos, modifier = Modifier.size(20.dp))
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(corpse.packageName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${corpse.locationType} · ${corpse.path}", style = MonoDataSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(FormatUtils.formatBytes(corpse.sizeBytes), style = MonoDataMedium.copy(fontWeight = FontWeight.SemiBold))
                        IconButton(onClick = { pendingDelete = corpse }) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = stringResource(R.string.action_delete_file), tint = MaterialTheme.colorScheme.error)
                        }
                    }
                    HorizontalDivider(color = palette.hairline.copy(alpha = 0.4f), modifier = Modifier.padding(start = 68.dp))
                }
            }
        }
    }

    pendingDelete?.let { corpse ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete orphaned folder?") },
            text = { Text("Permanently remove ${corpse.packageName} (${FormatUtils.formatBytes(corpse.sizeBytes)}) from ${corpse.locationType}? This cannot be undone.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteItem(corpse)
                        pendingDelete = null
                    },
                ) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("Cancel") }
            },
        )
    }

    if (confirmCleanAll) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmCleanAll = false },
            title = { Text("Clean all orphaned folders?") },
            text = { Text("Permanently delete ${items.size} leftover folders (${FormatUtils.formatBytes(totalBytes)})? This cannot be undone.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmCleanAll = false
                        onDeleteAll()
                    },
                ) { Text("Clean All", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmCleanAll = false }) { Text("Cancel") }
            },
        )
    }
}

// =========================================================================
// 2. SystemCleaner
// =========================================================================

@Composable
fun SystemCleanerScreen(
    items: List<JunkItem>,
    isScanning: Boolean,
    shizukuReady: Boolean,
    hasSafScan: Boolean,
    onBack: () -> Unit,
    onScan: () -> Unit,
    onConnectShizuku: () -> Unit,
    onPickFolder: () -> Unit,
    onDeleteItem: (JunkItem) -> Unit,
    onCleanAll: (List<JunkItem>) -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler { onBack() }
    val palette = LocalSenseiPalette.current
    var selectedType by remember { mutableStateOf<JunkType?>(null) }
    var selectedIds by remember(items) {
        mutableStateOf(
            items.filter { com.example.data.SenseiToolsAnalyzer.isDefaultSelectedJunk(it.type) }
                .map { it.id }
                .toSet()
        )
    }
    var pendingDelete by remember { mutableStateOf<JunkItem?>(null) }
    var confirmCleanSelected by remember { mutableStateOf(false) }

    val filtered = remember(items, selectedType) {
        if (selectedType == null) items else items.filter { it.type == selectedType }
    }
    val selectedFiltered = remember(filtered, selectedIds) {
        filtered.filter { it.id in selectedIds }
    }
    val totalBytes = remember(filtered) { filtered.sumOf { it.sizeBytes } }
    val selectedBytes = remember(selectedFiltered) { selectedFiltered.sumOf { it.sizeBytes } }
    val typesPresent = remember(items) { items.groupBy { it.type }.mapValues { it.value.size } }

    Column(modifier = modifier.fillMaxSize()) {
        ToolTopBar(
            title = stringResource(R.string.tool_system_cleaner),
            subtitle = "${filtered.size} items · ${FormatUtils.formatBytes(totalBytes)}",
            isBusy = isScanning,
            onBack = onBack,
            onScan = onScan,
        )
        if (isScanning) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())

        if (!shizukuReady && !hasSafScan) {
            PermissionHintBanner(
                text = "Connect Shizuku or pick a folder to scan temp files, logs, .thumbnails, empty folders, and old APKs.",
                primaryLabel = "Connect Shizuku",
                onPrimary = onConnectShizuku,
                secondaryLabel = "Pick Folder",
                onSecondary = onPickFolder,
            )
        }

        if (typesPresent.isNotEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item {
                    FilterChip(
                        selected = selectedType == null,
                        onClick = { selectedType = null },
                        label = { Text("All (${items.size})") },
                    )
                }
                items(typesPresent.entries.toList(), key = { it.key.name }) { (type, count) ->
                    FilterChip(
                        selected = selectedType == type,
                        onClick = { selectedType = if (selectedType == type) null else type },
                        label = { Text("${type.label} ($count)") },
                    )
                }
            }
        }

        if (filtered.isNotEmpty()) {
            val hasCautionItems = remember(filtered) {
                filtered.any { !com.example.data.SenseiToolsAnalyzer.isDefaultSelectedJunk(it.type) }
            }
            if (hasCautionItems) {
                Text(
                    text = "APKs and backups are unchecked by default — review before deleting.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        onClick = {
                            selectedIds = items
                                .filter { com.example.data.SenseiToolsAnalyzer.isDefaultSelectedJunk(it.type) }
                                .map { it.id }
                                .toSet()
                        },
                    ) { Text("Select safe") }
                    TextButton(onClick = { selectedIds = emptySet() }) { Text("Clear") }
                }
                TextButton(
                    onClick = { confirmCleanSelected = true },
                    enabled = selectedFiltered.isNotEmpty(),
                ) {
                    Text(
                        text = if (selectedFiltered.isEmpty()) "Clean Selected"
                        else "Clean (${selectedFiltered.size} · ${FormatUtils.formatBytes(selectedBytes)})",
                        color = if (selectedFiltered.isNotEmpty()) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        HorizontalDivider(color = palette.hairline.copy(alpha = 0.6f))

        if (filtered.isEmpty() && !isScanning) {
            EmptyFilterState(
                icon = Icons.Rounded.CleaningServices,
                title = "No superfluous files found",
                subtitle = "Run a scan after connecting Shizuku or selecting a storage folder.",
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                items(filtered, key = { it.id }) { junk ->
                    val checked = junk.id in selectedIds
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                selectedIds = if (checked) selectedIds - junk.id else selectedIds + junk.id
                            }
                            .padding(start = 4.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        androidx.compose.material3.Checkbox(
                            checked = checked,
                            onCheckedChange = { isChecked ->
                                selectedIds = if (isChecked) selectedIds + junk.id else selectedIds - junk.id
                            },
                        )
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(palette.documents.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = if (junk.isDirectory) Icons.Rounded.Folder else Icons.Rounded.CleaningServices,
                                contentDescription = null,
                                tint = palette.documents,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(junk.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${junk.type.label} · ${junk.path}", style = MonoDataSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (junk.isDirectory && junk.sizeBytes == 0L) "Empty" else FormatUtils.formatBytes(junk.sizeBytes),
                            style = MonoDataSmall.copy(fontWeight = FontWeight.SemiBold),
                        )
                        IconButton(onClick = { pendingDelete = junk }) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = stringResource(R.string.action_delete_file), tint = MaterialTheme.colorScheme.error)
                        }
                    }
                    HorizontalDivider(color = palette.hairline.copy(alpha = 0.4f), modifier = Modifier.padding(start = 66.dp))
                }
            }
        }
    }

    pendingDelete?.let { junk ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete item?") },
            text = { Text("Permanently remove \"${junk.name}\" (${junk.type.label})? This cannot be undone.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteItem(junk)
                        pendingDelete = null
                    },
                ) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("Cancel") }
            },
        )
    }

    if (confirmCleanSelected) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmCleanSelected = false },
            title = { Text("Clean ${selectedFiltered.size} selected item(s)?") },
            text = { Text("This will permanently remove ${selectedFiltered.size} checked items totaling ${FormatUtils.formatBytes(selectedBytes)}. This cannot be undone.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmCleanSelected = false
                        onCleanAll(selectedFiltered)
                    },
                ) { Text("Delete Selected", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmCleanSelected = false }) { Text("Cancel") }
            },
        )
    }
}

// =========================================================================
// 3. AppCleaner
// =========================================================================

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
            subtitle = "${items.size} apps · ${FormatUtils.formatBytes(totalCache)} cache",
            isBusy = isScanning,
            onBack = onBack,
            onScan = onScan,
        )
        if (isScanning) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())

        if (!shizukuReady && !hasUsageAccess) {
            PermissionHintBanner(
                text = "App cache sizes require Shizuku (recommended for one-tap Trim All) or Android Usage Access.",
                primaryLabel = "Connect Shizuku",
                onPrimary = onConnectShizuku,
                secondaryLabel = "Usage Access",
                onSecondary = onOpenUsageAccess,
            )
        }

        if (items.isNotEmpty()) {
            ActionSummaryBar(
                summary = "${FormatUtils.formatBytes(totalCache)} cache (per-app clears ext. only)",
                actionLabel = if (shizukuReady) "Trim All" else null,
                onAction = onTrimAllCaches,
            )
        }

        HorizontalDivider(color = palette.hairline.copy(alpha = 0.6f))

        if (items.isEmpty() && !isScanning) {
            EmptyFilterState(
                icon = Icons.Rounded.DeleteSweep,
                title = "No expendable app caches found",
                subtitle = if (shizukuReady || hasUsageAccess) "All scanned apps look tidy." else "Connect Shizuku or grant Usage Access first.",
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                items(items, key = { it.packageName }) { item ->
                    val detailLine = if (item.externalCacheBytes > 0L) {
                        "${item.packageName} · ${FormatUtils.formatBytes(item.externalCacheBytes)} ext."
                    } else {
                        "${item.packageName} · internal only"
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
                            Text(item.appLabel, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(detailLine, style = MonoDataSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = FormatUtils.formatBytes(item.cacheBytes),
                            style = MonoDataMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = palette.apps,
                        )
                        if (shizukuReady && item.externalCacheBytes > 0L) {
                            IconButton(onClick = { onClearAppCache(item) }) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Clear external cache", tint = palette.apps)
                            }
                        } else {
                            IconButton(onClick = { onOpenAppInfo(item.packageName) }) {
                                Icon(Icons.Rounded.Info, contentDescription = "App info", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    HorizontalDivider(color = palette.hairline.copy(alpha = 0.4f), modifier = Modifier.padding(start = 68.dp))
                }
            }
        }
    }
}

// =========================================================================
// 4. Deduplicator
// =========================================================================

@Composable
fun DeduplicatorScreen(
    groups: List<DuplicateGroup>,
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
    modifier: Modifier = Modifier,
) {
    BackHandler { onBack() }
    val palette = LocalSenseiPalette.current
    val totalWasted = remember(groups) { groups.sumOf { it.wastedBytes } }
    var keptIdByGroup by remember(groups) {
        mutableStateOf(groups.associate { it.hashKey to it.files.firstOrNull()?.id })
    }

    Column(modifier = modifier.fillMaxSize()) {
        ToolTopBar(
            title = stringResource(R.string.tool_deduplicator),
            subtitle = "${groups.size} groups · ${FormatUtils.formatBytes(totalWasted)} reclaimable",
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
                    text = if (progressTotal > 0) "Hashing $progressProcessed / $progressTotal files…" else "Grouping files by size…",
                    style = MonoDataSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(onClick = onCancelScan) {
                    Text("Cancel")
                }
            }
        }

        if (!hasSafScan) {
            PermissionHintBanner(
                text = "Pick a folder or drive first. Deduplicator uses fast 3-pass size + SHA-256 matching to find exact duplicates.",
                primaryLabel = "Pick Folder",
                onPrimary = onPickFolder,
                secondaryLabel = null,
                onSecondary = null,
            )
        }

        HorizontalDivider(color = palette.hairline.copy(alpha = 0.6f))

        if (groups.isEmpty() && !isScanning) {
            EmptyFilterState(
                icon = Icons.Rounded.ContentCopy,
                title = "No duplicate files found",
                subtitle = if (hasSafScan) "Every file in your scanned folder has unique content." else "Scan a folder or drive to search for duplicate data.",
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(groups, key = { it.hashKey }) { group ->
                    val keptFileId = keptIdByGroup[group.hashKey] ?: group.files.firstOrNull()?.id
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, palette.hairline),
                    ) {
                        Column(modifier = Modifier.padding(vertical = 10.dp)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "${group.files.size} copies · ${FormatUtils.formatBytes(group.sizeBytes)} each",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = palette.archives,
                                )
                                Text(
                                    text = "Save ${FormatUtils.formatBytes(group.wastedBytes)}",
                                    style = MonoDataSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.primary,
                                )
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
                                        Text(file.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(file.relativePath, style = MonoDataSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    if (isKept) {
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = MaterialTheme.colorScheme.primaryContainer,
                                        ) {
                                            Text(
                                                text = "Keep",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                            )
                                        }
                                    } else {
                                        TextButton(
                                            onClick = { keptIdByGroup = keptIdByGroup + (group.hashKey to file.id) },
                                        ) {
                                            Text("Keep")
                                        }
                                        if (file.canDelete) {
                                            IconButton(onClick = { onDeleteDuplicate(file) }) {
                                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete duplicate", tint = MaterialTheme.colorScheme.error)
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
}

// =========================================================================
// 5. AppControl
// =========================================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppControlScreen(
    apps: List<InstalledAppInfo>,
    isLoading: Boolean,
    shizukuReady: Boolean,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onLaunchApp: (String) -> Unit,
    onOpenAppInfo: (String) -> Unit,
    onForceStop: (String) -> Unit,
    onClearCache: (String) -> Unit,
    onUninstallApp: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler { onBack() }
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

    Column(modifier = modifier.fillMaxSize()) {
        ToolTopBar(
            title = stringResource(R.string.tool_app_control),
            subtitle = "${filtered.size} apps · ${FormatUtils.formatBytes(filtered.sumOf { it.totalBytes })}",
            isBusy = isLoading,
            onBack = onBack,
            onScan = onRefresh,
        )
        if (isLoading) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                modifier = Modifier.weight(1f).testTag("app_control_search"),
                placeholder = { Text("Search apps…") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                trailingIcon = {
                    if (search.isNotEmpty()) {
                        IconButton(onClick = { search = "" }) {
                            Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_clear_search), modifier = Modifier.size(18.dp))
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
                    Row(modifier = Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.AutoMirrored.Rounded.Sort, contentDescription = stringResource(R.string.action_sort), tint = MaterialTheme.colorScheme.primary)
                    }
                }
                DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                    AppControlSort.entries.forEach { opt ->
                        DropdownMenuItem(
                            text = { Text(opt.label) },
                            leadingIcon = {
                                if (opt == sortOption) Icon(Icons.Rounded.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                            },
                            onClick = { sortOption = opt; sortMenu = false },
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = !showSystem,
                onClick = { showSystem = false },
                label = { Text("User apps (${apps.count { !it.isSystemApp }})") },
            )
            FilterChip(
                selected = showSystem,
                onClick = { showSystem = true },
                label = { Text("Include system (${apps.size})") },
            )
        }

        HorizontalDivider(color = palette.hairline.copy(alpha = 0.6f))

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 24.dp),
        ) {
            items(filtered, key = { it.packageName }) { app ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { selectedApp = app }
                        .padding(horizontal = 16.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AppIconThumbnail(packageName = app.packageName, size = 42.dp)
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(app.appLabel, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            text = "v${app.versionName} · ${app.packageName}",
                            style = MonoDataSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = FormatUtils.formatBytes(app.totalBytes),
                            style = MonoDataMedium.copy(fontWeight = FontWeight.SemiBold),
                        )
                        if (app.cacheBytes > 0L) {
                            Text(
                                text = "${FormatUtils.formatBytes(app.cacheBytes)} cache",
                                style = MonoDataSmall,
                                color = palette.apps,
                            )
                        }
                    }
                }
                HorizontalDivider(color = palette.hairline.copy(alpha = 0.4f), modifier = Modifier.padding(start = 70.dp))
            }
        }
    }

    selectedApp?.let { app ->
        ModalBottomSheet(
            onDismissRequest = { selectedApp = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AppIconThumbnail(packageName = app.packageName, size = 48.dp)
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(app.appLabel, style = MaterialTheme.typography.titleMedium)
                        Text("${app.packageName} · v${app.versionName}", style = MonoDataSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = palette.cardElevated,
                    border = BorderStroke(1.dp, palette.hairline),
                ) {
                    Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        AppStatLine("App size", FormatUtils.formatBytes(app.codeBytes))
                        AppStatLine("App data", FormatUtils.formatBytes(app.dataBytes))
                        AppStatLine("Cache", FormatUtils.formatBytes(app.cacheBytes))
                        AppStatLine("Total", FormatUtils.formatBytes(app.totalBytes))
                        AppStatLine("Updated", FormatUtils.formatDate(app.lastUpdatedMillis))
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (app.isLaunchable) {
                        Button(onClick = { onLaunchApp(app.packageName); selectedApp = null }, modifier = Modifier.weight(1f).heightIn(min = 48.dp), shape = RoundedCornerShape(12.dp)) {
                            Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Launch")
                        }
                    }
                    OutlinedButton(onClick = { onOpenAppInfo(app.packageName); selectedApp = null }, modifier = Modifier.weight(1f).heightIn(min = 48.dp), shape = RoundedCornerShape(12.dp)) {
                        Icon(Icons.Rounded.Info, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("App Info")
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (shizukuReady) {
                        OutlinedButton(onClick = { onForceStop(app.packageName); selectedApp = null }, modifier = Modifier.weight(1f).heightIn(min = 48.dp), shape = RoundedCornerShape(12.dp)) {
                            Icon(Icons.Rounded.StopCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Force Stop")
                        }
                        OutlinedButton(onClick = { onClearCache(app.packageName); selectedApp = null }, modifier = Modifier.weight(1f).heightIn(min = 48.dp), shape = RoundedCornerShape(12.dp)) {
                            Icon(Icons.Rounded.DeleteSweep, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Clear Cache")
                        }
                    }
                }
                if (!app.isSystemApp) {
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = {
                            if (shizukuReady) {
                                pendingUninstall = app
                            } else {
                                onUninstallApp(app.packageName)
                            }
                            selectedApp = null
                        },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    ) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Uninstall")
                    }
                }
            }
        }
    }

    pendingUninstall?.let { app ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { pendingUninstall = null },
            title = { Text("Uninstall ${app.appLabel}?") },
            text = { Text("This will uninstall ${app.packageName} immediately via Shizuku and remove its app data. This cannot be undone.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onUninstallApp(app.packageName)
                        pendingUninstall = null
                    },
                ) { Text("Uninstall", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { pendingUninstall = null }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun AppStatLine(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MonoDataSmall.copy(fontWeight = FontWeight.SemiBold), color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun PermissionHintBanner(
    text: String,
    primaryLabel: String,
    onPrimary: () -> Unit,
    secondaryLabel: String?,
    onSecondary: (() -> Unit)?,
) {
    val palette = LocalSenseiPalette.current
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        shape = MaterialTheme.shapes.large,
        color = palette.cardElevated,
        border = BorderStroke(1.dp, palette.hairline),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(modifier = Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onPrimary, modifier = Modifier.heightIn(min = 48.dp), shape = RoundedCornerShape(10.dp)) {
                    Text(primaryLabel)
                }
                if (secondaryLabel != null && onSecondary != null) {
                    OutlinedButton(onClick = onSecondary, modifier = Modifier.heightIn(min = 48.dp), shape = RoundedCornerShape(10.dp)) {
                        Text(secondaryLabel)
                    }
                }
            }
        }
    }
}

@Composable
private fun ActionSummaryBar(
    summary: String,
    actionLabel: String?,
    onAction: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(summary, style = MonoDataSmall.copy(fontWeight = FontWeight.SemiBold), color = MaterialTheme.colorScheme.primary)
        if (actionLabel != null) {
            TextButton(onClick = onAction) {
                Text(actionLabel, color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

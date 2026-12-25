package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.FileEntry
import com.example.data.FolderNode
import com.example.data.FolderSortOption
import com.example.data.FormatUtils
import com.example.data.StorageScanResult
import com.example.ui.FoldersViewState
import com.example.ui.components.BreadcrumbBar
import com.example.ui.components.EmptyFilterState
import com.example.ui.components.FileRowItem
import com.example.ui.components.SegmentedCategoryBar
import com.example.ui.theme.LocalSenseiPalette
import com.example.ui.theme.MonoDataMedium
import com.example.ui.theme.MonoDataSmall

@Composable
fun FoldersScreen(
    result: StorageScanResult,
    foldersViewState: FoldersViewState,
    folderStack: List<String>,
    searchQuery: String,
    sortOption: FolderSortOption,
    showAllFlat: Boolean,
    onSearchChange: (String) -> Unit,
    onSelectSort: (FolderSortOption) -> Unit,
    onToggleFlatMode: (Boolean) -> Unit,
    onDrillIntoFolder: (String) -> Unit,
    onJumpBreadcrumb: (Int) -> Unit,
    onNavigateUp: () -> Boolean,
    onOpenInMap: (String) -> Unit,
    onInspectFile: (FileEntry) -> Unit,
    onShareBatch: (List<FileEntry>) -> Unit,
    onDeleteBatch: (List<FileEntry>, List<FolderNode>) -> Unit,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
) {
    val palette = LocalSenseiPalette.current
    var sortExpanded by remember { mutableStateOf(false) }
    var isSelectionMode by remember { mutableStateOf(false) }
    var selectedFolderIds by remember { mutableStateOf(setOf<String>()) }
    var selectedFileIds by remember { mutableStateOf(setOf<String>()) }
    var confirmBatchDelete by remember { mutableStateOf(false) }

    BackHandler(enabled = isSelectionMode || (!showAllFlat && folderStack.size > 1)) {
        if (isSelectionMode) {
            isSelectionMode = false
            selectedFolderIds = emptySet()
            selectedFileIds = emptySet()
        } else {
            onNavigateUp()
        }
    }

    val foldersToShow = foldersViewState.folders
    val directFiles = foldersViewState.directFiles
    val referenceSize = foldersViewState.referenceSizeBytes

    val selectedFolders = remember(foldersToShow, selectedFolderIds) {
        foldersToShow.filter { it.id in selectedFolderIds }
    }
    val selectedFiles = remember(directFiles, selectedFileIds) {
        directFiles.filter { it.id in selectedFileIds }
    }
    val totalSelectedCount = selectedFolders.size + selectedFiles.size
    val totalVisibleCount = foldersToShow.size + directFiles.size
    val totalSelectedBytes = remember(selectedFolders, selectedFiles) {
        selectedFolders.sumOf { it.totalBytes } + selectedFiles.sumOf { it.sizeBytes }
    }
    val deletableFiles = remember(selectedFiles) { selectedFiles.filter { it.canDelete } }
    val canDeleteSelection = deletableFiles.isNotEmpty() || selectedFolders.isNotEmpty()

    Column(modifier = modifier.fillMaxSize()) {
        // Search + Sort row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchChange,
                modifier = Modifier
                    .weight(1f)
                    .testTag("folders_search_input"),
                placeholder = {
                    Text(
                        text = stringResource(R.string.search_folders_hint),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchChange("") }) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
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
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = palette.hairline,
                ),
            )

            Box {
                Surface(
                    modifier = Modifier
                        .heightIn(min = 52.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .testTag("folders_sort_button"),
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, palette.hairline),
                    onClick = { sortExpanded = true },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Sort,
                            contentDescription = stringResource(R.string.action_sort),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                DropdownMenu(
                    expanded = sortExpanded,
                    onDismissRequest = { sortExpanded = false },
                ) {
                    FolderSortOption.entries.forEach { option ->
                        DropdownMenuItem(
                            text = { Text(stringResource(option.labelRes)) },
                            leadingIcon = {
                                if (option == sortOption) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            },
                            onClick = {
                                onSelectSort(option)
                                sortExpanded = false
                            },
                            modifier = Modifier.testTag("sort_folder_${option.name.lowercase()}"),
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Hierarchy vs All Nested toggle + Select button
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilterChip(
                    selected = !showAllFlat,
                    onClick = { onToggleFlatMode(false) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.AccountTree,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    },
                    label = { Text(stringResource(R.string.action_tree_folders)) },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.testTag("folders_mode_tree"),
                )
                FilterChip(
                    selected = showAllFlat,
                    onClick = { onToggleFlatMode(true) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Layers,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    },
                    label = { Text("${stringResource(R.string.action_flat_folders)} (${result.totalFolders})") },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.testTag("folders_mode_flat"),
                )
            }
            if (!isSelectionMode && totalVisibleCount > 0) {
                IconButton(
                    onClick = { isSelectionMode = true },
                    modifier = Modifier.testTag("folders_select_mode_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CheckBox,
                        contentDescription = stringResource(R.string.action_select),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(19.dp),
                    )
                }
            }
        }

        // Contextual multi-select batch bar
        AnimatedVisibility(visible = isSelectionMode) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp)
                    .testTag("folders_batch_bar"),
                shape = RoundedCornerShape(12.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = {
                                isSelectionMode = false
                                selectedFolderIds = emptySet()
                                selectedFileIds = emptySet()
                            },
                            modifier = Modifier.testTag("folders_batch_close"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.cd_close),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        Column {
                            Text(
                                text = stringResource(R.string.selected_count_fmt, totalSelectedCount),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = FormatUtils.formatBytes(totalSelectedBytes),
                                style = MonoDataSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(
                            onClick = {
                                if (totalSelectedCount == totalVisibleCount && totalVisibleCount > 0) {
                                    selectedFolderIds = emptySet()
                                    selectedFileIds = emptySet()
                                } else {
                                    selectedFolderIds = foldersToShow.map { it.id }.toSet()
                                    selectedFileIds = directFiles.map { it.id }.toSet()
                                }
                            },
                            modifier = Modifier.testTag("folders_select_all_button"),
                        ) {
                            Text(
                                text = if (totalSelectedCount == totalVisibleCount && totalVisibleCount > 0) {
                                    stringResource(R.string.action_clear)
                                } else {
                                    stringResource(R.string.action_select_all)
                                }
                            )
                        }
                        IconButton(
                            onClick = { onShareBatch(selectedFiles) },
                            enabled = selectedFiles.isNotEmpty(),
                            modifier = Modifier.testTag("folders_batch_share_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Share,
                                contentDescription = stringResource(R.string.action_share_file),
                            )
                        }
                        IconButton(
                            onClick = { confirmBatchDelete = true },
                            enabled = canDeleteSelection,
                            modifier = Modifier.testTag("folders_batch_delete_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = stringResource(R.string.action_delete_file),
                                tint = if (canDeleteSelection) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    palette.textTertiary
                                },
                            )
                        }
                    }
                }
            }
        }

        if (!showAllFlat && searchQuery.isBlank()) {
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (folderStack.size > 1) {
                    IconButton(
                        onClick = { onNavigateUp() },
                        modifier = Modifier.padding(start = 6.dp).testTag("folders_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.action_navigate_up),
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                BreadcrumbBar(
                    stack = folderStack,
                    folders = result.folders,
                    onJump = onJumpBreadcrumb,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        Spacer(modifier = Modifier.height(4.dp))
        HorizontalDivider(color = palette.hairline.copy(alpha = 0.7f))

        if (foldersToShow.isEmpty() && directFiles.isEmpty()) {
            EmptyFilterState(
                icon = Icons.Rounded.FolderOff,
                title = stringResource(R.string.empty_folder_title),
                subtitle = stringResource(R.string.empty_folder_subtitle),
            )
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                if (foldersToShow.isNotEmpty()) {
                    item(key = "__hdr_folders__") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "${stringResource(R.string.label_subfolders)} (${foldersToShow.size})",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = stringResource(sortOption.labelRes),
                                style = MonoDataSmall,
                                color = palette.textTertiary,
                            )
                        }
                    }

                    items(foldersToShow, key = { it.id }) { folder ->
                        if (isSelectionMode) {
                            val isChecked = folder.id in selectedFolderIds
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        selectedFolderIds = if (isChecked) selectedFolderIds - folder.id else selectedFolderIds + folder.id
                                    }
                                    .padding(start = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(
                                    checked = isChecked,
                                    onCheckedChange = { checked ->
                                        selectedFolderIds = if (checked) selectedFolderIds + folder.id else selectedFolderIds - folder.id
                                    },
                                )
                                FolderRowItem(
                                    folder = folder,
                                    referenceBytes = referenceSize,
                                    showFullPath = showAllFlat || searchQuery.isNotBlank(),
                                    onClick = {
                                        selectedFolderIds = if (isChecked) selectedFolderIds - folder.id else selectedFolderIds + folder.id
                                    },
                                    onLongClick = null,
                                    onOpenInMap = { onOpenInMap(folder.id) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        } else {
                            FolderRowItem(
                                folder = folder,
                                referenceBytes = referenceSize,
                                showFullPath = showAllFlat || searchQuery.isNotBlank(),
                                onClick = { onDrillIntoFolder(folder.id) },
                                onLongClick = {
                                    isSelectionMode = true
                                    selectedFolderIds = setOf(folder.id)
                                    selectedFileIds = emptySet()
                                },
                                onOpenInMap = { onOpenInMap(folder.id) },
                            )
                        }
                        HorizontalDivider(
                            color = palette.hairline.copy(alpha = 0.45f),
                            modifier = Modifier.padding(start = if (isSelectionMode) 112.dp else 68.dp),
                        )
                    }
                }

                if (directFiles.isNotEmpty()) {
                    item(key = "__hdr_files__") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "${stringResource(R.string.label_files_here)} (${directFiles.size})",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = FormatUtils.formatBytes(foldersViewState.directFilesTotalBytes),
                                style = MonoDataSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }

                    val maxDirect = directFiles.firstOrNull()?.sizeBytes ?: 0L
                    items(directFiles, key = { "df_${it.id}" }) { file ->
                        if (isSelectionMode) {
                            val isChecked = file.id in selectedFileIds
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        selectedFileIds = if (isChecked) selectedFileIds - file.id else selectedFileIds + file.id
                                    }
                                    .padding(start = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(
                                    checked = isChecked,
                                    onCheckedChange = { checked ->
                                        selectedFileIds = if (checked) selectedFileIds + file.id else selectedFileIds - file.id
                                    },
                                )
                                FileRowItem(
                                    file = file,
                                    maxReferenceBytes = maxDirect,
                                    showPath = false,
                                    onClick = {
                                        selectedFileIds = if (isChecked) selectedFileIds - file.id else selectedFileIds + file.id
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        } else {
                            FileRowItem(
                                file = file,
                                maxReferenceBytes = maxDirect,
                                showPath = false,
                                onClick = { onInspectFile(file) },
                                onLongClick = {
                                    isSelectionMode = true
                                    selectedFileIds = setOf(file.id)
                                    selectedFolderIds = emptySet()
                                },
                            )
                        }
                        HorizontalDivider(
                            color = palette.hairline.copy(alpha = 0.45f),
                            modifier = Modifier.padding(start = if (isSelectionMode) 112.dp else 68.dp),
                        )
                    }
                }
            }
        }
    }

    if (confirmBatchDelete) {
        val deleteBytes = deletableFiles.sumOf { it.sizeBytes } + selectedFolders.sumOf { it.totalBytes }
        AlertDialog(
            onDismissRequest = { confirmBatchDelete = false },
            title = {
                Text(stringResource(R.string.folders_batch_delete_title, deletableFiles.size + selectedFolders.size))
            },
            text = {
                Text(
                    if (deletableFiles.isEmpty()) {
                        stringResource(R.string.folders_batch_delete_folders_only, selectedFolders.size)
                    } else {
                        stringResource(
                            R.string.folders_batch_delete_body,
                            deletableFiles.size,
                            selectedFolders.size,
                            FormatUtils.formatBytes(deleteBytes),
                        )
                    }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        confirmBatchDelete = false
                        onDeleteBatch(deletableFiles, selectedFolders)
                        isSelectionMode = false
                        selectedFolderIds = emptySet()
                        selectedFileIds = emptySet()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    modifier = Modifier.testTag("folders_confirm_batch_delete"),
                ) {
                    Text(stringResource(R.string.action_confirm_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmBatchDelete = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FolderRowItem(
    folder: FolderNode,
    referenceBytes: Long,
    showFullPath: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    onOpenInMap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalSenseiPalette.current
    val share = if (referenceBytes > 0L) (folder.totalBytes.toFloat() / referenceBytes.toFloat()).coerceIn(0f, 1f) else 0f
    val dominantColor = palette.colorFor(FormatUtils.dominantCategory(folder.categoryBytes))

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .testTag("folder_row_${folder.id}"),
        color = Color.Transparent,
    ) {
        Column(modifier = Modifier.padding(start = 16.dp, end = 6.dp, top = 11.dp, bottom = 11.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(dominantColor.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Folder,
                        contentDescription = stringResource(R.string.cd_folder_icon),
                        tint = dominantColor,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = folder.name,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    val meta = if (showFullPath && folder.relativePath.isNotEmpty()) {
                        stringResource(
                            R.string.folder_meta_path_fmt,
                            folder.relativePath,
                            folder.recursiveFileCount,
                        )
                    } else {
                        stringResource(
                            R.string.folder_meta_counts_fmt,
                            folder.recursiveFileCount,
                            folder.recursiveFolderCount,
                        )
                    }
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = FormatUtils.formatBytes(folder.totalBytes),
                        style = MonoDataMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = FormatUtils.formatPercent(share),
                        style = MonoDataSmall,
                        color = dominantColor,
                    )
                }
                IconButton(
                    onClick = onOpenInMap,
                    modifier = Modifier.testTag("folder_open_map_${folder.id}"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.GridView,
                        contentDescription = stringResource(R.string.action_open_in_map),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = palette.textTertiary,
                    modifier = Modifier.padding(end = 6.dp).size(18.dp),
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Directory-style proportional nested category composition bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 52.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(palette.subtleFill),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(share.coerceAtLeast(if (folder.totalBytes > 0L) 0.02f else 0f)),
                    ) {
                        SegmentedCategoryBar(
                            categoryBytes = folder.categoryBytes,
                            totalBytes = folder.totalBytes,
                            modifier = Modifier.height(5.dp),
                        )
                    }
                }
            }
        }
    }
}

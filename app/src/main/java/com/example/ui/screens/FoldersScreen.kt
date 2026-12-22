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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Search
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
    onInspectFile: (FileEntry) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalSenseiPalette.current
    var sortExpanded by remember { mutableStateOf(false) }

    val currentFolderId = folderStack.lastOrNull() ?: result.rootFolderId
    val currentFolder = result.folders[currentFolderId] ?: result.folders[result.rootFolderId]

    BackHandler(enabled = !showAllFlat && folderStack.size > 1) {
        onNavigateUp()
    }

    val foldersToShow = remember(result, currentFolder, searchQuery, sortOption, showAllFlat) {
        val q = searchQuery.trim().lowercase()
        val base = if (showAllFlat || q.isNotEmpty()) {
            result.folders.values.filter { it.id != result.rootFolderId }
        } else {
            currentFolder?.childFolderIds?.mapNotNull { result.folders[it] }.orEmpty()
        }
        val matching = if (q.isEmpty()) base else base.filter {
            it.name.lowercase().contains(q) || it.relativePath.lowercase().contains(q)
        }
        when (sortOption) {
            FolderSortOption.SIZE_DESC -> matching.sortedByDescending { it.totalBytes }
            FolderSortOption.SIZE_ASC -> matching.sortedBy { it.totalBytes }
            FolderSortOption.NAME_ASC -> matching.sortedBy { it.name.lowercase() }
            FolderSortOption.FILES_DESC -> matching.sortedByDescending { it.recursiveFileCount }
        }
    }

    val directFiles = remember(result, currentFolder, showAllFlat, searchQuery) {
        if (showAllFlat || searchQuery.isNotBlank() || currentFolder == null) {
            emptyList()
        } else {
            currentFolder.childFileIds
                .mapNotNull { result.filesById[it] }
                .sortedByDescending { it.sizeBytes }
        }
    }

    val referenceSize = remember(currentFolder, result, showAllFlat, searchQuery) {
        if (showAllFlat || searchQuery.isNotBlank()) {
            result.totalBytes.coerceAtLeast(1L)
        } else {
            (currentFolder?.totalBytes ?: result.totalBytes).coerceAtLeast(1L)
        }
    }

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

        // Hierarchy vs All Nested toggle
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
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
                        FolderRowItem(
                            folder = folder,
                            referenceBytes = referenceSize,
                            showFullPath = showAllFlat || searchQuery.isNotBlank(),
                            onClick = { onDrillIntoFolder(folder.id) },
                        )
                        HorizontalDivider(
                            color = palette.hairline.copy(alpha = 0.45f),
                            modifier = Modifier.padding(start = 68.dp),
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
                                text = FormatUtils.formatBytes(directFiles.sumOf { it.sizeBytes }),
                                style = MonoDataSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }

                    val maxDirect = directFiles.firstOrNull()?.sizeBytes ?: 0L
                    items(directFiles, key = { "df_${it.id}" }) { file ->
                        FileRowItem(
                            file = file,
                            maxReferenceBytes = maxDirect,
                            showPath = false,
                            onClick = { onInspectFile(file) },
                        )
                        HorizontalDivider(
                            color = palette.hairline.copy(alpha = 0.45f),
                            modifier = Modifier.padding(start = 68.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FolderRowItem(
    folder: FolderNode,
    referenceBytes: Long,
    showFullPath: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalSenseiPalette.current
    val share = if (referenceBytes > 0L) (folder.totalBytes.toFloat() / referenceBytes.toFloat()).coerceIn(0f, 1f) else 0f
    val dominantColor = palette.colorFor(FormatUtils.dominantCategory(folder.categoryBytes))

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("folder_row_${folder.id}"),
        color = Color.Transparent,
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(palette.folder.copy(alpha = 0.14f)),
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
                        "${folder.relativePath} · ${folder.recursiveFileCount} files"
                    } else {
                        "${folder.recursiveFileCount} files · ${folder.recursiveFolderCount} folders"
                    }
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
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
                Spacer(modifier = Modifier.width(4.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = palette.textTertiary,
                    modifier = Modifier.size(18.dp),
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
